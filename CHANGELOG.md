# Changelog

## v0.4.0-alpha.1 — first single-client Alpha candidate
- sc.dev.26 passed both Windows and integrated runtime. Confirmed guest reconnect, renderer reopen, both layouts, 550 frames in 20-second endurance, 49 chunks and 40 meshes; host preserved.
- Package versioned Forge-only JAR, SHA256 checksums, installation/control guide, known limitations, source archive, patch and manual QA checklist. Update Ukrainian/English setup wording to reflect actual local co-op.
- Retain all regression gates, require both on the exact Alpha commit. This is a candidate for local disposable-world testing, not a stable release. Two gamepads, dual monitors, Microsoft P2 sign-in, complete visual coverage, physical input/audio and long-duration hardware tests remain incomplete.

## v0.3.0-sc.dev.26 — Stabilization candidate
- Preserve the established Alpha roadmap. dev.25.1 passed Windows and runtime (811 frames, 25949 uniform skips, 775 lightmap skips; zero opaque mesh reuse observed).
- Make renderer teardown best-effort across each owned GPU resource, release all references, and keep native world teardown in finally. Cleanup failures remain visible, not ignored.
- Extend integrated smoke with guest disconnect/reconnect, fresh detached world and session, both split layouts, renderer close/reopen, bounded chunk/mesh counts, 20 seconds of continued rendering, host identity and world preservation. The tests assert cleanup state, not actual driver VRAM allocation.
- No new major features. Hardware gamepad, actual audio, full visual coverage and long-duration play remain manual QA before a general Alpha claim. New CI pending.

## v0.3.0-sc.dev.25.1 — GPU readback stabilization
- dev.25 Windows build passed; runtime failed stage 23 on a lightmap GPU fence timeout, after successful translucent geometry and earlier gameplay assertions.
- Use a monotonic five-second deadline and nonblocking fence polling in explicit smoke readbacks instead of relying on the backend timeout unit. Preserve actual pixel checks and normal asynchronous render path.
- Keep all optimization caches and counters enabled. New CI pending.

## v0.3.0-sc.dev.25 — Optimization
- Reuse static opaque section GPU buffers across camera-driven rebuilds with identical world revision; translucent geometry is still recompiled and sorted. Never reuse across packet revision changes. Keep ownership transactional and release temporary native index memory immediately after upload.
- Cache unchanged camera uniforms, lightmap inputs and translucent layer ordering. Add CI counters for actual skipped uploads and lightmap renders; retain all previous runtime gates. No change to render resolution or range.
- sc.dev.24.6 passed Windows and runtime: 441 snow columns, 0 rain columns, 1287 snow GPU pixels, weather audio dispatch started. Audible hardware testing remains outstanding.
- New optimization candidate CI pending; actual FPS/RAM/VRAM benefit not yet measured. Particle effects remain a limited optimization/stabilization follow-up, not a new major milestone.

## v0.3.0-sc.dev.24.6 — Snow & Weather Audio candidate
- Import native biome update packets into loaded guest chunks, invalidating environment cache and mesh revision.
- Test actual server-generated snowy biome packet, native snow column extraction and GPU pixels. The private disposable smoke world is the only world modified by this fixture.
- Route guest-only server weather sounds through the existing shared vanilla sound engine; skip sounds within host range to avoid duplication. Add headless playback-start gate for a targeted thunder packet. Ambient rain remains primarily P1's vanilla audio; independent listeners and audible hardware QA remain out of scope for this candidate.
- dev.24.5 Windows and runtime gates passed, lightning GPU pixels 4282. New CI pending.

## v0.3.0-sc.dev.24.5 — Lightning accessibility API hotfix
- Correct the Mojang Options accessor to hideLightningFlash() in both production sky rendering and the lightning runtime gate. Retain the model/flash/cleanup tests and respect the user's accessibility preference. CI pending.

## v0.3.0-sc.dev.24.4 — Lightning and weather polish candidate
- Use actual vanilla lightning spawn/remove packets and native lightning renderer; short guest-only sky flash honors Hide Lightning Flashes. No detached server-side lightning tick or duplicated audio playback.
- Extend real integrated smoke with a visual-only server lightning fixture, native model GPU readback, guest flash and removal assertions. Keep existing weather transition gates.
- Enable OpenAL null backend for headless CI. This does not certify audible playback or independent P2 audio. Separate snow biome and sound tests remain outstanding. CI pending.

## v0.3.0-sc.dev.24.3 — Weather smoke dispatch hotfix
- Move stage 27 from the nested chest-menu switch to the top-level runtime stage switch, retaining all GPU and server weather assertions. Restore the chest case indentation.
- Add weather phase/packet diagnostics to identify transition failures. dev.24.2 Windows build passed; runtime reached weather transition but failed unknown stage. New CI pending.

## v0.3.0-sc.dev.24.2 — Weather API hotfix
- Fix two compile errors in dev.24.1: weather parameters are owned by MinecraftServer in 26.1.2, and ClientLevelData no longer has a raining setter. Keep the packet flag local to the guest adapter; native precipitation uses the authoritative intensity values.
- Compare actual before/after GPU pixels rather than assuming framebuffer channel order. Retain all weather regression gates. CI pending.

## v0.3.0-sc.dev.24.1 — Weather Refinement candidate
- Fix shared P2 depth projection far plane for clouds above normal terrain; preserve near plane and common terrain/entity/weather depth.
- Forward vanilla raining flag as well as rain/thunder gradients; track actual weather packet revisions.
- Admit native lightning entity packets (visual lifetime/flash/audio still need dedicated validation).
- Require server-driven clear/rain/thunder/clear synchronization and native offscreen cloud/precipitation GPU pixels in runtime smoke. Separate snow biome and real sound playback remain unverified.

## v0.3.0-sc.dev.24 — Clouds & Weather candidate
- Forward vanilla rain and thunder game-event packets into the detached P2 ClientLevel; invalidate environment cache on updates.
- Add native CloudRenderer and WeatherEffectRenderer passes using P2 camera, depth and lightmap, shared server clock and per-biome precipitation. Preserve P1 target and render state.
- Validate weather event ranges and queue ordering. CI/runtime verification pending; lightning flash/model and precipitation sound parity are not yet certified.

## v0.3.0-sc.dev.5 — Local login/configuration foundation
- Real vanilla memory login and independent configuration listener, identity check, bounded packet handling, known packs, registry counts and core Forge negotiation.
- Explicit readiness/unsupported/rejection/timeout and independent close; no final configuration ACK or world registration.
- New configuration state and packet tests. dev.4 CI passed; dev.5 CI and real game probe pending.

## v0.3.0-sc.dev.4 — Local Memory Connection foundation
- Actual vanilla in-process connection probe to the host's existing memory endpoint, server-thread observation, isolated close and host verification.
- Real Netty LocalChannel fixture, endpoint policy and fail-closed admission prerequisites. Selected-slot probe reads actual detached player slot.
- Retain resource hotfix and prior tests. dev.3.1 CI passed; dev.4 CI and Minecraft runtime pending. No registered P2 or camera.

## v0.3.0-sc.dev.3.1 — Resource metadata hotfix
- Add missing root pack.mcmeta with modern resource/data format range for Minecraft 26.1.2.
- Verify actual packaged JSON in Windows CI.
- User reported warning on historical alpha.1; current branch receives fix. No P2 gameplay changes. Runtime verification pending.
## v0.3.0-sc.dev.3 — Local Player Context foundation
- Bounded in-memory two-direction mailbox, seat/world/sequence checks and real vanilla codec round-trip for movement, health and held-slot.
- Detached P2 view snapshot, independent state and two-thread exchange tests. Existing runtime probe expanded, no world admission or actual gameplay.
- dev.2 CI confirmed, dev.3 CI pending.

## v0.3.0-sc.dev.2 — detached Local Player System probe
- Explicit integrated-server thread construction of detached vanilla ServerPlayer; inventory/identity isolation check, no registration or tick.
- Per-world seat lifecycle, stale callback protection and timeout; local profile screen test action.
- dev.1 CI passed; dev.2 CI and real probe pending. No playable P2 or second camera.

## v0.3.0-sc.dev.1 — single-client foundation
- Local P2 profile setup without online authentication; name validation and saved local ID.
- Dedicated bootstrap, old dual-client runtime excluded from JAR.
- Architecture and acceptance gates for actual second local player and split renderer.
- No playable P2 yet; CI pending.

## v0.3.0-sc.dev.6 — Experimental PLAY admission
- Explicit disposable-world test of normal local guest admission, separate PLAY listener and bounded diagnostic projection.
- Verify actual server guest entity/peer/distinct inventory, close guest and observe host retained. No gameplay or rendering yet.
- Added play projection tests; dev.5 CI passed, dev.6 CI/runtime pending.

## v0.3.0-sc.dev.7 — Independent terrain cache foundation
- Decode real chunk sections into private bounded cache; separate sky/block lighting, block/section changes and basic entity add/absolute sync/remove.
- Require terrain at P2 pose for diagnostic success. Cache cleanup; new index/light fixtures.
- dev.6 CI confirmed; dev.7 CI/runtime pending. No full ClientLevel or gameplay.

## v0.3.0-sc.dev.8 — Diagnostic terrain camera
- Bounded CPU perspective snapshot from actual decoded guest block data, separate yaw/pitch and approximate eye height.
- Static read-only overlay with horizontal/vertical placement; only available after admission and removal verified. No global renderer swaps.
- Camera/geometry tests; dev.7 CI confirmed. dev.8 CI and in-game preview pending; native ClientLevel and split rendering not implemented.

## v0.3.0-sc.dev.9 — Sustained local guest session
- Keep P2 PLAY connection and private terrain cache alive until explicit stop/failure instead of immediately closing after capture.
- Verify actual server membership before publication and periodically; immutable thread-safe view updates; live diagnostic overlay.
- Stop/cleanup, reject profile mutation during active attempt, session publication tests. No native renderer or player controls. Runtime pending.

## v0.3.0-sc.dev.10 — Native render resource and integrated runtime gate
- Independent native Camera and two real color/depth TextureTargets; clear, resize, destroy and P1 identity checks in actual client.
- New automated isolated-world runtime workflow verifies guest stays connected, frames progress, GPU probe and cleanup; requires explicit success marker.
- Send vanilla player-loaded notification only after decoded terrain/verified membership; add actionable configuration and PLAY packet failure logs; stop while connecting cancels protocol.
- sc.dev.9 CI verified; sc.dev.10 build and runtime pending. Native world renderer and independent ClientLevel still outstanding.

## v0.3.0-sc.dev.10.1 — Runtime launcher toolchain hotfix
- Install both Temurin JDK 8 and 25 in Linux runtime workflow. ForgeGradle SlimeLauncherExec requires Java 8; Minecraft compile/runtime target remains 25. Verify installed toolchains before launching; mask smoke token.
- dev.10 Windows build passed 1853 assertions; runtime failed before launch, no in-game proof. Hotfix CI pending.

## v0.3.0-sc.dev.11 — Native ClientLevel initialization
- Verified previous runtime gate (real guest join/leave and GPU probe, 12+ seconds).
- Owned guest chunk handoff, native ClientLevel and LevelRenderer initialization in CI, separate buffers and state, compare block and test guest-only mutation, unload.
- No native render pass or continuous native world yet; build/runtime pending.

## v0.3.0-sc.dev.12 — Native terrain streaming and mesh foundation
- Persistent native ClientLevel on client thread; bounded ordered chunk/forget/block/light bridge and private lighting application.
- Mandatory real vanilla SectionCompiler geometry and server delta runtime test.
- sc.dev.11 actual native isolation confirmed; dev.12 tests pending. No native draw or compositor yet.

## v0.3.0-sc.dev.13 — Offscreen GPU terrain draw probe
- Upload real vanilla SOLID section mesh and quad indices, render to private target with isolated atlas shader and control camera, verify non-background pixels via readback.
- Preserve prior runtime gates. No full native renderer, player camera display or compositor. dev.12 Windows passed, runtime pending when committed; dev.13 CI pending.

## v0.3.0-sc.dev.13.1 — GPU pipeline identifier hotfix
- Use explicit Identifier namespace/path for custom pipeline and vertex/fragment shader; String overload prepends minecraft namespace and caused IdentifierException before drawing in sc.dev.13 runtime.
- Correct CI simulation distance to valid minimum 5.
- Keep strict readback and server delta smoke requirements. dev.13 Windows CI passed 1853 assertions; real draw was blocked by identifier error; hotfix pending.

## v0.3.0-sc.dev.14 — Live perspective split prototype
- Verified previous actual GPU terrain rasterization.
- New bounded cached P2 GPU mesh renderer, actual perspective pose, private color/depth target and two-pass compositor before presentation.
- F6 toggle and F7 layout; both orientations mandatory CI pixel checks; resource cleanup on exit.
- P1 fit, limited P2 terrain only, no controls/full renderer. CI pending.

## v0.3.0-sc.dev.14.1 — Split compositor API hotfix
- RenderPass.setViewport is unavailable in Minecraft 26.1.2. Replace it with three pre-positioned clip-space quads for P1, P2 and fullscreen presentation; regenerate GPU vertex buffer on layout/size changes only.
- Smoke now switches from vertical only after verified vertical readback, rather than after eight frames; clamp extreme pitch for stable lookAt.
- dev.14 Windows compile failed at setViewport; dev.14.1 Windows and runtime pending. No verified live split yet.

## v0.3.0-sc.dev.14.2 — Asynchronous CI split readback
- dev.14.1 Windows passed 1853 assertions; runtime attempt 1 asset download timeout, attempt 2 reached real guest and top-down GPU draw but failed synchronous perspective readback in pre-present hook.
- Queue guest and composite pixel copies before present, poll fence without waiting on later frames; bound wall-clock wait to 10 seconds, own/release buffers and fence. Only CI. Require guest terrain pixels, correct separator and >=95% sampled composite P2 color match with at least one terrain sample, both orientations. No relaxed pass or hidden errors.
- dev.14.2 Windows and runtime pending.

## v0.3.0-sc.dev.15 — Independent movement foundation
- Confirm sc.dev.14.2 actual GPU split verification in both layouts.
- Add selected P2 GLFW pad, deadzones, neutral gate, F8 device cycle, walking/looking/jump with guest native block collision checks; real vanilla movement packets, prediction/reconciliation, safe single-slot handoff.
- Add movement regression tests and server-side motion isolation smoke gate; no direct P2 server mutation. CI pending. P1 keyboard/mouse only for this milestone.

## v0.3.0-sc.dev.16 — Guest HUD and item action foundation
- Separate hotbar count snapshots, health/food bars, crosshair and selected slot GPU HUD. Actual guest slot selection, drop, swing and initial block/air use packets; unsupported menu closes only for P2.
- Mandatory CI actual slot/drop test, host unchanged; prior split and movement checks retained. Build/runtime pending.

## v0.3.0-sc.dev.16.1 — Action delivery stabilization
- Distinguish queued, expired/cancelled and dispatched guest commands; preserve bounded queue and cancellation on focus/menu/session loss. Smoke retries only undispatched actions, never a dispatched drop. Add fixture, select, drop and packet count diagnostics; retain real server/host isolation assertions. CI pending.

## v0.3.0-sc.dev.16.2 — Authoritative guest hotbar reconciliation
- Send actual guest-only hotbar changes via standard ClientboundSetPlayerInventoryPacket after verified local admission; periodic full reconciliation, no prediction or server inventory mutation. Smoke independently samples server count after one vanilla drop even when HUD is stale; keeps P1 isolation and 3 -> 2 gate. CI pending.

## v0.3.0-sc.dev.17 — Mining and combat foundation
- Verified dev.16.2 both CI gates. RT hold drives guest-only vanilla start/stop/abort mining and mob attack packets. Local server read-only aim and destroy-rate sample; no direct gameplay mutation. CI creates disposable dirt/cow fixtures, requires actual block removal + guest block delta and mob health loss. No entity rendering or crack overlay yet; CI pending.

## v0.3.0-sc.dev.17.1 — Local endpoint readiness hotfix
- Distinguish pending asynchronous channel activation/address publication from rejected endpoints, bounded three-second readiness check; preserve exact target, distinct peer, memory-only transport and host checks. Add diagnostics and 12 endpoint readiness assertions. CI pending.

## v0.3.0-sc.dev.18 — Guest storage and controls
- dev.17.1 verified both gates including actual mining and mob damage. Add 36-slot authoritative guest inventory projection, P2-only backpack overlay (Y/B), D-pad navigation, A swaps selected storage slot with active hotbar; LB/RB changes hotbar target. Vanilla container swap packet, no speculative writes. Add server item-type/count + P2 count + P1 isolation gate. CI pending.

## v0.3.0-sc.dev.19 — Vanilla architecture refactor, phase 1
- Persistent native LocalPlayer created by MultiPlayerGameMode for isolated guest ClientLevel; native Inventory/InventoryMenu/InventoryScreen bound to P2. Authoritative ItemStack copies published across worker/client boundary with revision tracking, retaining item identity and components. CI requires real vanilla menu contents after swap and actual screen extraction of items and player preview in a synchronous P2 context; host restored in finally. Existing split renderer and storage UI retained as fallback until vanilla GUI output target/input routing verified. No claim that native screen is visible during gameplay yet. CI pending.

## v0.3.0-sc.dev.19.1 — Native menu synchronization hotfix
- sc.dev.18 and sc.dev.19 compiled but runtime timed out before swap dispatch (stage 11). Send authoritative vanilla container-0 content with actual menu state ID and carried stack in addition to inventory slot packets. Handle cursor updates, log fixture, dispatch preconditions and server result separately. Preserve native LocalPlayer/menu/screen and all runtime gates; GUI output not yet connected. CI pending.

## v0.3.0-sc.dev.19.2 — Storage smoke state-machine fix
- dev.19.1 received native menu state and observed P2 counts 4/2 -> 2/4 while phase stayed 0. Fix receipt handling independent of initial fixture counts; never resend successful swap. Preserve independent server item/count/P1 verification and native menu verification. Separate vanilla InventoryScreen extraction into stage 12 for precise failure attribution. CI pending; visible vanilla GUI still future work.

## v0.3.0-sc.dev.19.3 — Isolate storage smoke fixture
- dev.19.2 confirmed dispatch and phase progression, but guest hotbar count became 5 instead of 4. Prior mining/drop can produce the same fixture items; use diamond x2 and gold ingot x4 instead of cobblestone/dirt, retain natural pickups. Require native menu identity and counts before enqueue and exact swapped server/native stacks afterward. Log actual server stack identities/counts on change. CI pending; GUI extraction stage remains mandatory.

## v0.3.0-sc.dev.19.4 — Complete vanilla screen extraction
- dev.19.3 verified real server swap, guest native menu and P1 independence; stage 12 extracted two item states but zero player previews. Use the actual 26.1.2 Screen.extractRenderStateWithTooltipAndSubtitles entry point, which includes InventoryScreen.extractBackground and its native player preview, rather than calling foreground extraction alone. Retain all item/preview and context isolation gates. No custom inventory visuals added. CI pending.

## v0.3.0-sc.dev.19.5 — Vanilla inventory GPU output
- Replace custom backpack draw when P2 inventory is open with actual InventoryScreen extraction + native GuiRenderer on P2 color/depth target. Reuse native slot hover for D-pad cursor. Scope exact version-specific reflective render target/GUI scale and UI lighting redirection; restore P1 globals in finally. Keep prior packet swap controls; no vanilla screen click routing yet. Add asynchronous GPU before/after, P1 and P2 composition gate; CI pending. Native HUD outside inventory unchanged.

## v0.3.0-sc.dev.20 — Native survival HUD
- Route vanilla Gui hotbar, health/food/armor and crosshair extraction through the existing P2 GuiRenderer scope, with independent Gui instance, scoped camera entity/hit restoration, actual health/food synchronization and viewport-sized GuiGraphicsExtractor. Replace custom HUD draw, preserve native inventory. Add before/after GPU HUD checks for changed pixels and heart/food colors in both layouts. Still version-specific reflection; XP, status effects, chat, creative/spectator and physical controller not verified. CI pending.

## v0.3.0-sc.dev.20.1 — Vanilla chest containers
- Native ChestMenu and ContainerScreen for standard 9x1–9x6 menus, authoritative full and delta packets and cursor tracking, P2-only close and number-key swap. LT opens chest, D-pad navigates storage, A swaps with selected hotbar, B/Y closes. Add actual disposable chest open packet, native GPU output and server swap verification. Crafting/furnace and full click routing not yet implemented. CI pending.

## v0.3.0-sc.dev.20.2 — Vanilla crafting table
- Extend authoritative menu transport to CraftingMenu (10 crafting + 36 player slots), original CraftingScreen, native result updates, grid hotbar swaps and quick-move result collection. Reuse P2 GUI target and controller navigation. CI real use/open, oak log -> 4 planks server recipe, native result and GPU panel, consumption and P1 checks. No custom recipes. Recipe-book interaction and furnace not implemented. CI pending.

## v0.3.0-sc.dev.20.2.1 — Combat fixture isolation
- dev.20.2 compiled but runtime stopped at the pre-crafting mob attack gate (stage 10). In the disposable test world only, clear the aim corridor and cow collision volume above the guest's supporting floor, place target at 1.8 blocks, log actual raycast target, line of sight, positions and health. Keep real server damage mandatory; no forced health changes, skipped gates or changes to regular gameplay. Crafting unchanged. CI pending.

## v0.3.0-sc.dev.20.3 — Vanilla furnace
- Extend supported menu transport to native FurnaceMenu/FurnaceScreen with three machine slots and 36 inventory slots. Synchronize four authoritative container data values for flame and progress; native slot swaps and result quick-move. Disposable smoke fixture uses raw iron + coal, checks real burn/cook progress and GUI GPU output, then exact server/guest ingot collection and P1 independence. CI pending.

## v0.3.0-sc.dev.20.4 — Advanced container controls
- Native server PICKUP left/right, QUICK_MOVE and hotbar SWAP in chest/crafting/furnace including player inventory slots. Full authoritative snapshot before next advanced click via vanilla stale revision resync; no speculative item mutation. Native carried stack display. D-pad navigation spans full menu. Runtime chest split/placement/transfer and conservation gate, prior furnace/craft gates preserved. CI pending.

## v0.3.0-sc.dev.20.5 — Advanced personal inventory
- Extend native click path to menu 0 with all 46 slots, native equipment, offhand, personal crafting and cursor packet synchronization; controller uses same advanced controls as external menus. Send real close packet for normal inventory closure. Smoke equips iron helmet and crafts 4 planks in 2x2, checks server/native result and P1 independence. CI pending.

## v0.3.0-sc.dev.20.5.1 — Runtime stage placement fix
- Fix misplaced stage 17 in the nested chest-phase switch; restore chest phase 6 and place personal inventory stage after furnace stage 16, before final shutdown stage 6. Add bounded per-phase diagnostics. All prior assertions and gameplay changes retained. CI pending.

## v0.3.0-sc.dev.21 — Native walking physics
- Live P2 planner uses detached vanilla LocalPlayer.travel and jumpFromGround, with loaded chunk guard, restored sample pose and bounded serverbound movement. Legacy pure planner retained for unit tests. Add real server jump/landing stage after all previous gates. Full player tick, fluid/flight/effects/fall damage not verified. CI pending.

## v0.3.0-sc.dev.21.1 — Native sprint and sneak
- P2 held L3 sprint and R3 sneak. Native sprint attribute, crouch pose and sneaking speed attribute; vanilla shift input and sprint command packets sent only through guest transport. Release stale input after 350 ms. Add native speed comparison and real server sprint/shift/release checks. Full crouch camera and fluid/ladder/fall damage still pending. CI pending.

## v0.3.0-sc.dev.21.2 — Water and ladder physics
- Refresh vanilla fluid interaction before native travel, use native liquid jump/descend helpers and jumping flag for ladder motion. Restore sampled pose, velocity and jumping flag and refresh original fluid state. Protected helper reflection is version-specific. Add disposable water ascent and ladder climb beyond ordinary jump height gates with server fluid/climb flags and unchanged P1. Full horizontal swimming pose, underwater breathing, lava damage and physical pad not verified. CI pending.

## v0.3.0-sc.dev.21.3 — Fall damage and camera
- Publish native sampled eye height with accepted P2 movement; refresh camera even when feet position is stationary, use it for P2 block targeting and mirror standing/crouch pose on detached player. Release stale input to standing eye height. Add CI platform fixture: check standing/crouching/restored eye heights against server, remove support and use native gravity/movement packets, require real server fall damage and synchronized HUD health. No manual damage. Exact-version implementation; smooth camera transitions, swimming pose, general fall scenarios and physical controller not verified. CI pending.

## v0.3.0-sc.dev.21.3.1 — Environmental fixture isolation
- confine the CI-only water/ladder fixture in a stone basin 12 blocks from P1; P2-only setup teleport, fixed centered ladder, no teleport during measured ascent; guard setup acknowledgement. Compare P1 position/yaw/health to one baseline throughout water and ladder phases, with exact failure diagnostics. Fall and camera gate retained. No ordinary gameplay changes. CI pending.

## v0.3.0-sc.dev.22 — World rendering: translucent terrain
- Preserve native SectionCompiler translucent meshes and vanilla sorted index buffers. Compile relative to guest eye; re-sort on bounded rebuild and draw transparent sections far-to-near with alpha blending/depth test and no depth writes, after opaque geometry. Add actual GPU before/after readback gate using server stained glass fixture. Full LevelRenderer, vanilla lighting shader, sky, entities and exact per-frame transparency sorting remain pending. CI pending.

## v0.3.0-sc.dev.22.1 — Native lightmap and sky color
- Forward actual server clock packets to the detached ClientLevel, map world-clock holders into its registry, invalidate environment cache. Independent vanilla Lightmap with guest environment attributes; opaque and translucent terrain sample native UV2 lighting, sky clear uses native SKY_COLOR. CI switches server clock to day/night and reads real lightmap pixels, checks sky and block-light contrast. No full vanilla sky geometry, weather/effect state or LevelRenderer yet. CI pending.

## v0.3.0-sc.dev.22.2 — Native SkyRenderer
- Render native sky disc, sun, moon phases, stars and sunrise/sunset into P2 target before terrain, using independent guest clock attributes, native textures and vanilla SkyRenderer. Scoped target/projection/model-view/fog restoration; reset guest depth before terrain. CI native celestial GPU readback at real day/night clock angles. Clouds, weather packets, end flash and complete LevelRenderer not yet integrated. CI pending.

## v0.3.0-sc.dev.23 — Native animal entity rendering
- Bridge real spawn/position/movement/metadata/removal packets to isolated detached animal models. Native EntityRenderDispatcher and FeatureRenderDispatcher draw cows, pigs, sheep and chickens between opaque and translucent terrain using P2 camera, native textures and lightmap. Add server cow spawn/move/remove plus isolated GPU model readback. Exact version reflection; no client entity ticking, full animation, player/item/other entity rendering or collisions yet. CI pending.

## v0.3.0-sc.dev.23.1 — Remote player model
- Bridge actual guest player-info, spawn, movement, metadata, head rotation and equipment packets. Create a detached vanilla RemotePlayer with guest-owned PlayerInfo (native skin fallback), never alias P1 client entity. Verify P1 identity, actual server position and GPU model pixels without changing P1. Native equipment packet handling included but not separately tested. Animation, nameplates, other mobs/items and full skin customization verification pending. CI pending.

## v0.3.0-sc.dev.23.2 — Dropped items and hostile mobs
- Extend native packet-backed entity allowlist to dropped items, zombies, skeletons, creepers and spiders; use actual vanilla models, metadata and velocity updates. Ignore item models until actual stack metadata arrives. Add real server diamond x3 and zombie GPU gates, change item metadata to emerald x5 and verify native GPU output, then require both removal packets. No synthetic client-side fixture entities. Other mob species, pickup animation, AI visual state and entity interpolation remain unverified. CI pending.

## v0.3.0-sc.dev.23.3 — Native visual animation clock
- Add bounded 20 Hz visual-only clock, 3-tick server pose interpolation and shortest-angle rotations, vanilla walk animation, item age/spin/bob and native swing/hurt packet handling. No full detached entity tick or client AI. GPU item frame hash and real server zombie movement/animation-state test before existing removal gate. Full swing/hurt GPU validation and all species not yet verified. CI pending.
