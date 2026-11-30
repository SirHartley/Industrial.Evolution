# Mod integration

For mod authors. Moved here from the forum thread (topic 18011) to keep the post under the forum's length limit. It contains spoilers for mod content.

All Industrial.Evolution cross-mod features are **opt-in** and work off whitelists or data files. If you want a feature to not work with your mod, you don't have to do anything.

Whitelists go into:

```
yourModName/data/config/indEvo/
```

## Pets

Pets are fully extensible by other mods.

Add a `data/campaign/pets.csv` to your mod with the columns of [IE's file](../data/campaign/pets.csv), one row per species. IE merges it on the id column.

| Column | Meaning |
|---|---|
| `name`, `desc`, `icon` | Species name, description and portrait path |
| `value`, `rarity` | Base price and how common it is (1 is common, 0.4 or less is Rare, 0.1 or less is Epic) |
| `maxlife`, `foodCommodities`, `foodPerMonth` | Life span in days, the commodity ids it eats in order, amount per month |
| `natural_death` | The end of the sentence shown when it dies of old age, after its name |
| `tags` | One class tag (`c_` prefix, see IE's file), plus `no_sell` or `no_drop` to keep it out of shops or loot |
| `body`, `pace`, `talents` | Optional. Body picks matching flavour lines, pace sets how long a brood takes (blank follows the life span), talents weights what it rolls, e.g. `scavenger:3` |
| `hullmod` | `IndEvo_petHullmod` for the standard effect, or your own |

For an effect of your own, copy the [hullmod template](../jars/src/indevo/other/YourMod_PetName_PetHullmod.java), add it to your `hull_mods.csv` and put its id in the `hullmod` column.

Pet lines (ambient, docking, petting and more) go into `data/strings/pet_lines.csv` the same way, matched to your pet ids.

## Survey Stories

Add a `data/campaign/stories.csv` to your mod with the columns of [IE's file](../data/campaign/stories.csv), one row per story. IE merges it on the id column.

| Column | Meaning |
|---|---|
| `optional_ruins_sizes` | The ruins conditions a planet needs (`ruins_scattered`, `ruins_widespread`, `ruins_extensive`, `ruins_vast`). Always fill this, the survey text talks about ruins. |
| `optional_planet_types`, `optional_required_conditions` | Planet type ids and condition ids, one match is enough. Blank allows all. |
| `picker_weight` | IE's stories use 0.05 to 0.5 |
| `comms_intro_text`, `story_part_1` to `story_part_3`, `comms_outro_text` | What the archivist tells over comms. Parts can stay blank. |

## Shuttle Traffic

Tag a star system entity that has no market (a station, a habitat, a derelict, a planet without a colony) and IE's civilian traffic will fly there.

```java
entity.addTag("IndEvo_traffic_high");
```

- `IndEvo_traffic_high`: a major destination. Cargo lanes from every market in the system, local hops from nearby colonies, couriers and convoys, about like a size 6 colony.
- `IndEvo_traffic_med`: a regular stop. Lanes and hops, about like a size 4 colony, no convoys.
- `IndEvo_traffic_low`: an occasional stop, about like a size 3 colony.

No IE dependency needed, it is just a tag. Craft fly the faction of the market they come from. Markets hostile to the entity's faction and pirate markets send no traffic.

Colonies, their stations, hidden bases, decivilized worlds, fleets and stars ignore the tag, so tagging something that already has traffic changes nothing. Tags on the market instead of the entity, or in hyperspace, do nothing.

Changes apply within a day or when the player enters the system.

## Embassy and Ambassadors

If you want your faction supported by the Embassy system, you can:

- Send me a message or PM with your faction id and I'll add it (2 to 6 month wait).
- Or set the memory key `$deconomics_ambAllowed_factionID` to true.
- Or add your faction id to a [whitelist](../data/config/indEvo/embassy_whitelist.csv) in your mod under `YourMod/data/config/indEvo/embassy_whitelist.csv`.

You can also recall all active Ambassadors for your faction, and stop new ones from spawning, by setting the memory key `$deconomics_ambAllowed_factionID` to false at any point in the game.

## Reverse Engineering

Take multiple ship hulls and make them into blueprints. Requires multiple pristine ship hulls and a blueprint of the same size (gets overwritten) to reverse engineer a ship. This does not make the game easier and does not allow for easy cherry picking.

Ships that would break the game if the player could build them, ships that are unique, or ships not available for lore reasons (Templars...) should not be whitelisted. Does not work with duplicated ships.

Make sure you have an entry in `default_ship_roles.json` for anything you whitelist here.

Add the ship ids you wish to **allow** to the [whitelist](../data/config/indEvo/reverse_engineering_whitelist.csv). Skins are allowed if the base version is allowed. IBBs and HVBs are blacklisted by default and can not be whitelisted.

## Derelict Industries

Allows for true ship duplication (have one ship, space magic, have two ships). Players will **not** be able to get this in every playthrough, and getting a reliable duplication chain is hard: it requires 3 randomly seeded industries you have to find, restore and keep running, and blank blueprint templates that you also have to find and restore. It also applies a bunch of D-Mods, and duplicated ships can no longer be duplicated themselves.

I am asking, on a personal note, to please allow as much as possible here. Even the most complex hulls can be duplicated by scanning, printing and space magic, and they will have enough problems after that to not break anything balance wise.

Add the ship ids you wish to **allow** to the [whitelist](../data/config/indEvo/printing_whitelist.csv). Skins are allowed if the base version is allowed. IBBs and HVBs are blacklisted by default and can not be whitelisted.
