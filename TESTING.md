# Test evidence — v0.1.0-dev.8 (Forge 64.1.6 / Minecraft 26.1.2)

New platform CI pending; older runs are historical only, not evidence for 26.1.2.

First dev.6 Forge Gradle step failed (run 46125608524); logs show missing reobfJar; Forge 1.21.1 uses official names at runtime, so dev.7 disables reobfuscation and removes the invalid task dependency. No verified Forge JAR yet. New root Forge build includes the same prototypeTest regression suite as the prior architecture.

Confirmed dev.5 CI: 429 assertions, JAR verified, run 46125327693.

## Confirmed dev.4 CI
Run 46124870441: 409 assertions, runtime JAR and artifacts verified. No gameplay validation.

## Confirmed dev.3 CI
Run https://github.com/mazerfaker/Minecraft-Together/actions/runs/46124502886 passed: 396 assertions, remapJar, runtime JAR entry checks, checksums and artifact upload. No gameplay tests.

## Confirmed dev.2 CI
Windows build run https://github.com/mazerfaker/Minecraft-Together/actions/runs/46124133137 completed successfully: compileJava, remapJar, 378 pure Java assertions, packaging and artifact upload. No Minecraft gameplay test. Node 20 action warnings addressed by dev.3; dev.3 CI passed.

## dev.3 checks completed in CI
Regression checks for right-side monitor coordinates and invalid controller axis values. CI verifies runtime JAR entries and packages SHA256SUMS.txt.
## Executed locally
Java 21 `javac` and `java` against the dependency-free geometry/profile classes and PrototypeTest. 378 assertions passed: resolutions, odd dimensions, negative monitor origins, divider gaps, no overlap, layout cycling, invalid player/port/controller and config persistence. Additional tests cover distinct monitor assignment, missing/duplicate displays, dual layout geometry and profile parsing. These are not Minecraft integration tests.

Reproduce (from root, shell):
```
javac -d /tmp/mct-test src/main/java/ua/minecrafttogether/ViewportManager.java src/main/java/ua/minecrafttogether/LocalProfile.java src/main/java/ua/minecrafttogether/ControllerAxes.java src/main/java/ua/minecrafttogether/SessionTicket.java src/main/java/ua/minecrafttogether/LocalSessionManager.java src/main/java/ua/minecrafttogether/DisplaySettings.java src/main/java/ua/minecrafttogether/DisplayProtocol.java src/main/java/ua/minecrafttogether/InputAssignment.java src/test/java/ua/minecrafttogether/PrototypeTest.java
java -cp /tmp/mct-test ua.minecrafttogether.PrototypeTest
```
Or `gradle prototypeTest` after dependencies are available.

## Not executed / blockers
No local Forge build environment, Windows GPU/controller gameplay runtime, or TLauncher validation. Public repository explicitly approved by owner; dev.2 JAR uploaded by CI. No Gradle wrapper yet. Minecraft mappings/API checked in documentation only.

## Windows acceptance matrix (all pending)
| ID | Scenario | Pass condition |
|---|---|---|
| B01 | CI clean build (dev.2 and dev.3 passed; dev.4 passed; dev.5 passed on previous loader; dev.7 Forge pending) | runtime jar and pure tests success; uploaded artifacts |
| R01 | Two authorized clients, LAN | two separate player identities on same server |
| R02 | 1080p horizontal/vertical, odd resolution, 125% scaling | correct layout; independent rendering and HUD; no clipping |
| R03 | Gamepad P2 while P1 has focus | simultaneous movement and rotation; no stuck input |
| R04 | Disconnect controller/open menu | released movement; no camera drift |
| R05 | Independent inventories, coordinates and dimensions | no cross-session state leaks |
| R06 | Reconnect/save | inventory, identity and position persist in disposable world |
| R07 | P2 leave / host close | no orphan connections, windows restored; host manual restoration expected in dev.1 |
| R08 | F9 wrong port | vanilla connection error; retry safely |
| R09 | F11 and F8 | no exclusive fullscreen collision; restore geometry |
| P01 | target PC, 1080p, render distance 6–8, simulation 5 | record both clients FPS, p95 frame time, process RSS, GPU VRAM, CPU/GPU utilization; no claims yet |

| R10 | Dual Monitor, extended desktop, mixed resolution / 100% and 125% scaling, secondary on left and above | both independently rendered windows occupy selected display without overlap or clipping |
| R11 | Dual Monitor swap, only one monitor, unplug and reconnect | correct assignment, unavailable mode skipped/reported, normal window restored on unplug, F7 reapplies |
| R12 | TLauncher Forge 26.1.2 with authorized profiles | same build loads, two independent sessions connect, no launcher-specific auth modifications |
| P02 | two full-HD displays | record both FPS and frame times; compare to single-monitor split |

## dev.4 session tests (CI pending)
Pure Java checks: ticket creation/read/nonce rejection, state transitions, cleanup, invalid configuration and launcher arguments. Manual Windows acceptance: F6 with closed LAN rejected; configured P2 launcher invoked once; child JVM inherits session environment; actual LAN port used; host applies preferred layout on P2 join, restores on leave/crash; timeout if launcher does not propagate environment; no auth token copied. Test with TLauncher separately and verify F9 fallback. No automatic LAN publication.

## dev.5 acceptance (pending)
CI pure Java: display settings, swap/selection, save/reload preserving unknown properties, revision messages, acknowledgements, wrong nonce, cleanup. Windows: F10 menu from title/game; dual monitors right/left, different DPI; F8 switches both windows in managed session; unplug and exclusive fullscreen rejection restore both; guest manual fallback remains independent. No claim of actual gameplay.

## dev.6 acceptance (pending)
Test keyboard+pad, pad+keyboard, two pads; duplicate START rejection; controller disconnect before launch; session nonce; reset/swap; input ownership and focus in both windows. Forge build and launch required; no runtime claims.

Forge acceptance: single Windows Forge workflow; runtime JAR metadata/classes, load with Forge 64.1.6; same real-session and input acceptance matrix. No Forge runtime claim.

## dev.8 first compile
Run 46125976962: dependency resolution and Mavenizer completed; compileJava reported five errors for two removed methods. Replaced Window.getWindow() with handle() and LocalPlayer.displayClientMessage with Gui.setOverlayMessage. Artifact cleanup succeeded for all five retired artifacts. Removed the one-shot cleanup job from the workflow. New CI pending.

## dev.8 second compile (run 46127119968)
compileJava, processResources, jar, compileTestJava and prototypeTest succeeded against Minecraft 26.1.2 / Forge 64.1.6. All 442 standalone assertions passed. Gradle 9.5.0 :test failed because the suite is a Java main rather than a discovered JUnit test. The fix explicitly allows empty standard test discovery while making :test depend on :prototypeTest; check also depends on prototypeTest. No assertions are skipped. Artifact packaging was skipped on the failed run; new CI pending. Minecraft gameplay remains untested.

## Confirmed dev.8 release build
Run 46127433459: 442 assertions, build successful, Forge runtime JAR verified and artifact 15255859112 published. No game runtime test.

## dev.9 acceptance (pending)
Pure checks for rising edges, held action suppression, trigger hysteresis, cursor bounds, hotbar wrap and disconnect retention. Runtime: both controller slots; keyboard+pad in either order; triggers and continuous mining/use; virtual cursor on inventory/chests/menu; disconnect and reconnect; focus changes; no keyboard or mouse cross-input; test all supported launcher configurations. Native GLFW callback chaining and virtual cursor rendering need Windows verification.

## Confirmed dev.9 CI
Run 46127728645: 461 assertions, Forge JAR verification and artifact upload successful. Gameplay untested.

## dev.10 acceptance (pending)
Validate launcher argument parsing/persistence, manual ticket cleanup, same-process/config rejection. Real Windows: consent denied -> no LAN; consent granted -> correct LAN port; automatic and manual second launch, F9 discovery with launcher stripping environment, duplicate guest claim, separate directories, timeout/cancellation, wrong or multiple sessions, authorized distinct identities, controller input and display synchronization. LAN exposure persists until world closes. TLauncher not yet runtime verified.

## dev.10.1 acceptance (pending)
Virtual cursor implementation and its obsolete math checks removed. Seven slot navigation assertions replace those three checks. Runtime: D-pad widget focus, A confirm, B back; ordinary inventory cell highlight, pickup/place, split and quick move, two independent players, no rendered virtual pointer or synthesized GUI mouse events. Creative and custom containers remain unverified. dev.10 build still pending at time of edit.

## Confirmed dev.10.1 CI
Run 46130087823: 474 assertions passed, Forge JAR verified, artifact 15256584445. Gameplay untested.

## dev.11 acceptance (pending)
Per-instance tuning defaults/ranges/persistence; device guard disconnected/mismatched/neutral/active transitions. On Windows test USB/Bluetooth reconnect same GLFW slot, held controls, same-model duplicates, changed slot, settings F4/Back, join cards at small GUI sizes, controller-only consent/manual launch, two-client FPS and frame time. No virtual cursor. No measured performance or TLauncher claim.

## Confirmed dev.11 CI
Run 46130624433: full success, 493 assertions, verified artifact 15257955097. Runtime untested.

## dev.12 Windows test protocol (pending)
On two distinct authorized profiles with separate game directories and identical Forge/JAR: test manual F9 and configured launcher, cancelled/failed connection and rejoin, host exit, guest exit, both input assignments, dual monitor and split layouts. Compare original/balanced/light/minimum for 60 seconds of the same world and camera path after chunk warmup, record per-client frame interval mean/p95, FPS, heap and OS total RAM/GPU using Task Manager. Verify caps never raise current values, normal session exit restores unchanged caps, no changes to simulation distance or JVM allocation. Test resource packs/mod compatibility separately. No fabricated benchmarks. FrameStats ring and preset persistence are pure automated tests; actual game sessions need Windows hardware.

## Confirmed dev.12 CI
Run 46130936911: full success, 509 assertions; artifact 15257750834. Runtime untested.

## dev.13 acceptance (pending)
Mandatory sessionProcessTest starts separate real JVMs; verifies same-directory and duplicate claim rejection, claim-bound guest state, display ACK, orderly exit and pending guest exit. Real Minecraft tests remain required: F6 end host/guest restores windows and inputs without killing the other process; normal disconnect; failed connection releases claim; focus only requested after ACK or timeout; TLauncher manual F9, distinct authorized instances. No automatic game runtime or FPS claims. Inspect [MCT] codes in logs/latest.log; no credentials in diagnostic codes.

## dev.13 Windows failure and hotfix
Run 46131366135: Java compilation/JAR and 509 prototype assertions passed. sessionProcessTest failed at DisplayProtocol.publish (SessionProcessTest line 50), Windows AccessDeniedException replacing display. Likely transient file sharing conflict; exact lock owner unknown. Added bounded retries (8 attempts, max 140 ms backoff) on access denial only, for shared atomic replacement/read/delete, and single-snapshot guest validation. Strengthened cross-process test to 65 acknowledged revisions and deterministic transient/persistent denial checks. No test disabled. Rebuild pending.

## Confirmed dev.13 Hotfix 1
Run 46131577845 (839da73): 509 prototype + 79 cross-process assertions, 65 display revisions, build successful in 28s, artifact 15258107102. Minecraft runtime still untested.

## Alpha candidate
Mandatory existing checks retained. Real runtime acceptance in ALPHA_TEST_UK.md. New hub, pause policy, controller START and title join require Windows gameplay verification. No Alpha release claim before real two-client testing.

## Single-client foundation
Mandatory localGuestTest checks name rules, P1 collision, persistent local ID and corrupt config rejection. Historical regression suites retained but are not evidence of single-client gameplay. JAR verifies absence of legacy launcher/dual-client classes. Runtime test: open local world, START or pause menu, enter name, save, reopen and verify persistence. No second player expected yet.

## sc.dev.2
Mandatory LocalSeatTest verifies request lifecycle, duplicate requests, stale world/profile callbacks, reset and failure. Real test: disposable closed singleplayer world, save name P2, run explicit server probe. Expected distinct server object/inventory, no registered guest, no LAN, no additional process. Exit world and verify result resets. Do not use important saves before validation. CI does not execute the Minecraft probe.

## sc.dev.3
LocalTransportTest uses real vanilla packet codecs for move/health/held slot, validates payload copy, world and seat isolation, wrong direction, sequence, bounded queue, invalid data, cleanup, independent detached view and 64 messages across two threads in one JVM. Runtime: in disposable closed singleplayer save P2, run context and packets probe; check local [MCT-SC] log and result. P2 is not added to world. CI does not run actual Minecraft.

## sc.dev.3.1 resource metadata regression
Forge warning from user screenshot on alpha.1: failed to load a valid ResourcePackInfo. CI now requires root pack.mcmeta in runtime JAR and parses its format range and description. Runtime acceptance: remove old mod JAR, install only current Single Client JAR, launch Minecraft 26.1.2 Forge 64.1.6, check no broken resource warning and verify English/Ukrainian labels. Actual Minecraft startup not run in CI.

## sc.dev.4
Mandatory LocalEndpointTest rejects non-local/duplicate endpoints, host changes, skipped admission prerequisites; LocalChannelTest uses two independent Netty LocalChannels, codec payload round trip and guest close with host active. In real closed disposable world: save P2, run existing context test, then Test P2 memory connection; expect separate connection observed and closed, unchanged P1, no P2 entity. Verify invalidation on world exit, profile changes and LAN publication. Do not use important saves before runtime test. No second Minecraft or external network. CI fixture is not a real integrated server test.

## sc.dev.5
LocalConfigurationTest covers profile validation, server-supplied local identity, ordered known-pack/registry/features state, reject overflow/duplicate/early ready, no registration, real Hello/known-pack codecs. In a disposable closed world run context test then login/configuration test, inspect [MCT-SC] logs for server ready or explicit reject/unsupported/timeout. Verify host remains connected and guest not registered; no second process. CI does not start integrated Minecraft world. Unsupported Forge/mod payloads and independent PLAY routing remain blockers.

## sc.dev.6
GuestPlayStateTest validates actual position packet relative/absolute calculations, readiness, independent projections, health/slot and bounded chunk set. Real test (disposable closed world ONLY): save name, run context test, run Test P2 admission. Guest may briefly enter world and vanilla may save guest data. Expect actual two-player server observation, guest removed and P1 retained; if fails inspect latest.log. CI does not start Minecraft. Full chunks/rendering, inventory synchronization and gameplay are not yet implemented.

## sc.dev.7
GuestWorldCacheTest verifies independent LRU caches, replacement/forget/clear, negative and boundary section indices, nibble decoding, copy isolation, empty and invalid light masks. Real probe requires disposable closed world, then save P2, context test, admission/chunk test. Check [MCT-SC] P2 decoded terrain log, actual admission/removal and unchanged host. Tests do not run actual Minecraft, decode a real saved chunk or render it. Full world sync and sustained session remain pending.

## sc.dev.8
GuestTerrainPreviewTest verifies wall/floor ray direction, yaw/pitch, sky vs unknown, immutable pixel ownership, two aspect targets and geometry, oversized frame rejection. Real disposable-world test: save P2, context probe, admission/chunk probe, then open preview. Inspect that P2 view contains actual terrain colors; switch layouts, return to menu, verify P1 remains connected. This is a static diagnostic overlay, not native split rendering. No runtime test in CI.

## sc.dev.9
GuestLiveSessionTest covers readiness, wrong entity, immutable frame reference, monotonic sequence, concurrent publication, stopping/closed/failed states and separate sessions. Runtime test: disposable closed world; save name; detached context test; Connect/disconnect P2; expect LIVE guest admitted log and actual P2 in server player list, observe for at least 60 seconds and verify live preview updates, close preview and press Connect/disconnect P2 again; verify P1 remains. Try world exit and LAN publication. CI does not launch game or verify real admission. No gameplay controls or native renderer yet.

## sc.dev.10 real runtime gate
On single-client push, `Minecraft integrated runtime smoke` launches one actual Forge dev client under virtual display/software GL. Only CI with token marker and fresh empty saves directory enables automation. Required evidence: MCT_RUNTIME_SMOKE_PASS after live guest >=12s, advancing frames, successful native target clear/resize/destroy and verified removal. Compile success alone does not satisfy this gate. Missing PASS, launch timeout, graphics error, failed login/admission or cleanup fail job; inspect uploaded runtime logs. NativeRenderProbe does not draw terrain or create a ClientLevel. Windows build independently packages JAR; runtime workflow failures are tracked separately.

### sc.dev.10.1 launcher correction
Runtime run 46143513252 stopped at Gradle task creation because Java 8 was missing. Install Java 8 for the launcher task and Java 25 as default in CI. Both Java versions are checked before the game launch. Existing runtime PASS gate remains mandatory.

## sc.dev.11
Mandatory integrated smoke additionally creates native guest ClientLevel/LevelRenderer and imports one real P2 chunk, compares a sample block with decoded cache, locally mutates native guest section and verifies host sample unchanged, drops guest chunk, checks host references. Requires explicit log and PASS. No native terrain drawing. Prior dev.10.1 runtime passed on Mesa llvmpipe; no physical GPU performance result.

## sc.dev.12
Integrated smoke retains previous native isolation check. Requires >=4 native loaded chunks and light imports, nonzero mesh vertices from vanilla section compiler, actual server-side block mutation in disposable world delivered via guest PLAY packets to persistent native ClientLevel, >=12s live and clean guest departure. Native mesh is generated and released, not submitted to screen. Inspect explicit runtime marker and log; Windows build alone is insufficient.

## sc.dev.13
Mandatory smoke requires the previous terrain streaming/delta criteria plus actual GPU pixels from a solid vanilla section mesh. Custom isolated shader, 128x128 offscreen target, controlled top-down camera, magenta clear, readback after bounded fence, require >=64 drawn and >=64 clear pixels. No live P2 screen, no full vanilla shader pipeline. Check explicit GPU draw/readback log and smoke PASS; Windows compile alone insufficient. dev.12 runtime was still running when development continued.

### sc.dev.13.1
Correct namespace for pipeline and shaders using Identifier.fromNamespaceAndPath. Prior runtime reached native world and chunk isolation but failed before draw; do not count this as a GPU pass. Retain >=64 drawn and clear pixels and all previous smoke gates.

## sc.dev.14
Runtime must additionally render real guest perspective terrain with live pose and private targets in both vertical and horizontal layouts at Forge pre-present Post render tick, non-sky guest pixels >=64 and divider readback exact; previous top-down GPU probe and server delta/cleanup tests retained. CI readback only; regular gameplay never maps GPU pixels. For manual disposable world: save profile, detached test, connect P2, click Split Screen (test), F7 change layout, F6 disable/enable; P1 frame fit/letterbox, P2 limited geometry, no P2 controls. No full native renderer or independent HUD.

### sc.dev.14.1
Use clip-space geometry rather than nonexistent RenderPass.setViewport; verify both layout readbacks in sequence, only switch after vertical passes. Resize or change layout recreates three-quad vertex buffer; prior terrain GPU and server delta smoke checks remain mandatory.

### sc.dev.14.2
CI-only deferred readback: enqueue guest and full composite copies, poll fence at next render ticks without blocking presentation, fail after 10s elapsed. Require >=64 guest terrain pixels, exact separator and >=95% sample matches in composite P2 region including terrain. Both orientations required. Readback buffers and fences closed on success, failure or teardown. Normal play has no readback.

## sc.dev.15
Retain all GPU/composite/delta gates. Add pure movement regression test and real server-side P2 movement/turn verification via synthetic axes, not direct server mutation. P1 horizontal displacement <=0.10 and yaw <=1 degree; P2 >=0.5 blocks, >=4 degree yaw delta, predicted pose within 0.35 horizontal blocks. Test device physical handling separately: P1 keyboard/mouse, P2 left stick/right stick/A, F8 cycle device, release controls after screen/focus/disconnect; no virtual cursor. Do not claim full vanilla physics or physical input tested by CI.

## sc.dev.16
Require previous movement and both split gates, exclude HUD pixels from terrain count, verify selected border. Disposable CI fixture seeds 3 cobblestone in slot 3 of guest; select via normal packet path and drop one; require actual server selected slot and inventory 3 -> 2, guest hotbar packet state and P1 slot/count unchanged. No real gamepad, block use, mining or entity attack validation yet.

## sc.dev.16.1
Retain all sc.dev.16 gates. Track action dispatch separately from queue admission. Expired/cancelled actions may be retried by CI; dispatched drops must never be retried without authoritative confirmation. Record fixture readiness, selected slot, observed count, dispatch and server confirmation. No synthetic client inventory decrement or relaxed P1 isolation assertions.

## sc.dev.16.2
Retain actual select/drop and P1 isolation gates. Observe server count even when guest HUD count is stale. Ordinary local guest receives changed hotbar stacks and periodic full reconciliation from the verified server thread through standard inventory packets; no inventory writes on reconciliation. Require server and packet-projected guest count both 2 after one drop, selected slot 3, clean guest removal. Physical pad remains untested.

## sc.dev.17
Retain all previous CI gates. In the disposable world, prepare dirt in P2 sightline and a stationary cow after mining. Hold the same combat intent used by RT, require real server block removal and native guest air state, then server mob health loss. No direct damage or destroy mutation outside fixture setup. Physical controller, entity graphics, crack overlay, reach variations and abort regression require additional validation.

## sc.dev.17.1
Endpoint policy tests cover pending activation/missing addresses and explicit rejection of host aliases, mismatched remote addresses and non-memory peers. Runtime must still verify observed server-side peer, complete login, and pass every mining/combat/inventory/render gate. No retry of gameplay actions or relaxed admission.

## sc.dev.18
Retain mining/mob attack and all prior gates. Seed P2 storage slot 9 with dirt x4 and hotbar slot 3 with cobblestone x2; send one tracked vanilla storage swap, require real server item identities and counts exchanged and guest counts synchronized, P1 slot/count unchanged. CI does not yet verify physical controller input or inventory overlay pixels separately.

## sc.dev.19
Retain all sc.dev.18 gates. Validate native guest InventoryMenu slot 9 cobblestone x2 and slot 39 dirt x4 after real swap; require actual vanilla InventoryScreen extraction emits at least two item render states and one player picture-in-picture state while a narrowly scoped P2 context is active; restore P1 player/level/gameMode in finally and verify P1 listener/renderer/screen unchanged. This is extraction only, not GPU proof of displayed vanilla inventory; old overlay remains until next milestone. Do not tick or send packets through detached LocalPlayer.

## sc.dev.19.1
Retain every runtime gate, require actual menu content/state ID reception and real swap before vanilla GUI extraction. Log storage phase, guest selected slot and counts, server result and dispatch status. No automatic gameplay retry after a successful dispatch; no relaxing server verification. Physical pad and native GUI GPU output still pending.

## sc.dev.19.2
The storage fixture preconditions apply to enqueue only. Consume any outstanding dispatch future regardless of inventory changes; successful dispatch advances to independent server verification. Require native menu identities/counts and P1 isolation before stage 12, which separately requires real vanilla InventoryScreen extraction. No relaxed assertions, duplicate successful swap, or visible GUI claim.

## sc.dev.19.3
Storage fixture uses gold ingot x4 in slot 9 and diamond x2 in slot 3, unrelated to drops generated earlier in the test. Require exact native pre-swap identities and counts, dispatch once, then exact authoritative server identities/counts and guest-native menu contents, and unchanged P1 slots. Natural pickups remain enabled. Stage 12 vanilla InventoryScreen extraction remains required; no changes to ordinary gameplay.

## sc.dev.19.4
Use complete vanilla screen extraction entry point with background, foreground and deferred elements. Require >=2 item render states and >=1 picture-in-picture state, unchanged active host screen/menu binding, and restoration of original P1 player, level and game mode. All prior gates remain mandatory. This still verifies extraction, not GPU pixels or normal controller interaction.

## sc.dev.19.5
Retain all gates. After verified server/native swap and full vanilla screen extraction, request asynchronous GPU copies before/after native GUI draw, of composite and original P1 target. Require >=500 changed pixels inside native screen bounds, >=100 light neutral pixels, and >=244/256 matching samples in each composed viewport. Require stage 13 before clean guest departure. This is GPU evidence for inventory panel and P1/P2 composition, not physical controller/vanilla click routing. No readback in normal play.

## sc.dev.20
Keep full inventory GPU and prior gameplay gates. Native HUD uses real Gui extraction methods, not custom geometry. Compare P2 terrain before/after HUD draw in both layouts; require >=200 changed bottom HUD pixels, >=8 heart-colored left pixels and >=8 food-colored right pixels, then existing terrain and composition gates. This checks HUD presence and composition, not precise sprite identity or all survival states. P1 camera, hit targets and existing render globals must restore. No readbacks in regular play.

## sc.dev.20.1
Retain prior gates. Create a real disposable chest in P2 reach, seed emerald x6, send vanilla use packet, require authoritative chest snapshot and original ContainerScreen GPU composition, swap chest slot 0 with selected hotbar gold x4, check real server menu/hotbar, native client slot, and P1 unchanged, send close. Test is synthetic controller intent, not physical input; no crafting/furnace test yet.

## sc.dev.20.2
Keep all prior gates. After server chest close, place crafting table in disposable world and seed one oak log in hotbar slot 3. Send real use packet, verify menu contents, swap log into input slot 1, require actual server result four planks and native CraftingMenu result plus CraftingScreen GPU output, quick-move result, require both input/result empty and exact +4 planks in authoritative server and guest menu, P1 unchanged, close. Physical controller and recipe-book clicks not verified.

## sc.dev.20.2.1
Isolate combat target in disposable CI terrain, preserve supporting floor, use read-only aim sampling diagnostics and require actual cow health reduction via the existing vanilla attack path. All subsequent chest/crafting gates remain mandatory. No direct damage or gameplay behavior changes.

## sc.dev.20.3
Keep all gates. After craft closes, create disposable furnace and seed raw iron and coal in slots 3 and 4. Use real block interaction, swap input and fuel through server packets, verify positive native burn and lit progress and native GPU screen; await vanilla completion, quick-move ingot, require exact +1 server and guest ingot, empty machine slots and unchanged P1. No forced cooking or damage. CI pending.

## sc.dev.20.4
After existing chest swap, half-pickup four gold ingots to 2+2; right-place one into empty slot 1, left-place remaining into slot 2, quick-move slot 2 to player inventory. Check server chest slots 2+1+0, empty cursor, inventory gold +1, original P1 counts unchanged and native carried state. Preserve all later crafting and furnace checks. Unit bounds/navigation checks; synthetic actions, not physical pad. CI pending.

## sc.dev.20.5
After furnace closure seed one oak log and iron helmet in disposable guest inventory. Require full 46-slot menu 0, quick-equip helmet, pickup log and place in personal input, verify native result four planks, quick transfer result, exact +4 planks, empty grid/cursor, equipped helmet and unchanged P1. Send inventory close; prior GPU and gameplay gates mandatory. No physical pad or offhand-specific test. CI pending.

## sc.dev.20.5.1
Verify compile on both runners, then complete stage 14 chest, stage 15 crafting, stage 16 furnace, stage 17 personal inventory and final stage 6. Personal phase diagnostics include helmet, input, result, hotbar, carried item and pending action. No checks skipped.

## sc.dev.21
After all existing checks, create a disposable stone floor with headroom, wait for native chunk updates, settle, issue one jump through native travel and normal packets, then neutral input. Require local peak >0.75, server peak >0.65 and landing within 0.03 blocks of floor, P1 horizontal position/yaw unchanged. No direct teleport or damage mutation. CI pending.

## sc.dev.21.1
After real native jump/landing, compare local vanilla travel distances for walk, sprint and sneak at same base; require sprint >1.15x walk and sneak <0.65x walk. Send actual P2 movement/commands, independently sample server sprint, shift and release, check P1 position/yaw unchanged. Existing gates retained. Physical controller, camera height and other environmental states not tested.

## sc.dev.21.2
After sprint/sneak checks, create disposable 3x3 water fixture at P2 floor. Require actual server water contact and >0.65-block ascent via ordinary P2 held jump. Replace water at fixture with ladder and backing wall, settle via neutral input, require native server onClimbable and >1.45-block ascent (beyond prior ordinary jump peak). P1 horizontal position and yaw unchanged; all prior gates retained. No forced movement or damage. CI pending.

## sc.dev.21.3
After ladder checks create isolated platform away from P1; CI-only teleport P2 to supported platform. Require standing/crouch/release eye heights match actual server eye heights even when stationary. Remove platform 6 blocks above landing floor; no direct damage or position changes during fall. Require normal packet-driven landing, reduced server health, matching guest HUD health and unchanged P1 health/position/yaw. All prior gates retained. CI pending.

## sc.dev.21.3.1
Use contained environmental basin 12 blocks from P1. Teleport only P2 for setup and require actual packet-driven water ascent and ladder ascent. Preserve P1 horizontal/yaw thresholds, add health equality and keep the same baseline across both phases. All fall/camera and earlier gates remain mandatory. CI pending.

## sc.dev.22
After fall/camera gate, create stained glass around P2 in disposable world, wait for actual native block deltas and mesh rebuild, require >=128 changed GPU pixels between opaque-only and blended translucent pass before HUD. Retain all earlier gates and cleanup. Glass GPU output is tested; dedicated water appearance, exact transparency order, lighting and full renderer remain pending.

## sc.dev.22.1
After stained glass gate, use real server clock to switch day 6000 and night 18000, wait for guest clock bridge and actual native 16x16 lightmap readback. Require day sky factor and high-sky texel brighter than night, night high-block texel brighter than darkness, distinct native sky clear colors. Prior gates preserved; CI-only synchronous 1KB readback. Dedicated scene torch/water appearance and full sky renderer pending.

## sc.dev.22.2
Retain actual server clock day/night lightmap test. Render actual native SkyRenderer into separate 128x128 CI target looking toward the actual sun/moon direction; compare sky disc alone to disc plus celestial objects; require >=64 changed and >=16 bright pixels for each time, night star brightness greater than day. Assert P1 target, projection, model-view and fog restored. This does not separately isolate star pixels. Prior gates retained. CI pending.

## sc.dev.23
After celestial gate spawn real server cow, wait for guest packet-backed entity, require >=128 changed pixels in isolated native model GPU target; move server cow +1 X, require replicated position; discard and require guest removal. Live native animal pass also runs before transparency. P1 render scope restored. Only cow is GPU-gated; other supported species, animation and player/item rendering pending.

## sc.dev.23.1
After cow removal, require actual P1 guest packet identity UUID/entity ID, detached RemotePlayer bound to guest world, position error <0.2 blocks vs server sample, >=128 changed GPU pixels with native renderer. Assert P1 client identity/world/position unchanged during draw. No synthetic profile or P1 movement fixture. Equipment/head packet paths included, not separately GPU verified. Prior gates retained.

## sc.dev.23.2
After remote player gate spawn actual server diamond item (3) and zombie, require guest types and actual stack metadata, GPU >=32 pixels item and >=128 zombie. Change server item to emerald x5, require metadata and native GPU >=32; discard both on server and require guest removal. CI fixture no gravity/AI/pickup. No claim of tested pickup, hostile AI, skeleton/creeper/spider GPU or animation. All prior gates retained.

## sc.dev.23.3
After actual server emerald metadata gate, move real server zombie +0.9 X. Require intermediate guest interpolation steps, final position convergence <0.02, positive native walk speed/phase progression; compare two actual native item GPU frame hashes at >=8 visual ticks difference. Retain removal and all prior gates. No artificial client-side target movement. Native swing/hurt packets handled but not separately validated. CI pending.
