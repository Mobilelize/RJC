# Work of others in this repository

RJC itself is licensed under MIT or Apache 2.0, at your option ([LICENSE-MIT](LICENSE-MIT), [LICENSE-APACHE](LICENSE-APACHE)).

| What | Where | License |
| --- | --- | --- |
| `expm1` of rust-lang/libm (Rust 1.91.0), which comes from FreeBSD's msun | `compiler/src/main/resources/dev/rjc/compiler/nativebridge/libm-expm1.rs` | MIT; the notice of Sun Microsystems is in the file |
| `log` of FDLIBM 5.3, written in Java after it, for `Random.nextGaussian` | `compiler/src/main/resources/dev/rjc/compiler/nativebridge/java/RjcRandom.java` | permissive; the notice of Sun Microsystems is in the file |
| Notices of the MinGW-w64 runtime, for libraries that RJC builds with it | `compiler/src/main/resources/dev/rjc/compiler/nativebridge/MinGW-w64-runtime.txt` | as the file says |

The compiler uses two libraries, which are downloaded and not part of this repository: ASM (BSD 3-Clause) and XZ for Java (0BSD).

A program that RJC builds holds parts of Rust's standard library (MIT or Apache 2.0), and the crates that its Rust files name, under their own licenses. Each JAR that RJC makes has these notices in `META-INF/licenses`: `RJC.txt`, `Rust-std.txt` and, where they apply, those of the crates and of MinGW-w64.
