# Single-client ADR
See SINGLE_CLIENT_DESIGN.md. Legacy architecture on main is not the target. This branch activates SingleClientBootstrap only and excludes legacy launch classes from the JAR. Local profile does not authenticate or spawn an entity.
## sc.dev.2
LocalSeatLifecycle keeps generation and world token on client thread. Integrated-server task creates a detached ServerPlayer only on explicit request, validates host and local identity, checks inventory isolation and non-registration, reports enum result. No registered player is created or retained. Do not interpret compile success as world admission. Future local transport required before adding to player list.

## sc.dev.3 packet foundation
SeatMailbox owns two bounded FIFO queues and validates direction, world/seat and monotonic sequence. Frame payload copied at ownership boundaries. SeatPacketCodec allows three real vanilla codecs, releases Netty buffers, rejects trailing bytes. LocalPlayerContext is detached immutable snapshot output, with no Minecraft singleton mutations. Runtime probe runs on integrated server and returns view only if isolated ServerPlayer and codec round-trip pass. No retained player, no network admission, no fake movement.

## sc.dev.4
LocalEndpointPolicy admits only LocalAddress endpoints from current P1 memory connection, closed world, distinct peer. LocalConnectionProbe opens actual independent vanilla connection, observes it on integrated server thread and closes it; bounded observation time and cancel on world/profile changes; cannot register a player. A virtual thread prevents render-thread blocking. AdmissionGate enumerates and checks prerequisites. LocalChannelTest is an isolated real transport fixture using the existing packet codecs, not a Minecraft server test. No actual admission claim.

## sc.dev.5
LocalConfigurationExchange owns guest-only login/config listener with bounded packet queue; a worker processes responses, verifies identity and configuration order, uses vanilla codecs and limited Forge core negotiation on memory. Never sends final configuration ACK, mutates P1 client world, applies resource packs or accepts unsupported prompts. LocalConnectionProbe closes guest channel and checks host after exchange; admission gate advances to login/config only when server ready and cleanup verified. No actual PLAY state or registration.

## sc.dev.6
GuestPlayProbe installs a separate packet listener using the vanilla PLAY protocol before final config ACK in an explicit disposable-world test. GuestPlayState retains position, health, slot, copied inventory updates and bounded chunk coordinate set; no P1 state mutation. Server confirms actual guest entity ID, distinct inventory, memory peer and two players. Close guest and wait for one host to remain. This diagnostic deliberately does not mark full gameplay admitted. No client world rendering or movement simulation. Vanilla admission may write guest data; test world only.

## sc.dev.7
GuestChunkWorld worker-owned 64-chunk LRU stores actual decoded block/biome sections and separate light nibble arrays. Reads packet's dimension height and palette factory; rejects oversized, malformed or trailing chunk section payload. Loaded chunks accept block and section updates; unloaded deltas ignored. Entity table bounded to 2048 with add/absolute sync/remove. GuestPlayProbe success now requires decoded terrain at current guest pose. Cache released at end of short diagnostic; no live ClientLevel, mesh or P1 mutations.

## sc.dev.8
GuestTerrainPreview performs bounded DDA sampling of the private decoded GuestChunkWorld on the worker thread, exports two immutable small pixel buffers. Capture survives only successful server admission and cleanup; client-thread state resets on world/profile/test changes. GuestPreviewScreen draws an explicit static diagnostic overlay via GuiGraphicsExtractor and ViewportManager. No textures, lighting pass, native LevelRenderer or P1 viewport resizing. No singleton swaps or GPU resource changes.
