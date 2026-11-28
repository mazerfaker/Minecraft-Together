# Single-client roadmap
See SINGLE_CLIENT_DESIGN.md. Dual-client roadmap archived on main. All gameplay milestones pending.
- sc.dev.1: Windows CI passed, 14 new profile checks; runtime pending.
- sc.dev.2: detached vanilla player construction probe and seat lifecycle; build and runtime pending. Actual joined player and renderer outstanding.

- sc.dev.2: Windows CI passed 28 single-client + 588 historical; real probe pending.
- sc.dev.3: in-process mailbox, vanilla codec round-trip and detached view; CI pending. Full play connection, chunk/packet dispatch and player admission still open. Do not skip to gameplay renderer before these are verified.
