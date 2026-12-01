# Single-client roadmap

## Alpha milestone status
- sc.dev.19–23.3: native player, UI, interactions, physics, terrain, lighting, sky, selected entities and basic animations — development CI passed.
- sc.dev.24.6: weather — Windows and integrated runtime passed.
- sc.dev.25.1: optimization — Windows and integrated runtime passed; skipped uniform/lightmap writes measured, opaque reuse and hardware FPS/VRAM not demonstrated.
- sc.dev.26: stabilization — Windows 46544011938 and runtime 46544011844 passed; guest reconnected, both layouts and renderer reopen passed, 550 frames during 20-second endurance gate, 49 chunks, 40 meshes, P1 retained.
- v0.4.0-alpha.1: packaging and manual testing candidate; both CI gates pending on this exact revision. See ALPHA_QA.md. No new major milestone before Alpha.

## Historical development notes
See SINGLE_CLIENT_DESIGN.md. Dual-client roadmap archived on main. Historical pending statuses below refer to those older commits.
- sc.dev.1: Windows CI passed, 14 new profile checks; runtime pending.
- sc.dev.2: detached vanilla player construction probe and seat lifecycle; build and runtime pending. Actual joined player and renderer outstanding.

- sc.dev.2: Windows CI passed 28 single-client + 588 historical; real probe pending.
- sc.dev.3: in-process mailbox, vanilla codec round-trip and detached view; CI pending. Full play connection, chunk/packet dispatch and player admission still open. Do not skip to gameplay renderer before these are verified.

- sc.dev.3.1: 709 assertions, packaged metadata verified; runtime warning not yet confirmed.
- sc.dev.4: actual vanilla local connection probe, Netty LocalChannel integration fixture and admission prerequisites. No player registration yet. Next: independent login/configuration and play listener without modifying P1 or authentication. Renderer only after full local gameplay context.

- sc.dev.4: Windows CI passed 155 single-client + 588 historical checks; actual Minecraft probe untested.
- sc.dev.5: real memory login/configuration exchange up to server ready; final ACK withheld. CI pending, no player admission yet. Next: separate PLAY listener and client world, then actual registration and rendering.

- sc.dev.5: CI passed 765 assertions, runtime pending.
- sc.dev.6: explicit diagnostic real local player admission and PLAY projection; CI/runtime pending. No renderer or full gameplay. Next: verify real admission, implement complete per-seat client level/chunk data and game input.

- sc.dev.6: CI passed 1806 checks, real admission not confirmed.
- sc.dev.7: decoded terrain and lighting cache, block and basic entity updates; CI/runtime pending. Independent renderable ClientLevel, full entity synchronization, inventory and sustained session remain open. Next: runtime evidence before renderer.

- sc.dev.7 CI passed 1828 checks; actual Minecraft probe pending.
- sc.dev.8 diagnostic P2 terrain camera preview, layout toggle, immutable capture; CI/runtime pending. Full separate ClientLevel, native render targets, viewport composition and sustained playable guest remain outstanding. No claim of split screen gameplay.

- sc.dev.8 CI passed 1842 assertions; real runtime not confirmed.
- sc.dev.9 sustained guest connection, live diagnostic projection and verified cleanup; CI/runtime pending. Before extending to native renderer, verify actual guest admission/retention, then implement separate client state and render contexts; no singleton swaps. Native split screen still incomplete.

- sc.dev.9 Windows CI passed 1853 assertions; actual runtime not confirmed.
- sc.dev.10 native camera/target resource probe + real integrated client smoke workflow. Before further native renderer work, require actual runtime evidence; native ClientLevel/terrain draws and split compositor remain unfinished. Runtime and Windows CI pending.

- sc.dev.10.1 verified actual local admission, 12+ seconds, native GPU resource isolation and cleanup; 1853 assertions passed.
- sc.dev.11 isolated native ClientLevel/LevelRenderer construction and real chunk import/mutation gate, CI pending. Next: continuous native chunk/lighting bridge, actual offscreen vanilla terrain draw, compositor; independent controls and HUD still outstanding.

- sc.dev.11 verified Windows build 1853 checks and native one-chunk isolation in real game.
- sc.dev.12 persistent native chunk/light/delta bridge and real vanilla mesh generation gate; build/runtime pending. Next: actual native draw, then split compositor. No full second view yet.

- sc.dev.12 Windows CI passed 1853 assertions; runtime still running at sc.dev.13 commit.
- sc.dev.13 experimental textured offscreen draw/readback, runtime gate retained; native full renderer/compositor and independent control still pending.

- sc.dev.13.1 both CI gates verified; actual textured GPU terrain rasterization (2566 pixels).
- sc.dev.14 experimental live P2 perspective and two-layout pre-present compositor; CI pending. P1 still fitted full frame, no P2 input/entities/HUD/full shading. Next independent controls and native camera/projection quality, then inventory/HUD and performance.

- sc.dev.14.2 verified both split layouts: 576/576 composite samples each.
- sc.dev.15 independent P2 gamepad motion foundation, real packet/server isolation test pending. Next gameplay interactions, richer vanilla movement/physics, device role swap/two pads, HUD/inventory and render quality.

- sc.dev.15 real independent movement verified. sc.dev.16 P2 HUD, slot/drop and initial use/swing; CI pending. Next block mining/entity combat, full inventory, native entity rendering, device swaps/two pads and performance.

- sc.dev.16.2 verified both gates, slot/drop 3 -> 2 and clean removal. sc.dev.17 initial mining and mob attack packets + runtime gates, pending CI. Full entity visuals, full inventory, controls and polish remain.

- sc.dev.17.1 both gates passed, actual mining and mob damage. sc.dev.18 storage panel and swaps pending CI; richer inventory, entity rendering, physical controllers and optimization remain.

## Revised vanilla-first roadmap
- sc.dev.19: persistent native P2 LocalPlayer, real InventoryMenu/InventoryScreen, authoritative full ItemStacks, CI extraction + P1 restore. Keep fallback until verified.
- sc.dev.19.1: isolate vanilla GUI render state/target and GUI scale for P2, display vanilla inventory in P2 viewport; route controller input without changing P1 screen; replace custom panel only after passing CI.
- sc.dev.20: vanilla HUD and container/game-mode context, crafting/chests; validate packets and host independence.
- sc.dev.21: vanilla movement and native entity/world rendering; performance and physical controllers.
- Alpha only after actual two-player end-to-end verification. Version numbers after dev.19 provisional.

- sc.dev.19.1 stabilization required before native GUI output (renumber that subsequent milestone sc.dev.19.2). Both dev.18/dev.19 runtime stopped at storage swap; native screen extraction still unverified.

- sc.dev.19.2: receipt race hotfix and separate native GUI extraction gate. Native GUI GPU output moves to sc.dev.19.3 after passing stabilization.

- sc.dev.19.3 isolates the storage fixture from earlier gameplay drops; native GUI output milestone deferred to sc.dev.19.4 after CI.

- sc.dev.19.3 confirmed actual swap and native menu contents; screen extraction failed because only foreground was called. sc.dev.19.4 fixes full screen lifecycle; isolated native GUI output planned as sc.dev.19.5 once CI confirms extraction.

- sc.dev.19.4 both gates passed, native item and player preview extraction verified. sc.dev.19.5 native GUI GPU output, pending CI; next replace reflective target adapter with stable hook, extend vanilla HUD/menu input, then rendering/physics.

- sc.dev.19.5 both gates passed with native inventory GPU output. sc.dev.20 native survival HUD pending CI; next extend native menu interaction, crafting and containers, then native physics/rendering. Replace exact-version reflection with stable hooks before general release.

- sc.dev.20 both gates passed, native HUD GPU output. sc.dev.20.1 vanilla chest containers pending CI. Next crafting, furnace and full container interactions; native physics/world rendering afterward.

- sc.dev.20.1 both CI gates passed. sc.dev.20.2 native crafting table pending CI; next furnace and more complete native menu interactions before physics/world rendering.

- sc.dev.20.2.1 stabilize pre-crafting combat smoke; crafting still awaits first runtime verification. Furnace follows only after green CI.

- sc.dev.20.2.1 both gates passed including real crafting. sc.dev.20.3 furnace and progress GPU verification pending CI. Next expanded native menu controls and physics/world rendering.

- sc.dev.20.3 native furnace passed both gates. sc.dev.20.4 expanded external menu controls pending CI. Next personal inventory controls and native physics/world/entity rendering.

- sc.dev.20.4 both gates passed. sc.dev.20.5 personal menu controls, armor and 2x2 crafting pending CI. Next native physics and world/entity rendering.

- sc.dev.20.5 failed compilation; sc.dev.20.5.1 fixes nested test placement and adds diagnostics. Personal inventory remains unverified; native physics follows green CI.

- sc.dev.20.5.1 both gates passed. sc.dev.21 native standing travel and jump pending CI; next environmental physics and full native world/entity rendering.

- sc.dev.21 both gates passed, real native jump 1.2522 blocks. sc.dev.21.1 sprint/sneak pending CI. Next environmental movement and native world/entity rendering.

- sc.dev.21.1 both gates passed, native sprint/sneak. sc.dev.21.2 water/ladder pending CI; next fall damage/camera and native world/entity rendering.

- sc.dev.21.2 both gates passed. sc.dev.21.3 crouch camera and real fall damage pending CI; next native world rendering.

- sc.dev.21.3 compiled; runtime failed before fall/camera. sc.dev.21.3.1 isolated fixture and diagnostics pending CI; world rendering follows green CI.

- sc.dev.21.3.1 both gates passed, camera/fall verified. sc.dev.22 translucent terrain pending CI; next lighting/sky and native entity rendering.

- sc.dev.22 both gates passed (114560 GPU pixels). sc.dev.22.1 native lightmap and sky color pending CI; next sky geometry / native entity rendering.

- sc.dev.22.1 both gates passed. sc.dev.22.2 native celestial sky pending CI. Next native entity rendering, then cloud/weather and optimization.

- sc.dev.22.2 both gates passed. sc.dev.23 initial native animals pending CI; next P1 remote player and dropped items, animation, clouds/weather.

- sc.dev.23 both gates passed (cow 1256 pixels). sc.dev.23.1 remote player model pending CI; next dropped items and entity animation, then clouds/weather.

- sc.dev.23.1 both gates passed (P1 GPU 1165 pixels, zero position error). sc.dev.23.2 dropped item and zombie GPU pending CI; next animation interpolation, then clouds/weather.

- sc.dev.23.2 both gates passed (diamond 549, zombie 1225, emerald 378 GPU pixels). sc.dev.23.3 visual interpolation and native animation state pending CI; next clouds/weather and optimization.
