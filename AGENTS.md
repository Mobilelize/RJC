# Instructions for Codex and contributors

Read all documents in `docs/` before implementation. Preserve the supplied research direction. Work in small, tested milestones; do not attempt the entire compiler in one change.

1. Begin with source research, not invented APIs. Pin revisions of rustc, OpenJDK and relevant dependencies; record paths, symbols, line ranges, licenses and tests. Trace callers and invariants. Do not treat documentation alone as implementation evidence.
2. Study the full Rust ecosystem, including apparently unrelated mechanisms. Record every mechanism as reusable, adaptable, new implementation, incompatible under demonstrated constraints, or pending. Never silently omit difficult features.
3. Preserve ordinary Java semantics in compatibility mode. Strict RJC mode is opt-in. Never silently convert an arbitrary Java object into manually freed storage.
4. Reject unproven ownership/lifetime rules in strict code; use explicit managed boundaries. Do not label unknown external calls allocation-free.
5. No unchecked memory access, unsafe aliasing or optimization that changes observable semantics without an explicit language contract. Test exceptional exits, concurrency and dynamic loading.
6. Benchmark before claiming improvements. Compare equivalent algorithms and layouts; record negative results. Do not fabricate benchmark numbers or source findings.
7. Keep Minecraft integration outside compiler/runtime core. Preserve normal JVM interoperability and account for transformed classes, reflection and dynamic dispatch.
8. Check licenses before reuse; keep provenance and notices. Do not copy proprietary Minecraft source into this repository.
9. Update the research ledger, decision log and milestone status after each change. Clearly separate verified findings, hypotheses and proposed designs.

## First assignment
Audit rustc ownership/MIR/drop elaboration and OpenJDK class-file generation, memory and JIT behavior. Produce a pinned evidence ledger and an architecture decision for the initial frontend and runtime backend. Then implement the smallest JVM-targeting vertical slice from the roadmap, with positive and negative tests. Do not claim full Java compatibility or Rust-equivalent safety from the prototype.
