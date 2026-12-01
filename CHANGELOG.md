## v0.5.0-alpha.6 — Smooth inventory cursor
- Alpha.5 Windows build passed (46661183267): 554 prototype and 79 cross-process assertions; physical Creative/Survival cursor QA still pending.
- Integrate controller cursor on RenderTickEvent.Pre using elapsed monotonic time, retaining game-tick action edge detection; prevent extra diagonal speed and clamp stalled-frame displacement.
- D-pad nudges now require actual D-pad buttons. Keep local GUI pointer and vanilla screen clicks; no OS mouse movement. Verify cursor classes in packaged JAR. Add six motion math assertions for frame-rate independence, diagonal speed, stalls, negative time and nonfinite input.

## v0.5.0-alpha.5 — Xbox inventory pointer
- Replace slot-only navigation with an independent GUI-local pointer in all native container screens, including Creative. Left stick moves, D-pad nudges, right stick scrolls, A left-click, X shift-click, LT right-click. No OS pointer movement. B/Y close. Existing gameplay bindings remain unchanged.
- Sync only the local MouseHandler coordinates for native hover/carried stacks and use vanilla Screen mouse events for item/category selection; bridge failure logs once. Pure cursor bounds tests added. Real Creative/Survival hardware tests pending.

## v0.5.0-alpha.4.1 — Test compilation hotfix
- Alpha.4 run 46655962227 failed at compileTestJava due to duplicated local variable names right and left in PrototypeTest.main.
- Rename only the new navigation test masks; retain all assertions and production controller logic. Windows CI pending.

# Changelog

## 0.5.0-alpha.4 — Controller polish
- alpha.3 Windows build passed (46654840929). Retain Xbox-style mapping, full native clients and automatic local guest controller assignment.
- Require neutral input on screen/device transitions, including returning from pause/inventory; clear movement, attack/use and player list before re-arming. Prevent a held button from leaking into a new screen or gameplay.
- Add held-direction navigation repeat (8 tick initial delay, 3 tick repeat), without repeating item clicks, inventory/pause or other actions. Add pure tests for neutral gate and repeat isolation.
- Physical controller tests for new controls remain pending; no graphics, authentication or launcher changes.

## 0.5.0-alpha.3 — Xbox-style controls
- Match modern Minecraft Xbox/Bedrock gameplay buttons: A jump, B sneak, L3 sprint, LT use, RT attack, LB/RB hotbar, Y inventory, X crafting, D-pad down drop, up perspective, right chat, View player list, Menu vanilla pause. Left stick move/right stick look. No new renderer or launcher wizard.
- X opens the existing Java inventory and selects the first personal crafting grid slot; X inside containers remains quick move. No separate Bedrock crafting screen or emotes. Chat opens, but no gamepad text entry. Physical input isolation and automatic P2 assignment retained. Actual controller QA pending.

## 0.5.0-alpha.2 — Plug and play controller
- User verified borderless windows, no black bars, no auto pause, P1 keyboard/mouse on alpha.1.
- Remove device hotplug/START auto-launch wizard and launcher-path screen from normal host flow. Existing manual LAN connection remains user-controlled. F5 only toggles native window layout, regardless of controller presence.
- Already-connected same-PC second client automatically detects first mapped GLFW gamepad, including hotplug and reconnect; no path/configuration required. Host stays keyboard/mouse. Remote server connections do not auto-claim a controller. Release controls on device loss; retain neutral-input guard. Background hardware input still needs user test.

## 0.5.0-alpha.1 Dual Client
- Restore original two-client architecture from main; preserve single-client branch.
- F5 explicit manual LAN split mode, host left and guest right, full monitor bounds, borderless windows, pause-on-focus-loss disabled during session, first GLFW gamepad assigned to guest.
- Restore pack.mcmeta from verified single-client build. Windows hardware behavior pending.

# Changelog

## v0.2.0-alpha.1 — Alpha Candidate
- Title/pause co-op entry, host/join/end/settings hub, controller START access and quick help.
- Unified co-op pause-on-focus-loss policy independent of display layout.
- Ukrainian quick-start and explicit runtime acceptance checklist packaged with JAR/source/patch.
- dev.13 Hotfix 1 CI verified 588 assertions; candidate CI and actual two-client Minecraft tests pending. No virtual cursor.

## v0.1.0-dev.13 — Runtime Stabilization
- Hotfix: handle transient Windows file-sharing denial during atomic session message replacement, reads and cleanup; strengthen cross-process tests to 65 display revisions. Original run 46131366135 failed IPC test; retest pending.
- Guest claim validation and pending guest exit detection; failed connection recovery.
- Display ACK-aware one-shot keyboard focus, timeout fallback; explicit F6 end-coop confirmation and local cleanup.
- Fixed-code local diagnostics and mandatory separate-JVM session protocol integration tests.
- No force-kill or automatic LAN shutdown, no virtual pointer. dev.12 CI passed 509 assertions. dev.13 CI and real game test pending.

## v0.1.0-dev.12 — Runtime & Performance
- Optional per-client co-op FPS/render distance caps, default off, restore unchanged options on normal session exit.
- Local F12 frame-event intervals, FPS, p95 and JVM heap screen; bounded sampling.
- Preserve pending guest join intent across preliminary logout events; guard deferred login callback against stale ticket.
- Added pure preset and frame stats checks, documented reproducible Windows test protocol. dev.11 CI passed 493 assertions. dev.12 CI/runtime pending.

## v0.1.0-dev.11 — Co-op Polish
- Device cards/glyphs, pad confirmation and swap, controller-only button navigation in launch setup.
- Per-client sensitivity/dead zone/invert settings with persistence and reset.
- Same-slot/model reconnect guard and neutral re-arm; no virtual pointer.
- Reduced idle inventory allocations and redundant host gamepad polling; performance unmeasured.
- dev.10.1 Windows CI passed 474 assertions; dev.11 CI pending.

## v0.1.0-dev.10.1 — No virtual cursor
- Removed virtual pointer position, rendering and synthetic GUI mouse clicks from the controller adapter.
- Added D-pad/left-stick vanilla widget focus and discrete inventory slot selection with highlight; native container actions for ordinary non-creative containers.
- Added slot navigation regression tests; CI/runtime pending.

## v0.1.0-dev.10 — Seamless Co-op (experimental)
- In-game launcher settings with validated executable and literal arguments, explicit LAN consent, manual launch mode.
- Same-machine F9 discovery of a unique pending session, atomic guest claim, separate config directory check, temporary guest role and pending-session cancellation.
- Preserve authenticated profiles and existing manual direct connection; no launcher-specific token handling or assumed TLauncher arguments.
- dev.9 Windows CI passed 461 assertions. dev.10 compilation/runtime pending.

## v0.1.0-dev.9 — Input & Gameplay (experimental)
- Added trigger attack/use, inventory, hotbar, drop, offhand and pause through vanilla key mappings.
- Added per-client virtual cursor and basic GUI click/scroll/close; no OS input synthesis.
- Added physical GLFW callback filter for assigned controller clients, pass-through on release, and device disconnect handling in join screen.
- Added pure Java edge/trigger/cursor/slot and device retention tests. CI and real gameplay pending. TLauncher automation not verified.

## v0.1.0-dev.8 — Minecraft 26.1.2 / Forge 64.1.6
- New sole target, Java 25, Gradle 9.5.0 and ForgeGradle 7.0.29.
- Updated event registration and screen rendering/input APIs for 26.1.2; retained co-op features and tests.
- Removed all five obsolete Fabric distribution artifacts via successful CI cleanup; retired the one-shot job. Historical commits retained. Fixed five compile errors caused by Window.getWindow() and LocalPlayer.displayClientMessage changes. Compile and 442 standalone assertions passed on run 46127119968; Gradle standard test discovery failed. Configured :test to depend on the mandatory prototypeTest suite and allow no discovered JUnit tests. New CI and gameplay validation pending.

## v0.1.0-dev.7 — Forge only
- Consolidated ForgeGradle, Mojang mappings, client adapters, common modules, assets and regression tests into the root project.
- Removed the previous loader's metadata, dependencies, duplicate sources and CI workflow from the active tree. Historical commits preserved.
- Sole Windows Forge workflow verifies the runtime JAR, runs prototypeTest, and packages JAR/source/patch/checksums.
- First experimental Forge build failed on missing reobfJar. Removed obsolete task dependency and explicitly disabled reobfuscation for official runtime mappings; new CI pending. No gameplay claims.

## v0.1.0-dev.6 — Input Join + Forge target
- Added two-device registration screen (ENTER/START), distinct keyboard/mouse or controller assignments, reset/swap, connected-device checks, explicit launch confirmation.
- Pass runtime device ownership through the local session ticket; request keyboard window focus once on join; reset on departure. Full keyboard/gamepad isolation and gameplay actions remain pending.
- Added experimental separate Forge 1.21.1 build target; actual CI/runtime status pending.

## v0.1.0-dev.5 — Display Manager (experimental)
- Added F10 vanilla-style display settings, monitor selection/swap and atomic persistence.
- Added host-authoritative revisioned display synchronization and guest acknowledgement, single-window-mode fallback on failed placement, preserved manual F9.
- Added protocol and persistence regression checks; dev.5 Windows CI passed 429 assertions. Actual rendering, menu and launcher behavior untested.

## v0.1.0-dev.4 — Session Manager (experimental)
- Added explicit F6 launcher invocation with validated local command configuration, no shell or credential copying.
- Added per-launch nonce, local session ticket, actual LAN port, automatic P2 connection if launcher preserves the environment, host join/leave coordination, timeout and cleanup.
- Retained F9 manual fallback, all display modes and prior checks. Windows CI passed 409 assertions (run 46124870441). Manual LAN publication remains necessary; TLauncher not validated.

## v0.1.0-dev.3 — Build Stability
- Updated CI actions to Node 24 compatible versions; disabled checkout credential persistence.
- Added runtime JAR content verification and SHA-256 checksums for distribution files.
- Added controller axis sanitization (non-finite values, clamping), explicit right-side monitor test and expanded regression tests.
- dev.3 Windows CI passed 396 assertions; runtime JAR content verified; gameplay untested.

## v0.1.0-dev.2 — Dual Monitor
- Added third co-op layout, full monitor bounds per player, configurable display indices and F7 preferred layout.
- Added connected-display validation, safe restoration on disconnect, Ukrainian/English notifications and expanded pure Java tests.
- Added TLauncher compatibility target and manual acceptance criteria.
- 378 pure Java assertions passed; Windows Fabric CI passed (run 46124133137). Windows gameplay and TLauncher not tested.

## 0.1.0-dev.1 — Technical prototype, partial
- Original Fabric project with pinned 1.21.1 dependencies, Java 21 and Windows CI.
- Implemented viewport partition, native window management, configuration, direct local join, basic controller movement and camera rotation in source.
- Added English/Ukrainian warning text and 248 passing pure Java assertions.
- Known blockers: no dependency build, no JAR, no runtime test or CI run, no private repo created. Manual second client and LAN required. No single-window composition, full controller or automatic host layout.
