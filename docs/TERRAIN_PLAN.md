# Industrial.Evolution terrain plan

Tracking doc for new campaign terrain and campaign hazards, kept like [NEW_FEATURES.md](NEW_FEATURES.md): numbered items, each with a status line, the plan and the open questions. Plan only, no code. Baseline: IE `dev` at `9d3e8c8` (2026-11-24), Catch.Release (CR) `master` at `37c1c37` (2026-11-09).

- Engine facts: starsector-knowledge skill, Starsector 0.98.5a-RC4 sources (game jars 0.98.5a-RC7). Vanilla paths are relative to `com/fs/starfarer/api/`, IE paths to `jars/src/`.
- Nothing here was tested in game. "Confirmed" means traced in code, "inferred" means a reasoned guess.
- Standing rules: never patch other mods, and no class from CR is referenced by IE (plain id strings are fine). IE stays Java only. Saves may break; items only note it.

## 0. Shared

Every item below is a terrain plugin under a new package `indevo/exploration/<feature>/terrain/` (like `fog/terrain`), a `data/campaign/terrain.json` row and a `descriptions.csv` row, with its own feature doc under `docs/exploration/` once implemented.

- Placement: seeded in `ModPlugin.onNewGameAfterEconomyLoad` (`indevo/utils/ModPlugin.java:299`) for new games, never in core worlds (`theme_core`). Existing saves get nothing unless Q2 says otherwise.
- Simulation and rendering run only in the player's location, near the viewport. Everything that moves (cloud drift, rift heightmap phase, vortex debris) is transient and rebuilt from saved params and the clock on load, so saves only hold seeds and params.
- Layers: vanilla nebula draws in `TERRAIN_2` and `TERRAIN_8` (`impl/campaign/terrain/NebulaTerrainPlugin.java:49`). `TERRAIN_8` is above `FLEETS` (`campaign/CampaignEngineLayers.java`), which is what lets a terrain cover fleets.
- Each item gets a LunaLib toggle and an intensity setting in the exploration tab (`docs/core/SETTINGS.md`).
- Damage that hits ships follows the vanilla hyperspace storm strike (`impl/campaign/terrain/HyperspaceTerrainPlugin.java:1455-1550`): CR loss plus armour scaled hull damage, scaled by `Stats.CORONA_EFFECT_MULT` (Solar Shielding), hull never below 1%. Confirmed.
- Push and pull follow the vanilla corona wind and `WavefrontTerrainPlugin.applyEffect` (`impl/campaign/terrain/WavefrontTerrainPlugin.java:436-500`): a velocity nudge per frame plus a temporary burn modifier. Confirmed.
- Effect category: `BaseTerrain.advance` applies only one terrain per effect category to a fleet per frame (memory key `$terrain_<category>`, `impl/campaign/terrain/BaseTerrain.java:94-106`). Each IE terrain here gets its own category (`IndEvo_<terrain>`) unless its item names another, so it never blocks a vanilla terrain and two overlapping clouds of one kind apply once. Confirmed.
- AI flags: fleet AI reads only `AVOID_VERY_CAREFULLY`, `CR_DRAIN`, `TILE_BASED`, `EFFECT_DIMINISHED_WITH_RANGE`, `DANGEROUS_UNLESS_GO_SLOW` and `NOT_SUPER_DANGEROUS_UNLESS_GO_SLOW` (obf `campaign/ai/TacticalModule`), plus `BREAK_OTHER_ORBITS` (obf `campaign/CampaignState`). The other `TerrainAIFlags` do nothing. `AVOID_VERY_CAREFULLY` makes fleets steer round one circle on the terrain entity, radius `getMaxEffectRadius() + 200`; it cannot avoid a shape inside the terrain. Confirmed, same sources.

- Hazards (1.9 to 1.12) are things a fleet runs into with nobody firing them, split off the artillery concepts (Philipp, 2026-12-03). They follow the rules above but are not all terrain plugins: a gun nest is a set of custom entities. Their package is `indevo/exploration/<feature>/`.
- Mockups: live scenes exist for 1.5 and 1.9 to 1.12, see [section 4](#4-mockups). A mockup shows a look and a rule; its numbers are first guesses, not decisions.

## 1. Planned terrain

### 1.1 Fog: built

Built as fog weather (system wide spells and local banks) in PR #161; the feature doc is [FOG](exploration/FOG.md). Not seen in game yet. The number stays so item and question numbers do not shift.

### 1.2 Black hole maelstroms

**Status: proposed (Philipp, 2026-11-09). Not implemented.**

Philipp: "proper whiring, moving debris whirlpools around black holes that rip and pull in the player and contain 'roids at different speeds".

What vanilla has (confirmed): a black hole gets an `event_horizon` terrain, a `StarCoronaTerrainPlugin` subclass with solar wind -10, which is the pull (`impl/campaign/terrain/EventHorizonPlugin.java`, `impl/campaign/procgen/StarSystemGenerator.java:880-900`, `data/campaign/procgen/star_gen_data.csv` row `black_hole`). The accretion disk is ring bands plus a plain ring terrain (`impl/campaign/procgen/AccretionDiskGenPlugin.java:85-96`). Nothing spins, nothing hits.

Plan:

- 2 to 4 whirlpools per black hole system, each 1500 to 3000 units across, orbiting the black hole outside the event horizon at different radii and speeds.
- Inside a whirlpool, debris and asteroids circle its centre, inner ones faster than outer ones.
- Fleets inside are dragged along the spin and pulled toward the centre, so a fleet that stops spirals in. Pull and drag are scaled down by burn level, so a fleet at full burn can cut across.
- The core rips: storm strike damage (section 0) while inside the inner third.
- Asteroids are IE meteors: `MeteorEntity` (`indevo/exploration/meteor/entities/MeteorEntity.java`) with an orbit movement module like `ExternalOrbitMovement`, so they really collide and use `MeteorImpact`. Vanilla belt impacts are only a dice roll per day (`impl/campaign/terrain/AsteroidBeltTerrainPlugin.java:165-186`), which would not give anything to dodge. Meteor collisions only run within 1000 units of the viewport (`MeteorEntity.java:115`), so off screen whirlpools cost little. Asteroids keep the `IndEvo_MeteorSwarm` tag, so CR harpoons and IE missiles work on them as they do on swarms.
- Debris: a transient Luna renderer drawing a particle spiral per whirlpool, only while on screen.
- `MaelstromTerrain extends BaseTerrain` with a circular orbit around the black hole; AI flag `AVOID_VERY_CAREFULLY` like the event horizon (`EventHorizonPlugin.java:51`). NPC fleets then steer round the whole whirlpool, not only the core (section 0).

### 1.3 Meteor drizzle: moved

Moved to the rogue asteroids entry, NEW_FEATURES.md 1.4 (PR #117), as one of its rogue types (Philipp, 2026-11-15). The number stays so item and question numbers do not shift.

### 1.4 Unstable fabric (hyperspace rifts)

**Status: proposed (Philipp, 2026-11-09). Not implemented.**

Philipp: "unstable fabric: "pond-like" patches in large swathes of the system, going on them kicks you to HS; they udulate and move so you constantly have to dodge them - maybe use a heightmap(s) like we do for the rings in CR?"

How CR does its rings (confirmed, CR `master` `37c1c37`): `catchrelease/rendering/plugins/NoiseMappedCircularRingRenderer.java` draws a ring from a noise texture in a shader with `noiseScroll`, `noiseCutoff` and `noiseSoft` uniforms: the noise is the heightmap, the cutoff decides where the ring is, the soft band feathers the edge, and the scroll makes it move. Used by `rendering/renderers/RippleRingRenderer.java`. CR's ponds (`campaign/ponds/terrain/MaskedFishingPondTerrainPlugin.java`, terrain id `catchrelease_StaticPond`) use a stencil mask for their shape.

Plan:

- One rift field per chosen system, covering a large swathe (an annulus or a sector of the system, 10000 to 25000 units). Inside it, rifts are where a heightmap is above a cutoff. Between the soft line and the cutoff the fabric shimmers as a warning.
- The heightmap is two octaves of tiling noise scrolling in different directions plus a slow time offset, so the rifts swell, shrink, split, merge and drift. The player has to keep steering around them.
- Same idea as the CR rings, but the heightmap is generated in Java from a seed (a 256 x 256 float array), sampled on the CPU for `containsPoint`, and uploaded once as a texture for the shader. The two always agree: what you see is what kicks you. IE gets its own shader and renderer; no CR class is used.
- A keep clear mask multiplies the heightmap down around planets, stations, jump points, markets and gates, so rifts never cover them and a fleet arriving by jump point never lands in one.
- Entering a rift (inside past a short grace, Q14) throws the fleet to hyperspace with `SectorAPI.doHyperspaceTransition(fleet, token, JumpDestination)` (`campaign/SectorAPI.java:64`), landing near the system in hyperspace.
- Map: `renderOnMap` draws the current rift outline coarse, so the player can plan a route.
- `UnstableFabricTerrain extends BaseTerrain`. Saved: centre, shape, seed, scroll vectors. Phase comes from the clock, so it needs no saved state.

### 1.5 Solar flares (coronal ejections)

**Status: proposed (Philipp, 2026-11-09). Not implemented.**

Philipp: "Solar flares - massive ejection clouds that damage the fleet on unstable suns".

What vanilla has (confirmed): coronas already flare. `FlareManager` stretches the corona outward in an arc, and fleets in an active flare lose CR twice as fast (`impl/campaign/terrain/StarCoronaTerrainPlugin.java:198-240`). Each corona rolls `flareProbability` at generation from `minFlare` and `maxFlare` in `star_gen_data.csv`: 0 to 1 for most stars, 0 to 3 for blue giants and supergiants, 0 for brown dwarfs and black holes. `StarCoronaTerrainPlugin.getFlareProbability()` reads it (`:552`). Vanilla also has an unused moving wave terrain, `WavefrontTerrainPlugin` (an arc that travels outward and widens, with a wind push), only referenced from commented code (`HyperspaceTerrainPlugin.java:909-938`).

Plan:

- Unstable stars are stars whose corona `flareProbability` is at or above a threshold (Q16). No new tag needed; it works on existing generation.
- Every few weeks an unstable star throws an ejection: a cloud front in a random direction, an arc of 30 to 60 degrees that leaves the star and crosses the system over a day or two, widening and thinning as it goes.
- Built on the `WavefrontTerrainPlugin` model: same arc, width and thickness growth and wind push, in an IE `SolarEjectionTerrain`. Fleets in the front take storm strikes (section 0) and are pushed outward.
- Planets cast a shadow: fleets behind a planet as seen from the star are safe. Vanilla's `RangeBlockerUtil` already does this for pulsar beams and coronas (`PulsarBeamTerrainPlugin.java:37-64`).
- Warning: the star brightens and the corona flares for about a day before the ejection while the player is in the system, plus a short campaign message.
- The front removes itself once it passes the system edge.

#### Concept: full front with planet shadows (from the Sunshot mockup)

**Status: concept (Philipp, 2026-12-02). Mockup only, nothing built, not seen in game.**

Philipp, on artillery concept A (Sunshot): "A is cool but not suitable for arty - move concept to the terrain thread for potential impl as coronal ejection / Supernova".

Source: scene `sun` ([section 4](#4-mockups)), shaders `STAR` and `FLARE` in `src/scenes3.js`, notes in `SUNSHOT_HANDOFF.md` of the mockup folder. All numbers below are the mockup's first guesses, not decisions.

What the mockup shows:

- Warning: the star's surface cracks and darkens and the corona pulls in, for 4.4 s. In the artillery version a station shell set it off; as terrain the star does it on its own.
- The star flashes and a front leaves it in every direction at 1500 units per second: a thin bright edge with a filament wake behind it, fading as it goes. It crosses the system in about 5 s.
- Planets cast shadows away from the star. A fleet inside a shadow is untouched. During the warning, dashed lines behind each planet mark the cover, and the shadow edges glow as the front passes.
- A fleet in the open flashes, is thrown outward, has its burn cut for 6 s and gets the text "sensors out, CR hit". NPC fleets are hit the same way.

How it differs from the plan above: the plan is a slow cloud in an arc of 30 to 60 degrees that takes a day or two to cross, so the answer is to fly round it. The mockup is a fast front in every direction, so the only answer is to reach a shadow in time. The two can also be two events of one terrain (Q32).

Two readings:

- Coronal ejection: the same unstable stars (Q16), every few weeks, with the mockup's warning, front and shadow rule. Needs a longer warning than 4.4 s: enough for a fleet to reach the nearest planet's shadow from most of the system (Q33).
- Supernova: one event per star, much longer warning (days), the same front and shadow rule at full strength. What is left of the star, its planets and any markets afterwards is undecided (Q34).

Build notes (inferred unless marked):

- Shadows: vanilla `RangeBlockerUtil.updateLimits` already holds a max range per angle from the star, cut at every planet in the location, any number of them (`impl/campaign/terrain/RangeBlockerUtil.java:94-137`, confirmed). Its shadow is a wedge that widens with distance; the mockup's is a parallel band 0.9 planet radii to each side of the star to planet line. The hit test and the drawing must use the same rule (Q35).
- The mockup's `FLARE` shader takes two planets as uniforms. A build passes the blocker's limits as a one row texture, or a planet list, so every planet casts a shadow.
- Shaders: `STAR` (surface, cracks growing with the charge, corona) and `FLARE` (one quad on the star: front, wake, shadows per pixel) are WebGL sketches. Port them the way the fog shader was ported from its mockup, through GraphicsLib (`indevo/exploration/fog/renderers/FogRenderer.java`, [FOG](exploration/FOG.md)).
- The star is drawn by the engine. Whether a terrain can darken and crack the vanilla star sprite, or only draw over it, is not checked.
- Hit effect: storm strike (section 0) plus the outward push; the burn and sensor cut are short temporary stat mods.
- Only run in the player's location (section 0). NPC fleets there are hit like the player.

### 1.6 Currents (in-system debris rivers)

**Status: proposed (Philipp, 2026-11-09). Not implemented.**

Philipp: "In-system currents: narrow debris rivers that move like vanilla slipstreams. They boost burn along the flow but shove you sideways at the bends. Fast lanes for anyone who reads them, with salvage drifting in them."

What vanilla has (confirmed):

- `SlipstreamTerrainPlugin2` (`impl/campaign/velfield/SlipstreamTerrainPlugin2.java`) is a segment terrain (`addSegment(loc, width)`, `:344`) built along curves by `SlipstreamBuilder` (`buildToDestination`, `velfield/SlipstreamBuilder.java:191-265`).
- Fleets inside get the stream's burn on top of their own (`:2305-2309`). Wrecks (`Entities.WRECK`) inside are carried too (`applyEffectToEntities`, `:2093-2110`, `applyEffectToWreck`, `:2531`).
- Its hyperspace only parts are guarded by `entity.isInHyperspace()` (`:669`); sprites and colours are params (`SlipstreamParams2`, `:52-72`). Vanilla only places streams in hyperspace.
- Inferred, not tested: it works in a star system as is. The first step of this item is a probe that adds one to a system.

Plan:

- 1 to 3 currents in some systems, on curved paths that sweep round the star and past planets, or as loops. Keep clear of markets, stations and jump points (same keep clear rule as 1.4).
- `CurrentTerrain extends SlipstreamTerrainPlugin2` with IE params and lower burn than hyperspace streams (Q21). Fuel use does not matter in systems.
- Visuals: much lighter and less obvious than a vanilla slipstream (Philipp, 2026-11-09). A current should be found by reading it, not seen from across the system:
  - `render` is overridden: none of the vanilla sprite layers, edges or wobble (`SlipstreamTerrainPlugin2.java:1060`). Only sparse, faint dust motes and small grit drifting along the flow at the flow's speed, low alpha, no glow. The moving dust and the drifting wrecks are the tell.
  - No fleet wind glow (`forceNoWindVisualEffectOnFleets`, `:55`, read at `:2400`) and no "Entering slipstream" text (`enteringSlipstreamTextOverride` set to `""`, skipped when empty, `:2187-2196`).
  - No loop sounds in the `terrain.json` row, or one very quiet loop.
  - Map: not drawn by default (Q31).
- Bend shove: where the path turns sharply, fleets in the outer half get a sideways push outward that grows with their speed, so a fast fleet gets thrown out of the bend unless it hugs the inner edge. Bends are found once from the segment directions and cached.
- Drifting salvage: a derelict wreck (vanilla `Entities.WRECK`) or a small debris field is put at the head of the current every few days. Vanilla code carries the wrecks; IE moves the debris fields the same way. Both are removed at the end of the current. Riding the current or waiting at its mouth both pay.

### 1.7 Nanite drift

**Status: proposed (Philipp, 2026-11-09). Not implemented.**

Philipp: "Nanite drift: grey clouds that slowly repair hull but eat metals and heavy machinery from cargo. It ties into the IE Nanites ability."

What IE has (confirmed): the Nanites consumable (`indevo/items/consumables/itemAbilities/NanitesAbilityPlugin.java`) repairs a 25000 hull and armour budget, flagship first, then officer ships, then the rest, and adds 20% CR up to 50%. Armour goes through the obf `FleetMemberStatus` (`:72-74`, [CONSUMABLES](items/CONSUMABLES.md)).

Plan:

- Grey, glittering clouds 2000 to 5000 across, drifting slowly through the system (shared cloud shape and drift, Q30).
- Inside: each day, a hull and armour budget per fleet is repaired in the Nanites order. The repair code moves out of `NanitesAbilityPlugin` into a shared helper that both use.
- Cost: metals from cargo in proportion to the repair done, then heavy machinery once metals run out (Q25). A small flat feed is eaten each day while inside, even with nothing to repair.
- Nothing left to eat: the nanites start on the hull at the same rate (Q24).
- Tooltip shows repair per day and cargo eaten per day for the player's fleet.

### 1.8 Ion storms

**Status: proposed (Philipp, 2026-11-09). Not implemented.**

Philipp: "Ion storms: drifting clouds that switch off abilities while you're inside them (Go Dark, Sustained Burn, Sensor Burst). The transponder also flickers on now and then, so a storm is a bad place to sneak."

What vanilla has (confirmed):

- `AbilityPlugin.forceDisable()` makes an ability unusable for 1 to 2 frames (`characters/AbilityPlugin.java:122-125`, `impl/campaign/abilities/BaseAbilityPlugin.java:180-186`). Calling it every frame keeps the ability off; `deactivate()` stops one already running. Vanilla does exactly this while a slipsurge is generated (`GenerateSlipsurgeAbility.java:228-238`).
- The transponder is `SectorEntityToken.setTransponderOn` (`campaign/SectorEntityToken.java:167`), normally driven by the transponder toggle (`TransponderAbility.java:46-94`).
- Vanilla magnetic storms cut sensor range to x0.1 (`MagneticFieldTerrainPlugin.java:84`, `:191`). Ion storms do something else, so the two do not overlap.

Plan:

- Storm clouds 3000 to 8000 across with lightning arcs inside, drifting across the system over a few days.
- Every fleet inside: the blocked abilities (Q27) are deactivated and kept off with `forceDisable` from the terrain's `applyEffect`. Leaving the storm gives them back at once.
- Transponder flicker, player only: a lightning strike near the player's fleet with the transponder off turns the transponder ability on for 3 to 5 seconds, then off again. Nearby patrols see who it is, so a storm is a bad place to sneak.
- Strikes are visual and sound only (Q29).

### 1.9 Mine fields

**Status: concept (Philipp, 2026-12-03). Mockup only, nothing built, not seen in game.**

Philipp, on artillery concept 1 (Minelayer), 2026-12-02: "1 - good but may need to be more spread out. Napalm and concussive vfx rule". Later that day: "only napalm and concussive", mines "strewn around the player", "hefty shove so player can be shoved into other mines". 2026-12-03, on concepts 1, 6 and B: "the machine guns, the mines and the static charge / sticky bomb may be more fun as a general hazard and not as an artillery. remove them and put them into a new "Campaign Hazards" plan." 2026-12-07: "pull the terrain concepts (mines, sunburst, gun nests, static...) from the arty thread into this plan & keep the mockups for further reference".

Mockup: scene `mines` ([section 4](#4-mockups)). It shows the artillery version: a station fires three canisters that scatter fourteen mines round the fleet. As a hazard the mines already lie there. Mines, rings, shove and cloud carry over.

What IE has (confirmed, [MINEFIELDS](exploration/MINEFIELDS.md)):

- Mine belts (`IndEvo_mine_belt`, `MineBeltTerrainPlugin`) are rings round a planet. Fleets hostile to the planet's market roll a hit chance per frame; the mines are not triggers. Slow, small fleets pass. A player interdiction pulse switches off the mines in range for `IndEvo_Minefield_disable_duration` (5 s, `InterdictionPulseAbilityListener`).
- `IndEvo_mine_field` is a terrain row (`data/campaign/terrain.json:15`) with a disc plugin, `MineFieldTerrainPlugin`, that nothing spawns. Its own `params` field shadows the parent's, so the pulse listener would hit a null on it (inferred, MINEFIELDS.md Known issues).
- The mine is the custom entity `IndEvo_mine` (`MineCustomEntityPlugin`: sprite, glow, glow colour per state). Untouched mines are stripped before saving and regrown on load (`ModPlugin.beforeGameSave`, tag `IndEvo_Mine`).
- Shove: vanilla `ShoveFleetScript` (`impl/campaign/terrain/ShoveFleetScript.java`), used by the concussive consumable missile (`indevo/items/consumables/entities/ConcussiveMissileEntityPlugin.java:49`), and the stronger `ArtilleryThrowScript.throwFleet` of the concussive artillery (`indevo/industries/artillery/scripts/ArtilleryThrowScript.java:23`).
- The burning cloud of the plasma artillery (the mockup's napalm) is `PlasmaField` (`indevo/industries/artillery/projectiles/PlasmaField.java`, [ARTILLERY](industries/ARTILLERY.md)).

Plan (numbers from the mockup and the hazards plan next to it, all guesses):

- A patch of live mines in open space with no owner: about 30 mines across 2500 units, 400 to 600 units apart, no pattern. Wider than the artillery volley (250 to 400), per "more spread out".
- Two kinds only. A concussive mine throws the fleet about 650 units in a second, far enough to end in the next ring. A napalm mine leaves the burning cloud for about 7 s.
- Each mine is its own trap: trigger ring of 150 units, always shown, trips on any fleet that touches it (Q37). This is the difference to the belt, which rolls dice.
- A tripped mine is gone. The field grows one back every 3 days, about 30 s (Q39).
- Counterplay: the rings are always shown, so the field is a route problem that a careful fleet can thread. An interdiction pulse switches off the mines in range for 5 s, the belt rule. Or lead a pursuer through it.
- Where: across the approach to something worth taking. Arsenal stations that do not orbit a planet (those in orbit already get a belt, [STATIONS](exploration/STATIONS.md)), old battle debris, caches.

Build notes (inferred):

- Fix and reuse `MineFieldTerrainPlugin` for placement, the disc, the tooltip and the save stripping. The per mine trigger is new: a distance check of the fleets in the field against its mines, only in the player's location (section 0). Vanilla has no callback for "fleet near entity", so this is a scan; keep it to fleets inside the terrain.
- Throw through `ArtilleryThrowScript.throwFleet`, cloud through a single pool of `PlasmaField`. Whether `PlasmaField` can run one pool without its volley is not checked.
- NPC fleets cannot dodge single mines (section 0), so they either avoid the whole field or fly in (Q38).
- Naming: the napalm artillery became "plasma artillery" (Philipp, 2026-12-06). Whether the mine follows is not asked.

### 1.10 Static charge

**Status: concept (Philipp, 2026-12-03). Mockup only, nothing built, not seen in game.**

Philipp, on artillery concept B, 2026-12-02: "B is cool but we shelve it for now". 2026-12-03: a general hazard, not artillery (quote under 1.9).

Mockup: scene `static` ([section 4](#4-mockups)). It shows the artillery version: a shell tags the fleet. No scene shows a pocket yet. The carried charge, the feelers and the bolt carry over.

Plan (all guesses):

- Pockets of static drift in space and crackle faintly. A fleet that flies through one picks up the charge and it sticks.
- The fleet carries it for 8 s while the field round it grows, then it grounds into the nearest thing within 900 units.
- Targets: another fleet is interdicted for 5 s. A rock is broken. A mine in range is tripped from a safe distance (1.9) and a turret in range is knocked out for a few seconds (1.11); these two tie the hazards together. With nothing in range the carrier takes it (Q45).
- NPC fleets pick up charges too, so a pursuer can bring one to you (Q37).
- Counterplay: stay out of the pockets, or pick one up on purpose and carry it to something you want hit within 8 s.
- Where: debris fields, magnetic fields and round ion storms. An ion storm strike that leaves this charge on the fleet would give 1.8 a bite without new damage rules (Q44, Q29).

Build notes (inferred unless marked):

- The charge is one script on the fleet, like `MineImpact` (`indevo/exploration/minefields/MineImpact.java`).
- Interdict: `ECMExplosion.interdictTarget` (`indevo/industries/artillery/projectiles/ECMExplosion.java:166`), 5 s with the missile stun stacking (confirmed, [ARTILLERY](industries/ARTILLERY.md)).
- Rocks are IE meteors (`IndEvo_MeteorSwarm`), broken the way artillery blasts break them: `$missile_bonked` on the rock (confirmed, ARTILLERY.md Contracts).
- Look: the mockup's `ION` filament shader (`src/fxlib.js`) for the field and re-rolled line bolts for the feelers and the bolt. Port like the fog shader.
- A pocket is either a small terrain of its own or only a strike effect of the ion storm (Q44).

### 1.11 Gun nests (sentry batteries)

**Status: concept (Philipp, 2026-12-03). Mockup only, nothing built, not seen in game.**

Philipp, on artillery concept 6 (Machine gun), 2026-12-02: "6 awesome, but needs work because it's not very dodgeable atm and needs some kind of counterplay - "ammo relays" that you can dismantle to have the turrets run out of rounds? With the arty shooting ammo packs at the ammo relays, which themselves are near the turrets and supply them? Would have to cluster the turrets". 2026-12-03: a general hazard, not artillery (quote under 1.9). 2026-12-07 he calls them "gun nests".

Mockup: scene `gun` ([section 4](#4-mockups)). It shows the artillery version: a station lobs ammo packs at the relay. As a hazard there is no station and the relay lives off its own stock. Turrets, lock line, bursts, magazines and the dismantle carry over.

Plan (all guesses):

- A derelict gun cluster that guards something: three turrets round one ammo relay, covering about 1600 units.
- A turret tracks slowly, locks for 0.45 s with a bright line, then fires 10 rounds down that frozen line. A magazine holds 30 rounds, shown as a ring on the turret, and reloads from the relay, whose stock shows as crates.
- The relay holds six reloads and makes one new crate every 3 days, about 30 s (Q41). A cluster can be bled dry in one visit and is armed again the next time.
- Counterplay: step off the lock line and the burst passes behind you. Bait bursts from long range until magazines and crates are gone. Or dismantle the relay: the turrets fire what they have left and go dry for good.
- Where: next to things worth taking, such as IE's derelict laboratories and arsenals ([STATIONS](exploration/STATIONS.md)), ruins and caches. Not at artillery stations.
- With the other hazards: a concussive mine can throw a fleet into a lock line, a static charge knocks a turret out.

Build notes (inferred unless marked):

- The most new work of the hazards: turret and relay need sprites and custom entities, the mockup's are placeholders. One entity plugin per turret runs tracking, lock and burst, only in the player's location. Tracers are two streak sprites and a glow, no shader.
- Dismantle: a dialog option on the relay like the watchtower hack, which is the vanilla objective hack with IE rules rows (`cob_hackPrompt_watchtower`, `data/campaign/rules.csv`, confirmed). A dialog pauses the campaign (inferred, not traced), so the dismantle has no timer of its own; the risk is the approach under fire (Q43).
- Precedent for a destroyable guard with loot: the drone nest (`IndEvo_DroneNest`, `DroneNetScript.createNestDrops`, [ARTILLERY](industries/ARTILLERY.md)). The name "nest" is taken by it in code and player text, so this one needs its own id and name.
- What a round does is open (Q43). NPC fleets cannot dodge a lock line (section 0, Q38).

### 1.12 Curtain (benched divider): parked

**Status: parked. Benched as artillery (Philipp, 2026-12-03), not asked for as terrain. Mockup only.**

Philipp, on the artillery concept Divider, 2026-12-02: "divider - awesome, ngl, no notes. VFX seems rather staticy and may need work." 2026-12-03: "bench the divider for now it's a cool effect but not interesting enough for an arty".

Kept here so the scene is not lost: scene `wall` ([section 4](#4-mockups)). Two pylons link into a curtain for 9 s. The rule is one line: burn 4 or less passes, anything faster bounces. It works on every fleet without special cases, and NPC fleets do not need to path round it. As a hazard the pylons would stand between two points and the curtain would cycle. No plan beyond that until Q47 is answered.

### 1.13 Plasma fire (terrain for the plasma artillery burn)

**Status: plan (Philipp, 2026-12-12). Nothing built, not seen in game.**

Philipp, 2026-12-12: "plasma effect needs terrain & terrain effect - plan". My reading: the burning cloud of a campaign plasma volley becomes a real terrain, so it shows in the player's terrain list with a tooltip that states the burn, the burn runs as that terrain's effect, and a battle fought inside it has an effect too. Unlike the items above it belongs to an existing feature, so it lives in the artillery package (`indevo/industries/artillery/terrain/`, next to `SlowFieldTerrain`) and its doc is [ARTILLERY](industries/ARTILLERY.md). Baseline: IE `dev` at `78cd7ec`.

Today (confirmed, `indevo/industries/artillery/projectiles/PlasmaVolleyEntity.java`):

- The volley entity draws the fire and burns fleets itself: `advance` calls `burnFleets` every frame after the first landing (`:121`, `:158`). Each fleet that is not in a battle and stands where `PlasmaField.isBurning` is true loses `CR_LOSS_PER_SECOND` and `HULL_LOSS_PER_SECOND` (4% each) through `ArtilleryStrike.burnCR` and `burnHull`, gets its max burn halved (`BURN_SPEED_MULT`) and some embers.
- The player sees the CR event and the burn modifier, both named "Superheated plasma", and nothing in the terrain list. Two overlapping volleys burn twice.
- NPC fleets dodge through IE's own warning, 450 su round each cluster from the reveal until the heat ends (`warnFleets`, `:149`).
- The heat lasts 14.2 s of fire time after the first landing (`PlasmaField.HEAT_END`), which is 28.4 s at 1x because the campaign fire runs at `ANIM_SPEED` 0.5 (about 2.8 days, 14 s real at 2x). A fleet that stays in the whole time drops to the 1% hull floor (4% x 28.4 s).

Engine facts (confirmed, 0.98.5a sources):

- `BaseTerrain.advance` calls `applyEffect(fleet, days)` for every non-station fleet within `getRenderRange()` of the terrain entity that `containsEntity` holds, one terrain per effect category per fleet per frame (`impl/campaign/terrain/BaseTerrain.java:64-108`).
- The terrain list lists one row per terrain id that contains the player fleet and has a non-null `getTerrainName()`, with that plugin's tooltip (obf `ui/newui` terrain panel, `advanceImpl`, translation of obfuscated code). Overlapping fires show one row.
- Battles: vanilla only knows coronas and pulsar beams. `BattleCreationPluginImpl` adds the "reduced peak time" and "faster CR degradation" status lines when the player fleet sits in a `StarCoronaTerrainPlugin` or `PulsarBeamTerrainPlugin` (`impl/combat/BattleCreationPluginImpl.java:211-230`, `:334`). The effect itself comes from the member buffs `PeakPerformanceBuff` and `CRLossPerSecondBuff` that the corona's `applyEffect` sets for 0.1 days; IE's `RadioactiveTerrain` copies that (`indevo/exploration/meteor/terrain/RadioactiveTerrain.java`). Buffs on members carry into the battle on their own.
- An `EveryFrameCombatPlugin` named under `settings.json` `"plugins"` is created for every battle (knowledge skill `docs/concepts/janino.md`). IE has none there yet.
- Fleet AI flags: section 0. `CR_DRAIN` or `AVOID_VERY_CAREFULLY` steer round one circle on the terrain entity (obf `campaign/ai/TacticalModule`), which for one volley would be a disc of about 1300 su round all three clusters.

Plan:

- Terrain row `IndEvo_plasma_fire` in `data/campaign/terrain.json`, plugin `PlasmaFireTerrain extends BaseTerrain`, a `TERRAIN` row in `descriptions.csv`. Spawned and removed by its volley, the way `SmokeCloudEntityPlugin` handles `IndEvo_SmokeCloud`: `PlasmaVolleyEntity` adds it at the first landing (`field.tLand() >= 0`, also after a load if the field is missing), on the middle of the three clusters, and expires it when the heat ends or the volley ends.
- Same hit area as today: `containsPoint` asks the volley's `field.isBurning(point, radius)`. `getRenderRange` covers the three clusters and their gobs (cluster spread plus the largest pool), since `BaseTerrain.advance` skips fleets beyond it. The terrain draws nothing; the volley keeps all drawing.
- Effect: `applyEffect` turns `days` back into seconds (`CampaignClockAPI.convertToSeconds`) and calls the volley's burn for that fleet, the current loop body of `burnFleets` (CR, hull, burn halved, embers, achievement). Fleets in a battle stay skipped. `burnFleets` goes away, so the numbers and solar shielding scaling do not change.
- Effect category `IndEvo_plasma_fire`, so a fleet in two fires burns once (Q49).
- Terrain list row: name and colour (Q51), tooltip with the description, then Travel: the hull and CR loss per second, the 1% hull floor, the halved max burn, and the player fleet's own rate after solar shielding; Combat: the battle effect if Q48 picks one.
- Battle effect (Q48, recommended a): while in the fire, members also get `PeakPerformanceBuff` and `CRLossPerSecondBuff` like a full corona (peak time halved, CR degradation x1.5, times solar shielding; numbers are my guess). A small combat plugin under `settings.json` `"plugins"` shows two status lines named after the terrain while the battle started inside a fire.
- Sound: `loopOne` in the terrain row (Q52).
- NPC fleets: no AI flag; IE's per cluster warning stays (Q50).

Build notes:

- Save: `PlasmaVolleyEntity` gets a saved field for its terrain and the terrain class lands in saves while a fire burns (about 28 s). Old saves load: the field is null and the volley adds the terrain on its next frame. No migration (standing rule).
- Celestial Orbits: its blacklist lists short lived custom entities ([COMPATIBILITY](core/COMPATIBILITY.md)); a terrain is not a custom entity, so no row (inferred). The volley already has one.
- 1.9 mine fields would get the terrain for free through the napalm mine's single pool, if `PlasmaField` can run one pool alone (not checked, 1.9).
- Docs: ARTILLERY.md files table, registration and lifecycle, the plasma part of Flow and Contracts; COMBAT.md if the combat plugin is built; SETTINGS.md only if a setting comes with it (none planned). Player texts (name, description, tooltip) wait on Philipp's ok.

## 2. Open questions

Each has a recommended answer.

1. Doc home: this separate doc (recommended, the five share placement, rendering and damage rules), or items in NEW_FEATURES.md?
2. Existing saves: new games only (recommended, saves may break anyway), or also seed systems on first entry in old saves?
3. Closed with 1.1, see [FOG](exploration/FOG.md).
4. Closed with 1.1, see [FOG](exploration/FOG.md).
5. Closed with 1.1, see [FOG](exploration/FOG.md).
6. Closed with 1.1, see [FOG](exploration/FOG.md).
7. Maelstrom: damage only in the core with pull and drag everywhere in the whirlpool (recommended), or damage in the whole whirlpool?
8. Maelstrom: every black hole system (recommended, there are few), or a roll?
9. Maelstrom: asteroids as real IE meteors that collide (recommended), or vanilla belt dice rolls?
10. Moved with 1.3.
11. Moved with 1.3.
12. Rifts: throw the player and their detachments only, with NPC fleets flying through untouched (recommended, so patrols and quest fleets do not vanish). Vanilla AI cannot dodge single rifts (section 0). Alternatives: NPC fleets avoid the whole rift field (`AVOID_VERY_CAREFULLY`, keeps them out of a large part of the system), or every fleet is thrown.
13. Rifts: cost of being thrown. Recommended: none besides the trip back, no fuel. Alternative: a small CR hit like a jump without a jump point.
14. Rifts: grace before the throw. Recommended 0.5 s inside with a strong shimmer and sound, so clipping an edge is not punished.
15. Rifts: CR calls its ponds ruptures and has `UnstableFabricRippleTerrainRenderer`. Keep the name "Unstable Fabric" (recommended, it is a different thing in a different mod), or rename to avoid confusion? Also keep rifts clear of `catchrelease_StaticPond` terrain by id string (recommended, read only, no CR class).
16. Flares: which stars are unstable? Recommended `flareProbability >= 0.8`: about one in five ordinary stars and most blue giants and supergiants.
17. Flares: storm strike damage with planet shadow (recommended), or CR loss only like vanilla flares?
18. Flares: warning by star flare plus campaign message (recommended), or an intel entry with a countdown?
19. Settings: one LunaLib toggle and one intensity per terrain (recommended)?
20. Currents: build on vanilla `SlipstreamTerrainPlugin2` (recommended, it carries wrecks and handles burn already), or an own terrain?
21. Currents: flow burn. Recommended 10 to 15, below hyperspace streams.
22. Currents: bends throw a fast fleet out (recommended), or only slow it down?
23. Currents: drifting salvage as wrecks and small debris fields every few days (recommended), or wrecks only?
24. Nanites: with nothing left to eat, they eat hull (recommended, it makes the cloud a choice), or they just stop repairing?
25. Nanites: rate. Recommended 2500 hull and armour per day per fleet (a tenth of the consumable), 1 metals per 50 points, heavy machinery counts as 5 metals.
26. Nanites: NPC fleets repaired too, with no cargo cost (recommended), or player only?
27. Ion storms: blocked abilities. Recommended Go Dark, Sustained Burn, Emergency Burn, Sensor Burst and Interdiction Pulse. Not Transverse Jump, so there is always a way out, and not IE consumables.
28. Ion storms: transponder flicker for the player only (recommended), or a short detected range spike for every fleet instead?
29. Ion storms: harmless apart from the blocks and flicker (recommended), or a small CR loss per strike? A third option since 1.10: a strike leaves a static charge on the fleet (Q44).
30. Nanite drift and ion storms: reuse the fog code for cloud shape and drift (`FogNoise` and `FogGrid.Shape` in `indevo/exploration/fog/sim/`, the seeded mask and curl), each with its own lighter renderer and no fluid solver (recommended), reuse the whole fog grid and shader with another colour, or write own code? Not answered in the fog thread.
31. Currents on the map: hidden (recommended, they are found by flying), a faint line once the player has ridden one, or always shown like vanilla streams?
32. Flares: front shape. The fast front in every direction with planet shadows as the only cover, from the Sunshot mockup (recommended, one clear thing to do and it reads at a glance), the slow arc cloud of the first plan, or both as a small and a large event of one terrain?
33. Flares, fast front: warning time. Recommended 2 to 3 days (20 to 30 s) of the star darkening, with the cover lines behind planets shown from the start, so a fleet at normal burn can reach a shadow from most of the system. The mockup's 4.4 s only fits a fleet already near a planet.
34. Supernova: park it and build the ejection first (recommended; it needs calls on what is left of the star, planets and markets), or plan it now as a rare one time event in uninhabited systems?
35. Flares: shadow shape. Vanilla wedge from `RangeBlockerUtil`, widening with distance (recommended, all planets for free and the same rule as pulsar beams), or the mockup's parallel band behind each planet?
36. Flares, fast front: hit effect. Storm strike plus outward push, burn cut and sensors out for 6 s (recommended), or the mockup's lighter hit without hull damage?
37. Hazards (1.9 to 1.11): hit every fleet in the player's location (recommended, so they can be used on pursuers), or the player only?
38. Hazards: NPC fleets. Fleet AI avoids one circle per terrain and nothing finer (section 0). Recommended: NPC fleets avoid the whole mine field and the whole gun nest (`AVOID_VERY_CAREFULLY`). Whether a fleet that is chasing the player follows them in is not checked. Alternative: no flag, they blunder in.
39. Mine field: grows one mine back per 3 days (recommended, the field stays a place), or a cleared field is gone for good?
40. Mine field: mix and chains. Recommended about 3 concussive to 4 napalm (the scene's 6 to 8) and a blast never trips its neighbours, only fleets and a static bolt do. In the all concussive scene seven of fourteen mines go off in one run, so the share of concussive mines needs a cap.
41. Gun nest: with no station, the relay refills slowly (recommended, one crate per 3 days), never, or by a supply drone that can be shot down?
42. Gun nest: what dismantling the relay pays. Recommended: loot on the scale of the drone nest (a few Relic Components and salvage), my guess. Alternative: nothing but the silenced guns.
43. Gun nest: what a round does and how the dismantle works. Recommended: a burst that connects is one storm strike (section 0) on one ship, not one per round, and the dismantle is a dialog option with no timer. The mockup's dismantle takes about 2 s under fire, which a dialog cannot show.
44. Static charge: pockets of its own, a strike effect of the ion storms (1.8), or both? Recommended: the ion storm strike first (no new terrain), pockets later if it plays well.
45. Static charge: what the carrier takes with nothing in range. Recommended: the same 5 s interdict. Alternative: a CR hit.
46. Hazard mockups: redo the three scenes with no station in them now, or only when a hazard is picked to be built (recommended, the looks carry over)?
47. Curtain (1.12): take the benched divider into the plan as a hazard, or leave it parked (recommended until asked)?
48. Plasma fire (1.13), battle inside a fire: (a) corona style, peak time and CR degradation buffs plus two status lines from an IE combat plugin (recommended); (b) extend `StarCoronaTerrainPlugin` as `RadioactiveTerrain` does, so vanilla adds the status lines and an orange battle tint, at the cost of switching off its aurora, flares and range blocker and of AI jump point code treating it as a corona (obf `TacticalModule`, `StrategicModule`); (c) burning pools on the battle map from `IndEvo_CombatPlasmaBarrage` (most work, no link between campaign and battle positions); (d) none, the burn just pauses during a battle as today.
49. Plasma fire: overlapping fires burn once (recommended, the vanilla rule, effect category), or stack as today? A station reload can land a new volley in the last one's fire.
50. Plasma fire, NPC fleets: keep IE's 450 su warning per cluster and no AI flag (recommended), add `CR_DRAIN` or `AVOID_VERY_CAREFULLY` (one circle of about 1300 su round the whole volley), or one terrain per cluster so the circles fit?
51. Plasma fire, terrain list: plain name "Plasma Fire" with the numbers in the tooltip (recommended, placeholder until he names it), or name plus rate like vanilla magnetic storms ("Plasma Fire - 4%/s")? Description text is his.
52. Plasma fire, sound inside: vanilla `terrain_corona` loop as a placeholder until he supplies a fire loop (recommended), or none?
53. Plasma fire, smoke after the heat (about 8.6 s at 1x): no terrain (recommended), or a short smoke terrain that lowers detected range like the chaff cloud?

## 3. Suggested order

1. Ion storms (1.8): ability blocks are a few vanilla calls; cloud shape and drift per Q30.
2. Nanite drift (1.7): reuses the cloud from step 1 and the Nanites repair code.
3. Solar flares (1.5): vanilla wavefront and storm strike models to copy; the fast front concept needs Q32 first and a shader port.
4. Currents (1.6): starts with the probe that puts a vanilla stream in a system.
5. Black hole maelstroms (1.2): reuses IE meteors; comes after the rogue asteroids work (NEW_FEATURES.md 1.4), whose warning path fix makes the renderer take reports only from rocks on its own arc, so whirlpool rocks never light up a swarm's path. The orbit movement inside a whirlpool is still a new module here.
6. Unstable fabric (1.4): own heightmap, shader and jump handling.


Plasma fire (1.13) stands alone: it reuses the volley and needs only Q48 to Q50. It can go before everything above.

Hazards, after or between the terrain above:

1. Mine fields (1.9): terrain row, mine entity and pulse rule exist; throw and cloud come from the artillery types.
2. Static charge (1.10): one script and one effect; it wants the mines to ground into and ion storms (1.8) to come from.
3. Gun nests (1.11): new entities, sprites and a dialog, so last.

Each step: feature doc, ARCHITECTURE.md row, settings, changelog, live test by Philipp.

## 4. Mockups

Live WebGL scenes from the artillery concept work, kept as the reference for the looks. Mockups only: vanilla textures are stand ins, nothing ran in the game. Every scene is the artillery version of 2026-12-03, so most still show a station firing (Q46).

- Page: https://claude.ai/artifact/TUD9Y8xjagsbuuAVXdicy6 ("Terrain Hazard Mockups"), the five scenes below with far and near view, a Low Fidelity switch and a time scrubber.
- Source: project files `ie/terrain_mockups/` (`NOTES.md` has the build steps). It is a copy; the artillery work keeps its own in `ie/artillery_vfx/` and on https://claude.ai/artifact/M3wVQxpbWfKyXM4HLdvgvR, whose "Campaign hazards" tab held the first hazards plan.

| Item | Scene id | Scene file | Shaders and drawing |
|---|---|---|---|
| 1.5 Solar flares, fast front | `sun` | `src/scenes3.js` | `STAR`, `FLARE` in the scene file |
| 1.9 Mine fields | `mines` | `src/scenes1.js` | IE mine sprites, rings as lines, the napalm cloud shader, shock shells |
| 1.10 Static charge | `static` | `src/scenes3.js` | `ION` in `src/fxlib.js`, line bolts |
| 1.11 Gun nests | `gun` | `src/scenes3.js` | Streak sprites, lock line, placeholder turret and relay art |
| 1.12 Curtain | `wall` | `src/scenes3.js` | Curtain shader on one quad, line bolts |
