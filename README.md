# PostEffectControlPlugin

Paper plugin that applies post-processing effects (freeze, blur, glitch, effects from resource packs) to individual players through the client mod. Companion client mod: `PostEffectControl`.

## Requirements
- Minecraft 1.21.11, Paper, Java 21
- Companion mod `PostEffectControl` >= 2.0.0 (protocol 4). The plugin works without it, but effects are drawn only on clients that have the mod.
- Optional: `ResourceControlPlugin` >= 2.0.0, to deliver resource packs with effects automatically (softdepend)

## Build and run
```bash
./gradlew build      # build/libs/PostEffectControlPlugin-<version>.jar
./gradlew runServer  # Paper 1.21.11 test server (run-paper)
```

## Architecture
Package `net.dvmn2.posteffectcontrolplugin`:

| Class | Responsibility |
|---|---|
| `PostEffectControlPlugin` | composition root: wiring, enable/disable order, `reloadAll()` |
| `PostEffectSettings` | immutable record built from `config.yml` (the `settings` section and `resource-packs`) |
| `EffectRegistry` | immutable index of built-in effects, presets and layer priorities, built from `config.yml` |
| `Lang` | RU/EN texts (MiniMessage); all dynamic values go through placeholders; completeness is verified at class load |
| `Permissions` | permission node constants |
| `EffectManager` | grants of every player (online or not), expiry, persistence (`effects.yml`, dirty flag, periodic async flush) |
| `SyncManager` | builds each player's layer set, sends it to the mod, keeps the client's status and effect list, mod check, expiry and bridge tasks |
| `ResourceControlBridge` | optional integration: gives packs through the ResourceControlPlugin API (called by reflection) |
| `PostEffectApiImpl` | implementation of the public API |
| `api.PostEffectApi`, `api.ApplyOptions` and the other `api.*` types | public service interface, the immutable options record, results, read-only views (`ActiveEffect`, `ClientStatus`) |
| `api.event.*` | Bukkit events of the API; fired by `EffectManager` and `SyncManager` |
| `command.PostEffectCommand` | `/posteffect` Brigadier tree |
| `listener.PostEffectListener` | join, quit and channel registration events |
| `listener.ClientMessageListener` | receives status and effect-list messages from the mod (untrusted input) |
| `model.Applied`, `EffectDef` | immutable data types |
| `storage.EffectStore`, `AtomicWriter` | YAML reading/serialization and atomic, sequence-guarded file writes |
| `util.Wire`, `Durations`, `Format`, `Values` | wire encoding shared with the mod; duration parsing; number formatting; clamping and color parsing |

Threading:
- Managers and all Bukkit API calls: main thread only.
- Disk writes run asynchronously from a snapshot made on the main thread; `onDisable` writes synchronously.
- Plugin messages from clients are parsed in the receiving callback and handed to the main thread with `runTask`.

Lifecycle:
1. `onEnable`: `saveDefaultConfig`, settings, registry and language, `EffectManager` (load), `ResourceControlBridge`, `SyncManager`, plugin channels and listeners, command, API service, then periodic tasks (`start()` of `EffectManager` and `SyncManager`).
2. `onDisable`: `SyncManager.shutdown()`, then `EffectManager.shutdown()`, which flushes unsaved changes synchronously.
3. `reloadAll()`: re-read `config.yml`, rebuild settings and registry, flush and re-read `effects.yml`, resend every layer set.

## Public API
Obtain the service from the services manager; all methods must be called from the main thread.

```java
PostEffectApi api = Bukkit.getServicesManager().load(PostEffectApi.class);
if (api != null) {
    ApplyOptions options = ApplyOptions.defaults().withIntensity(0.8f).withColor(0x66CCFF);
    api.apply(player, "freeze", 30_000L, options); // milliseconds
}
```

| Method | Description |
|---|---|
| `ApplyResult apply(Player, String name, long durationMillis, ApplyOptions)` | grants an effect, a preset or a pack effect (`namespace:path`); the same name again replaces the earlier grant |
| `ApplyResult apply(Player, String name, long durationMillis)` | same with default options |
| `RemoveResult remove(Player, String name)` | removes a grant |
| `int clear(Player)` | removes every grant (each one separately); returns how many were removed |
| `boolean has(Player, String name)` | whether the player has an active grant with this name |
| `List<ActiveEffect> getEffects(Player)` | active grants in grant order (name, remaining time, intensity, fades, layer count) |
| `List<String> getEffectNames()`, `List<String> getPresetNames()` | built-in effects and presets from `config.yml` |
| `boolean hasMod(Player)` | whether the client has the companion mod |
| `ClientStatus getClientStatus(Player)` | last status reported by the client, or null |
| `List<String> getPackEffects(Player)` | pack effect ids the client reported |

Results: `ApplyResult` is `OK`, `UNKNOWN` (bad name), `LIMIT` (layer limit) or `CANCELLED` (an event handler); `RemoveResult` is `OK`, `NOT_FOUND` or `CANCELLED`. Every method needs an online player (`IllegalArgumentException` otherwise) and non-null arguments.

Constants: `DURATION_INFINITE` (-1) and `MAX_DURATION_MILLIS` (31 days; longer values are clamped). `ApplyOptions` is an immutable record (`intensity`, `color`, `fadeInMs`, `fadeOutMs`, parameters by index and by name); build it with `defaults()` and the `withX(...)` methods. Values are clamped on construction; parameter names must match `ApplyOptions.PARAM_NAME` (1 to 24 characters). Plugins that use the API should declare `depend: [PostEffectControlPlugin]` in their `plugin.yml`.

### Events
Package `net.dvmn2.posteffectcontrolplugin.api.event`. All are called on the main thread by `EffectManager` and `SyncManager`, so the API, the `/posteffect` command and the expiry timer behave the same.

| Event | Cancellable | Called |
|---|---|---|
| `PlayerPostEffectApplyEvent` | yes | before a grant, after the name and the layer limit were checked; a handler may change the duration and the options; `getCause()` is `API` or `COMMAND`, `isReplacing()` tells about an earlier grant with the same name |
| `PlayerPostEffectRemoveEvent` | yes | before a grant is removed by the API or the command; clearing calls it once per grant; not called for a replaced or expired grant |
| `PlayerPostEffectExpireEvent` | no | after a grant of an online player ran out and was removed; not called for offline players |
| `PlayerPostEffectModDetectedEvent` | no | when the client registers the mod channel, before the first layer message (effects granted here are included) |
| `PlayerPostEffectClientStatusEvent` | no | when the client's `ClientState` changes (and on the first report); the status text comes from the client and is untrusted |

A handler of the apply and remove events must not grant or remove effects of the same player. `/posteffect reload` re-reads `effects.yml` without events.

## Protocol
| Channel | Direction | Protocol | Format |
|---|---|---|---|
| `dvmn2:pe_sync` | S2C | 4 | `SyncPayload` Javadoc (mod); encoded by `SyncManager#encode` |
| `dvmn2:pe_status` | C2S | 4 | `StatusPayload` Javadoc (mod); decoded by `ClientMessageListener` |
| `dvmn2:pe_caps` | C2S | 4 | `CapsPayload` Javadoc (mod); decoded by `ClientMessageListener` |

Compatibility rules:
- The first field of every message is a VarInt protocol version. `SyncManager.PROTOCOL` and the mod's `PostEffectControlProtocol.PROTOCOL` must be equal and are increased on every format change.
- A message with a different protocol is ignored silently on both sides. Compatibility is decided by the protocol version: plugin 3.x works with mod 2.x (protocol 4).
- The mod is detected by the client registering `dvmn2:pe_sync`. Nothing is ever sent to a player without the mod.
- Shaders are never sent over the network. Built-in effects live inside the mod; a pack effect must already be in the player's resources.

## Data and files
Folder `plugins/PostEffectControlPlugin/`:

| File | Format | Version | Content |
|---|---|---|---|
| `config.yml` | YAML | none | settings, resource pack bindings, priorities, presets |
| `effects.yml` | YAML | `version: 1` | `players.<uuid>`: list of grants (`source`, `intensity`, `end`, `fade-in`, `fade-out`, `layers`) |

A grant's `end` is a wall-clock time in epoch milliseconds (-1 = never) because grants survive restarts. Unset layer values are stored as `.nan` (parameters) and `-1` (color); the effect id is always a value, never a key, because it may contain dots. Expired grants and layers of unknown effects are dropped on load. There is no migration from 1.x: files written by 1.x are not read.

## Conventions and constraints
- Unsaved changes are flushed every 30 seconds; each write has a sequence number so a late asynchronous write cannot overwrite a newer one. Files are written to a temp file and moved atomically.
- Layers are sent sorted by priority (a higher value is drawn later, on top). The sort is stable, so with equal priority the later grant is on top. Granting again moves the grant to the end.
- For a pack effect the server does not know the defaults: unset values stay NaN and `-1`, and parameters given by name are turned into indexes at send time using the description the client reported. A pack effect is sent only after the client reported that it has it.
- Everything received from a client is untrusted: protocol and state are validated, strings are length-limited and stripped of control characters, descriptions are re-validated (finite numbers, unique parameter names and indexes) and shown only through unparsed placeholders.
- The mod's flashing and over-HUD flags come from the player's resource pack and are not sent by the server.
- `ResourceControlBridge` calls `ResourceControlApi#grantTemporary(Player, String, long)` by reflection (milliseconds, ResourceControlPlugin 2.x), so neither plugin needs the other at compile time. A pack is granted for one hour and renewed 10 minutes before the end while the effect is needed.
- `settings.require-client-mod` is off by default; kicking for a missing mod is opt-in. Players with `posteffectcontrol.bypass` are never kicked.
- The command root is `/posteffect` and has no aliases. The client mod uses a different root, `/pe`, so the two command trees never overlap.

## License
All rights reserved.
