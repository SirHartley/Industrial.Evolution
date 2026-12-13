# Memorial dedications

Dedicating a player Memorial (`IndEvo_Memorial`) to one lost ship, one pet that died or one lost colony: the loss records, the industry option, the dedication panel and the Dedicated to block of the Memorial tooltip. Read it before changing what counts as a loss, the panel or the tooltip block. The Memorial industry itself is in [World Wonders](WORLD_WONDER.md#memorial), the dead pets in [Pets](PETS.md#memorial).

Checked against Starsector 0.98.5a (knowledge skill RC9, `lib/` RC7) and IE `15ad51b`. Recheck engine facts after a game update.

## Overview

`MemorialRecords` keeps the player's lost ships (newest 200) and lost colonies. Pets come from `PetMemorial.remembered()` while `IndEvo_pets` is on. The option "Dedicate Memorial..." opens a panel with tabs Ships, Pets and Colonies, a list at the left and the card of the picked entry at the right. Dedicate saves a `Dedication` (the entry and an inscription of up to 60 characters) on the Memorial; Remove clears it. Each entry can be honoured by one Memorial at a time. The tooltip of a dedicated Memorial gets a Dedicated to section after the description with the entry's picture. Flavour only, no gameplay effect, changing it is free.

## Files

| File | Owner / role |
|---|---|
| `indevo/industries/memorial/memory/MemorialRecords.java` | Persistent listener: `BaseCampaignEventListener(true)` for the global battle report, `ColonyDecivListener`, `PlayerColonizationListener`, `EconomyTickListener`. Owns `ships`, `colonies`, `owned` |
| `memory/MemorialEntry.java` | Saved base of an entry: `id`, `name`, `timestamp`; `key()` (kind and id), `defaultLine()`, `tagline()`, `cycle()` |
| `memory/LostShip.java` | Ship copy: hull name, sprite, hull size, crew, captain, flagship, system, enemy faction and fleet name, detachment name |
| `memory/LostColony.java` | Colony copy: primary entity, type, size, system, `Cause` (TAKEN, DECIVILIZED, ABANDONED), new owner for TAKEN, days held |
| `memory/LostPet.java` | Copy of a `PetMemorial.Gone`: species, portrait, age, cause, titles, hearts, star, grey (another save), ship it died with, tagline |
| `memory/Dedication.java` | Saved on the Memorial: `entry` and trimmed `inscription` |
| `plugins/DedicateMemorialOptionProvider.java` | Industry option "Dedicate Memorial..." on a functional player Memorial, also on remote colony screens (Senate pattern) |
| `plugins/DedicationPanel.java` | The custom dialog (board 1000 x 640): tabs, filter bars, lists, Dedicated to strip, card, inscription field, Dedicate or Save |
| `plugins/DedicationSection.java` | Dedicated to block of the Memorial tooltip, called from `WorldWonder.addRightAfterDescriptionSection` |
| `plugins/MemorialPictures.java` | Picture of an entry in a bordered square: hull sprite in a well, pet portrait, planet render or station sprite |
| `indevo/industries/worldwonder/industry/WorldWonder.java` | `dedication` field, `getDedication` (null on other wonders), `setDedication`, tooltip width 420 while dedicated |
| `indevo/industries/petshop/plugins/PetMemorial.java` | `still` (the Remembered card without motion), `hearts`, `star`, `titles` for the pet entry |

## Data and ids

| Kind | Id / key | Where |
|---|---|---|
| Industry | `IndEvo_Memorial` (`Ids.MEMORIAL`), a `WorldWonder` row | [World Wonders](WORLD_WONDER.md#data-and-ids) |
| Setting | `IndEvo_pets` (`Setting.PETS`): Pets tab and pet entries | [SETTINGS](../core/SETTINGS.md) |
| Constants | `MemorialRecords.MAX_SHIPS` 200, `MemorialEntry.MAX_LINE` 60 | |

No rules.csv rows, no memory keys, no PatchLib patch.

## Registration and lifecycle

- `ModPlugin.setListenersIfNeeded()`: `MemorialRecords.getInstanceOrRegister()` (persistent, saved; a new instance takes the current player colony ids as `owned`) and `DedicateMemorialOptionProvider.register()` (transient).
- The `BaseCampaignEventListener(true)` constructor also adds the records to the sector's campaign event listeners, which are saved.

## Flow

### Lost ships

- `reportBattleOccurred(primaryWinner, battle)` (global report, also for battles of detachments): for every snapshot fleet that is the player fleet or a detachment (`FleetUtils.isDetachmentFleet`), `Misc.getSnapshotMembersLost` gives the members lost. Fighter wings and ids already on record are skipped (autoresolve reports every round). The enemy is the primary of `getOtherSideSnapshotFor`.
- Vanilla reports the player battle at `FleetEncounterContext.applyAfterBattleEffectsIfThereWasABattle`, after the recovery step (skill `api/impl/campaign/FleetEncounterContext.java:903`, `FleetInteractionDialogPluginImpl` RECOVERY_SELECT before CONTINUE_LOOT, inferred from the dialog order), so a recovered ship is in the fleet again and does not count. Detachments have `MEMORY_KEY_NO_SHIP_RECOVERY`.
- Crew is `getMinCrew()`: the encounter has set the member's crew to 0 by then (`FleetEncounterContext.java:3520`). Captain: `isPlayer` is the flagship line, a default person is no officer.
- The list keeps the newest `MAX_SHIPS`. Scuttled or sold ships are not losses.

### Lost colonies

- Decivilized: `reportColonyAboutToBeDecivilized` on a player owned market (`DecivTracker.java:199`).
- Abandoned: `reportPlayerAbandonedColony` (`AbandonMarketPluginImpl.java:123`).
- Taken: no callback exists, the Knights of Ludd takeover only sets the faction (`KnightsOfLuddTakeoverExpedition.performTakeover`). `reportEconomyTick` (every 3 days, about 30 s at 1x) compares the player colony ids with `owned`; an id that left and whose market still exists and is not player owned counts as taken by its current faction. Decivilized and abandoned colonies leave `owned` in their callbacks, so they are not counted twice.
- One record per market id: a colony lost again replaces its record.

### Option

- Shown on a functional, player owned Memorial (`isSuitable`, no docked check). Enabled while anything is on record or the Memorial is dedicated (`DedicationPanel.hasEntries`).
- Tooltip: "Dedicate this Memorial to a lost ship, a pet that died or a lost colony."; "Dedicated to <name>." when dedicated; red "No lost ship, pet or colony on record." while disabled.

### Panel

- Title "Dedicate Memorial on <colony>" with a `?` (Dedications: three paragraphs). Tabs at width 120: "Ships N", "Pets N" (only with `IndEvo_pets`), "Colonies N". It opens on the tab of the current dedication, else the first tab with entries; the pick defaults to the entry honoured here, else the newest.
- Ships: filter bar "Name, class or system", toggles All, Frigate, Destroyer, Cruiser, Capital (All clears the sizes, the last size off turns All back on), sort Latest, Name, Size; "N of M" at the right of the bar while filtering. Table Ship, Lost at, Cycle; rows 50 high, pitch 54: framed hull 44, name and class, system, enemy faction in its colour, cycle, "Honoured here" or "On <colony>".
- Pets: bar "Name or species", sort Latest, Name, Species, Age; tiles 86 x 144, six per row: portrait 64 (grey for another save), name, short cause, rule, "Honoured", "On <colony>" or "Cycle N".
- Colonies: no bar. Table Colony, Lost, Cycle; picture 44 (planet render or station sprite), name and "<Type>, size N", Taken, Decivilized or Abandoned with the new owner under Taken.
- An entry honoured on another Memorial is grey with a dimmed picture and stays selectable; its card shows a grey Dedicate and the red reason "Honoured on <colony>".
- Card column at x 572: heading "Dedicated to" and a strip (dashed "Not dedicated", or picture 44, name, the inscription in quotes or "No inscription", red Remove). Then the name bar, a grey tagline, picture 72 and a grid: ship Class, Captain, Crew, Against, a Fleet row for detachments and "Pets lost with it" (pets whose death names the ship and lies within 2 days of the loss); pet Species, Age, Hearts, Favourite, Titles; colony Type, Star system, Size, Held. Inscription field (60 characters, starts with "To the crew of the <ship>", "In memory of <pet>" or "To the people of <colony>", the name alone when that is longer than 60), then green Dedicate, or Save when the picked entry is honoured here. Empty tabs keep the head and show one grey line.
- The text field has no change callback: the panel plugin reads it every frame and hides the "No inscription" hint while it holds text. Text typed without Dedicate or Save is dropped when the panel closes.

### Tooltip block

- `WorldWonder.addRightAfterDescriptionSection` adds `DedicationSection.add` when the Memorial is dedicated and the tooltip is not the build tooltip. The tooltip is 420 wide (`PetMemorial.TOOLTIP_W`) whenever a dedication exists.
- Section heading "Dedicated to", a 420 x 72 panel, the inscription in quotes 8 px under it (left out when empty). Ship and colony: picture 72 and four lines at x 84, 18 apart: name in the highlight colour; hull name or "<Type>, size N"; grey "Lost at <system> in cycle N" or "Taken by <faction> in cycle N", "Decivilized in cycle N", "Abandoned in cycle N"; grey "Your flagship, crew N", "Captain <name>, crew N", "Crew N" or "Held for N days". Pet: `PetMemorial.still`, the Remembered card without motion. The honoured pet can also show on the Remembered wall.

## Contracts

- `Dedication` and the entries are saved on the Memorial. Ship and colony entries are the record objects, so a dedication keeps its entry after the record list drops it. Pet entries are copies made when dedicating; Save on a pet makes a new copy.
- `WorldWonder.getDedication()` returns null for every wonder but the Memorial, by id, so Memorials already in saves work with no new plugin class.
- A Memorial on a colony the player lost keeps its dedication but no longer blocks the entry: only player owned Memorials count for "Honoured on" (`DedicationPanel.honouredElsewhere`).
- Saved classes and fields: `MemorialRecords`, `MemorialEntry` and its three subclasses, `Dedication`, `WorldWonder.dedication`. Renaming any of them breaks saves. Older saves load with no dedication and empty records.

## Known issues and dormant code

| Item | State |
|---|---|
| Not run in game | Battle reports for player fleet and detachments, recovered ships, the takeover check, planet render inside the industry tooltip, panel layout and text widths |
| Captain after the loss | Read from the member at report time; vanilla may already have moved the officer (not checked) |
| Market gone without a callback | A colony removed from the economy with no deciv or abandon report is not recorded |
| Voluntary hand over | A colony given away (other mods) counts as taken |
| Autoresolve without a winner | `Battle.doAutoresolveRound` reports only when the round has a winner (obf `Battle.java:451`), so a detachment loss in a round without one is not recorded (inferred) |

## Maintenance

Update this doc when what counts as a loss, the panel, the tooltip block or a saved field changes. Pet data belongs in [Pets](PETS.md), the Memorial industry in [World Wonders](WORLD_WONDER.md). Follow [CLAUDE.md](../../CLAUDE.md#documentation-upkeep).
