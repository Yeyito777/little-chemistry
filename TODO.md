# Current iteration (V5)

- [x] 1. Port to Minecraft 26.3 / Fabric Loader 0.20.1 / Fabric API 0.168.0+26.3.
- [x] 2. Live hooks: attach a bundled agent from inside the mod and retransform hooked method bodies live (before/after/replace), restoring originals when unhooked.
- [x] 3. `LiveFeature` capability with the `Live` API: hooks, server/client ticks, scheduling, commands, persistent data, keys, HUD, client/server messages; owner-scoped teardown and failure auto-disable.
- [x] 4. Activation everywhere: dedicated server, single-player/LAN host, and remote multiplayer clients (which compile received behavior source); dedicated servers compile against a fetched compile-only client JAR.
- [x] 5. Generation through the Exocortex app API on Opus 5.5 (high): Claude Code's built-in tools in the job workspace plus game-answered `contract`, `class_source`, `read_texture`, `read_entity_reference`, `verify`; `verify` dry-runs live features.
- [x] 6. Tests: hook engine on JDK 26 and Mojang's Java 25, live Exocortex round trip, suite 2 crafted in-game (Springfeather Boots, Necromancer Lantern, Surveyor's Spyglass) and exercised on a dedicated server + remote client, single-player, and a production Fabric server.

# Next

- [ ] Repair loop: when a live feature is auto-disabled or fails to enable, continue its saved Exocortex conversation with the error and publish the fixed version in place.
- [ ] Optional full Minecraft source decompile into the shared reference cache so `Grep` reaches classes not yet materialized by `class_source`.
