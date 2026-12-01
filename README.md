# Minecraft Together — v0.4.0-alpha.1

**Experimental local split-screen Alpha candidate.** Minecraft Java 26.1.2, Forge 64.1.6, Java 25. Windows is the packaged build target. The two players share one Minecraft process and the existing integrated server, with independent local gameplay state and cameras. No second launcher, JVM or LAN publication is required.

## Install
1. Back up your saves and use a new disposable singleplayer world for Alpha testing.
2. Install Minecraft 26.1.2 with Forge 64.1.6 and Java 25.
3. Remove older Minecraft Together JARs from the profile's mods folder. Extract the Alpha build artifact and copy only the minecraft-together-forge-26.1.2-0.4.0-alpha.1.jar into mods.
4. Start the Forge profile. Connect a GLFW-compatible controller for P2.
5. Open a private local world. Open Minecraft Together from Pause (or press START on the controller). Enter a distinct P2 name (3–16 ASCII letters, numbers or underscores), save, verify the P2 context, connect P2, then select Split Screen once enabled.
6. F6 toggles split view, F7 changes layout, F8 cycles P2's controller. Release controls to neutral after joining or switching devices. Use the same connect/disconnect control in the setup screen to leave the guest session cleanly.

## Controls
P1 uses vanilla keyboard/mouse; P2 uses one controller (Xbox labels).
- Left stick: move; right stick: look; A: jump; L3: sprint; R3: crouch.
- RT: attack/mine; LT: use/interact; LB/RB: hotbar selection; D-pad down: drop.
- Y: inventory; B: close; D-pad: slot navigation; A: pickup/place; X: split stack; RT: quick transfer; LT: hotbar swap (in menus).

## Verified in development runtime
Real local player admission, movement, inventory and native UI, chests, crafting, smelting, block mining and mob combat, translucent terrain, lighting, sky, selected native entities, basic animations, weather and shared weather audio dispatch, both layouts, guest reconnect and renderer recreation. The sc.dev.26 baseline passed both CI workflows; the Alpha candidate must pass them again before distribution.

## Known limitations
- Local P2 profile only, not a Microsoft-authenticated second account; separate Microsoft sign-in is not implemented. Do not use this as an online authentication substitute.
- Keyboard/mouse + one controller is the supported experimental configuration. Two independent gamepads and dual-monitor output are not implemented in this branch.
- P1 is fitted into the split area; P2 uses a detached, limited-range renderer and selected entity/packet support, not every vanilla render feature. Particles, block entities, dimension travel, damage/swing effects and compatibility with other mods are not fully verified.
- Shared audio output, not independent listeners. Headless OpenAL startup and weather dispatch are verified, physical audio is not.
- Actual hardware controllers, FPS/VRAM benchmarks, long sessions, saved-world re-entry and all gameplay are not certified. Backups and disposable worlds are required during Alpha testing.

See [Alpha QA](ALPHA_QA.md), [roadmap](ROADMAP.md), [changelog](CHANGELOG.md), [design](SINGLE_CLIENT_DESIGN.md) and [development history](DEVELOPMENT_HISTORY.md). Main is the archived dual-client prototype; single-client is the active branch.
