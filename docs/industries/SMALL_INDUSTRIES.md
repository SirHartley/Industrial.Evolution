# Small industries

Industries that are a single class in `indevo/industries/` (Centralization Bureau, Supercomputer, Restoration Docks, Requisitions Centre), the Commerce balance patches, the shared storage base class, and one dead class. Read the index first to find the doc for any IE industry id. It does not cover the submarkets these industries add; see [Submarkets](../core/SUBMARKETS.md).

Checked against Starsector 0.98a-RC8 and IE `cbdc2e1`. Recheck engine facts after a game update.

## Industry index

Every IE row of `data/campaign/industries.csv` (plugin column, paths relative to `indevo/industries/`).

| Id | Line | Class | Doc |
|---|---|---|---|
| `IndEvo_AdManuf`, `IndEvo_AdAssem`, `IndEvo_ComForge` | 2, 5, 8 | `assembler/industry/VariableManufactory`, `VariableAssembler`, `CommodityForge` | [Assembler](ASSEMBLER.md) |
| `IndEvo_ComArray`, `IndEvo_IntArray` | 11, 16 | `relay/industry/MilitaryRelay` | [Relay](RELAY.md) |
| `IndEvo_AdInfra` | 21 | `CentralizationBureau` | this doc |
| `IndEvo_ScrapYard` | 22 | `salvageyards/industry/SalvageYards` | [Salvage Yards](SALVAGE_YARDS.md) |
| `IndEvo_SupCom` | 25 | `Supercomputer` | this doc |
| `IndEvo_embassy` | 28 | `embassy/industry/Embassy` | [Embassy](EMBASSY.md) |
| `IndEvo_senate` | 31 | `senate/industry/Senate` | [Senate](SENATE.md) |
| `IndEvo_dryDock` | 32 | `RestorationDocks` | this doc |
| `IndEvo_Academy` | 35 | `academy/industry/Academy` | [Academy](ACADEMY.md) |
| `IndEvo_ReqCenter` | 38 | `RequisitionCenter` | this doc |
| `IndEvo_EngHub` | 42 | `engineeringhub/industry/EngineeringHub` | [Engineering Hub](ENGINEERING_HUB.md) |
| `IndEvo_PrivatePort` | 45 | `courierport/industry/CourierPortV2` | [Courier Port](COURIER_PORT.md) |
| `IndEvo_pirateHaven` | 48 | `privateer/industry/PrivateerBase` | [Privateer](PRIVATEER.md) |
| `IndEvo_PetStore` | 54 | `petshop/industry/PetShop` | [Pets](PETS.md) |
| `IndEvo_Museum` | 55 | `museum/industry/Museum` | [Museum](MUSEUM.md) |
| `IndEvo_Warehouse`, `#IndEvo_Warphouse` (commented) | 58, 61 | `warehouses/industry/Warehouses` | [Warehouses](WAREHOUSES.md) |
| `IndEvo_Artillery_base`, `_mortar`, `_missile`, `_railgun` | 64, 67, 74, 81 | `artillery/industry/ArtilleryStation` | [Artillery](ARTILLERY.md) |
| `IndEvo_ChamelionIndustry`, `IndEvo_RuinedInfra` | 90, 100 | `ruinfra/industry/ChamelionIndustry`, `RuinedInfrastructure` | [Ruined Infrastructure](RUINED_INFRASTRUCTURE.md) |
| `IndEvo_HullDecon`, `IndEvo_HullForge`, `IndEvo_ResLab`, `IndEvo_RiftGen`, `IndEvo_Ruins` | 93-97 | `derelicts/industry/HullDeconstructor`, `HullForge`, `AncientLaboratory`, `RiftGenerator`, `Ruins` | [Derelicts](DERELICTS.md) |
| `IndEvo_BaseFlavourInd` and nine wonders | 105-132 | `worldwonder/industry/WorldWonder` and subclasses | [World Wonders](WORLD_WONDER.md) |

The 19 industries with a switch in the LunaLib Industries tab also follow the `IndEvo_block_industries` master switch (`Setting.BLOCK_INDUSTRIES`, [Settings](../core/SETTINGS.md#reading-a-setting)); the others (governments, Animal Center, Warehouse Complex, artillery, derelict and wonder industries) do not.

IE has no row with a vanilla id. A mod row with a vanilla id would replace the whole vanilla row, and the first sorted mod wins (skill `docs/concepts/csv-json-merging.md:24-26`); vanilla `commerce` is changed by PatchLib hooks instead (see [Commerce balance patches](#commerce-balance-patches-commerce)).

## Overview

Each industry here is one class with its CSV row and an enable setting of the same name in `data/config/LunaSettings.csv` (`IndEvo_AdInfra` :89, `IndEvo_SupCom` :91, `IndEvo_dryDock` :94, `IndEvo_ReqCenter` :96). Several add a submarket through `IndustrySubmarkets` ([Submarkets](../core/SUBMARKETS.md)). Special item effects for the Logistics Core and Simulation Engine are listed in [Installables](../items/INSTALLABLES.md); the industries read `getSpecialItem()` directly.

## Files

| File | Owner / role |
|---|---|
| `indevo/industries/CentralizationBureau.java` | `IndEvo_AdInfra`: flat supply/demand bonus to local industries duplicated in the system; nested `BureauFactor` (colony factor tooltip), nested `BureauApplyListener` (`IndustryApplyListener`, reapplies the bonus after every industry apply) |
| `indevo/industries/Supercomputer.java` | `IndEvo_SupCom`: consumes AI cores over time for a system wide income mult; nested `SuperComputerFactor` |
| `indevo/industries/RestorationDocks.java` | `IndEvo_dryDock`: monthly D-mod removal from ships in its storage; static `getBaseShipHullSpec`, `getListNonBuiltInDMods` used by other features |
| `indevo/industries/RequisitionCenter.java` | `IndEvo_ReqCenter`: adds the weapon import submarket; tooltip only, stock logic is in `RequisitionsCenterSubmarketPlugin` |
| `indevo/industries/patches/CommerceBalancePatch.java` | PatchLib hooks on vanilla `TradeCenter` for `IndEvo_CommerceBalanceChanges` |
| `indevo/industries/patches/DealmakerHolosuitePatch.java` | PatchLib redirect of the Dealmaker Holosuite income bonus for the same setting |
| `indevo/industries/SharedSubmarketUser.java`, `SharedSubmarketUserAPI.java` | Base class and interface for industries that add and filter the `IndEvo_SharedStore` submarket |
| `indevo/industries/compatibility/AotdManager.java`, `ResearchUnlockIndustry.java` | Ashes of the Domain research gate, objective lookups, research unlock stand ins. See [Compatibility](../core/COMPATIBILITY.md#ashes-of-the-domain) |

## Data and ids

| Kind | Id / key | Where |
|---|---|---|
| Industry | `IndEvo_AdInfra` (`Ids.ADINFRA`) | `industries.csv:21`, upkeep 6 |
| Industry | `IndEvo_SupCom` (`Ids.SUPCOM`) | `industries.csv:25`, upkeep 4 |
| Industry | `IndEvo_dryDock` (`Ids.REPAIRDOCKS`) | `industries.csv:32`, upkeep 5 |
| Industry | `IndEvo_ReqCenter` (`Ids.REQCENTER`) | `industries.csv:38`, upkeep 6 |
| Industry | `commerce` (`Ids.COMMERCE`) | vanilla row, plugin vanilla `TradeCenter` |
| Submarkets | `IndEvo_RepairStorage` (`Ids.REPSTORAGE`), `IndEvo_ReqCenterMarket` (`Ids.REQMARKET`), `IndEvo_SharedStore` (`Ids.SHAREDSTORAGE`) | `data/campaign/submarkets.csv:2`, `:3`, `:8` |
| List | `IndEvo_buerauList` (sic) -> `data/config/indEvo/bureau_industry_whitelist.csv` | `data/config/settings.json:16`, `Ids.BUREAU_LIST` |
| Settings | `IndEvo_alpha_core_runtime` 558, `IndEvo_beta_core_runtime` 279, `IndEvo_gamma_core_runtime` 93 (days) | `LunaSettings.csv:125-127` |
| Settings | `IndEvo_restoFee_FRIGATE` 1000, `_DESTROYER` 3000, `_CRUISER` 7000, `_CAPITAL` 10000 | `LunaSettings.csv:142-145` |
| Setting | `IndEvo_CommerceBalanceChanges` (default true) | `LunaSettings.csv:12` |
| Memory key | `$IndEvo_maxDModMemory` (map `FleetMemberAPI -> Integer`) | sector memory, `RestorationDocks` |

## Registration and lifecycle

- All via CSV plugin column.
- `BureauFactor`, `BureauApplyListener` and `SuperComputerFactor` are registered by `SpecialItemEffectsRepo.initEffectListeners()` ([Installables](../items/INSTALLABLES.md)).
- `CommerceBalancePatch` and `DealmakerHolosuitePatch` are `@Patch` classes; PatchLib finds and installs them at startup ([Patches](../ARCHITECTURE.md#patches)). Both read `IndEvo_CommerceBalanceChanges` on every call, so the setting takes effect without a restart.
- `NewGameIndustryPlacer` places Restoration Docks (`NewGameIndustryPlacer.java:77`) and the Requisitions Centre at `baetis` (`:141`) on new game; see [Utils](../core/UTILS.md).
- Supercomputer, Restoration Docks and Requisitions Centre add themselves as transient listeners in `apply()` and remove themselves in `unapply()`; `ListenerManager.addListener` dedupes the same instance (skill `obf/campaign/ListenerManager.java:29`).

## Flow

### Centralization Bureau (`IndEvo_AdInfra`)

- `getIndustryExistOnMultipleMap()`: for every whitelisted industry on this market, count same faction markets in the system that have an industry of the same family. With a special item (Logistics Core `IndEvo_log_core`) all faction markets within 12 LY count too. Family (`getFamilyId`): the id after walking `IndustrySpecAPI.getDowngrade()` while the downgrade is whitelisted, so heavy industry and orbital works count for each other, military base and high command too, patrol HQ does not. Recomputed in the bureau's `apply()` only, so a change on another market shows at this market's next reapply (economy step, every 3 days).
- `applyBonus(ind)` (player only): unmodifies `ind`, then if bureau and `ind` are functional, `ind` is whitelisted and its family is counted, every supply and demand of `ind` with a value above 0 gets `modifyFlatAlways(min(count, max))`. Max: none 0, gamma 1, beta 2, alpha 3, item `LOG_CORE_MAX_BONUS` 4.
- `applyBonus` runs for every industry on the market in the bureau's `apply()`, and from `BureauApplyListener.reportIndustryApplied` after any other industry's `apply()` on the same market. Vanilla reapplies an industry alone (`BaseIndustry.reapply()`, for example when construction finishes, skill `api/impl/campaign/econ/impl/BaseIndustry.java:554`) and some industries clear their supply when not functional (`Mining.java:38`), so without the hook the bonus was missing until the next full reapply, and missing for good on industries that rebuild their supply in every `apply()`.
- `isFunctional` needs an AI core or the item. Installing the item moves an installed AI core to storage (`:55`).
- One per system per faction (`isOnlyInstanceInSystemExcludeMarket`). AI markets get a gamma core once (`AImode`).
- Tooltip: vanilla `createTooltip`. The missing core line comes from `addRightAfterDescriptionSection`, the boosts given to other industries from `addPostSupplySection` and `addPostDemandSection` under their own headings, read from the industries' current stats (`getBoosts`), only while functional. The bureau has no supply or demand of its own, so vanilla's production and demand blocks stay empty. Without a core or item vanilla also prints "Currently under construction" below the core line, because `isFunctional` is false and vanilla shows that line for any non functional industry that is not disrupted (skill `api/impl/campaign/econ/impl/BaseIndustry.java:1095`); accepted, no hook covers it.
- Whitelist: vanilla `farming` to `highcommand`, Shadowyards `ms_*`, `loa_void_extraction`, Ashes of the Domain base and upgrade industries (`aotd_*`, `triheavy`, `hegeheavy`). Vaults of Knowledge rewires the vanilla downgrades (`farming` to `aotd_monoculture_plots`, `mining` to `aotd_extractive_operation`, `refining` to `aotd_smelting`, `lightindustry` to `aotd_light_production`, `AoTDDataInserter.setVanilaIndustriesDowngrades`), so with it each vanilla industry and its AOTD tiers form one family. Left out: AOTD megastructures, wonders, citadels, research and black site, commerce, resort, terminus, maglev and Seats of Power buildings.

### Supercomputer (`IndEvo_SupCom`)

- Extends `SharedSubmarketUser`; only AI core commodities are legal in the shared storage (`Supercomputer.java:612`).
- `onNewDay` (`:317`): `getNextCore` moves the installed core into `lastApplied`; after `getCoreUseTimes(core)` days (runtime setting times `runtimeMult`; a modded core runs as long as a gamma core) it takes the next core from the shared storage (same type first, then gamma, beta, alpha). Warning 30 days before, message when empty. AI markets get a fresh gamma core.
- `getCurrentIncrease()`: very cold 0.20, cold 0.15, else 0.05; x1.2 with alpha; +0.1 (`SIMULATOR_BASE_INCREASE`) with the Simulation Engine.
- `modifyAllMarketIncome()` (`:164`), keyed by `getModId()`, which `unapply()` also clears on every market in the system: sums all supercomputers in the system plus the distance scaled bonus of the nearest Simulation Engine supercomputer in another system within 12 LY; one source gives `1 + sum`, several give `1 + sum * 0.88^n`; applied as `getIncomeMult().modifyMult` on every same faction market in the system.
- Last economy tick of the month: beta core books random credits as "Computing income" on the monthly report ([BillingHelper](../core/UTILS.md#billinghelper)); with `IndEvo_ResLab` on the market a cold (5%) or very cold (10%) planet may dump a random AI core into storage (x1.5 with beta).
- AI cores: gamma upkeep x0.9, beta upkeep x0.8 plus credits, alpha x1.2 income.
- Build: not on hot or very hot planets, stations, gas giants. Pather interest +6.
- `getDistanceIncomeMult` and `getNearestSupCom` are also read by `ResourceCondition` ([Economy](../core/ECONOMY.md)).

### Restoration Docks (`IndEvo_dryDock`)

- `advance` adds `IndEvo_RepairStorage`; demand `IndEvo_parts` `min(eligible ships, 4)`.
- `reportEconomyTick` on the last tick of the month (`RestorationDocks.java:108`, before month end because of the report) -> `removeDMods()`.
- `removeDMods`: budget = market size (+3 alpha). Per step: pick a ship (beta: fewest D-mods; else random), remove one random non built in D-mod, add `getSingleDModRepairCost` to the ship's total. Gamma: one D-mod per ship. A clean ship is restored to its base hull (`getBaseShipHullSpec`).
- Cost per D-mod = `(baseValue / 2) * 1.2^(maxD + 1) / maxD * aiCoreBonusMult * partsPriceMult` (`:306`, also the RAT Restoration Bay), where `partsPriceMult` is the Survival mode price factor of Domain grade parts (`ExtModeHelper.commodityPriceMult(Commodities.PARTS)`, `ext_partsPriceMult`, 1 in normal mode) so the Docks keep their normal mode price relation to buying parts, and `maxD` is the highest D-mod count seen for that member (`$IndEvo_maxDModMemory`). Beta mult 0.85, alpha upkeep x0.2.
- AI markets (not hostile, or pirates): the player can use the docks there; a hull size fee scaled by `1 - relation` (clamped to +-0.5) is added.
- The month's total books on the "Ship repairs" report line, the AI market fee on "Dock fees" ([BillingHelper](../core/UTILS.md#billinghelper)). Credits are only checked, not subtracted, during the loop.

### Requisitions Centre (`IndEvo_ReqCenter`)

- `advance` adds `IndEvo_ReqCenterMarket`; `unapply` queues its removal. Stock, the standing based tier odds and AI core effects live in `RequisitionsCenterSubmarketPlugin` ([Submarkets](../core/SUBMARKETS.md)), which calls `publicAddAfterDescriptionSection` for its tooltip. The tooltip's amount bands (0.35, 0.5, 0.7) are `RequisitionCenter` constants.
- With an [Embassy](EMBASSY.md) ambassador the centre sources from the aligned faction only, and nothing while that standing is below 0.35; gamma core ignores the ambassador.
- The Weapon Imports section ends with "Better standing makes rare weapons more likely." (`RARE_ODDS_LINE`) under the sourcing table or the ambassador line, only while something is sourced.

### Commerce balance patches (`commerce`)

Vanilla `TradeCenter` runs unchanged with `IndEvo_CommerceBalanceChanges` off. With it on (`CommerceBalancePatch.java`, `DealmakerHolosuitePatch.java`):

| Hook | Vanilla target | Change |
|---|---|---|
| `@After` | `TradeCenter.isAvailableToBuild` | false when the faction already has a `commerce` in the system (`MiscIE.isOnlyInstanceInSystemExcludeMarket`) |
| `@After` | `TradeCenter.getUnavailableReason` | "Can only have one in the star system" for the same case |
| `@After` | `TradeCenter.addRightAfterDescriptionSection` | adds that line in the build dialog |
| `@Before` | `TradeCenter.applyAlphaCoreModifiers` | player markets: tariff x0.75 under `getModId(1)` instead of income +25%, skips vanilla; does nothing if an earlier patch already skipped it |
| `@After` | `TradeCenter.applyNoAICoreModifiers` | removes that tariff mod; runs with the setting off too |
| `@Before` | `TradeCenter.addAlphaCoreDescription` | player markets: tariff text instead of income, skips vanilla; does nothing if an earlier patch already skipped it |
| `@RedirectFieldRead` | `TradeCenter.IMPROVE_BONUS` reads in `TradeCenter` | 10 instead of 25 |
| `@RedirectFieldRead` | `ItemEffectsRepo.DEALMAKER_INCOME_PERCENT_BONUS` reads in `BaseInstallableItemEffect` subclasses | 25 instead of 50 |

### SharedSubmarketUser

`advance()` keeps `IndEvo_SharedStore` through `IndustrySubmarkets.ensure` and `notifyBeingRemoved()` calls `IndustrySubmarkets.release` (`SharedSubmarketUser.java:13`, `:19`); subclasses that override either call super. The storage is player only and is released when the last user leaves. `SharedSubmarketPlugin` asks every `SharedSubmarketUserAPI` industry on the market `isLegalOnSharedSubmarket` and `addTooltipLine`. Users: `Supercomputer`, `SalvageYards`, `EngineeringHub`, `BaseForgeTemplateUser`; `CommodityForge` implements the interface directly.

## Contracts

- `BaseIndustry.getModId()` is `"ind_" + id` (skill `api/impl/campaign/econ/impl/BaseIndustry.java:164`, `:266`). Code that unmodifies by the bare id misses the mod.
- `BaseIndustry.applyAICoreModifiers` calls only the branch for the installed core (skill `BaseIndustry.java:246`); fields set by one branch are not reset by another.
- Supercomputer tooltips also draw on a market without a primary entity (Vaults of Knowledge research previews, [AOTD](../core/COMPATIBILITY.md#ashes-of-the-domain)): `getApplicableSimulatorBonus` returns 0 without a star system and the station check reads the primary entity only when there is one.
- Commerce hooks target vanilla `TradeCenter` and the item effect classes only, never `BaseIndustry` ([Patches](../ARCHITECTURE.md#patches)).
- Both commerce `@Before` hooks skip the vanilla body on player markets with the setting on. Other mods' redirects inside those two bodies do not run there, and their later `@Before` hooks must check `isSkipOriginal()`; `@After` hooks still run.
- The commerce alpha tariff uses `getModId(1)` (`ind_commerce_1`), the slot vanilla uses for the alpha income bonus; set and unset must use the same id.
- Bureau mods use `modifyFlatAlways` under the bureau's `getModId()` on other industries' stats; `unapply` and `applyBonus` clear it on every industry of the market, so a stale map cannot leave a mod behind.
- `BureauApplyListener` (transient) gets every apply the game wraps in `ListenerUtil.reportIndustryApplied`: `Market.addIndustry`, `Market.reapplyIndustries`, `BaseIndustry.reapply()` (skill `api/impl/campaign/econ/impl/BaseIndustry.java:601`) and the build menu supply preview on a temporary market without a bureau (`StarfarerSettings.getIndustrySupply`). It does nothing on markets without a bureau. Supply that a mod sets outside `apply()` (scripts, `advance`) still only gets the bonus at the next reapply.
- A small RAT settlement version of this industry exists (Requisition Office and Restoration Bay: `RequisitionsCenterSubmarketPlugin.ownedByPlayer()` counts the settlement market; the bay uses the static `RestorationDocks` D-mod helpers); see [RAT settlements](RAT_SETTLEMENTS.md).

## Known issues and dormant code

| Item | State |
|---|---|
| `RestorationDocks.aiCoreBonusMult` | only reset by beta and none branches; alpha or gamma after beta keeps 0.85 |
| `RequisitionCenter.apply` | `addListener(this)` with no listener interface; no effect |
| Bureau | `Changelog_todo:61`: "Cent Bureau should really run off a condition" |

## Maintenance

Update this doc and the index when an IE row is added to `industries.csv` or a class here changes. Submarket logic belongs in [Submarkets](../core/SUBMARKETS.md), item effects in [Installables](../items/INSTALLABLES.md). Follow [CLAUDE.md](../../CLAUDE.md#documentation-upkeep).
