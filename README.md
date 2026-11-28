# Minecraft Together — v0.2.0-alpha.1
Незалежний експериментальний мод Forge для Minecraft Java Edition 26.1.2. Не є офіційним продуктом Mojang/Microsoft.

**Статус:** часткова реалізація Technical Prototype; не ігровий реліз. dev.5 пройшов 429 перевірок попередньої архітектури; перша збірка Forge dev.6 не пройшла етап Gradle через відсутню задачу reobfJar; конфігурацію виправлено. dev.8 — ціль Minecraft 26.1.2 / Forge 64.1.6; dev.8 повністю пройшов Windows CI (442 перевірки, run 46127433459); dev.9 пройшов CI (461 перевірка, run 46127728645); dev.10.1 CI passed (474 assertions, run 46130087823); dev.11 CI passed (493 assertions, run 46130624433); dev.12 CI passed (509 assertions, run 46130936911); dev.13 Hotfix 1 passed 509 prototype + 79 cross-process checks (run 46131577845). Alpha candidate CI pending. Старі збірки не підтримуються. Windows runtime не перевірено. Не встановлюйте у важливий світ без резервної копії.

## Що реалізовано у вихідному коді
- Два окремі клієнти з нативним LAN-протоколом Minecraft; мод не створює NPC, не підмінює ідентичність та не змінює автентифікацію.
- Горизонтальні / вертикальні безрамкові вікна на робочій області основного монітора, повернення до попереднього розміру, відступ між вікнами.
- F9: пряме підключення гостьового клієнта до 127.0.0.1 за заданим портом із головного меню; після успіху застосування заданого layout гостя.
- F8: перемикання розміщення у кожному клієнті (звичайний → горизонтальний → вертикальний → два монітори (якщо доступні) → звичайний); вийдіть із fullscreen через F11. Під час split вимкнено pause-on-lost-focus, після виходу відновлюється попереднє значення.
- Експериментальний GLFW gamepad: лівий стік — рух, правий — огляд, A — стрибок, B — присідання (утримання), L3 — біг. Лише для призначеного геймпада; у dev.9 додано експериментальні атаку, використання предметів та GUI. Не змішуйте клавіатуру та контролер у тому ж клієнті.

## Dual Monitor (від dev.2)
- `F7` застосовує бажаний режим з конфігурації, `F8` циклічно перемикає режими кожного клієнта. У керованій сесії dev.5 хост синхронізує режим; ручні незалежні клієнти залишаються окремими.
- У Windows увімкніть «Розширити ці дисплеї» (Win+P → Extend). В обох каталогах гри встановіть `monitor1=0`, `monitor2=1`, `layout=DUAL_MONITOR`; при потребі змініть індекси. 0 — основний дисплей, інші відсортовані за координатами x, потім y. Нумерація не відповідає обов’язково номерам у Windows Settings.
- P1 відкриває LAN і натискає F7, P2 натискає F9 у головному меню. Очікується окреме безрамкове вікно на весь кожен монітор; exclusive fullscreen вимкнено. Різна роздільна здатність підтримується геометрично; DPI, перекриття панелі завдань та HDR не перевірено.
- При від’єднанні одного з вибраних дисплеїв кожен активний клієнт відновлює звичайне вікно; після підключення застосуйте F7 повторно. Якщо моніторів недостатньо, F8 пропускає цей режим, F7 показує повідомлення.

## Керований запуск P2 (dev.4, експеримент)
- Підготуйте окремий дозволений профіль P2 з модом і власним каталогом гри, `player=2`, іншим ідентифікатором та контролером; не копіюйте облікові дані.
- У каталозі config P1 створіть `minecraft-together-launch.txt`: перший рядок — абсолютний шлях до довіреного виконуваного файла лаунчера, далі по одному аргументу на рядок. Не беріть шлях у лапки; не використовуйте shell або токени. Аргументи залежать від конкретного лаунчера. Наприклад, для Prism Launcher шлях до prismlauncher.exe, потім `--launch`, потім ідентифікатор налаштованого інстансу P2. Це приклад для перевірки, не підтверджена сумісність.
- У світі P1 вручну відкрийте LAN у довіреній мережі, вийдіть із меню, натисніть F6, зареєструйте два пристрої та підтвердьте Join game. Мод запускає налаштований процес і передає лише локальний ідентифікатор сесії через змінні середовища. Якщо лаунчер передає їх новому JVM P2, P2 автоматично підключиться до localhost на фактичному LAN-порту. Якщо ні, ручний F9 залишається.
- Після підтвердження P2 хост застосовує власний бажаний layout; після виходу/аварії P2 або завершення світу очищає локальну сесію. Є трьохвилинний таймаут запуску. Мод не вбиває процес лаунчера та не закриває чужі клієнти. Синхронне перемикання layout додано у dev.5 для керованої сесії.
- Автоматизація TLauncher, передача середовища та сам процес запуску Minecraft потребують реального тесту.

## Display Manager (dev.5)
- F10 відкриває меню дисплеїв у головному меню або світі (P1, також P2 поза керованою сесією). Вибір layout, моніторів за індексом і координатами, swap, Save and apply; налаштування зберігаються в properties.
- У керованій сесії хост є єдиним джерелом layout: F7/F8 та меню P1 передають ревізію, режим, індекси і відступ P2 через локальний файл. P2 підтверджує застосування; відмова або втрата дисплея повертає обидва вікна до SINGLE. Ручний F9 без сесії не синхронізується.
- Для двох моніторів: 0 основний, 1 правий (за наявності саме двох дисплеїв); оберіть Dual Monitor, збережіть. GLFW координати й DPI потребують Windows-тесту.
- F10 меню поки клавіатура/миша. Реальна робота двох клієнтів, меню і синхронізації не перевірена.

## Device join (dev.6)
У світі P1, відкритому для LAN, натисніть F6 або START на геймпаді; підключення нового GLFW gamepad також відкриває меню. ENTER реєструє клавіатуру + мишу, START — конкретний геймпад. Порядок натискання визначає P1/P2; дублікати відхиляються. Swap/Reset доступні. Після двох призначень натисніть Join game або повторно START/ENTER на призначеному пристрої. Призначення передаються через керовану сесію, а клавіатурному клієнту один раз повертається фокус після join. Це ще не повна ізоляція вводу: натискання клавіатури/миші у неактивному вікні не маршрутизуються, а нова версія додає ігрові дії та дискретну навігацію геймпадом. Перевірка на реальних пристроях і TLauncher потрібна. Ручний F9 використовує профіль.

## Controller Gameplay (dev.9, experimental)
RT attack/mine, LT use/interact, A jump, B crouch, L3 sprint, Y inventory, LB/RB hotbar, D-pad down drop, D-pad up offhand swap, START pause. No virtual cursor. In standard menus D-pad or left stick moves vanilla widget focus, A confirms, LB/RB moves focus with Tab, B/Y/START close. In ordinary non-creative inventory/container screens D-pad or left stick selects a cell, A picks up/places, LT splits/places one, X quick-moves through the vanilla container action. Creative and custom inventories are not fully supported. No system mouse injection. Gamepad windows filter physical key, mouse button, cursor, scroll and character callbacks, restoring pass-through after session. This is an experimental client-local filter, not verified compatibility with other input mods or all GLFW callback variants. Text entry, drag/split stacks, focus handling, full menu coverage and real two-player gameplay require Windows testing. No launcher-specific TLauncher command proven yet; configured executable and manual F9 remain supported paths.

## Co-op Polish (dev.11)
F4 opens per-client controller settings (also the assigned controller's BACK/View button during gameplay): look sensitivity 25–200%, dead zone 5–40%, invert Y, reset, save. Reconnect requires the same assigned GLFW slot/model GUID and neutral buttons/sticks; a different model is rejected. GLFW GUID identifies a model, not a unique physical controller; identical pads or changed slot IDs require restarting device assignment. No virtual cursor. Join screen uses player cards and device glyphs; assigned pad A confirms, LB swaps; launcher consent/setup buttons can be navigated with D-pad/A/B (typing paths still requires a keyboard). Idle host device detection skips active sessions, and inventory navigation avoids rebuilding cell lists on idle ticks. Performance has not been benchmarked.

## Seamless Co-op (dev.10)
F6 or START in a singleplayer world opens device registration even before LAN publication. After confirming both devices, choose the launcher path and optional literal arguments separated by |, or choose manual launch. Explicit LAN consent is required if the world is not yet published; the mod opens vanilla LAN on the configured port without granting new guest command permissions. LAN is not loopback-only and remains open until the world closes. Use a trusted network. Automatic launch uses the existing authorized profile via the explicitly configured executable. If the launcher drops environment variables, start a second authorized instance with a separate game/config directory and press F9 at its title screen: it discovers exactly one pending same-machine session and claims it. No need to edit its player property for managed joins. Multiple pending sessions are rejected; cancel unwanted sessions. F6 cancels a pending launch, not the LAN server. Claim and host config checks prevent joining from the same game directory and duplicate managed guests. Manual F9 direct-port fallback still requires player=2. No TLauncher-specific arguments invented; launcher setup and runtime behavior must be verified.

## TLauncher
Мета сумісності — запуск Minecraft 26.1.2 з Forge 64.1.6 та Java 25, без залежності від конкретного лаунчера. Сумісність цього мода ще не перевірена. Використовуйте законно доступні профілі з окремими каталогами та різними ідентичностями. Мод не змінює автентифікацію, не копіює токени і не обходить ліцензії. Універсальна автоматизація TLauncher ще не підтверджена.

## Збірка
Потрібні Java 25, Gradle 9.5.0, доступ до Forge Maven та Minecraft repositories. Gradle wrapper ще не згенерований. CI встановлює Gradle самостійно. Локально: `gradle --no-daemon clean build`. Артефакт — Forge JAR (official runtime mappings) у `build/libs/` (не `-sources.jar`). Запуск розробника: `gradle runClient`.

## Ручний тест прототипу (не кінцевий UX)
1. Використайте два окремі легально доступні Minecraft Java профілі з різними ідентичностями та окремими каталогами гри. Встановіть Forge 64.1.6 та зібраний Forge JAR в обидва. Не копіюйте access token або облікові дані.
2. Запустіть обидва клієнти по одному разу, закрийте; у кожному каталозі відредагуйте `config/minecraft-together.properties`. P1: `player=1`, `controller=-1`; P2: `player=2`, `controller=0` (або фактичний GLFW joystick ID 0–15). Обидва: `port=25565`, `gap=2`. Для двох геймпадів потрібні різні joystick ID; наразі експериментально. Не підключайте той самий пристрій двічі.
3. Запустіть P1 у віконному режимі, створіть тимчасовий світ. У меню паузи Open to LAN вкажіть порт 25565, залиште дозволи та режим за потребою. Vanilla LAN може бути доступний іншим пристроям мережі: використовуйте довірену приватну мережу, не відкривайте порти роутера. Мод не обмежує bind сервера loopback.
4. Запустіть P2, у головному меню натисніть F9; очікується підключення до 127.0.0.1:25565 й розміщення нижньої половини. Якщо порт змінено, змініть конфіг P2. Якщо F9 не спрацював, звичайне Direct Connection є діагностичним варіантом.
5. На P1 натисніть F8 для верхньої половини. Для Dual Monitor використайте F7/F9 за інструкцією вище. Щоб перевірити vertical, перемкніть F8 в обох клієнтах. Після цього фокус поверніть P1. Не використовуйте exclusive fullscreen у split.
6. Перевірте рух та огляд P2 без фокусу. Перевірте різні позиції, інвентарі й збереження після перепідключення. Інвентар P2 можна перевірити клавіатурою при перенесенні фокусу; одночасна повноцінна гра ще не реалізована.
7. P2 disconnect відновлює його вікно; P1 повертається до single вручну через F8. Збережіть світ і закрийте обидва клієнти.

## Обмеження
Два реальні вікна, не єдиний framebuffer. Відкриття LAN можливе після явної згоди; керований запуск залежить від налаштованого лаунчера та передачі середовища. Немає універсального автоматичного запуску, синхронізації ручних незалежних клієнтів, повного контролера, аудіоміксу, оптимізації чи підтвердженої сумісності. Немає обіцянки 60 FPS. Локальні offline-профілі потребують окремого аналізу ліцензування; обходи авторизації не реалізуються.

Див. ARCHITECTURE.md, TESTING.md, ROADMAP.md, CHANGELOG.md.

## Єдина платформа
Forge 64.1.6, Minecraft Java 26.1.2, Java 25, офіційні імена Minecraft, ForgeGradle 7.0.29. Усі клієнтські й спільні модулі в src/main/java; тестові — src/test/java. Один workflow Windows Forge, один runtime JAR. Старі версії збережені в історії Git. Результати старих збірок не є доказом працездатності Forge.

## Runtime & Performance (dev.12)
F12 opens local frame-event FPS, mean/p95 frame interval and JVM used/max heap plus opt-in presets. Original (default), Balanced (60 FPS / 10 chunks), Light (45 / 6), Minimum (30 / 4). Caps only reduce existing limits, apply during split/managed co-op, restore on exit if values were not changed by the player. Vanilla may save capped settings while active; after a crash restore original settings manually. Samples measure render-event intervals, not GPU time or input latency. No external telemetry, JVM allocation changes, or simulation-distance changes. Set Java heap manually in the launcher; on a 16 GiB PC try 3–4 GiB per client initially and monitor total system memory, adjusting for packs and OS. Real FPS, latency, memory and TLauncher compatibility require local tests. Use separate authorized profiles and game folders, a disposable world and the verified JAR. Before starting: P1/P2 windowed, F6 register devices, consent to LAN, choose manual, P2 F9. Check F10 display selection, F4 pad tuning, F12 performance. No virtual cursor.

## Runtime Stabilization (dev.13)
F6 during active managed co-op opens an explicit end-mode confirmation for either player; restores windows, input and unchanged performance caps, does not kill processes or forcibly disconnect the player or close vanilla LAN. Use normal Minecraft disconnect to leave the world. Host verifies guest status belongs to claimed process and cancels a pending ticket if that process exits. Focus request waits for display acknowledgement (or a three-second fallback); OS may deny focus. Failed connection releases pending claim. Local latest.log contains fixed [MCT] event codes without paths or credentials. Mandatory Windows CI starts separate Java subprocesses for ticket/claim/display/leave/crash-path tests. This does not run Minecraft or validate TLauncher. No virtual cursor.

## v0.2.0-alpha.1 — Alpha Candidate
New Minecraft Together entry on vanilla title and pause screens; hub contains host/join, end/cancel, display, controller, performance, quick help. Assigned controller START opens hub during active gameplay. Managed mode keeps pause-on-lost-focus disabled independently of display layout, restores on exit. See QUICK_START_UK.md and ALPHA_TEST_UK.md (included in CI package). Use manual P2 with separate authorized profiles first. Real Minecraft / TLauncher tests pending; not a verified Alpha release.
