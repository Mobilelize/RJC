# Upstream source snapshots

Upstream implementation source is useful for research but is not vendored into the
RJC repository. The local copies under `research/upstream/` are excluded by
`.gitignore`. This tracked manifest lets contributors reproduce the local cache.

These are source references. The build toolchain is defined separately in
`definitions/toolchain.json` and may be a later stable Rust release.

| Repository / tag | Resolved commit | Archive URL | SHA-256 | License |
|---|---|---|---|---|
| [rust-lang/rust](https://github.com/rust-lang/rust), `1.91.0` | `f8297e351a40c1439a467bbbb6879088047f50b3` | [source archive](https://github.com/rust-lang/rust/archive/refs/tags/1.91.0.tar.gz) | `2ce409cbf48e9e41d83fbc1858931cf83129baacf982eafe65109d62843812c` | Primarily Apache-2.0 OR MIT; inspect per-file and third-party notices. |
| [openjdk/jdk](https://github.com/openjdk/jdk), `jdk-25+36` | `6c48f4ed707bf0b15f9b6098de30db8aae6fa40f` | [source archive](https://github.com/openjdk/jdk/archive/refs/tags/jdk-25%2B36.tar.gz) | `b54e6d4316c1b396d46cbce47924d65ae0d7ecd2cd54817cfc39fd9020434635` | GPL-2.0-only for most files; Classpath Exception and other notices apply only where stated. |

The JVM transform uses ASM's published 9.10.1 release artifacts. Upstream
`ASM_9_10_1` resolves to `38c169b1d7609085c8fdcede23767899ae4e1d77`. The Maven
POM and source headers state BSD-3-Clause. Gradle locks the separate binary
dependencies. [OW2 license](https://asm.ow2.io/license.html)

| Artifact | Release source | Source jar SHA-256 |
|---|---|---|
| `org.ow2.asm:asm:9.10.1` | [Maven Central source jar](https://repo.maven.apache.org/maven2/org/ow2/asm/asm/9.10.1/asm-9.10.1-sources.jar) | `cb29bf42b4008972c566944d377192aa1b2d90275b9cfa9a7fa86de669fde11c` |
| `org.tukaani:xz:1.13` (0BSD) | [Maven Central source jar](https://repo.maven.apache.org/maven2/org/tukaani/xz/1.13/xz-1.13-sources.jar) | `55faf668f5692b0c9e6fb41906040046d4b6adad91a41c0cbeb579e2690d25b0` |
| `org.ow2.asm:asm-tree:9.10.1` | [Maven Central source jar](https://repo.maven.apache.org/maven2/org/ow2/asm/asm-tree/9.10.1/asm-tree-9.10.1-sources.jar) | `93a9406bb68abff43f491891625e0d3c7edce87b70d2370ec1ea4627c9ead090` |

Download the archives into `research/upstream/`, verify hashes, then extract them
there. The current cache uses extracted roots `rust-1.91.0/` and `jdk-jdk-25-36/`.
The archive tarballs are about 34 MiB and 114 MiB. The Rust source archive omits
separate Git submodules, including rust-lang/llvm-project; those require a separate
pin and audit before download. Windows extraction materialized four license
symlinks as copies of their exact target files; original link entries remain in the
Rust tarball. No upstream source code is copied into compiler or runtime modules.

The source archive hashes were verified locally. Rust source tests and OpenJDK
jtreg tests are identified in [the research ledger](RESEARCH-LEDGER.md), but remain
unrun under their upstream test harnesses.
