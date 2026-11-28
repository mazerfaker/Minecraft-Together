# Architecture / ADR-001
## Chosen experimental route
Minecraft 26.1.2 official Mojang mappings expose singleton Minecraft, one world, player, GameRenderer and connection per client. Creating a second camera alone is insufficient for an independent client session. A one-process solution needs per-player world/network/interaction/screen/input/render state, scoped singleton access, render resource lifecycle, dimension changes and explicit packet dispatch. No evidence yet that these changes are safe for 1.21.1. Investigate separately; do not ship as a fake camera.

The dev.1 route retains two real vanilla client sessions against the first client's integrated LAN server. Each process owns its OpenGL context, client world, renderer, camera, HUD and network connection. The OS places two GLFW windows; this is not actual single-window composition. Minecraft's normal persistence owns gameplay state. LocalProfile only stores mod settings, never credentials. No game files or tokens are redistributed.

## Modules present
- TogetherClient: lifecycle, F8/F9, loopback connect through vanilla ConnectScreen.
- ViewportManager: pure geometry, exact nonoverlapping partition with divider gap.
- SplitScreenManager: main-thread GLFW placement and restoration.
- LocalProfile: per-directory config validation.
- ControllerManager: GLFW gamepad polling, movement/rotation, release on disconnect/screens/unassigned.

## Next gates
1. Compile against actual mappings and run two legitimate sessions on Windows. Verify rendering, focus, inactive-window FPS, controller release, cursor capture, independent server state and different dimensions. A successful compile is not sufficient.
2. Controlled second client launch using an authorized account flow and isolated game directory; loopback-only transport or verified local session security; no command-line token copying. Host/guest IPC with per-session nonce, lifecycle and coordinated layout. Do not automatically publish LAN on public networks.
3. InputRouter: per-device ownership, analog axes, attack/use/GUI, gamepad mapping and disconnect behavior. Mixin only where documented hooks fail; no global singleton swaps without tests.
4. Evaluate single-window composition (Windows native shared GPU surfaces or offscreen frames), input focus and frame latency. Separately benchmark a one-process spike before deciding whether to change architecture. Do not advertise two native windows as a single native window.
5. Audio, independent render budgets, compatibility, UI only after fundamental co-op gates.

## Research references
- https://modrinth.com/mod/hotjoin (precedent for multiple clients, not a dependency; no source copied)
- https://www.minecraft.net/en-us/eula

## ADR-002 — Dual Monitor (dev.2)
Each client uses its selected GLFW monitor and native borderless window. Single-monitor split uses the configured first monitor work area; dual mode uses the full monitor bounds from position and video mode. Primary-first stable coordinate order, separate monitor indices, validation of two distinct displays, and restoration on monitor loss are implemented. Native DPI and taskbar behavior require Windows validation. Manual F7/F8 on each client remains; automatic coordinated layout is a later gate.
Launcher compatibility is an explicit target, not a claim: standard Forge entrypoint, no authentication modifications, test official launcher and TLauncher separately with authorized identities.
Reference: https://www.glfw.org/docs/latest/monitor_guide.html

## ADR-003 — Managed launch (dev.4)
P1 explicitly opens LAN and invokes F6; LocalSessionManager starts only the locally configured executable/arguments (no shell reconstruction), passes an ephemeral nonce and temporary ticket directory through environment variables. SessionTicket stores actual LAN port, host PID and creation time, expires after 180 seconds for new joins, validates host liveness and nonce, and receives guest JOINED/LEFT plus PID. P2 only auto-connects from title screen when configured as player 2. Host polls at 500 ms, applies preferred layout after guest join and restores after departure. The launcher may hand off to another process; no arbitrary process termination. This is a local same-user coordination mechanism, not a security boundary or a substitute for Minecraft authentication. Launchers that drop environment variables require manual F9. Separate authorized game directories and explicit LAN sharing remain prerequisites. No claims of TLauncher or Prism runtime compatibility.

## ADR-004 — Shared display settings (dev.5)
Host publishes revisioned display state to the existing session directory with nonce validation and atomic file replacement. Guest applies newer revisions on its client thread and acknowledges success or rejection. Host is authoritative; failure returns both to SINGLE. F10 saves local preferences atomically, preserving unknown properties. No network auth changes; manual F9 without managed ticket is not synchronized. Polling is 250 ms, not frame-perfect; runtime tests required.

## ADR-005 — Device ownership
InputAssignment supports exactly two distinct devices; keyboard/mouse is ID -1, mapped GLFW gamepads 0..15. JoinDevicesScreen registers ENTER/START, validates presence and passes runtime assignments in nonce-bound local ticket. Keyboard window requests focus once; complete input isolation and all gamepad actions require further work. Persistent base profiles are retained. Forge is the sole loader. Client and dependency-free modules share one root source set.

## ADR-006 — Forge-only (dev.7)
Owner chose Forge exclusively. Root build uses ForgeGradle, official mappings and Java 21. The previous loader-specific duplicates and workflow are removed, reusable Java logic and tests remain. Only Forge metadata and one Forge artifact pipeline are active. Historical commits are retained; no runtime validation yet.

## ADR-007 — Minecraft 26.1.2 migration
Pin Forge 64.1.6, Java 25, Gradle 9.5.0 and ForgeGradle 7.0.29; use FG7 minecraft.dependency and per-event BUS listeners. Screens use extraction-based rendering and KeyEvent. Preserve gameplay modules and tests; runtime compilation and gameplay remain pending. Historical commits retained, retired distributable artifacts scheduled for removal by narrowly scoped CI job.

## ADR-008 — Local controller gameplay
GamepadInput performs edge/hysteresis; ControllerManager maps gameplay to vanilla key mappings. As of dev.10.1 the prior virtual cursor implementation is removed: standard screens use keyboard-style focus navigation and ordinary containers use discrete slot selection and native container input. PhysicalInputGate wraps only the current GLFW window callbacks and switches to pass-through on release. No OS-global input synthesis. Callback compatibility, focus, repeat and full inventory functionality are acceptance gates, not verified features.

## ADR-009 — Launcher-independent rendezvous
Explicit LAN consent and in-game launcher configuration precede process launch; manual launch creates the same nonce ticket without a process. F9 only on the title screen discovers a unique pending session in the user's temp directory; verifies a distinct host config directory and uses atomic CREATE_NEW claim. Explicitly chosen local guest role is temporary. The protocol is same-user coordination, not a network security boundary. No credentials extracted. Vanilla LAN remains accessible to the network; no automatic LAN shutdown.

## ADR-010 — No virtual pointer
Owner requested removal of per-gamepad virtual cursors. SlotNavigation selects discrete active slots, ContainerScreenEvent foreground draws a cell border and normal container actions handle pickup, split and quick-move. Creative screens and modded special containers require separate support. No emulated mouse movement or mouse clicks in ControllerManager. Native physical input gate remains.

## ADR-011 — Co-op polish
ControllerSettings is stored per config directory independently of ownership. DeviceGuard keeps the assigned index and observed model GUID until release and requires neutral input after interruption. Identical model GUIDs are not serial numbers; no automatic reassignment across slots. Settings screen uses existing focus navigation; join/launch setup uses native button actions. No pointer emulation. Performance optimization is allocation/polling reduction, not a benchmark.

## ADR-012 — Runtime measurement
Opt-in performance presets cap client options without changing simulation or allocation. A bounded render-event interval ring is sampled on render event and aggregated once per second. F12 displays interval metrics and JVM heap, not measured GPU time or hardware latency. Normal session exit restores values if still equal to applied caps. No telemetry. Preserve pending guest state across preliminary logout, capture exact join ticket for deferred callback.

## ADR-013 — Session lifecycle and verification
Host accepts status only from claimed process; guest leaves claim until host consumes LEFT, or releases pending claim on failure. Display acknowledgement supplies a nullable result for the latest revision; keyboard focus requested once after ACK or deadline. End-mode is non-destructive and restores local options, not network disconnect. Separate JVM tests exercise IPC in Windows CI. Fixed-code local logs aid diagnosis without exposing launch parameters.

## ADR-014 — Alpha candidate entry point
Forge ScreenEvent.Init.Post adds non-replacing button to vanilla title and pause. Hub delegates to existing session/settings handlers, controller START opens hub. One pause policy owns pauseOnLostFocus across managed and manual split layouts, restoring when mode ends. No change to authorization or launcher assumptions. Runtime acceptance remains explicit.
