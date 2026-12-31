"""Writes the names of system functions that RJC links against for a system other than the one that builds.

A linker needs the names in a system's libraries, and for Linux their versions, not the libraries. Two tables come out:

* linux-names.tsv: library, name, kind (F function, D data, T thread-local) and the symbol version on x86-64 and on ARM64, from the
  ABI lists of glibc. A version above FLOOR is left out, so that a library runs wherever Rust's own std does.
* mac-names.tsv: the names of macOS's libSystem, from the declarations of the crate libc (MIT OR Apache-2.0) and from what Rust's std
  asks for. Nothing comes from an SDK of Apple, whose license keeps it on Apple's computers.

Run by hand when a pin changes:  python tools/system_names.py --glibc <folder> --libc <crate folder> --need <folder>
--glibc holds <arch>-<library>.abilist of sysdeps/unix/sysv/linux/<x86_64/64|aarch64> at the tag GLIBC; --libc holds <triple>.rs, what the crate at
version LIBC, that of the pinned std, declares on that system (RUSTC_BOOTSTRAP=1 rustc --edition=2021 --crate-type=lib --crate-name=libc
--target <triple> -Zunpretty=expanded src/lib.rs: the source itself has the declarations of all systems); --need holds <triple>.need, the names that std's rlibs leave undefined (llvm-nm).
"""
import argparse
import re
from pathlib import Path

GLIBC, FLOOR, LIBC = "glibc-2.33", (2, 17), "0.2.178"
LIBRARIES = ["libc", "libpthread", "libm", "libdl", "librt", "libutil"]
ARCHES = ["x86_64", "aarch64"]
OUT = Path(__file__).resolve().parent.parent / "compiler/src/main/resources/dev/rjc/compiler/nativebridge"
# The interface of libgcc_s that Rust's panics use; the versions are those of libgcc-std.ver.
UNWIND = {"_Unwind_" + name: version for version, names in {
    "GCC_3.0": "DeleteException GetDataRelBase GetIP GetLanguageSpecificData GetRegionStart GetTextRelBase RaiseException Resume SetGR SetIP GetGR ForcedUnwind",
    "GCC_3.3": "Backtrace FindEnclosingFunction GetCFA Resume_or_Rethrow",
    "GCC_4.2.0": "GetIPInfo"}.items() for name in names.split()}
# What a compiler calls without a declaration in Rust, and the functions of the C library's mathematics.
IMPLICIT = """_tlv_bootstrap memcpy memmove memset memcmp bcmp bzero strlen __bzero _Unwind_Resume __stack_chk_fail __stack_chk_guard""".split()
MATHS = """acos acosh asin asinh atan atan2 atanh cbrt ceil copysign cos cosh erf erfc exp exp2 expm1 fabs fdim floor fma fmax fmin fmod frexp
hypot ldexp lgamma lgamma_r log log10 log1p log2 modf nearbyint nextafter pow remainder rint round sin sinh sqrt tan tanh tgamma trunc""".split()


def number(version):
    return tuple(map(int, re.findall(r"\d+", version)))


def linux(folder):
    found = {}
    for column, arch in enumerate(ARCHES):
        for library in LIBRARIES:
            for line in (folder / f"{arch}-{library}.abilist").read_text().splitlines():
                version, name, kind = line.split()[:3]
                if not version.startswith("GLIBC_2") or number(version) > FLOOR:
                    continue
                row = found.setdefault((library, name), [kind if kind in "DT" else "F", "-", "-"])
                if row[column + 1] == "-" or number(row[column + 1]) < number(version):
                    row[column + 1] = version
    found[("ld", "__tls_get_addr")] = ["F", "GLIBC_2.3", "GLIBC_2.17"]
    for name, version in UNWIND.items():
        found[("libgcc_s", name)] = ["F", version, version]
    return "".join("\t".join([*key, *found[key]]) + "\n" for key in sorted(found))


def mac(crate, need):
    on = {}
    for arch in ARCHES:
        text = (crate / f"{arch}-apple-darwin.rs").read_text(encoding="utf-8")
        names = set()
        for block in re.findall(r'^( *)extern "C" \{\n(.*?)^\1\}', text, re.M | re.S):
            # A name for the linker stands before the declaration that has it.
            for named, name in re.findall(r'(?:#\[link_name\s*=\s*"([^"]+)"\]\s*(?:#\[[^\]]*\]\s*)*)?pub (?:safe )?fn (\w+)\s*\(', block[1]):
                names.add("_" + (named or name))
        assert len(names) > 500, "the crate is written in another way"
        names |= {"_" + name for name in [*IMPLICIT, *MATHS, *(name + "f" for name in MATHS)]}
        names |= {name for name in (need / f"{arch}-apple-darwin.need").read_text().split() if "llvm" not in name}
        for name in names - ELSEWHERE:
            on.setdefault(name, set()).add(arch)
    return "".join(f"{name}\t{'both' if len(on[name]) == 2 else next(iter(on[name]))}\n" for name in sorted(on))


# In libiconv and libresolv, in no library, or newer than the macOS that Rust's std supports. SystemPartsTest finds such names on a Mac.
ELSEWHERE = {"_iconv", "_iconv_close", "_iconv_open", "_res_9_init", "_lgamma_rf", "_pthread_jit_write_with_callback_np", "_os_sync_wait_on_address",
             "_os_sync_wait_on_address_with_deadline", "_os_sync_wait_on_address_with_timeout", "_os_sync_wake_by_address_all", "_os_sync_wake_by_address_any"}

if __name__ == "__main__":
    options = argparse.ArgumentParser()
    for name in ("glibc", "libc", "need"):
        options.add_argument("--" + name, type=Path, required=True)
    options = options.parse_args()
    head = "# Made by tools/system_names.py from "
    (OUT / "linux-names.tsv").write_text(head + f"the ABI lists of {GLIBC}, versions up to 2.17: library, name, kind, version on x86-64, on ARM64\n" + linux(options.glibc), encoding="utf-8", newline="\n")
    (OUT / "mac-names.tsv").write_text(head + f"the crate libc {LIBC} and what Rust's std asks for: name, processor\n" + mac(options.libc, options.need), encoding="utf-8", newline="\n")
