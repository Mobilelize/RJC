"""Profile-guided build of the spark demo's native library: the experiment of docs/INFORMATION-DRIVEN-PLAN.md, step 6.

Packages the demo three times with the packager's options: as usual, instrumented (-PrjcProfileGenerate) and with the merged
profile (-PrjcProfileUse). The instrumented JAR runs the training work, llvm-profdata merges what it wrote; then the usual and
the profile-guided JARs run the measured work in turns, one process each, and the paired ratios are printed.

    python benchmarks/current/pgo_sparks.py <rustc> <output folder> [rounds]

Needs llvm-profdata: rustup component add llvm-tools --toolchain stable.
"""
import collections
import glob
import pathlib
import re
import shutil
import subprocess
import sys

TARGET = "x86_64-pc-windows-msvc"
SPARKS = "examples/native-jar/demo/nativejar/sparks"
JAVA = ["java", "--enable-native-access=ALL-UNNAMED", "-jar"]
TRAIN = [[], ["bench", "store", "1", "10000", "100000"]]
MEASURE = [["bench", "store", "1", "10000", "100000", "1000000"], ["bench", "store", "8", "100000", "1000000"]]


def package(rustc, target, *properties):
    gradle = str(pathlib.Path("gradlew.bat" if sys.platform == "win32" else "gradlew").resolve())
    subprocess.run([gradle, "--offline", "-q", ":compiler:packageNativeJar", f"-PrjcRustc={rustc}",
                    f"-PrjcNativeSource={SPARKS}/Sparks.java", f"-PrjcNativeHelpers={SPARKS}/Spark.java",
                    "-PrjcNativeMain=demo.nativejar.sparks.SparksApp", f"-PrjcJvmSources={SPARKS}/SparksApp.java,{SPARKS}/Fountain.java",
                    *properties], check=True, stdout=subprocess.DEVNULL, shell=sys.platform == "win32")
    shutil.copyfile("build/rjc/Sparks.jar", target)


def main():
    rustc = sys.argv[1]
    output = pathlib.Path(sys.argv[2]).resolve()
    rounds = int(sys.argv[3]) if len(sys.argv) > 3 else 8
    if output.exists():
        shutil.rmtree(output)
    raw = output / "profraw"
    raw.mkdir(parents=True)
    sysroot = subprocess.run([rustc, "--print", "sysroot"], capture_output=True, text=True, check=True).stdout.strip()
    profdata = pathlib.Path(sysroot) / "lib" / "rustlib" / TARGET / "bin" / "llvm-profdata.exe"

    plain = output / "plain.jar"
    package(rustc, plain)
    training = output / "training.jar"
    package(rustc, training, f"-PrjcProfileGenerate={raw}")
    for arguments in TRAIN:
        subprocess.run(JAVA + [str(training)] + arguments, check=True, stdout=subprocess.DEVNULL)
    files = glob.glob(str(raw / "*.profraw"))
    if not files:
        sys.exit("the training run wrote no profile")
    merged = output / "sparks.profdata"
    subprocess.run([str(profdata), "merge", "-o", str(merged)] + files, check=True)
    guided = output / "guided.jar"
    package(rustc, guided, f"-PrjcProfileUse={merged}")

    # The same results first.
    checks = {name: subprocess.run(JAVA + [str(jar)], check=True, capture_output=True, text=True).stdout
              for name, jar in (("plain", plain), ("guided", guided))}
    if checks["plain"] != checks["guided"]:
        sys.exit("different results:\n" + checks["plain"] + checks["guided"])
    print(f"# {len(files)} profiles; training: {TRAIN}; measured: {MEASURE}; same check output: {checks['plain'].strip()}")

    times = collections.defaultdict(lambda: collections.defaultdict(list))
    for round_ in range(rounds):
        order = (("plain", plain), ("guided", guided)) if round_ % 2 == 0 else (("guided", guided), ("plain", plain))
        for name, jar in order:
            for arguments in MEASURE:
                printed = subprocess.run(JAVA + [str(jar)] + arguments, check=True, capture_output=True, text=True).stdout
                for line in printed.strip().splitlines():
                    print(f"{name:6} {line}", flush=True)
                    found = re.match(r"store (\d+) (\d+) ([\d.]+) us", line)
                    times[(int(found[1]), int(found[2]))][name].append(float(found[3]))
    for (threads, sparks), by in sorted(times.items()):
        ratios = [g / p for p, g in zip(by["plain"], by["guided"])]
        median = sorted(ratios)[len(ratios) // 2]
        print(f"# {threads} threads, {sparks} sparks: guided faster in {sum(r < 1 for r in ratios)} of {len(ratios)} rounds, "
              f"median ratio {median:.2f}, ratios {' '.join(f'{r:.2f}' for r in ratios)}")


if __name__ == "__main__":
    main()
