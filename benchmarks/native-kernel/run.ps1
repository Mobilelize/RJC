param(
    [string]$Rustc = 'rustc',
    [ValidateRange(1, 20)][int]$Forks = 3
)

$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$rust = (Get-Command $Rustc -CommandType Application).Source
$version = & $rust --version
if ($LASTEXITCODE -ne 0 -or $version -notlike 'rustc 1.91.0 (f8297e351 *)') {
    throw "Expected the pinned rustc 1.91.0 (f8297e351), found $version"
}

function Invoke-Checked([string]$Program, [string[]]$Arguments) {
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program exited with $LASTEXITCODE" }
}

function Invoke-RustChecked([string[]]$Arguments, [string]$GeneratedSource) {
    $messages = @(& $rust '--error-format=json' @Arguments 2>&1)
    $exitCode = $LASTEXITCODE
    if ($exitCode -eq 0) { return }
    $source = @(Get-Content -LiteralPath $GeneratedSource)
    foreach ($message in $messages) {
        try { $diagnostic = $message.ToString() | ConvertFrom-Json -ErrorAction Stop }
        catch { Write-Host $message; continue }
        if ($diagnostic.rendered) { Write-Host $diagnostic.rendered }
        foreach ($span in $diagnostic.spans) {
            if (!$span.is_primary -or !(Test-Path -LiteralPath $span.file_name) -or
                    (Resolve-Path -LiteralPath $span.file_name).Path -ne $GeneratedSource) { continue }
            for ($line = $span.line_start - 1; $line -ge 0; $line--) {
                if ($source[$line] -match '^// rjc-origin (.+)$') {
                    Write-Host "RJC method origin: $($Matches[1])"
                    break
                }
            }
        }
    }
    throw "rustc exited with $exitCode"
}

Push-Location $root
try {
    $output = Join-Path $root 'build/native-kernel'
    $generated = Join-Path $output 'generated'
    $handwritten = Join-Path $output 'handwritten'
    $classes = Join-Path $output 'java'
    foreach ($path in @($generated, $handwritten, $classes)) {
        New-Item -ItemType Directory -Force $path | Out-Null
    }
    Invoke-Checked '.\gradlew.bat' @(':compiler:emitRustKernel', ':examples:nativeDemoClasses', '--offline',
        '-PrjcNativeSource=examples/native/NativeKernels.java',
        '-PrjcRustOutput=build/native-kernel/generated/kernels.rs')
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'handwritten.rs') -Destination (Join-Path $handwritten 'kernels.rs') -Force
    $generatedSource = Join-Path $generated 'kernels.rs'
    $targets = @{}
    foreach ($path in @($generated, $handwritten)) {
        Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'native_kernel_bench.rs') -Destination $path -Force
        $exe = Join-Path $path 'kernel-bench.exe'
        $asm = Join-Path $path 'kernel-bench.s'
        $obj = Join-Path $path 'kernel-bench.obj'
        Invoke-RustChecked @('--edition=2021', '--crate-name', 'kernel_bench', '-O',
            '-C', 'codegen-units=1', "--emit=link=$exe,asm=$asm,obj=$obj", (Join-Path $path 'native_kernel_bench.rs')) $generatedSource
        $targets[(Split-Path -Leaf $path)] = $exe
    }
    $dll = Join-Path $output 'rjc_kernels.dll'
    Invoke-RustChecked @('--edition=2021', '--crate-type', 'cdylib', '-O', '-o', $dll, $generatedSource) $generatedSource
    $runtime = (Resolve-Path 'runtime/build/classes/java/main').Path
    $nativeDemo = (Resolve-Path 'examples/build/classes/java/nativeDemo').Path
    $classPath = "$classes;$nativeDemo;$runtime"
    Invoke-Checked 'javac' @('--release', '22', '-cp', "$nativeDemo;$runtime", '-d', $classes,
        'benchmarks/native-kernel/JavaKernelBench.java', 'benchmarks/native-kernel/ArrayBoundaryBench.java')
    $ffm = @('-Xverify:all', '--enable-native-access=ALL-UNNAMED', '-cp', $classPath)
    Invoke-Checked 'java' ($ffm + @('NativeInterop', $dll))
    Invoke-Checked 'java' ($ffm + @('NativeArrayInterop', $dll))
    Invoke-Checked 'javap' @('-c', '-cp', $nativeDemo, 'NativeKernels') | Set-Content (Join-Path $output 'javap.txt')

    $reference = $null
    foreach ($fork in 1..$Forks) {
        foreach ($variant in @('java', 'java-inline', 'generated', 'handwritten')) {
            if ($variant -in @('java', 'java-inline')) {
                $jvm = @('-Xbatch')
                if ($variant -eq 'java') { $jvm += '-XX:CompileCommand=dontinline,NativeKernels::sum' }
                $lines = @(Invoke-Checked 'java' ($jvm + @('-cp', $classPath, 'JavaKernelBench')))
            } else {
                $lines = @(Invoke-Checked $targets[$variant] @())
            }
            $lines | Set-Content (Join-Path $output "$variant-$fork.txt")
            $checksums = @($lines | ForEach-Object { if ($_ -match '^checksum=(-?\d+) ') { $Matches[1] } })
            if ($checksums.Count -ne 7) { throw "Missing benchmark samples from $variant fork $fork" }
            $sequence = $checksums -join ','
            if ($null -eq $reference) { $reference = $sequence }
            if ($sequence -ne $reference) { throw "Mismatching checksums from $variant fork $fork" }
            "$variant fork $fork"
            $lines
        }
    }
    foreach ($fork in 1..$Forks) {
        foreach ($variant in @('JVM', 'COPY_EACH', 'BULK_EACH', 'REUSE_ELEMENTS', 'REUSE_COPY', 'NATIVE_OWNED')) {
            $lines = @(Invoke-Checked 'java' (@('-Xbatch') + $ffm + @('ArrayBoundaryBench', $dll, $variant)))
            $lines | Set-Content (Join-Path $output "boundary-$variant-$fork.txt")
            $checksums = @($lines | ForEach-Object { if ($_ -match '^checksum=(-?\d+) ') { $Matches[1] } })
            if (($checksums -join ',') -ne $reference) { throw "Mismatching boundary checksums from $variant fork $fork" }
            "Boundary $variant fork $fork"
            $lines
        }
    }
    Invoke-Checked 'java' @('-Xbatch', '-XX:+UnlockDiagnosticVMOptions',
        '-XX:CompileCommand=dontinline,NativeKernels::sum', '-XX:CompileCommand=print,NativeKernels::sum',
        '-cp', $classPath, 'JavaKernelBench') | Set-Content (Join-Path $output 'hotspot-sum.txt')
} finally {
    Pop-Location
}
