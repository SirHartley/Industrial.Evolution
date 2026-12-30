# Utils

Shared helper reference for `indevo/utils/`. Search here for an existing owner before adding a helper. One section per subpackage, each helper with its main public members. It does not cover `indevo/utils/ModPlugin.java` (see [Architecture](../ARCHITECTURE.md)) or the setting mechanism (see [Settings](SETTINGS.md)).

Checked against Starsector 0.98a-RC8 and IE `cbdc2e1`. Recheck engine facts after a game update.

Paths below are relative to `jars/src/indevo/utils/`.

## animation

Staged campaign animations and LunaLib campaign particle renderers. Users: Crucible, Meteor, Derelicts warp effect, Consumables.

| Class | Members | Users |
|---|---|---|
| `animation/CampaignAnimationScript.java` | interface: `addStage(AnimationStage)`, `loadStages()` | `BaseStagedAnimationScript` |
| `animation/AnimationStage.java` | abstract stage: ctor `(runtime, delayBySeconds)`; `advance(amt)` waits for the delay, calls `runOnce()` once then `run(amt)` each frame until `isDone()` (`timePassed >= runtime`) | Crucible and derelicts animation scripts |
| `animation/BaseStagedAnimationScript.java` | `EveryFrameScript`; calls `loadStages()` on first advance, advances all stages in parallel, `done` when all stages are done; `runWhilePaused()` false | `crucible/scripts/CrucibleStartupAnimationScript`, `CrucibleMoveAnimationScript` |
| `animation/particles/NebulaParticle.java` | one nebula sprite cell: `advance(amt)`, `getCurrentAlpha()` (0.5 s fade in, `smootherstep` fade out), `isExpired()`; inner `LocationData` (radius, angle, center) with `getLocation()`, `incrementRadius()` | the renderers below, `consumables/entities/SmokeCloudEntityPlugin`, `meteor/renderers/MeteorDebrisRenderer` |
| `animation/particles/RadialDustCloudEjectionRenderer.java` | `LunaCampaignRenderingPlugin`; spawns particles for `spawnDur` then pushes them out radially; fixed 6 s life (`DURATION`), layer `TERRAIN_6A` | Crucible scripts |
| `animation/particles/DeceleratingDustCloudEjectionRenderer.java` | `LunaCampaignRenderingPlugin`; spawns particles at 60 Hz with logistic slowdown (`logisticDecreasing`); never expires on its own (`expired` flag); pauses unless the center entity is alive, in the current location and tagged `BaseCrucibleEntityPlugin.TAG_ENABLED` | `CrucibleStartupAnimationScript` |
| `animation/particles/SmoothFadingParticleRenderer.java` | `LunaCampaignRenderingPlugin`; one sprite, alpha `1 - smootherstep` over `runtime` | `consumables/itemAbilities/missiles/ArtilleryRemoteAbilityPlugin` |
| `animation/particles/BaseCircleTrajectoryFollowingParticle.java` | abstract `LunaCampaignRenderingPlugin` moving along a circle arc between two points over `duration`; exposes `position`, `facing` | `crucible/scripts/CrucibleTrajectoryFollowingMote` |

Renderers keep the sprite in a `transient` field and fetch it lazily in `render`. They are added through LunaLib's `LunaCampaignRenderer` by the callers (see [Compatibility](COMPATIBILITY.md)).

## helper

| Class | Role |
|---|---|
| `helper/MiscIE.java` | General campaign helpers, table below |
| `helper/Settings.java` | 4.x settings getters kept for other mods, not for IE code: use `Setting` ([Compatibility](COMPATIBILITY.md#contracts)) |
| `helper/BillingHelper.java` | Monthly report lines and immediate credit charges, section below |
| `helper/ExtModeHelper.java` | Survival mode (extended mode in code) factors, read from the vanilla `ext_` keys at call time behind `Misc.isExtended()`: `mult(key)` (1 in normal mode), `mod(key)` (0 in normal mode), `shipBuyPriceMult(hullSize)` (`ext_shipBuyPriceMult`, which hull `getBaseValue()` lacks), `commodityPriceMult(commodityId)` (`ext_<id>PriceMult`, default 1, the factor `CommoditySpecAPI.getBasePrice()` bakes in). Never cache a result. Users: [ARCHITECTURE](../ARCHITECTURE.md#survival-mode) |
| `helper/RelicHelper.java` | Relic Component payments for colony side sinks: `getName()`, `getAvailable(market)` (colony storage through `MiscIE.getStorageCargo`, so RAT settlement storage counts, plus fleet cargo; `market` null means fleet cargo only), `isPresent(market)` (true for null or with the vanilla setting `allowRemoteIndustryItemManagement`, else the current interaction dialog's target is on that market, as vanilla's `OutpostListPanel` picks `MarketInteractionMode.LOCAL`; the remote colony screen, also opened by AOTD, has no dialog; IE panels and popups opened over it keep that dialog: `DialogCreatorUI.showDialog` and `showInteractionDialogFromCargo` do not replace `CampaignState.encounterDialog`), `hasEnough(market, amount)` (stock only, for amount colours), `canAfford(market, amount)` (present and enough), `getBlockedReason(market, amount)` (`REMOTE_REASON`, vanilla's "Must be present at colony to manage", or "Not enough Relic Components."; null when payable), `take(market, amount)` (storage first, throws unless `canAfford`), `addCostLine(info, market, cost, pad)` (`Cost: X Relic Components (Available: Y)`, cost green or red). Users: [Economy](ECONOMY.md#relic-speed-up) relic speed up and refit build in (`RelicBuildInPatch`), Tech Mining Boost Extraction, the Senate Edict, Academy, Ancient Laboratory, Salvage Yards and Engineering Hub panels, Orbital Works slot, the kit's relic cost rows (`UiData`) |
| `helper/StringHelper.java` | Number and grammar formatting, table below |
| `helper/ReducedTarget.java` | One offscreen GL target for the whole application, the GL viewport size / divisor (`ReducedTarget.java:29`). `begin(divisor)` keeps the projection, binds the target with a smaller GL viewport, clears it and returns the framebuffer to restore, or -1 when the caller must draw full size (divisor 1, no core or `EXT` framebuffers, incomplete buffer; the last two log a warning once). Draw premultiplied colour in between, never nested. `end(buffer, viewport, x0, y0, x1, y1)` restores framebuffer and state (`glPushAttrib`) and stretches the target over the world rectangle clipped to the view, linear filtered, blend `ONE, ONE_MINUS_SRC_ALPHA`. Users: fog ([FOG](../exploration/FOG.md#contracts)), plasma fire (`PlasmaField.render`, [Artillery](../industries/ARTILLERY.md#artillery-vfx)) |
| `helper/TrigHelper.java` | Geometry, table below |
| `helper/Circle.java` | `center`, `radius`; `getPointForAngle(angle)`, `getAngleForPoint(point)` (strict `atan2`: `Misc.getAngleInDegrees` reads a lookup table that is off by up to about 0.06 degrees, hundreds of su on the rogue asteroid arcs of radius 150000 to 400000) |
| `helper/CircularArc.java` | `Circle` plus normalized `startAngle`, `endAngle`; travel direction is the short way round (`getAngleTravelDir()` 1 or -1) |
| `helper/ReflectionUtils.java` | Static helpers (Lukas04 style) by field or method name: `get(name, instance)`, `set(name, instance, value)`, `setWithSuper(name, instance, value, limit, clazz)`, `invoke(name, instance, args, declared)`, `hasMethodOfName(name, instance, contains)`, `hasVariableOfName`, `instantiate`, `getFieldsOfType`, `findFieldsOfType`. Uses the method handles of `StarReflectionUtils`. User: `senate/conditions/Edict_FastBuild.java:92` |
| `helper/StarReflectionUtils.java` | Java port of Starficz's Kotlin reflection utils (LGPL-3.0, keep the header): type based matching for obfuscated members. Static `get(instance, name, type, searchSuperclass)`, `set(...)`, `invoke(instance or class, name, args...)`, `getFieldsMatching`, `getFieldsWithMethodsMatching`, `getMethodsMatching`, `getConstructorsMatching`, each with shorter overloads that drop trailing arguments; results cached per signature; wrappers `ReflectedField`, `ReflectedMethod`, `ReflectedConstructor`. Users: `economy/listeners/RelicBuildTimeReductionButtonAdder.java:114`, `senate/conditions/Edict_FastBuild.java:88`, `changeling/dialogue/ChangelingIndustryDialogueDelegate.java:179` |

Two reflection helpers exist. Prefer `StarReflectionUtils` for new code (ambiguity checks, superclass search); inferred from the code, not a project rule. The mod classloader blocks `java.lang.reflect` by name, so both hold `Field`, `Method` and `Constructor` objects as `Object` only: never declare, cast to or pass a reflection type, and only touch members through the `MethodHandle`s (knowledge skill, `docs/concepts/blocked-classes.md`).

### MiscIE

| Area | Methods (line) |
|---|---|
| Player and dialog | `getPlayerCargo()` 41, `getCurrentInteractionTargetMarket()` 59 (market of the open dialog target or null) |
| Storage | `getStorage(market)` 66 (vanilla storage, falls back to RAT `rat_settlement_storage`), `getStorageCargo(market)` 76, `getIndustrialStorageCargo(market)` 111 (`Ids.SHAREDSTORAGE`), `getMarketForStorage(market)` 498 (gathering point if it has storage, else local) |
| Ship stripping | `stripShipNoCargo(member)` 212, `stripShipToCargoAndReturnVariant(member, cargo)` 381 (also modules, AI core captain), `stripAndReturnVariant(variant, cargo)` 401, `stripShipToCargoAndReturnVariant(member, market)` 432 (into `getMarketForStorage(market)` storage, else fleet cargo) |
| Fleet members | `finalizeAndUpdateFleetMember(member)` 118 (clone variant, clear original), `createFleetMemberClone(member)` 270, `convertFleetMemberListToIdList(list)` 274, `getCargoCopy(cargo)` 255 (copies mothballed ships too), `isNexMercShip(member)` 826 (Nexerelin merc company ship, buff `nex_mercBuff`; users: Deconstructor, Relic Lattice picker) |
| Hull lists (session cached) | `getAllLearnableShipHulls()` 128 (tag ending `_bp`, not fighter, not `IndEvo_no_ship_roulette`), `getAllRareShipHulls()` 145 (`rare_bp`), `isLearnable(spec)` 162, `getShipRoleListMap()` 774 (hull ids per role group from all factions) |
| Whitelists and mod lists (session cached) | `getCSVSetFromMemory(path)` 513 (merged CSV `id` column, master mod `IndEvo`), `getPrismBossShips()` 554, `getVayraBossShips()` 583, `canLoadShips(factionOrModId)` 549 |
| Market queries | `isMilitary(industry)` 80, `marketHasMilitary(market, onlyFunctional)` 634, `marketHasMilitaryIncludeRelays(market[, onlyFunctional])` 616, `getFactionMarkets(faction)` 371 (skips `SalvageMarket` ids), `getMarketsInLocation(loc[, factionId])` 473/484 (skips hidden), `getClosestMarketWithIndustry(market, id)` 284, `getClosestPlayerMarketWithIndustryFromSet` 302, `getAiCoreIdNotNull(ind)` 248 (`"none"`), `isOverIndustryLimitOnNpcMarket(market)` 649 (not player owned, not player faction, `Misc.getNumIndustries` above `Misc.getMaxIndustries`; a static reentrancy flag returns false inside its own count. `SalvageYards` and `VariableManufactory` return false from `isIndustry()` while it is true, so they drop out of the count and the tooltip title has no " - Industry"), `hasIndustrySlotFor(market, industryId)` 661 (true for a structure; an industry needs a free slot by `Misc.getNumIndustries`/`getMaxIndustries`, `IndEvo_pirateHaven` two; users: NPC upgrades of `Ruins` and `RuinedInfrastructure`) |
| System industry counts | `systemHasIndustry(id, system, faction[, withUnfinished])` 675/705, `systemHasIndustryExcludeNotFunctional` 689, `getAmountOfIndustryInSystem` 724, `isOnlyInstanceInSystem` 748, `isOnlyInstanceInSystemExcludeMarket` 648 (both count the construction queue) |
| Economy | `applyDeficitToProduction(ind, index, deficit, commodities...)` 85. Billing and credits: [BillingHelper](#billinghelper) |
| Planets | `planetHasRings(planet)` 438 (a `RingBandAPI` with the planet as focus or orbit focus), `getEntitiesInRange(entity, range)` 45 |
| Sector memory maps | `getMapFromMemory(key)` 320 (sorted copy, creates the key), `storeMapInMemory(map, key)` 340, `getClampedMap` 330, `sortByLargestValue` 349, `addOrIncrement(map, id, by)` 173/183 |
| Math and lists | `smootherstep(e0, e1, x)` 97, `customLog(base, x)` 344, `getRandomInRange(min, max, random)` 55, `splitList(list or set, perPage)` 194/207, `getDaysOfCurrentMonth()` 242 |

### BillingHelper

Owner of IE costs and income: monthly report lines and dialog purchases. Do not write vanilla report nodes or subtract credits directly; loot and refunds add credits directly.

| Member | Contract |
|---|---|
| `charge(ind, line, label, amount)` | Adds `amount` to the upkeep of the line node. Callable any time in the month; writes add up, nothing is reset. `amount <= 0` adds nothing |
| `pay(ind, line, label, amount)` | Same node, adds to income |
| `charge(market, ownerId, line, label, amount)`, `pay(...)` | Same for an owner without an `Industry` (RAT settlement facilities): node id `<ownerId>_<line>`, `custom` the market |
| `canAfford(amount)` | Player credits `>= amount`. Every dialog checks it before it offers a purchase |
| `chargeNow(amount)` | Subtracts credits immediately for dialog purchases; throws `IllegalStateException` when the player cannot afford it (the caller skipped `canAfford`) |
| `refundNow(amount)` | Gives credits back at once (Academy queue) |

Node layout in `SharedData.getCurrentReport()`, node id `<industry id or ownerId>_<line>`, `name` the label, `custom` the industry (the income tab then draws the industry image, shows the industry tooltip and opens the market on the map on click; obfuscated `com.fs.starfarer.campaign.command.IntelIncomePanel` and its row class):

| Market | Path |
|---|---|
| Player owned | `MonthlyReport.getMarketNode(market)` / line, next to vanilla "Industries & structures" and "Hazard pay" |
| Not player owned | `IndEvo_node_services` ("Services", top level) / market id (`custom` the market) / line |

- Vanilla settles the report at month end (`CoreScript.reportEconomyMonthEnd`); a negative total becomes debt, credits never go below 0. A charge after the month rolled over lands in the next month.
- The report keeps the `Industry` reference until it rolls out of the previous report, the same as vanilla industry nodes. No IE class is stored in the report.
- Steady costs that should scale with upkeep mults stay on `getUpkeep().modifyFlat` in `apply()` (Pet Shop on player markets) instead of a report line.

Users: Academy (storage; training on NPC markets is `chargeNow`, own markets train free), Restoration Docks (repairs, dock fees), Pet Shop (NPC market storage), Hull Forge (printing), Courier Port (shipping, billed at the closest port), Embassy (ambassador transfer), Supercomputer (income). `chargeNow`: Academy training at NPC markets, Changeling switch, Salvage Yards custom production and D-mod transfer, Requisitions Center unlock, spacer fine.

### StringHelper

Adapted from Histidine (Nexerelin). Player text lives in the code; there is no string lookup.

| Methods | Notes |
|---|---|
| `getAbsPercentString(f, oneMinus)`, `getFloatToIntStrx100(f)`, `getRepIntTooltipPair(faction)` | Number formatting |
| `getDayOrDays(n)`, `getHeOrShe(person)`, `getHimOrHer(gender)` | Grammar helpers |
| `lcFirst` | Keeps a leading acronym: "CR recovery" |

### TrigHelper

| Method | Notes |
|---|---|
| `findTwoPointCircle(p1, p2, radius)` | Center of a circle of `radius` through both points, as `Pair<center, radius>` |
| `findThreePointCircle(p1, p2, p3)` | `Circle` through three points |
| `findClosestCircleIntersectToPoint(c0, r0, c1, r1, target)` | Intersection nearest `target`, null if the circles do not touch |
| `getNormalDistributionCurve(x, s, m)` | Gaussian value |
| `randomWithinArc(arc)` | Uniform in `[-arc/2, arc/2)` |

### CircularArc

`getModifiedRadiusArc(r)`, `isPointOnArc(p)`, `getTraversalProgress(point or angle)` (0 to 1), `convertToDegreesPerSecond(units)`, `getArcCircumference()`, `getEvenlySpacedLocationsOnArc(dist)`, `getPerpendicularLineAtAngle(angle, len)`, `getDistanceFromCenterLine(p)`. Users: `exploration/meteor/movement/*`, `MeteorSwarmManager`, `exploration/meteor/rogue/*`, artillery `MissileShotScript`.

## memory

| Class | Members |
|---|---|
| `memory/SessionTransientMemory.java` | Transient `GenericPlugin` key value cache: `getInstance()`, `set(key, obj)` (key must start with `$`, else throws), `get`, `unset`, `contains`, `getSet`, `getString`, `getBoolean` |

`getInstance()` adds the plugin with `addPlugin(plugin, true)` (`memory/SessionTransientMemory.java:21`; `isTransient` overload in `api/campaign/GenericPluginManagerAPI.java:65`), so the cache is rebuilt each session and never saved. Use it for data derived from specs and CSVs. Users: `MiscIE`, `petshop/memory/PetDataRepo`, `surveystories/memory/FileLoader`, `senate/EdictRepo`. `ModPlugin.loadTransientMemory()` (`ModPlugin.java:401`) warms it on game load.

## plugins

Industry option buttons (the "..." menu on an industry) through `IndustryOptionProvider`.

| Class | Members |
|---|---|
| `plugins/SimplifiedIndustryOptionProvider.java` | interface: `isSuitable(ind, allowUnderConstruction)`, `onClick(opt, ui)`, `createTooltip(tooltip, opt)`, `getOptionLabel(ind)` |
| `plugins/BaseSimpleBaseIndustryOptionProvider.java` | base `IndustryOptionProvider`: one option per suitable industry with id `CUSTOM_PLUGIN`, colour `BASE_COLOUR` (150,100,255); overridable `optionEnabled(opt)`, `getOptionColour(opt)` |
| `plugins/SingleIndustrySimpifiedOptionProvider.java` | `isSuitable` = functional industry with `getTargetIndustryId()` on the market of the open dialog |
| `plugins/TagBasedSimplifiedIndustryOptionProvider.java` | `isSuitable` = industry spec tagged `getTargetTag()` on the market of the open dialog |

Subclasses register themselves as listeners from `ModPlugin.setListenersIfNeeded()` (`ModPlugin.java:422`). Users: Courier Port, Senate (overrides `isSuitable` without the open dialog check, so it also shows on remote colony screens), Warehouses, Military Relay, Museum, derelicts `RemoveIndustryOptionWarningProvider`, [Economy](ECONOMY.md) `RelicBuildTimeReductionButtonAdder`, `RelicSpeedUpOptionProvider` and `TechMiningRelicOptionProvider`, [Orbital Works slot](../industries/ORBITAL_WORKS_SLOT.md) `OrbitalWorksSlotOptionProvider` (also on remote colony screens).

## scripts

One shot `EveryFrameScript`s that defer a market change to the next frame (all `runWhilePaused()` true, done after one advance).

| Class | Behaviour | Users |
|---|---|---|
| `scripts/EntityRemovalScript.java` | Removes a custom entity if the market lacks the prerequisite industry or `forceRemoval` | `relay/industry/MilitaryRelay` |

Submarket add and remove has its own script: [Submarkets](SUBMARKETS.md).

## timers

| Class | Members |
|---|---|
| `timers/NewDayListener.java` | interface `onNewDay()` |
| `timers/TimeTracker.java` | Persistent sector script added once in `ModPlugin.setScriptsIfNeeded()` (`ModPlugin.java:496`). Detects a day change from `CampaignClockAPI.getDay()` and calls `onNewDay()` on every `NewDayListener` in the listener manager and in `getAllListeners()`. Also keeps market "time tags" (`ident + days`): `addMarketTimeTagTracker`, `removeMarketTimeTagTracker`, static `getTimeTagPassed`, `marketHasTimeTag`, `getTagNum`, `incrementTagNum`, `removeTimeTag`, `getTimeTrackerInstance()`. Trackers match by market and `ident.equals`, one entry per pair; `ident` is the condition mod id, a new `String` after every load |
| `timers/IntervalTracker.java` | Transient script with shared 1 s and 2 s `IntervalUtil`s, runs while paused: `getInstance()`, `isElapsed1s()`, `getIntervalFraction1s()`, `isElapsed2s()`, `getIntervalFraction2s()`. User: `consumables/itemPlugins/BaseConsumableItemPlugin` |
| `timers/RaidTimeout.java` | Transient `EconomyTickListener`: per system raid cooldown in months. `register()`, `addRaidedSystem(system, months, ai)` (keeps the smaller value), `containsSystem(system, ai)`. Decrements on the last economy tick of the month. Memory keys `$IndEvo_RaidTimeout`, `$IndEvo_RaidTimeout_AI` (sector memory, `Map<String, Float>`). User: [Privateer](../industries/PRIVATEER.md); console: `indevo_printRaidTimeout` |

To get a daily callback, implement `NewDayListener` and register the object as a listener; no own day polling. 26 classes do this (grep `NewDayListener`). Market time tags users: `senate/conditions/BaseEdict`, `Edict_Conscription`, `Edict_ForcedRelocation`.

## trails

Fixed copy of MagicLib's campaign trail plugin (Nicke535, fix by President Matt Damon).

| Class | Members |
|---|---|
| `trails/MagicCampaignTrailPlugin.java` | Persistent sector script, `register()` once (`ModPlugin.java:500`). Static API: `getUniqueID()`, `AddTrailMemberSimple(...)`, `AddTrailMemberAdvanced(...)`, `AddTrailMemberAnimated(...)`, `cutTrailsOnEntity(entity)` (call before teleporting). Builds `org.magiclib.util.MagicTrailObject`s; trails only tick and render in the player's location |
| `trails/MagicCustomCampaignTrailEntityScript.java` | Plugin of custom entity `IndEvo_campaign_trail_custom_entity` (`data/config/custom_entities.json`); forwards `render` to the trail plugin. The plugin moves this entity to the player's location each frame |

Users: artillery projectiles (`MortarProjectileEntityPlugin`, `MissileSubmunitionEntity`, `MissileCarrierEntityPlugin`), `consumables/entities/BaseMissileEntityPlugin`.

## ui

Shared UI kit for IE panels (`Ui`, `UiButtons`, `UiImages`, `UiData`, `UiFrame`, `UiScroll`, `UiRoot`, `UiCanvas`, `UiDraw`) and the dev mode zoom readout (`DevZoomReadout`). Owned by [UI](UI.md): helpers, layout contract, rebuild and scroll pattern.

## update

| Class | Members |
|---|---|
| `update/NewGameIndustryPlacer.java` | `run()` from `ModPlugin.onNewGameAfterEconomyLoad()` (`ModPlugin.java:293`): places IE industries on fixed core world markets if the industry setting is on, the market is not player owned, ignoring the slot limit; the placed industries need the `MiscIE.isOverIndustryLimitOnNpcMarket` override in `isIndustry()` (`SalvageYards`, `VariableManufactory`). Market ids and cores: `placeDryDocks` (13 markets), `placeAcademy` (`eochu_bres` beta, `fikenhild`), `placeReqCenter` (`baetis`), `placeSalvageYards` (`donn`, `agreus`, `suddene`), `placeManufactories` (`eochu_bres` with an uncommon ship parts VPC), `placePetShops` (`jangala`, `gilead`, `fikenhild`). `placeCourierPorts` is not called |

## Known issues and dormant code

None.

## Maintenance

Update this doc when a helper in `indevo/utils/` is added, removed or changes its public members. Feature specific helpers belong in the feature doc; settings belong in [Settings](SETTINGS.md); ModPlugin registration belongs in [Architecture](../ARCHITECTURE.md). Follow [CLAUDE.md](../../CLAUDE.md#documentation-upkeep).
