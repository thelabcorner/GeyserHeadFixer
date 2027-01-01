<!-- GeyserHeadFixer marketing showcase: generated with Blockstage. -->

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/marketing/still/hero.png">
  <img src="docs/marketing/webp/hero.webp" width="100%" alt="GeyserHeadFixer: give Bedrock its heads back. xHue, Herobrine and Notch illustrated with proper Java player-head geometry. Automatically discover custom head textures.">
</picture>

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/marketing/still/before-after.png">
  <img src="docs/marketing/webp/before-after.webp" width="100%" alt="Illustrative before and after: the same twenty-seven inventory slots show identical Steve heads before registration and diverse properly skinned heads afterward, including xHue, Herobrine and Notch. Not a live client screenshot.">
</picture>

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/marketing/still/discovery.png">
  <img src="docs/marketing/webp/discovery.webp" width="100%" alt="Find heads in player inventories, open menus and dropped items, then deduplicate them in one persistent texture catalog.">
</picture>

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/marketing/still/lifecycle.png">
  <img src="docs/marketing/webp/lifecycle.webp" width="100%" alt="Three registration paths: standard stock cold startup, opt-in experimental idle refresh on exact b1360 at zero Bedrock peers, and compatible fork refresh with voluntary rejoin. No forced disconnects.">
</picture>

<picture>
  <source media="(prefers-reduced-motion: reduce)" srcset="docs/marketing/still/repair.png">
  <img src="docs/marketing/webp/repair.webp" width="100%" alt="Fix disabled Geyser custom content with /ghf enable-custom-content. The repair preserves a backup and requires a cold restart.">
</picture>

<!-- Original project documentation follows unchanged. -->

# GeyserHeadFixer

Discover the player-head textures actually used on a Java server, keep a persistent deduplicated catalog, and register them for Geyser's Bedrock players automatically.

## What works

- Paper scanner: every online player's inventory (including hotbar, armor and offhand), opened inventories and plugin menus exposed through Bukkit, dropped items in loaded chunks; optional shallow nested storage/placed-head observation. Event hints and bounded reconciliation, no forced chunk loads or inventory writes.
- Core catalog: canonical Mojang texture hashes, bounded ingestion, duplicate coalescing, cap, pin/exclude, exclusive writer, atomic persisted snapshots and last-good backup. No player/profile identity saved.
- Geyser extension: consumes learned catalogs at genuine skull registration events, supports multiple backend catalog files, preserves prior submitted set if a configured source disappears/corrupts, persists a receipt distinct from client readiness.
- Official stock Geyser: by default, automatically learns new heads and registers on the next **cold Geyser startup**. A simple relog or ordinary Geyser reload does not regenerate the stock registry on build 1360.
- **Built-in experimental stock idle refresh (opt-in):** the regular extension can rebuild additive skull content on the exact verified official Geyser-Spigot b1360 artifact, only while every supported Bedrock transport has no connected or unauthenticated peers. It verifies the new skull pack and all supported protocol mappings, preserves stock built-in content, then reopens admission. No forced disconnects; no real client rendering claim.
- Optional generation-safe runtime-refresh fork: detects public refreshCustomContent API reflectively, prefers scoped SKULLS (includes item/block/resource-pack dependencies), coalesces/throttles writes, verifies exact published hashes and skull-pack assets, and tells stale Bedrock sessions to voluntarily rejoin. Does not disconnect or transfer anyone.
- Historical separate stock lab artifact: one-shot, opt-in, loopback-only experiment on exact official build 1360. **Do not deploy it to production.** It demonstrated in-place skull registry/pack rebuild with zero Bedrock sessions, retaining an admission fence. It is not generation-safe for connected players.

## Install (stock or supported fork)

1. Put `paper-plugin/build/libs/GeyserHeadFixer-Paper-0.1.0-SNAPSHOT.jar` in the Java backend's `plugins/`.
2. Put `geyser-extension/build/libs/GeyserHeadFixer-Extension-0.1.0-SNAPSHOT.jar` in the Geyser host's `extensions/`. On Geyser-Spigot this is `plugins/Geyser-Spigot/extensions/`. Do not install thin jars or the stock-lab artifact.
3. Ensure Geyser custom content is enabled (`gameplay.enable-custom-content: true`). If the runtime setting is disabled, GeyserHeadFixer logs a severe prerequisite error and warns operators or holders of `geyserheadfixer.notify` in chat. The Paper warning offers the visible clickable `/ghf enable-custom-content` command; on the Geyser host use `/geyserheadfixer enable-custom-content`. Both require operator/admin eligibility or `geyserheadfixer.fixconfig`. The repair edits only the explicit disabled boolean, preserves comments and other config values, makes a same-directory backup, and never automatically reloads, restarts or disconnects players. A genuine cold Geyser restart is needed afterward. If the setting is already true or an override/malformed config prevents a safe edit, the command reports the condition without guessing. For same-server Geyser-Spigot the default extension catalog path is `plugins/GeyserHeadFixer/catalog.json` relative to the process working directory. For proxy/standalone use a read-only shared/mounted path for each backend; no network listener or unauthenticated ingress is added.
4. First boot with no learned hashes registers none. Seed manually if needed via Paper `/ghf import` (configured HeadDB register-geyser.txt source), then stop/start Geyser. On the fork, after the first genuine registration event, late catalog changes can be refreshed while Java continues running. Do not independently export AND event-register the same JSON into custom_mappings unless intentionally coordinating ownership.

Geyser extension refresh config:
```yaml
registration:
  enabled: true
  max-active-heads: 1000
  max-new-per-generation: 100
  verify-registry-presence: true
refresh:
  enabled: true
  scoped-skulls: true
  poll-seconds: 15
  cooldown-seconds: 300
  notify-pending: true
  notify-ready: true
  experimental-stock: false
```
On stock, refresh-enabled defaults to detecting pending changes and communicating the cold-restart prerequisite. To explicitly opt into the experimental idle refresh in the normal extension, set `refresh.experimental-stock: true`. It is restricted to the exact official Geyser-Spigot b1360 JAR SHA-256, built-in NetherNet signaling (optionally BOTH with RakNet), sole Geyser extension, only the stock custom-item event subscriber, no external custom mappings or nonvanilla Java content, additive batches of at most 16 new skulls and 512 total. It downloads/stages new textures before holding admission, verifies all registries and the new pack, then opens new connections. A post-mutation failure restores known references and pack best-effort and keeps admission fenced until a genuine cold restart; do not use ordinary reload to recover. Real authenticated Bedrock clients and remote NetherNet delivery remain unverified, so this is not the default. Stock lab is not needed to exercise this path. On a fork exposing the public completion API, it executes generation-aware refresh. Full refresh can be explicitly selected by setting scoped-skulls false; scoped fallback occurs only when the overload is unavailable, never after a failing/ambiguous refresh call. The runtime fork is third-party and not officially supported by GeyserMC.

## Commands

Paper: `/ghf status`, `scan`, `export`, `import`, `pin <hash>`, `unpin <hash>`, `exclude <hash>`, `include <hash>`, `enable-custom-content`. Status permission geyserheadfixer.status; mutating catalog/admin commands geyserheadfixer.admin (op default). Import path is configured, not arbitrary user command path. Export stays in the plugin data folder; it never modifies Geyser mappings.

Geyser extension: `/geyserheadfixer status`, `/geyserheadfixer enable-custom-content`, and `/geyserheadfixer refresh` (respects cooldown, asynchronous, no forced kicks). Status distinguishes submitted hashes, presence in the registry and published-generation verification; no promise of actual client rendering. Enable notify-ready only for generation-safe API. Default stock pending notices go exclusively to Geyser connections and explain cold restart; fork ready messages only to stale Bedrock sessions after exact pack+registry verification. Experimental stock does not notify players to rejoin during an idle rebuild, since it requires zero Bedrock peers. No automatic restart or transfer.

## Build

Using Java 25 and Gradle 9.8.1:
```powershell
gradle build --no-daemon --max-workers=2 --console=plain
```
Use --offline only when dependencies have already been cached. Paper compile target 26.3.build.278-stable, Geyser API 2.13.0-SNAPSHOT, core/extension Java 21 bytecode and Paper Java 25. Tests JUnit. Runtime dependencies shaded/relocated. No Minecraft server launches during ordinary build.

## Support boundaries

Packet-only menus invisible to Bukkit, offline player data, deep nested unopened containers, dynamic profile lookup and placed heads in existing unloaded chunks are not covered. Dynamic profile resolution is disabled/unimplemented; unresolved profiles skipped. Paper 26.3 runtime tested; other Paper/Spigot/Folia versions not promised. Official Geyser and tested fork expect Java 26.4.1, so actual Bedrock players joining a 26.3 backend need compatible ViaVersion; client render/login was not tested in the loopback-only fixture. Current packet/GUI and Bedrock notification UX remain real-client acceptance gates. No production server has been modified.

See [PLAN.md](PLAN.md), [runtime refresh research](docs/RUNTIME-REFRESH-RESEARCH.md), and [validation](docs/VALIDATION.md) for detailed mechanism, source pins, tests and limitations. StockLab is an isolated research artifact whose reflection is not part of the supported Paper/Geyser extension.
