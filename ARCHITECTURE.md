# Single-client ADR
See SINGLE_CLIENT_DESIGN.md. Legacy architecture on main is not the target. This branch activates SingleClientBootstrap only and excludes legacy launch classes from the JAR. Local profile does not authenticate or spawn an entity.
## sc.dev.2
LocalSeatLifecycle keeps generation and world token on client thread. Integrated-server task creates a detached ServerPlayer only on explicit request, validates host and local identity, checks inventory isolation and non-registration, reports enum result. No registered player is created or retained. Do not interpret compile success as world admission. Future local transport required before adding to player list.
