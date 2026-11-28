# Minecraft Together — Single Client redesign

Minecraft Java 26.1.2, Forge 64.1.6, Java 25. One Minecraft process, no additional launcher or JVM, no LAN workaround, no virtual cursor. Target: two independent player entities, cameras, HUDs and inputs in one integrated-server world, horizontal/vertical split; dual-monitor output later in the same process. Launcher compatibility not verified.

P2 is a local guest seat, not an authenticated account. Enter a local display name, 3–16 ASCII letters/digits/underscore, different from P1. Save local random ID; no password, Microsoft login, copied tokens, online account impersonation or changes to authentication. Local ID is not an online profile UUID. The guest setup screen does not spawn a player. The launcher starts Minecraft normally.

## Roadmap
- sc.dev.1: local guest profile form and isolated bootstrap; legacy dual-client entry point disabled and launch classes excluded from JAR; profile persistence and validation tests. No playable P2.
- sc.dev.2: research actual integrated-server local player lifecycle, packet routing, ownership, saving, cleanup; verify real second entity in disposable local world without network/LAN or account changes.
- sc.dev.3: per-seat client connection/world/player state and packet routing; test independent movement, inventory, respawn and dimension state. No fake camera.
- sc.dev.4: split renderer with scoped camera, render target, HUD and framebuffer, restore vanilla render state. Test one process and one window.
- sc.dev.5: independent keyboard/gamepad and two gamepads, discrete inventory focus, device reconnect. No cursor emulation.
- sc.dev.6: local P2 join/leave UI, independent inventory/persistence, gameplay verification, performance and dual monitor feasibility.
- Alpha only after actual simultaneous gameplay is verified.

Vanilla Java has a single client context; Forge does not provide a ready second local client abstraction. Major renderer, input and network integration is required; feasibility is not guaranteed. Preserve verified old prototype on main, but do not use its dual-client path for the new design.

## sc.dev.2 implementation note
Compile-time API checked against 26.1.2 ServerPlayer and PlayerList signatures; actual runtime construction remains to be tested. Explicit detached probe on integrated server thread, only closed world with one host. No player admission until independent client connection and packet lifecycle exists. A client-thread generation guard rejects stale callbacks. No world registration/tick/save is requested by the probe; vanilla constructor side effects are unverified. Use disposable world. Next: investigate local memory transport and per-seat packet dispatch with isolated client state, not an NPC or synthetic online login.

## sc.dev.3
Implement a narrow, bounded, in-memory packet mailbox and detached client view; actual Minecraft codecs for movement, health and held-slot. No packet is dispatched to P1 or a vanilla network listener. World/seat/sequence validation, payload copy, separate directions, close/reset; reject malformed data. In-world probe obtains state from detached ServerPlayer, verifies round-trip only. API references: https://aldak0.ru/javadoc/26.1.x/net/minecraft/network/protocol/game/ServerboundMovePlayerPacket.PosRot.html and ClientboundSetHealthPacket/ClientboundSetHeldSlotPacket in same package; Forge CI is compile authority. Full local vanilla connection and player registration remain unresolved; no online login bypass. Before split rendering, need actual server admission with packet lifecycle and client world/chunk handling. This is a partial sc.dev.3 milestone, not a playable second player.

## sc.dev.4 — local connection, before player admission
Use the actual existing vanilla in-memory endpoint, not a new LAN listener, and verify that the integrated server observes an independent connection. No login packets sent yet; close test channel. Forge Connection.java patch on 26.1.2 exposes channel() and connectToLocalServer uses Forge activation hooks; ServerConnectionListener.getConnections is read on server thread. PlayerList.placeNewPlayer expects a complete play connection, so admission remains blocked. Separate actual Netty LocalChannel CI fixture tests local transport isolation; it is not the integrated-server runtime probe. Gate ordering: profile -> detached server player -> memory connection -> login/configuration -> play router -> independent client world -> world registration. No authentication changes. Real server probe, login and chunk state still outstanding.

## sc.dev.5
Replace the open/close-only probe with actual guest login and configuration protocol on independent memory Connection, bounded queue and explicit state machine. Server may return the local UUID or vanilla name-derived local UUID, never host ID. Forge source 26.1.2 SyncRegistriesTask skips registry snapshot on memory, ForgePacketHandler.handleConfigSync skips application on memory; only core negotiation payloads are dispatched. Unknown mod payloads remain a blocker. Vanilla configuration readiness does not imply PLAY admission. Final ACK withheld until independent PLAY packet listener and client-world/registry handling exist. No actual registered P2. Sources: Forge patches ClientHandshakePacketListenerImpl, ServerConfigurationPacketListenerImpl, NetworkInitialization, SyncRegistriesTask and ForgePacketHandler; 26.1.x protocol Javadocs. Compilation and runtime confirmation pending.

## sc.dev.6 — supersedes earlier no-admission scope for explicit diagnostic only
Real local admission experiment: separate PLAY listener installed before normal final config ACK, bound to server registry access on memory transport. Own bounded queue and guest-only diagnostic projection, vanilla server registration, server-thread check of guest entity/connection/inventory, then close and wait for vanilla removal. No authentication settings changes or external connection. No full independent ClientLevel; chunk coordinates only, ignored packets not applied. World may be mutated/saved by vanilla admission; disposable closed world required. Full gameplay remains gated. Runtime not verified.

## sc.dev.7
Private GuestChunkWorld decodes LevelChunkSection data with dimension minY/height and the existing memory registry access, bounds 64 resident chunks and 64 sections per chunk. Own sky/block arrays; no P1 cache or light engine. Handles block/section updates, entity spawn/absolute position/removal; readiness requires actual decoded block at guest pose. LRU eviction, no full ClientLevel or rendering. Diagnostic closes after success and releases cache. No claim of real runtime success. APIs checked against 26.1.x javadocs; Forge CI remains compile authority.
