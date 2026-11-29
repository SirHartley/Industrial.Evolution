# Submarkets

IE's submarket framework in `indevo/submarkets/`: the submarket rows, the shared plugin implementations, and how industries add and remove their submarkets. Read it before adding a submarket or changing what happens to its cargo on removal. Feature specific behaviour (what a ship in the dock does, what the Requisitions Centre stocks and why) lives in the feature docs linked below.

Checked against Starsector 0.98a-RC8 and IE `cbdc2e1`; the add and remove flow against `dev` at `9d4f033`. Recheck engine facts after a game update.

## Overview

Each IE submarket is a row in `data/campaign/submarkets.csv` with a plugin class. `IndustrySubmarkets` owns adding and removing them: the owning industry calls `ensure` from `advance()` and `release` from `notifyBeingRemoved`. Removal moves storage cargo to colony storage and drops the submarket in the same call; no sector scripts are involved.

## Files

| File | Owner / role |
|---|---|
| `indevo/submarkets/IndustrySubmarkets.java` | Owner of add and remove: owner table, `ensure`, `release`, `remove`, `removeOrphans` |
| `indevo/submarkets/BaseRemovableStorageSubmarketPlugin.java` | `StoragePlugin` that starts unlocked (`setPlayerPaidToUnlock(true)`); base of the museum and warehouse plugins |
| `indevo/submarkets/impl/RestorationDocksSubmarketPlugin.java` | `IndEvo_RepairStorage`: fleet screen only; accepts ships with removable D-mods that are not `VARIANT_UNRESTORABLE`/`HULL_UNRESTORABLE`; tooltip shows the cost prediction from `RestorationDocks`. Feature: [Small industries](../industries/SMALL_INDUSTRIES.md) |
| `indevo/submarkets/impl/RequisitionsCenterSubmarketPlugin.java` | `IndEvo_ReqCenterMarket`: open weapons market, buy only, 35000 credit unlock on non player markets, stock by faction standing, ambassador and AI core. Feature: [Small industries](../industries/SMALL_INDUSTRIES.md), [Embassy](../industries/EMBASSY.md) |
| `indevo/submarkets/impl/DeconstructorSubmarketPlugin.java` | `IndEvo_DeconstStorage`: fleet screen only; ship whitelist from `Ids.PRINT_LIST`, blacklist prism and Vayra boss ships. Feature: [Derelicts](../industries/DERELICTS.md) |
| `indevo/submarkets/impl/ReverseEngineeringSubmarketPlugin.java` | `IndEvo_EngStorage`: fleet screen only; whitelist `Ids.REVERSE_LIST` plus any hull with a `_bp` tag unless strict; blacklists `threat`/`dweller`, prism, Vayra; both lists are transient, rebuilt in `updateCargoPrePlayerInteraction` or on first use after a load; tooltip shows research progress. Feature: [Engineering Hub](../industries/ENGINEERING_HUB.md) |
| `indevo/submarkets/impl/SharedSubmarketPlugin.java` | `IndEvo_SharedStore`: cargo screen only, free transfer; an item is legal if any industry on the market implementing `SharedSubmarketUserAPI` accepts it. Users: `indevo/industries/SharedSubmarketUser.java`, [Assembler](../industries/ASSEMBLER.md) `CommodityForge` |

Feature submarkets with their plugin outside this package:

| Id | Plugin | Doc |
|---|---|---|
| `IndEvo_PetSubMarket` | `indevo/industries/petshop/submarket/PetSubMarket.java` | [Pets](../industries/PETS.md) |
| `IndEvo_MuseumStorage` | `indevo/industries/museum/submarket/MuseumSubmarketPlugin.java` (extends `BaseRemovableStorageSubmarketPlugin`) | [Museum](../industries/MUSEUM.md) |
| `IndEvo_WarehouseStorage_1` to `_5` | `indevo/industries/warehouses/submarket/WarehouseSubmarketPlugin.java` (extends `BaseRemovableStorageSubmarketPlugin`) | [Warehouses](../industries/WAREHOUSES.md) |
| `IndEvo_tempStorage` | vanilla `StoragePlugin` | Unused; row kept so a save that still holds the submarket loads |

## Data and ids

| Kind | Id / key | Where |
|---|---|---|
| Submarket | `IndEvo_RepairStorage` (`Ids.REPSTORAGE`), `IndEvo_ReqCenterMarket` (`Ids.REQMARKET`), `IndEvo_DeconstStorage` (`Ids.DECSTORAGE`), `IndEvo_EngStorage` (`Ids.ENGSTORAGE`), `IndEvo_SharedStore` (`Ids.SHAREDSTORAGE`), `IndEvo_PetSubMarket` (`Ids.PETMARKET`), `IndEvo_MuseumStorage`, `IndEvo_WarehouseStorage_1..5`, `IndEvo_tempStorage` (`Ids.TEMPSTORE`) | `data/campaign/submarkets.csv` (faction `player` for all) |
| Faction (colour only) | `indStorageColour`, `deconStorageColour`, `engHubStorageColour`, `dryDockButtonColor`, `reqSellStorageColour` | `submarket.setFaction` in each plugin's `init` |
| Whitelist | `IndEvo_printList`, `IndEvo_reverseList`, `IndEvo_custOrderList` (faction blacklist for Requisitions) | `data/config/settings.json:12` to `:15`; see [Settings](SETTINGS.md) |
| Setting | `IndEvo_DeconIgnoreWhitelists`, `IndEvo_DeconAllowNexOmega`, `IndEvo_EngHubIgnoreWhitelists`, `IndEvo_EngHubStrictWhitelist` | `data/config/LunaSettings.csv:153`, `:154`, `:138`, `:137` |
| Memory key | `$IndEvo_maxDModMemory` (read in dock tooltip) | `RestorationDocksSubmarketPlugin.java:125` |
| Hullmod | `IndEvo_auto` (`Ids.PRINTING_INDICATOR`): printed ships are refused | Decon and RE plugins |

## Registration and lifecycle

- CSV `script` column -> engine creates the plugin on `market.addSubmarket(id)`.
- Owner table (`IndustrySubmarkets.java:27-38`):

| Submarket | Owner industry | Player only | Cargo on removal |
|---|---|---|---|
| `IndEvo_RepairStorage` | `IndEvo_dryDock` | no | moved to storage |
| `IndEvo_ReqCenterMarket` | `IndEvo_ReqCenter` | no | dropped |
| `IndEvo_DeconstStorage` | `IndEvo_HullDecon` | no | moved |
| `IndEvo_EngStorage` | `IndEvo_EngHub` | no | moved |
| `IndEvo_PetSubMarket` | `IndEvo_PetStore` | no | dropped |
| `IndEvo_MuseumStorage` | `IndEvo_Museum` | yes | moved |
| `IndEvo_SharedStore` | any `SharedSubmarketUserAPI` industry | yes | moved |
| `IndEvo_WarehouseStorage_1` to `_5` | `IndEvo_Warehouse` | yes | moved |

- Add: owner `advance()` -> `IndustrySubmarkets.ensure(this, id)` (`:46`) -> `market.addSubmarket(id)` while the industry is functional; the engine skips an id already present (`obf/campaign/econ/Market.java:505`), so the per frame call is cheap. Callers: `RestorationDocks.java:74`, `RequisitionCenter.java:42`, `HullDeconstructor.java:74`, `EngineeringHub.java:79`, `SharedSubmarketUser.java:13` (shared storage for every subclass), `CommodityForge.java:77`, `PetShop.java:146` (while `IndEvo_pets` is on, `remove` otherwise), `Museum.java:128` (while player owned).
- Ownership loss: `ensure` for a player only id on a market that is no longer player owned calls `remove` instead. Museum checks ownership itself first and runs its own `notifyBeingRemoved` (parades).
- Remove: owner `notifyBeingRemoved(mode, forUpgrade)` -> `IndustrySubmarkets.release(this)` (`:55`) -> `remove` for every id the industry owns that no other industry on the market owns. The leaving industry is still in the market's list at that point (`Market.java:259-270`), so it is skipped by identity. Callers: `RestorationDocks.java:80`, `RequisitionCenter.java:48`, `SharedSubmarketUser.java:19` (decon, eng hub and shared storage), `CommodityForge.java:83`, `PetShop.java:153`, `Museum.java:420`.
- `remove(market, id)` (`:66`): for cargo keeping ids moves cargo and mothballed ships to `MiscIE.getStorage(market)` and unlocks it, then `market.removeSubmarket(id)`. Warehouses call it for their player driven removal (`Warehouses.java:159`) and drop their data only when it returns true.
- Load: `ModPlugin.onGameLoad` -> `IndustrySubmarkets.removeOrphans()` (`:75`) removes every registered submarket whose market has no owner industry.

Engine facts behind this (knowledge skill, 0.98a-RC8):

- `Market.removeIndustry` calls `notifyBeingRemoved(mode, forUpgrade)` then `unapply()`; `reapplyIndustries` calls `unapply()` then `apply()` on every industry (`obf/campaign/econ/Market.java:259-279`), and `startBuilding` calls `unapply()` (`api/impl/campaign/econ/impl/BaseIndustry.java:551`). `unapply()` is no removal signal.
- Upgrades and downgrades both go through `market.removeIndustry(getId(), null, true)` then `addIndustry(upgradeId)` (`BaseIndustry.java:559-560`). `release` runs for them too: no IE upgrade or downgrade target owns the same submarket (decon, forge and lab downgrade to `IndEvo_Ruins`, `data/campaign/industries.csv`).
- `Market.advance` runs submarket plugins first, then industries over a copy (`Market.java:433`, `:458`), so adding or removing a submarket from industry `advance` is safe.
- Industry tooltip previews never call `advance` or `notifyBeingRemoved`; the preview copy is dropped with `getIndustries().remove(this)` (`BaseIndustry.java:1291-1293`).
- `DecivTracker.decivilize` removes every industry, then every submarket including storage (`api/impl/campaign/intel/deciv/DecivTracker.java:227`, `:263`), so IE cargo moved to storage on decivilization is lost with it, as vanilla storage is.

## Flow

### Requisitions Centre stock

`updateCargoPrePlayerInteraction` (`RequisitionsCenterSubmarketPlugin.java:52`) -> clears commodities -> when `okToUpdateShipsAndWeapons()` (every 30 days): `pruneWeapons(0)` then

- gamma core or no ambassador: factions from `getActiveFactionList(0.35, player)` (standing >= 0.35, not inactive, not in `IndEvo_custOrderList`), count `5 + size - 1 + factions (+5 military, +5 alpha)`;
- ambassador present: the ambassador's faction only, `7 + size - 1 (+5, +5)`, and no weapons while its standing is below 0.35 (the tooltip says so in `RequisitionCenter.publicAddAfterDescriptionSection`).

`addWeapons` (`:166`) rolls each pick as faction (weight = standing), then tier from `TIER_ODDS` at that standing (rows at 0.35, 0.5, 0.7, 0.9, linear between, tiers above 3 count as 3), then a weapon of that tier the faction knows and that is not stocked yet this restock. An empty tier falls back to the next lower, then the next higher; with every tier empty a weapon may repeat. Weapons with `AIHints.SYSTEM` or `Tags.WEAPON_NO_SELL` never stock; the weight is the faction's `getWeaponSellFrequency`, as in vanilla `BaseSubmarketPlugin.addWeapons`, x0.25 for weapons left from the last restock (read from the cargo before the prune; empty after a save that fell on a due restock, since `writeReplace` pruned it). The first five picks are one each of PD, kinetic, missile, non kinetic (HE, energy) and strike, never large. Beta core or a market the player does not own: +0.2 standing for the odds; a beta core also never rolls tier 0. Alpha core: larger stacks (`addWeaponStack`), weapons with 10 or more across all storages weigh x0.01. Tariff 40% player owned, 60% otherwise. `writeReplace` prunes weapons before saving.

### Whitelist checks (Decon, RE)

`updateCargoPrePlayerInteraction` rebuilds `allowedShips` and `restrictedShips` from `MiscIE.getCSVSetFromMemory`, `getPrismBossShips()`, `getVayraBossShips()` (RE through its static `getAllowedHulls` / `getRestrictedHulls`, shared with the Wreck Registry) -> `isIllegalOnSubmarket(member)` returns `restricted || notAllowed || printed` (RE also `getResearchValue <= 0`). Dev mode allows everything. Ignore whitelist settings skip the lists. Decon refuses Nexerelin merc ships (`nex_mercBuff` buff) unless `IndEvo_DeconAllowNexOmega`.

## Contracts

- Every IE submarket an industry adds has a row in the owner table. `ensure` and `remove` throw for an unregistered id; `ensure` throws when the calling industry does not own the id.
- Only `IndustrySubmarkets` removes these submarkets, and only Warehouses add one directly (player driven, `Warehouses.java:151`).
- Never remove a submarket from a submarket plugin's own `advance`: the engine loops over the submarket list without a copy (`Market.java:433`), so that would throw a `ConcurrentModificationException` (inferred).
- Storage target is `MiscIE.getStorage(market)`, which falls back to RAT `rat_settlement_storage` ([Utils](UTILS.md#miscie)). The unlock is set only when that plugin is a `StoragePlugin`. No storage: `remove` logs a warning, keeps the IE submarket with its cargo and returns false.
- A shared storage user upgrading into another user would have its storage moved to colony storage and re added empty. No such upgrade exists.
- Plugins with `isFreeTransfer()` true and `isParticipatesInEconomy()` false behave as storage: no tariff, no market effect.

## Known issues and dormant code

| Item | State |
|---|---|
| Changelog_todo | "museum storage gets placed before building complete", "museum storage doesn't remove properly", "warehouse storage linking", "implement 5 more shared storage variants", "check resto dock billing for bugs", "Requisition center RAT settlement plugin" |

## Maintenance

Update this doc when a submarket row, plugin or the add/remove contract changes. What a submarket does for its feature belongs in that feature's doc. Follow [CLAUDE.md](../../CLAUDE.md#documentation-upkeep).
