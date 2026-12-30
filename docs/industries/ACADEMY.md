# Academy

The Academy industry (`IndEvo_Academy`): officer personality training, admin skill training, officer and admin storage, hireable person spawns, and the hidden Galatia Academy market. Read it before changing any of these or the Academy dialogue. It does not cover the Galatia research projects on the same station; see [Research](../dialogue/RESEARCH.md).

Checked against Starsector 0.98a-RC8 and IE `cbdc2e1`. Recheck engine facts after a game update.

## Overview

The Academy stores officers and admins taken out of the player fleet, trains one officer and one admin at a time with a queue each, and spawns extra hireable officers and admins on its market. Officer training moves the personality one or two steps along `timid -> cautious -> steady -> aggressive -> reckless`; admin training adds one random admin skill. NPC Academies charge a training fee and a monthly storage fee; player Academies only charge reduced salaries. IE also creates a hidden market `IndEvo_academyMarket` on the vanilla Galatia Academy station so the same panel works there. All interaction runs through one custom panel (`AcademyPanelDelegate`, built with the [UI kit](../core/UI.md)); rules.csv only adds the entry options.

## Files

| File | Owner / role |
|---|---|
| `indevo/industries/academy/industry/Academy.java` | Industry plugin. Owns training state (`officerInTraining`, `officerTrainingTarget`, `adminInTraining`, day counters, `currentDirection`, `adminSkillsLeft`), both storage lists, both queues (`QueuedTraining`), fees, spawn rolls, officer quality mods, AI core effects. `NewDayListener` + `EconomyTickListener`. Nested `TrainingSpeedUp` (`RelicSpeedUpTarget` for the officer or admin timer, `getTrainingSpeedUp(admin)`) |
| `indevo/industries/academy/plugins/AcademyOptionProvider.java` | Industry "Visit the Academy..." button; opens `AcademyDialogPlugin` standalone |
| `plugins/AcademyDialogPlugin.java` | Panel host: `InteractionDialogPlugin`, `EscapeBlockingDialoguePluginAPI`. Standalone (closes the dialog) or rules mode (returns to the rule dialog), handles ESC. Static `show(market, view)` opens the panel for code and tests |
| `plugins/AcademyView.java` | View state: tab (`admins`), selected person id, selected personality rung, selected skill count, scroll offsets (`LIST`, `DETAIL`) |
| `plugins/AcademyPanelDelegate.java` | The panel: header, tabs, list column (training strip, groups, rows), selection, help tooltip. Reference implementation of the UI kit |
| `plugins/AcademyDetail.java` | Detail column per selection: officer with personality ladder, administrator, trainee with Accelerate and Abort, queued person with Move to front and Remove |
| `indevo/industries/academy/rules/IndEvo_ShowAcademyPanel.java` | Rule command `IndEvo_ShowAcademyPanel <returnOption>`: finds the Academy market (Galatia station maps to `Ids.ACADEMY_MARKET_ID`), opens `AcademyDialogPlugin` in rules mode |
| `rules/WIP/IndEvo_InitPersonalityTransferMenu.java` | Excluded WIP (see below) |

## Data and ids

| Kind | Id / key | Where |
|---|---|---|
| Industry | `IndEvo_Academy` (`Ids.ACADEMY`) | `data/campaign/industries.csv:35`, tags `structure, unraidable` |
| Market | `IndEvo_academyMarket` (`Ids.ACADEMY_MARKET_ID`) on entity `station_galatia_academy` | `ModPlugin.createAcademyMarket()` (`indevo/utils/ModPlugin.java:378`) |
| Setting | `IndEvo_Academy` (toggle) | `data/config/LunaSettings.csv:104`, read in `Academy.isAvailableToBuild()` (`Academy.java:148`) |
| Setting | `IndEvo_dailyOfficerSpawnChance` 0.15, `IndEvo_dailyAdminSpawnChance` 0.10 | `LunaSettings.csv:168-169`, `Academy.onNewDay()` |
| Setting | `IndEvo_personalityTrainingDayCount` 93, `IndEvo_personalityTrainingCost` 30000 | `LunaSettings.csv:170-171` |
| Setting | `IndEvo_adminTrainingDayCount` 124, `IndEvo_adminTrainingCost` 20000 | `LunaSettings.csv:172-173` |
| Setting | `IndEvo_adminMaxSkills` 2 (1 to 10) | `Academy.canTrainAdminPerson()`, `getAdminTrainBlocker()`, `getAdminSkillText()`, the skill cells |
| Setting | `IndEvo_monthlyAIStorageCost` 2000 (per person, NPC markets) | `LunaSettings.csv:174` |
| Whitelist | `academy_admin_skill_whitelist.csv`, key `IndEvo_academySkillList` (`Ids.ACADEMY_SKILL_LIST`) | `data/config/indEvo/`, [Settings](../core/SETTINGS.md#whitelists) |
| Market memory | `$IndEvo_officerIsTraining`, `$IndEvo_adminIsTraining` | set by `Academy`, no reader left |
| Person memory | `$IndEvo_wasTrainedLevel` (personality steps used) | `Academy.addTrainedSteps()` |
| Person memory | `$ome_adminTier` incremented, `$ome_hireable`, `$ome_isAdmin` read | `Academy.java:466`, `:734` (vanilla `OfficerManagerEvent` keys) |
| Rules | `IndEvo_AcademyBaseMenu`, `IndEvo_AcademyBaseMenu_GA`, `IndEvo_AcademyBaseColonyOptionMenu`, `IndEvo_IntitiateAcademyMenu`, `IndEvo_IntitiateAcademyMenu_GA` | `data/campaign/rules.csv`, block `# Academy` to `#END Academy` |
| Item | `IndEvo_holobench` (`ItemIds.HOLOBENCH`, Holobench, shown by its item name Neural Interface), params `IndEvo_Academy` | `data/campaign/special_items.csv`, effect text `HolobenchEffect`; [Installables](../items/INSTALLABLES.md) |
| Person memory | `$mentored` (vanilla `Misc.MENTORED`) set by the Holobench | `Academy.trainOfficerInTraining()` |
| Sprite | `IndEvo/trainingdone` | `data/config/settings.json`, completion message icon |
| Sprite | `IndEvo/marker_mentored` (`graphics/icons/misc/marker_mentored.png`) | `data/config/settings.json`, mentored marker of the officer rows |

## Registration and lifecycle

- Industry plugin from the `industries.csv` plugin column. Rule commands from `ruleCommandPackages` entry `indevo.industries.academy.rules` (`data/config/settings.json:32`).
- `ModPlugin.onGameLoad()` and `onNewGameAfterEconomyLoad()` call `createAcademyMarket()` (`ModPlugin.java:152`, `:292`): hidden size 3 independent market with Population and Academy, `NO_CONTACTS_ON_MARKET` and `NO_DECIV_KEY` set, only if the market is missing and `station_galatia_academy` exists.
- `AcademyOptionProvider.register()` from `ModPlugin.setListenersIfNeeded()` (`ModPlugin.java:466`), transient, deduped by class.
- `Academy.apply()` adds itself as a transient listener (`Academy.java:88`); `unapply()` removes it. Daily ticks come from IE `TimeTracker`, which collects `NewDayListener` listeners ([Utils](../core/UTILS.md)).
- `NewGameIndustryPlacer.placeAcademy` seeds NPC Academies ([Utils](../core/UTILS.md)).

Load chain: `onGameLoad -> createAcademyMarket -> setListenersIfNeeded -> market reapply -> Academy.apply -> addListener(this, true) -> TimeTracker -> onNewDay`.

## Flow

### Entry points

| Entry | Opens |
|---|---|
| Industry button "Visit the Academy..." (`AcademyOptionProvider`) | `AcademyDialogPlugin` standalone; Return and ESC close the dialog |
| Market menu option (rule `IndEvo_AcademyBaseMenu`, needs `IndEvo_marketHasIndustry IndEvo_Academy`, rep at worst inhospitable) and IE colony option point (`IndEvo_AcademyBaseColonyOptionMenu`) | `IndEvo_IntitiateAcademyMenu` runs `IndEvo_ShowAcademyPanel IndEvo_SelectreturnToMenu`; Return goes back to the market menu |
| Galatia station option "Visit the Academy proper" (rule `IndEvo_AcademyBaseMenu_GA`, `$id == station_galatia_academy`) | `IndEvo_IntitiateAcademyMenu_GA` runs `IndEvo_ShowAcademyPanel gaMeetingEnd`; Return ends the vanilla Galatia meeting |

Rules mode follows the Courier Port pattern: the command swaps in `AcademyDialogPlugin`, which on return restores the original plugin, shows the text panel, runs `ShowDefaultVisual` (picture rule: [UI](../core/UI.md#opening-a-panel)), sets `$option` to the return option and fires `DialogOptionSelected` one frame after the panel is gone.

### Panel

`AcademyPanelDelegate`, a custom dialog of board size 1104 x 780 (`UiFrame.width/height`: `min(board, screen - 100)`, content 1084 x 725 at 1600 x 900, 1084 x 613 at 1280 x 768). Both tabs use the same size, so a tab switch rebuilds in place. Every click changes `AcademyView` and rebuilds the body (`UiRoot.refresh()`); list and detail keep their scroll offsets. Layout is absolute ([UI](../core/UI.md#layout-contract)): detail column 295 wide at the right edge, the list takes the rest up to the rule (`UiScroll.listWidth`, `UiScroll.ruleX`: rows and detail both 12 px from the rule, rows 764 wide).

- Header: title `<Academy name>  <market>` with the `?` help (training cost and time, step limits; per tab and market owner). Tabs `Officers active / max` (`Misc.getNumActiveNonMercOfficers`, like vanilla's active duty count) and `Administrators n / max` (210 x 24, top cut). Right side: credits; on the Officers tab also the installed Holobench and Alpha Core with tooltips (left out when they would reach the tabs).
- List column, one scroll list (`AcademyView.LIST`): `In training` with one strip row or one grey line, `Queue` in training order, `In fleet` / `On staff` (`getFleetOfficers()`, unremovable ones left out, or `getStaffAdmins()`), `Stored here` (without the queued; heading note: the storage fee on an NPC market). All but the queue sorted by level or admin skill count; an empty group keeps its heading and one grey line. Rows are 60 high (`ROW_H`) and select on click. Portrait, ship box and colony box are 46 px with the same space on every side (`PAD`, 7 px); text lines (`LINE_1`, `LINE_2`), pips, bar and skill cells are centred in the row. The training strip has the same height.
  - Officer row: portrait, the mentored marker when `Misc.isMentored` (`addMentored()`: 28 px sprite with a baked black outline over the portrait's top right corner, placed like the pet tile markers; tooltip `Mentored` and the skill choices at a level up, read from `OfficerLevelupPluginImpl.OFFICER_SKILL_CHOICES_MENTORED` and `OFFICER_SKILL_CHOICES_BASE`), name, level, personality in its colour with 5 pips, skill icons from `SKILL_X`, 55 px right of the pips (vanilla 40 px skill cells with aptitude frame and elite stars, 10 px from the row border, one row, `+N` with the rest as tooltip when more than 6; six cells fill the span to the pixel: the salary box starts 10 px right of it and ends 8 px left of the ship box), salary per month (times `getStoredOfficerSalaryMult()` while stored), and at the right end the commanded ship as sprite only (name and class in its tooltip), a dashed box with the tooltip `Unassigned`, or nothing for stored officers.
  - Administrator row: portrait, name, `n of <max> skills`, 40 px skill cells up to `IndEvo_adminMaxSkills` (dashed when empty, at most 5 fit, more skills end in `+N`), governed colony (planet, name, `Size n · <system>`), `Unassigned`, nothing while stored; salary per month right (10% while stored).
  - Person names fit 24 characters (162 px column in rows and the training strip); longer ones end in an ellipsis with the full name as tooltip.
  - A colony name too long for its line wraps to the second line and drops the class or size line (`Ui.nameLines`); the size line falls back to the system name when both do not fit.
  - Queue row (`addQueueRow()`): the row's own left part and the stored salary. Officers show the personality change like the strip and `Starts on`, `Done on` at `BAR_X`; admins their skill cells, `Learns <n> skills` and `Done on` at `ASSIGN_X`.
  - Training strip: portrait, the mentored marker (officers), name, level, from and to personality (admins: the skills left to learn), progress bar `Day d of t` (standard bar colour, the vanilla warning colour while paused), `Done on <date>` or `Paused: <reason>` in red, days left and steps.
- Selection: `AcademyView.selected` (person id). None or unknown picks the trainee, then the queue, else the first row. Selecting resets the detail scroll.
- Detail column (`AcademyDetail`): the information scrolls (`AcademyView.DETAIL`), the action block (fee, Train, Store or Retrieve; Accelerate and Abort for the trainee) is pinned at the bottom and never scrolls.
  - Officer: portrait, grid Level, Personality, Salary (the stored share while stored), Steps used, then ship, `Unassigned` or `Stored here`; stored with the Holobench: `Reserve drills` with `+20,000 XP per month`, `None, max level` or `None, mercenary` (`getDrillsRow()`); `Personality training` ladder of 5 rungs in ladder order, each with a colour strip: current (highlight frame, `Current`), reachable (days and fee, fee red when short; click selects), `Needs an alpha core` or `Out of reach` (disabled). The nearest affordable rung is preselected. Every rung has its vanilla personality description as tooltip. No skills list: the column row shows them. Pinned at the bottom: Duration, `Leaves the fleet until` or `Done on` date and Fee (with a selected rung), `Train` (green) and `Store` or `Retrieve`. Train calls `setOfficerForTraining(person, rung)` at once.
  - Administrator: portrait, grid Skills, Salary, Governs (planet and size), `Stored here` when stored; `Administrator training` with one selectable row per bookable skill count (`addSkillChoice()`, days and fee), or Gains when only one is left; no skills list (the column row shows them); pinned at the bottom: Duration, `Away until` (only when trainable), Fee, `Train` (`setAdminInTraining`), `Store` or `Retrieve`; a governing administrator gets the highlight line `Storing them makes you governor of X.`
  - Trainee: info grid, `In training` with from and to and the bar (paused reason below), Days left, Done on, Fee paid, `Mentored on completion` (officers); `Accelerate`: cost in Relic Components with stock, `Days left` as the old value struck through and the new one (`UiData.change`), one click button (`UiButtons.relic`: green, relic icon and cost; `RelicSpeedUpDialog.apply`), tooltip from `RelicSpeedUpDialog.addPanelTooltip` with lore; `Abort`: `Abort to fleet` and `Abort to storage` (red pair), no refund (stated in their tooltips).
  - Slot taken: the Train button reads `Add to queue`, `Starts on` and `Done on` replace Duration and the return date, people from the fleet or staff get the tooltip `Stored here until training starts.`
  - Queued: `In the queue`, what they train, dates, fee paid; pinned `Move to front` (blocked for the first) and `Remove from queue` (tooltip on the refund when a fee was paid).
  - Fee: `Free own Academy` on player markets, else credits with the player's stock.
- Blocked buttons are grey with the reason in red below (reserved line): `getOfficerTrainBlocker()`, `getAdminTrainBlocker()`, `Not enough credits.` for the picked rung, `getAdminSlotBlocker()` for admin Retrieve and Abort to fleet (officers are never blocked); Accelerate `Unavailable for another N days.`, `Too few days left.`, `Not enough Relic Components.`. Store tooltips state the storage cost and the governor takeover.
- Personality colours are `Academy.COLOURS_BY_PERSONALITY` blended 40% towards white (`getPersonalityColor()`); the raw blue and red are too dark on the panel background.
- ESC and Return close the panel (standalone) or return to the rule dialog.
- Test entry: `AcademyDialogPlugin.show(market, new AcademyView(admins, personId, rungId))`.

### Officer training

- Steps: the distance on the personality ladder (`getPersonalitySteps()`). An officer has one lifetime step, two with an alpha core; a Holobench adds one, so up to 3 (`getMaxOfficerSteps(alpha)`, current state `getMaxOfficerSteps()`); `$IndEvo_wasTrainedLevel` counts the steps used (`getOfficerStepsLeft()`). One training may use all steps left at once.
- `setOfficerForTraining(person, targetId)` checks that the officer is removable and not queued, the target is 1 to steps left away and the fee is affordable, then stores the officer, charges the fee and adds them to the [queue](#queues). The target ends up in `officerTrainingTarget`. Fee and days are per step: `getOfficerTrainingFee(steps)` (`IndEvo_personalityTrainingCost` per step, 0 on player markets), `getOfficerTrainingDays(steps)` (`IndEvo_personalityTrainingDayCount` + 1 - AI core reduction, per step). The fee is taken at once with `BillingHelper.chargeNow` ([BillingHelper](../core/UTILS.md#billinghelper)).
- `trainOfficerInTraining()` runs daily if functional and the market faction is not hostile to the player. The tick that reaches `getCurrentOfficerTrainingDays()` sets the target personality, adds the steps to `$IndEvo_wasTrainedLevel`, puts the officer into storage and sends a `MessageIntel`. Dev mode finishes on the next day.
- Holobench installed at completion (`hasHolobench()`): the officer leaves mentored (`Misc.setMentored`, vanilla `$mentored`), the message says so. Vanilla reads the flag for the skills offered per level up, `officerSkillChoicesMentored` instead of `officerSkillChoicesBase` (8 and 5 in the 0.98.5a-RC9 data; `api/impl/campaign/OfficerLevelupPluginImpl.java:140`, `:203`); vanilla only sets it from the officer screen Mentor button for a story point (translation of obfuscated code, `obf/coreui/ooo0.java:983`). Already mentored officers are left alone.
- Saves from before `officerTrainingTarget` have it null; `getOfficerTrainingTarget()` then takes one step in `currentDirection`.

### Admin training

- Eligible: fewer admin skills than `IndEvo_adminMaxSkills` (every `isAdminSkill()` skill counts, also those other mods add), a teachable skill left (`getTeachableSkills()`) and not governing a player market (`canTrainAdminPerson()`). Lowering the setting removes no skills.
- `setAdminInTraining(person, skills)` stores the admin, charges `IndEvo_adminTrainingCost` per skill and adds them to the [queue](#queues); nothing is charged if training was not allowed. `skills` is 1 to `getMaxAdminSkillsToTrain()`: the open slots under `IndEvo_adminMaxSkills`, at most the teachable skills left.
- Several skills: `adminSkillsLeft` counts down, each skill takes `getAdminTrainingDays()` and is learned at its end with its own message. Days past the end (Accelerate) count for the next skill. An abort keeps the skills learned so far.
- `addRandomAdminSkill()` picks a random skill from `getTeachableSkills()`: the admin skills the person lacks from `academy_admin_skill_whitelist.csv` (`Ids.ACADEMY_SKILL_LIST`, vanilla `industrial_planning` and the four IE admin skills; other mods add rows), skips skills tagged `deprecated`, `player_only` or `ai_core_only` like vanilla `OfficerManagerEvent.createAdmin()` (`api/impl/campaign/events/OfficerManagerEvent.java:331-333`), and bumps `$ome_adminTier`. `Misc.getAdminSalary` reads `adminSalaryTier<tier>` and throws on a missing key, so `data/config/settings.json` needs a key for every tier up to the bound of `IndEvo_adminMaxSkills`.

### Queues

- One list each for officers and admins (`getQueue(admins)`), entries `QueuedTraining` (person, target or skill count, fee paid). Queued people stay in the storage list until they start, so they pay storage, draw the stored salary and get reserve drills. No length limit.
- `startNext()` runs after a booking, a finished training and an abort. So a queue only exists while someone trains; a paused Academy pauses it too.
- The fee is paid when booking, so the queue never stops for missing credits. `removeFromQueue()` refunds it (`BillingHelper.refundNow`), and so does taking a queued person out of storage.
- A booking is not checked again when it starts: an officer booked for two steps keeps them if the alpha core is removed meanwhile.
- The finish message names the next trainee, or says the queue is empty when the trainee came from it.
- Officer Quarters calls `clearQueues()` before it aborts and empties the storage.

### Storage and fees

- `storeOfficer`/`returnOfficer`, `storeAdmin`/`returnAdmin` move people between fleet or character data and the lists. Storing an admin who governs a player market sets the player as admin there (`storeAdmin()`, `:471`). Admin retrieval checks admin capacity (dev mode skips it); blocked Retrieve buttons explain the limit. Officer retrieval and Abort to fleet have no limit: 0.98.5a has no officer total cap, `FleetData.addOfficer` sets an officer inactive past the active cap (`getOfficerNumber()`), and vanilla hiring no longer checks one (`ome_cantHire` is commented out in `rules.csv`).
- `reportEconomyTick()` on the last iteration of the month (`economyIterPerMonth - 1`) charges officer salary (`Academy.getBaseSalary`: level pay and mercenary mult, no populated system or inactive mult; also the hire price and every salary shown) times the vanilla idle rate `Misc.getOfficerInactiveSalaryMult()` (`getStoredOfficerSalaryMult`, `officerSalaryInactiveMultIfRequiresColony`, 1 when `officerActivateRequiresColony` is off) in both modes, 10% admin salary and, on NPC markets, `IndEvo_monthlyAIStorageCost` per stored person (`:132`), on the "Personnel storage" report line ([BillingHelper](../core/UTILS.md#billinghelper)).

### Hireable spawns and officer quality

- Daily, on non-Galatia markets with no hireable officer (or admin) present, rolls the spawn chance and adds an `OfficerManagerEvent.AvailableOfficer` to the running vanilla officer manager event (`createHireablePerson()`, `:745`). Officers: level 1 to 3, independent, hire fee level x 2000. Admins: tier 0 (90%) or 1 (10%), hire fee from `adminHireTier<n>`.
- In Survival mode, on markets the player does not own, the officer roll is multiplied by `ext_officersAvailableFraction` and the admin roll by `ext_adminAvailableFraction`, the factors vanilla `OfficerManagerEvent` applies to its own spawns (`getHireChanceMult`, `Academy.java:198`). Own Academies keep the full roll.
- `apply()` on non-Galatia markets calls `increaseOfficerQuality()` (`:250`): same-faction markets in the location get `Stats.OFFICER_MAX_LEVEL_MOD` mult 1.5 (local) or 1.3 (others); the local market gets `Stats.OFFICER_PROB_MOD` flat +1.5.

### AI cores

| Core | Effect | Where |
|---|---|---|
| Alpha | officers get a second personality step, usable at once (three with a Holobench) | `getMaxOfficerSteps()` |
| Beta | training days -31 (`betacoreReduction`) | `applyAICoreToIncomeAndUpkeep()`, `:866` |
| Gamma | upkeep x0.9 | same |

### Holobench

Installable item `IndEvo_holobench`, vanilla slot through `GenericSpecialItemPlugin` params (`BaseIndustry.wantsToUseSpecialItem`). The effect class only adds the description; the Academy reads `special` itself. Effects: one more lifetime personality step (Officer training), and mentoring on officer training (above).

Reserve drills: `reportEconomyMonthEnd()` gives every officer in this Academy's storage `HOLOBENCH_MONTHLY_XP` (20000, `SpecialItemEffectsRepo`) while the Academy is functional, has the Holobench and its market is not hostile. The XP goes through a throwaway `OfficerDataAPI` (`FactoryAPI.createOfficerData`) so vanilla clamps at max level and skips mercenaries (translation of obfuscated code, `obf/rpg/OfficerData.java:56-64`). No message, the officer is not in the fleet. Skill picks are made by the vanilla level up screen when picks are empty (translation of obfuscated code, `obf/coreui/B.java:70`). The officer in training gets none. At `officerXPRequiredMult` 4, level 2 takes about 3 months, level 5 about 23 months. The officers tab help lists it while installed.

## Contracts

- The Store tooltip lists the monthly fee per person and the salary share charged while stored (`getStoredOfficerSalaryMult` for officers, read at display time). The Abort tooltips state the loss of the training fee and progress.

- All Academy state is plain fields on the industry instance and persists with the market. Saves from before the queues have null lists (`getQueue()` creates them) and `adminSkillsLeft` 0, read as one skill. `QueuedTraining` is saved and must stay a class: XStream cannot write record fields. Stored `PersonAPI` objects exist only in those lists; removing the industry loses them (inferred: `notifyBeingRemoved` is not overridden).
- `Stats.OFFICER_PROB_MOD` on a market is read by vanilla `OfficerManagerEvent` (`api/impl/campaign/events/OfficerManagerEvent.java:118`). `Stats.OFFICER_MAX_LEVEL_MOD` is read from person stats by `FleetFactoryV3` (`api/impl/campaign/fleets/FleetFactoryV3.java:1050`); no read of the market level mod was found in `api/impl` or `obf`, so the max level mult likely has no effect (inferred).
- `Academy.COLOURS_BY_PERSONALITY` order is the personality ladder; [Pets](PETS.md) also use its key set for pet dispositions. Keys are personality ids: look up with `PersonalityAPI.getId()`, never the display name, which translations change (`data/characters/personalities.csv` `name` column).
- `ListenerManager.addListener` dedupes by instance and drops transient listeners on save (`obf/campaign/ListenerManager.java:29`, `obf/_common/util/container/repo/ObjectRepository.java:87`), so re-adding in every `apply()` is safe.
- A small RAT settlement version of this industry exists (Officer Quarters: an embedded `QuartersAcademy`, `ownedByPlayer()` true, `spawnsHireables()` false); see [RAT settlements](RAT_SETTLEMENTS.md).
- `trainOfficerInTraining` records personalities in `$IndEvo_ach_personalities` on the officer ([ACHIEVEMENTS](../core/ACHIEVEMENTS.md)).

## Known issues and dormant code

| Item | State |
|---|---|
| `rules/WIP/IndEvo_InitPersonalityTransferMenu.java` | Excluded by `IndEvo.iml:13`. Wrong package `indevo.industries.acardemy.rules.WIP`, uses removed classes (`IndEvo_Academy`, `IndEvo_ids`, Salvage Yards production code). Officer engram transfer concept only |
| `increaseOfficerQuality()` | `!=` on string ids (`:255`) and `return` instead of `continue` (`:258`) stop the loop at the first already modified market |
| Changelog_todo | "Story point option for academy, Recruit Local Talent" (Philipp 2026-11-07: never) |

## Maintenance

Update this doc when the Academy panel, entry rules, training rules, fees or settings change. Settings mechanism lives in [Settings](../core/SETTINGS.md); `TimeTracker`, `NewGameIndustryPlacer` and option provider bases live in [Utils](../core/UTILS.md); Galatia research lives in [Research](../dialogue/RESEARCH.md). Follow [CLAUDE.md](../../CLAUDE.md#documentation-upkeep).
