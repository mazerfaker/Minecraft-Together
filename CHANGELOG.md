# Changelog
## v0.3.0-sc.dev.2 — detached Local Player System probe
- Explicit integrated-server thread construction of detached vanilla ServerPlayer; inventory/identity isolation check, no registration or tick.
- Per-world seat lifecycle, stale callback protection and timeout; local profile screen test action.
- dev.1 CI passed; dev.2 CI and real probe pending. No playable P2 or second camera.

## v0.3.0-sc.dev.1 — single-client foundation
- Local P2 profile setup without online authentication; name validation and saved local ID.
- Dedicated bootstrap, old dual-client runtime excluded from JAR.
- Architecture and acceptance gates for actual second local player and split renderer.
- No playable P2 yet; CI pending.
