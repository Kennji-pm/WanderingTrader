<div align="center">

# WanderingTrader

**Custom wandering traders for Paper 1.21+ servers.**

Configure trader templates, offer pools, spawn schedules, particle effects, and player radar tracking.
Templates, live instances, stock counters, and trade history are stored in SQLite through HikariCP, with optional economy, points, and placeholder integrations.

[![Platform](https://img.shields.io/badge/platform-Paper-2B9AF3?style=flat-square)](#requirements)
[![Minecraft](https://img.shields.io/badge/minecraft-1.21%2B-4C9A2A?style=flat-square)](#requirements)
[![Java](https://img.shields.io/badge/java-21%2B-orange?style=flat-square&logo=openjdk&logoColor=white)](#requirements)
[![Version](https://img.shields.io/badge/version-1.0.0-blue?style=flat-square)](#building)

[Features](#features) · [Requirements](#requirements) · [Installation](#installation) · [Commands](#commands) · [Permissions](#permissions) · [Configuration](#configuration) · [PlaceholderAPI](#placeholderapi) · [Building](#building)

</div>

WanderingTrader is a standalone Paper 1.21+ plugin for custom wandering trader NPCs. Templates and offers can be defined in YAML presets or edited in-game through chest GUIs, with SQLite persistence and configurable MiniMessage text.

## Features

| Area | Details |
|:-----|:--------|
| Trader templates | Configurable display name, rarity tier, trade mode (`CUSTOM_GUI`, `VANILLA_MERCHANT`, `HYBRID`), offer pool (`FIXED`, `RANDOM_WEIGHTED`), limits, lifetime, and restock interval |
| Spawning & waves | Per-template random spawning, `INTERVAL` and `WAVE` schedules in `schedules.yml`, biome weights, time-of-day and weather filters, Y-level bounds, and safe-location search |
| AI & entities | Four behavior profiles (`WANDER_ANCHORED`, `PATROL_WAYPOINTS`, `STATIONARY_LOOK`, `FREE_ROAM`) using Paper's `Pathfinder` and `Mob#lookAt`, optional escort llamas, and non-invulnerable NPCs with death and chunk-unload cleanup |
| Trading & pricing | Item ingredients, currency and points pricing, per-offer cooldowns, global and per-player trade limits, dynamic demand pricing, purchase console commands, and trade history |
| Visuals & radar | `TextDisplay` holograms, equation-driven particle/sound timelines in `effects/*.yml`, per-player `END_ROD` radar trails, action bar updates, optional scoreboard HUD, and entity glow |
| Menus | 11 GUIs covering the player directory, shop, trade confirmation, admin hub, template list/editor, offer list/detail, live instances monitor, schedule editor, and YAML preset importer |
| Storage | SQLite (`plugins/WanderingTrader/wanderingtrader.db`) via HikariCP with asynchronous repository operations |
| Integrations | Vault, ExcellentEconomy, PlayerPoints, PlaceholderAPI, and `WanderingTraderAPI` registered on Bukkit `ServicesManager` |

## Requirements

| Component | Requirement |
|:----------|:------------|
| Server | Paper **1.21 or newer** |
| Java | **21 or newer** |
| Database | SQLite (embedded, stored in `plugins/WanderingTrader/wanderingtrader.db`) |
| Network | Internet access on first startup so the server can resolve `HikariCP` and `sqlite-jdbc` declared in `plugin.yml` |
| Optional | Vault, ExcellentEconomy, PlayerPoints, or PlaceholderAPI |

### Optional plugins

| Plugin | Integration |
|:-------|:------------|
| Vault | Currency charges through the active Vault economy provider |
| ExcellentEconomy | Currency charges using the configured currency ID |
| PlayerPoints | Points charges on offers with `cost-points` |
| PlaceholderAPI | Registers the `wanderingtrader` placeholder expansion |

## Installation

1. Build `target/WanderingTrader-1.0.0.jar` from source (or download a release jar).
2. Place the jar in the server's `plugins/` directory.
3. Start the server and wait for Paper to resolve the runtime libraries (`com.zaxxer:HikariCP:6.2.1` and `org.xerial:sqlite-jdbc:3.47.1.0`).
4. Edit `plugins/WanderingTrader/config.yml`, `messages.yml`, `gui.yml`, and `schedules.yml` as needed.
5. Add or customize trader presets in `plugins/WanderingTrader/traders/` and effect definitions in `plugins/WanderingTrader/effects/`.
6. Run `/wt reload` to reload configuration, messages, GUIs, schedules, and particle effects.

## Commands

The main command is `/wanderingtrader`, with aliases `/wt` and `/trader`.

### Player commands

| Command | Aliases | Description | Permission |
|:--------|:--------|:------------|:-----------|
| `/wt help` | `/wt ?` | Show available commands | `wanderingtrader.use` |
| `/wt browse` | `/wt listlive`, `/wt traders` | Open the active traders directory GUI | `wanderingtrader.browse` |
| `/wt radar [id\|off]` | — | Toggle radar tracking to the nearest or specified trader | `wanderingtrader.radar` |
| `/wt history [page]` | — | View personal trade history | `wanderingtrader.history` |

### Admin commands

| Command | Description | Permission |
|:--------|:------------|:-----------|
| `/wt admin` | Open the Admin Studio GUI | `wanderingtrader.admin` |
| `/wt create <slug> [name]` | Create a new trader template | `wanderingtrader.create` |
| `/wt edit [template]` | Open the template list or template editor GUI | `wanderingtrader.edit` |
| `/wt offers <template>` | Open the offer list GUI for a template | `wanderingtrader.edit` |
| `/wt rename <template> <name>` | Update a template's display name | `wanderingtrader.edit` |
| `/wt delete <template>` | Delete a template and its live entities | `wanderingtrader.remove` |
| `/wt list` | List all configured templates | `wanderingtrader.edit` |
| `/wt info <template>` | Display template details and limits | `wanderingtrader.edit` |
| `/wt waypoint <add\|clear\|list> <template>` | Manage patrol waypoints for a template | `wanderingtrader.edit` |
| `/wt usage <template> [player]` | Inspect global and per-player trade counters | `wanderingtrader.usage` |
| `/wt resetusage <template> [global\|player\|all]` | Reset trade usage counters | `wanderingtrader.usage` |
| `/wt import <file> [--overwrite]` | Import a YAML preset from `traders/` into SQLite | `wanderingtrader.importexport` |
| `/wt export <template> [file]` | Export a template to `traders/<file>.yml` | `wanderingtrader.importexport` |
| `/wt spawn <template> [world x y z]` | Spawn a trader at a location or near you | `wanderingtrader.spawn` |
| `/wt wave <schedule\|template>` | Trigger a spawn wave | `wanderingtrader.schedule` |
| `/wt restock <entity\|all>` | Restock active trader instances | `wanderingtrader.restock` |
| `/wt despawn <entity\|all>` | Despawn active trader instances | `wanderingtrader.remove` |
| `/wt tp [entity]` | Open the live instances GUI or teleport to an entity | `wanderingtrader.teleport` |
| `/wt reload` | Reload config, messages, GUIs, schedules, and effects | `wanderingtrader.reload` |
| `/wt health` | Show runtime diagnostics (templates, instances, schedules, economy) | `wanderingtrader.admin` |

## Permissions

| Permission | Default | Description |
|:-----------|:-------:|:------------|
| `wanderingtrader.use` | `true` | Access base `/wt` command |
| `wanderingtrader.trade` | `true` | Trade with custom wandering traders |
| `wanderingtrader.browse` | `true` | Open the active traders directory |
| `wanderingtrader.radar` | `true` | Use the radar tracker |
| `wanderingtrader.history` | `true` | View personal trade history |
| `wanderingtrader.create` | `op` | Create trader templates |
| `wanderingtrader.spawn` | `op` | Spawn wandering traders |
| `wanderingtrader.edit` | `op` | Edit templates, offers, and waypoints |
| `wanderingtrader.remove` | `op` | Delete templates and despawn instances |
| `wanderingtrader.teleport` | `op` | Teleport to active traders |
| `wanderingtrader.usage` | `op` | View and reset usage counters |
| `wanderingtrader.schedule` | `op` | Manage spawn schedules and trigger waves |
| `wanderingtrader.restock` | `op` | Restock active traders |
| `wanderingtrader.importexport` | `op` | Import and export YAML presets |
| `wanderingtrader.reload` | `op` | Reload plugin configuration |
| `wanderingtrader.admin` | `op` | Grants all player and admin permissions above |
| `wanderingtrader.*` | `op` | Wildcard permission granting `wanderingtrader.admin` and all child nodes |

## Configuration

All user-facing text, GUI layouts, schedules, trader presets, and particle effects are stored under `plugins/WanderingTrader/`:

| File | Purpose |
|:-----|:--------|
| `config.yml` | NPC defaults, safe-spawn rules, biome weights, random spawn, lifetime, trade defaults, economy, visuals, AI, radar, and performance settings |
| `messages.yml` | MiniMessage-formatted command output, trade feedback, spawn broadcasts, radar action bar/scoreboard, and placeholder fallbacks |
| `gui.yml` | Titles, sizes, slots, materials, names, and lore for all 11 GUIs |
| `schedules.yml` | Scheduled `INTERVAL` and `WAVE` definitions (`alchemist_cycle`, `astral_evening_wave` included as disabled examples) |
| `traders/*.yml` | Bundled trader presets (`traveling_alchemist.yml`, `astral_collector.yml`) |
| `effects/*.yml` | Particle and sound effect timelines (`trader_arrival.yml`, `trader_aura.yml`, `trader_trade_burst.yml`, `trader_departure.yml`) |

## PlaceholderAPI

When PlaceholderAPI is installed, WanderingTrader registers the `wanderingtrader` expansion:

| Placeholder | Description |
|:------------|:------------|
| `%wanderingtrader_active_count%` | Total active trader instances across all worlds |
| `%wanderingtrader_active_world%` | Active trader instances in the player's current world |
| `%wanderingtrader_active_world_<world>%` | Active trader instances in the specified world |
| `%wanderingtrader_nearest_name%` | Plain display name of the nearest trader in the player's world, or `placeholder.none` |
| `%wanderingtrader_nearest_distance%` | Distance in blocks to the nearest trader, or `-1` |
| `%wanderingtrader_nearest_coords%` | `x, y, z` coordinates of the nearest trader, or empty string |
| `%wanderingtrader_next_wave%` | Countdown until the next scheduled spawn wave |
| `%wanderingtrader_radar_target%` | Plain display name of the player's tracked radar target, or `placeholder.none` |
| `%wanderingtrader_template_stock_<slug>%` | Remaining global trades for a template, or `placeholder.infinite` if unlimited |
| `%wanderingtrader_player_trades%` | Total trades completed by the player |
| `%wanderingtrader_player_total_trades%` | Alias for `%wanderingtrader_player_trades%` |
| `%wanderingtrader_player_trades_<slug>%` | Trades completed by the player for a specific template |

## Building

The project uses Maven and targets Java 21.

```bash
mvn clean package
```

The thin plugin jar is written to `target/WanderingTrader-1.0.0.jar`. Runtime libraries (`HikariCP` and `sqlite-jdbc`) are declared in `plugin.yml` and resolved by Paper on first startup, with versions injected from `pom.xml` during Maven resource filtering.

### Project layout

```text
NightfallWanderingTrader/
├── pom.xml
├── README.md
└── src/
    ├── main/
    │   ├── java/org/kennji/wanderingtrader/
    │   │   ├── WanderingTraderPlugin.java
    │   │   ├── api/
    │   │   ├── command/
    │   │   ├── config/
    │   │   ├── database/
    │   │   ├── economy/
    │   │   ├── gui/
    │   │   ├── integration/
    │   │   ├── listener/
    │   │   ├── model/
    │   │   ├── service/
    │   │   └── util/
    │   └── resources/
    │       ├── config.yml
    │       ├── gui.yml
    │       ├── messages.yml
    │       ├── plugin.yml
    │       ├── schedules.yml
    │       ├── effects/
    │       └── traders/
    └── test/
        └── java/org/kennji/wanderingtrader/
```
