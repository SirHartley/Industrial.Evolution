# Settings

How IE reads player settings and config files: LunaLib settings, `settings.json` keys, and the whitelist and blacklist CSVs. Read it before adding, renaming or reading a setting. The settings each feature uses are listed in that feature's doc; this guide owns the mechanism, not the values. The decisions behind the current model are in [SETTINGS_REWORK.md](SETTINGS_REWORK.md).

Checked against Starsector 0.98a-RC8 and LunaLib 2.0.1.

## Overview

Player settings live in `data/config/LunaSettings.csv`. `indevo.config.PlayerSettings` caches them; callers read them through the `indevo.config.Setting` constants. Static config (whitelists, production amounts, sprite keys, rule command packages) lives in `data/config/settings.json` and `data/config/indEvo/*.csv`. Caching is covered under [Reading a setting](#reading-a-setting) and [Whitelists](#whitelists).

## Files

| File | Owner / role |
|---|---|
| `indevo/config/Setting.java` | One constant per LunaLib field (172): `id`, `type` (`BOOLEAN`, `INT`, `DOUBLE`, `RADIO`), `fallback`, `min`, `max`, `block`, `apply` (`LIVE`, `NEW_GAME`), `choices`; `Choice` (a radio option); `sanitize`, `byId`, reads `enabled()`, `value()`, `intValue()`, `choice()` |
| `indevo/config/PlayerSettings.java` | Cache: `install`, `reload`, LunaLib listener, write back, `set`, `applyCampaignSettings` |
| `data/config/LunaSettings.csv` | LunaLib fields: id, label, type, default, help text (`fieldDescription`), bounds, tab |
| `indevo/tools/SettingsChecks.java` | Build gate checks of the CSV against `Setting` ([Settings checks](#settings-checks)); never shipped |
| `data/config/LunaSettingsConfig.json` | LunaLib mod entry: settings menu icon `graphics/icons/IndEvo.png` |
| `data/config/settings.json` | Non-player config, sprite keys, `ruleCommandPackages`, `designTypeColors`, combat `plugins` |
| `data/config/indEvo/*.csv` | Whitelists and blacklists, one `id` column each; `shuttle_traffic.csv` is a data table owned by [Shuttle traffic](SHUTTLE_TRAFFIC.md) |
| `indevo/utils/helper/MiscIE.java:509` | `getCSVSetFromMemory(path)`: loads and caches a whitelist |
| `indevo/ids/Ids.java` | Whitelist path constants (`EMBASSY_LIST` and so on) read from `settings.json` at class init |

## LunaLib settings

| Tab | Fields | Content |
|---|---|---|
| Quick Settings | 13 | Content: the content switches `IndEvo_block_industries`, `IndEvo_block_consumables`, `IndEvo_Enable_Derelicts`, `IndEvo_Enable_Artillery`, `IndEvo_Enable_minefields`, `IndEvo_meteor_enabled`, `IndEvo_pets`; General: commerce balance changes, ship picker rows, shuttle traffic, shuttle trail opacity |
| Exploration & Items | 18 | Salvage specials, derelict stations and their amount, automated shipyard amount, relic components, `IndEvo_consumables_*`, `IndEvo_petLineDays`, `IndEvo_petMotion`, `IndEvo_petBarks`, `IndEvo_petLongevityCycles` |
| Fog & Meteors | 23 | Fog: `IndEvo_fog_weather` (radio: off or a fidelity), `IndEvo_fog_sensorContacts`, `IndEvo_fog_widescreen`, `IndEvo_fog_stableNoise`; Meteor Swarms: `IndEvo_meteor_*` spawn chance and tuning, rogue asteroid chance |
| Minefields | 10 | `IndEvo_Minefield_*` |
| Artillery | 32 | `IndEvo_Artillery_*` spawn chance and tuning, watchtower, vision type weights, lighthouse beams, drone net, fleet detection lights |
| Industries | 26 | One enable toggle per industry (`IndEvo_AdManuf`, `IndEvo_embassy`, ...), governance, world wonders |
| Production | 21 | Variable industries, supercomputer, salvage yards, engineering hub, restoration docks |
| Derelict Industries | 19 | Derelict industry tuning |
| Colony Services | 32 | Academy, museum, courier port, privateer base |

LunaLib orders tabs by their first row in the CSV and skips rows with an empty `fieldID` (blank spacer rows). Content switches stay in Quick Settings, except `IndEvo_fog_weather`, whose radio also sets the fog fidelity and lives in Fog & Meteors; a block constant's row must be there.

Field counts include `Header` and `Text` rows. Every `Setting` constant has a LunaLib row; the rows without a constant are headers and text.

### Reading a setting

```java
if (!Setting.EMBASSY.enabled()) return;
```

- `enabled()` for `BOOLEAN`, `value()` (float) for `DOUBLE`, `intValue()` for `INT`, `choice()` for `RADIO`. A `RADIO` constant takes the default constant of an enum that implements `Setting.Choice` (`FOG_WEATHER`, `FogMode.DEFAULT`): the enum's constants in declaration order are the options, `label()` is the text LunaLib shows and stores, and `choice()` returns the constant whose label is stored. `enabled()` returns false while the setting's `block` parent is off and leaves the stored value alone, so switching the block back on restores the player's choices. One level only. Blocks: `BLOCK_INDUSTRIES` over the 19 industry toggles, `BLOCK_CONSUMABLES` over the three consumable toggles, `ENABLE_DERELICTS` over `ENABLE_DERELICT_STATIONS`. A block constant is declared before its children (enum forward references do not compile). `intValue()` on a `DOUBLE` truncates. `Setting.byId(id)` throws `IllegalArgumentException` for an unknown id. `Setting.find(id)` returns null instead.
- `PlayerSettings.install()` runs first in `ModPlugin.onApplicationLoad` and `onGameLoad`: it adds the listener once (`hasSettingsListenerOfClass`) and reloads. `onNewGame` reloads too: LunaLib calls no listener for a Save in the new game settings panel (`LunaSettingsUIModsPanel`, `if (!this.newGame)`), but stores it in `LunaSettingsLoader.getSettings()`.
- `reload()` reads every field through the public `LunaSettings` getters (`getBoolean`, `getDouble` for `INT` and `DOUBLE`, `getString` for `RADIO`; they load LunaLib lazily), runs `Setting.sanitize` on it (missing or wrong type gives the CSV default, numbers clamp to `min`/`max`, `INT` rounds, a `RADIO` text that is not one of the labels gives the default) and applies the pair rule. Changed values go back through `LunaSettingsLoader.getSettings().get("IndEvo")` and `save()`; the public API has no setter, so only the write back uses LunaLib internals. `set(setting, value)` is the same write for a setting the mod switches itself (`IndEvo_petTour` when the tour ends): sanitize, update the cache, save when LunaLib holds IndEvo data; the LunaLib menu shows the new value. Pair rule (`PlayerSettings.PAIRS`): a max below its min is raised to the min, for artillery delay between shots, cooldown and range, meteor intensity, distance from sun and angle, and museum additional credits. With no LunaLib data (`getBoolean` for `IndEvo_CommerceBalanceChanges` returns null) it logs an error and uses the defaults. In dev mode it logs `Reloaded IndEvo settings`.
- The listener reloads on every Save in the LunaLib menu, in the campaign and on the title screen, so a value read at use time applies on the next read. In the campaign (`GameState.CAMPAIGN`) it then runs `PlayerSettings.applyCampaignSettings()`, which applies settings that change campaign state: the pet ability follows `IndEvo_pets` ([PETS](../industries/PETS.md#registration-and-lifecycle)). On the title screen it skips that, because `Global.getSector()` still holds the previous game; `ModPlugin.onGameLoad` calls it for the loaded game. Add a new side effect there, not in `onGameLoad`. LunaLib logs listener exceptions at debug level only, so `settingsChanged` logs them with `log.error`. A dev mode F8 reload runs no listener (`onDevModeF8Reload`); the cache catches up on the next hook or Save.
- Code reads a setting at use time and never copies it into a static field (`grep -rnE 'static .*= *Setting\.' jars/src` finds none). A read is an `EnumMap` lookup, so per frame reads are fine. Objects stored in the save that copy a value at creation keep it; the feature doc says which.
- Industry toggles are read in each industry's `isAvailableToBuild()` and `showWhenUnavailable()` (example: `indevo/industries/embassy/industry/Embassy.java:96`, `:106`). A disabled industry stays on markets that already have it.

### Adding a setting

1. Add the row to `LunaSettings.csv` in the right tab, with `defaultValue`, `minValue`, `maxValue` and the help text in `fieldDescription`. Keep help text short: describe the effect and units, then any important limit or application timing. Explain multiplier direction only when unclear. Keep `Default <value>.` (`on` or `off` for a `Boolean`) for the settings checks; a `Radio` row ends with `Default: <label>.` and lists the labels in `secondaryValue`, comma separated, in the enum's order (LunaLib splits at commas and trims). Leave implementation details out of the menu. Every `Int` and `Double` row needs both bounds as plain numbers: LunaLib uses 0 and 100 for an empty bound and clamps typed values to it.
2. Add the `Setting` constant with the same `fieldID` (prefix `IndEvo_`), type, default and bounds as the row. A setting read only during world generation gets `Apply.NEW_GAME` and its help text ends with "Needs a new game.". A switch that also stops world generation placement stays `LIVE` and its help text says which part needs a new game ("Placement needs a new game.", "NPC placement needs a new game.").
3. Read it through the constant. Do not call `LunaSettings` or `Global.getSettings()` directly for a LunaLib field.
4. Add the key to the feature doc's Data and ids table.
5. Run the compile gate; [Settings checks](#settings-checks) must pass.

### Settings checks

`ReleaseBuild compile` and `build` run `SettingsChecks.run` after compiling ([RELEASE.md](../RELEASE.md#builder-compile-and-build)). It collects every problem and fails the build with the list. Standalone: the IntelliJ run configuration `SettingsChecks`, or from the repository root `java -cp "<compiled classes>:lib/*" indevo.tools.SettingsChecks`. It refuses to run inside the game (`Global.getSector()` or `getSettings()` set). It does not start LunaLib and does not check the rendered menu.

- CSV: UTF-8 without BOM, no curly quotes, the nine column header, nine cells per record, no stray quote. A record with an empty `fieldID` must be fully empty (LunaLib skips it, `LunaSettingsLoader`). Ids are unique and start with `IndEvo_`.
- Tabs: every row is in one of the nine tabs and their first rows appear in the [table](#lunalib-settings) order.
- Text: Headers have a title in `defaultValue`. `fieldName`, `fieldDescription` and Text `defaultValue` are not blank and survive `String.format` with no arguments (LunaLib shows them with `addPara`, so `%` is written `%%`). `fieldDescription` and Text rows keep the `[` before `]` order of LunaLib's highlight loop (`LunaSettingsUISettingsPanel`), which throws otherwise.
- Constants: a row for every `Setting` and a constant for every `Boolean`, `Int`, `Double` and `Radio` row, with the same type and default (Booleans as `Boolean.parseBoolean` reads them). A `Radio` row's `secondaryValue` options equal the constant's labels, which are unique, and only a `RADIO` has choices. Numbers have plain number bounds equal to `min` and `max` and a default inside them. Help text has the sentence "Needs a new game." exactly when `apply` is `NEW_GAME`, and a `Default <value>.` sentence (`Default: <label>.` for a radio) that matches the default.
- Blocks: a block is a `BOOLEAN` with no block of its own, and its row is in Quick Settings.
- Logic: `sanitize` keeps the default and replaces a missing value, a wrong type, NaN and infinity with it; numbers clamp, `INT` rounds, a `RADIO` keeps each of its labels. `applyPairRule` leaves the defaults alone and, for every `X_MIN_Y` constant with an `X_MAX_Y`, raises an inverted max to the min, so a new name pair must go into `PlayerSettings.PAIRS`.
- Source: no `LunaSettings` or `LunaSettingsLoader` outside `indevo/config` (and `indevo/tools`).

## settings.json

| Key group | Use | Reader |
|---|---|---|
| `adminSalaryTier1` to `10` | Vanilla override, marked "do not touch"; one key per possible admin tier, up to the bound of `IndEvo_adminMaxSkills` ([Academy](../industries/ACADEMY.md#admin-training)) | Vanilla |
| `IndEvo_*List` | Paths of the whitelist CSVs | `Ids` |
| `oldstory_csv_path` | Survey story CSV path | [Survey stories](../exploration/SURVEY_STORIES.md) |
| `IndEvo_ToggleMagicRandomSelector` | Debug switch for hull forge random picks | `indevo/industries/derelicts/industry/HullForge.java:279` |
| `ruleCommandPackages` | Packages the rules engine searches for IE rule commands | [Rule commands](../dialogue/RULE_COMMANDS.md) |
| `plugins` | Every frame combat plugins created for every battle (`IndEvo_plasmaFireCombat`) | Vanilla, see [Artillery](../industries/ARTILLERY.md#plasma-fire) |
| `designTypeColors` | Colors for IE design types (Experimental, Consumable, Cryochamber) | Vanilla |
| `graphics` | Sprite keys under `IndEvo` and feature categories | Callers via `Global.getSettings().getSprite(category, key)` |

## Whitelists

| `Ids` constant | `settings.json` key | File | Feature |
|---|---|---|---|
| `EMBASSY_LIST` | `IndEvo_embassyList` | `embassy_whitelist.csv` | [Embassy](../industries/EMBASSY.md) |
| `REVERSE_LIST` | `IndEvo_reverseList` | `reverse_engineering_whitelist.csv` | [Engineering hub](../industries/ENGINEERING_HUB.md) |
| `PRINT_LIST` | `IndEvo_printList` | `printing_whitelist.csv` | [Derelicts](../industries/DERELICTS.md) |
| `SHIPPING_LIST` | `IndEvo_shipingList` | `shipping_submarkets_whitelist.csv` | [Courier port](../industries/COURIER_PORT.md) |
| `ORDER_LIST` | `IndEvo_custOrderList` | `custom_order_blacklist.csv` | Custom orders |
| `BUREAU_LIST` | `IndEvo_buerauList` | `bureau_industry_whitelist.csv` | [Small industries](../industries/SMALL_INDUSTRIES.md) |
| `RUIND_LIST` | `IndEvo_ruindList` | `ruins_industry_whitelist.csv` | [Derelicts](../industries/DERELICTS.md) |
| `CLOUD_LIST` | `IndEvo_cloudList` | `graphics/clouds/clouds.csv` | Cloud painter |
| `LAB_LIST` | `IndEvo_labList` | `lab_commodity_whitelist.csv` | [Derelicts](../industries/DERELICTS.md) |
| `TREE_LIST` | `IndEvo_treeList` | `world_tree_whitelist.csv` | [World wonder](../industries/WORLD_WONDER.md) |
| `RURAL_LIST` | `IndEvo_ruralList` | `rural_polity_blacklist.csv` | [Changeling](../industries/CHANGELING.md) |
| `ARCOLOGIES_LIST` | `IndEvo_arcologiesList` | `hidden_arcologies_blacklist.csv` | [Changeling](../industries/CHANGELING.md) |
| `ARCOLOGIES_COND_LIST` | `IndEvo_arcologiesCondList` | `hidden_arcologies_supressed_whitelist.csv` | [Changeling](../industries/CHANGELING.md) |
| `ACADEMY_SKILL_LIST` | `IndEvo_academySkillList` | `academy_admin_skill_whitelist.csv` | [Academy](../industries/ACADEMY.md) |
| `RIFT_BLOCKED_SYSTEMS_LIST` | `IndEvo_riftBlockedSystemsList` | `rift_blocked_systems.csv` | [Derelicts](../industries/DERELICTS.md) |
| `RIFT_BLOCKING_ENTITIES_LIST` | `IndEvo_riftBlockingEntitiesList` | `rift_blocking_entities.csv` | [Derelicts](../industries/DERELICTS.md) |

The feature column is the main consumer; the feature doc is the owner of how the list is applied.

- `MiscIE.getCSVSetFromMemory(path)` reads the file with `getMergedSpreadsheetDataForMod("id", path, "IndEvo")`, so other mods can add rows by shipping a CSV at the same path. The set is cached in `SessionTransientMemory` under `"$" + path`.
- `ModPlugin.loadTransientMemory()` loads every list on game load, together with `getVayraBossShips()`, `getPrismBossShips()` ([Compatibility](COMPATIBILITY.md)) and the VPC tables (`VPCCommodityRepo.getAll()`, [Installables](../items/INSTALLABLES.md#vpcs)).
- Read a list only through `getCSVSetFromMemory`; never parse the CSV again in a feature.

## Contracts

- LunaLib field ids have no `settings.json` value. Do not add one: `PlayerSettings` never reads it.
- `Ids` reads the whitelist paths from `settings.json` in static initializers, so `Ids` must not be loaded before settings are available (any time after application load is fine).

## Maintenance

Update this guide when the settings reader, the LunaLib tabs, a `settings.json` key group or a whitelist changes. Individual setting values and their meaning belong in the feature doc. Follow [CLAUDE.md](../../CLAUDE.md#documentation-upkeep).
