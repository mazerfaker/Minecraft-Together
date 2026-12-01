# Alpha QA — local disposable worlds only

Baseline sc.dev.26: Windows 46544011938 and integrated runtime 46544011844 passed. Alpha candidate must pass fresh Windows and integrated runtime on the same commit.

## Manual test (not yet performed)
- [ ] Install the packaged JAR in a clean Forge 64.1.6 / Minecraft 26.1.2 profile; no legacy JARs; verify no resource pack or startup errors.
- [ ] Join P2 via physical controller, leave neutral before input; verify P1 keyboard/mouse and P2 stick/trigger/button independence.
- [ ] F6/F7/F8, window resize, focus loss, controller disconnect/reconnect; verify neither player keeps moving unintentionally.
- [ ] Inventory, chest, crafting, furnace, mining, combat, jump, sprint, sneak, swim, climb, fall damage; verify separate inventories and health.
- [ ] Observe terrain, translucent blocks, mobs, item animation, sky, rain, snow and lightning in both layouts. Record missing visuals.
- [ ] Listen for rain and thunder, including guest-only sound and accessibility flash preference; check duplicated audio.
- [ ] Play at least 30 minutes in a new test world, record FPS and RAM/VRAM at start and end, report hangs and visual artifacts.
- [ ] Disconnect and rejoin twice; close/reopen the disposable save and check inventories/positions, close Minecraft cleanly.

Record OS, Java, Forge, GPU/driver, controller model, resolution, steps, expected and observed results; attach latest.log/crash report with private information removed. No real controller or physical audio test was performed by CI. Two-pad, dual-monitor and Microsoft P2 account support are not currently available.

## Distribution gate
Only distribute Alpha as experimental after both CI runs pass for the exact Alpha commit. Do not present Alpha as stable or as supporting all vanilla features. Keep the previous successful build available for rollback.
