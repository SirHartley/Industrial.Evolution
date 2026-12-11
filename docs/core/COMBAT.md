# Combat

IE's combat code in `data/scripts/` (weapon effect plugins, missile AI, combat plugins) and the weapons in `data/weapons/` that use it. Read it before changing a weapon, its projectile or its effect. It does not cover campaign artillery shots or the research projects that hand out the weapons; see [Artillery](../industries/ARTILLERY.md) and [Research](../dialogue/RESEARCH.md).

Checked against Starsector 0.98a-RC8 and IE `cbdc2e1`. Recheck engine facts after a game update.

## Overview

Fourteen weapons. Six are player weapons with tier and blueprint, given out by Galatia Academy research projects. Six are artillery station weapons (mortar, railgun, missile, concussive, plasma, singularity) fitted to `WS0005` of the artillery station hulls and skins, used when the player fights an artillery station in combat. Two are internal: `IndEvo_riftgun_minelayer` (Riftpulse on hit effect) and `IndEvo_artillery_danger_minelayer` (invisible danger mines for the ship AI). Effect plugins are bound in `.wpn` / `.proj` files; the missile AIs are picked in `ModPlugin.pickMissileAI`.

Concussive, plasma and singularity fire a placeholder shot that hands over to a combat effect plugin (`IndEvo_ArtilleryCombatEffect`). Concussive is disabled in the campaign ([Artillery](../industries/ARTILLERY.md#overview)), so its weapon only fires from a station that already had the type. The effect reuses the campaign shot's logic and drawing (`PlasmaField`, `SingularityField`, `ConcussiveShotEntity` statics, `ArtyFx`; see [Artillery VFX](../industries/ARTILLERY.md#artillery-vfx)).

## Files

| File | Owner / role |
|---|---|
| `data/scripts/weapons/IndEvo_causalityGunEffect.java` | `BeamEffectPlugin` of `IndEvo_causalitygun`: nebula visuals, EMP arcs that pierce shields with chance `hardFlux - 0.1` (times `SHIELD_PIERCED_MULT`), arc damage 25% of beam damage, EMP 50% of flux component |
| `data/scripts/weapons/IndEvo_cryoOnFireEffect.java` | `OnFireEffectPlugin` of `IndEvo_Cryo_Shot`: muzzle nebula and flash |
| `data/scripts/weapons/IndEvo_degradeEffect.java` | `OnHitEffectPlugin` of `IndEvo_degrader_shot`: on hull or armor hit (not shield, not fading) adds a layered render plugin that removes 100 armor over 11 ticks (~0.9 s) in a 5x5 cell area without corners, scaled by armor damage taken and hull size damage mults; reverse subtract nebula render, `disintegrator_loop` sound |
| `data/scripts/weapons/IndEvo_riftgunOnFireEffect.java` | Muzzle effect of `IndEvo_riftgun_shot` |
| `data/scripts/weapons/IndEvo_riftgunOnHitEffect.java` | On hit of `IndEvo_riftgun_shot`: 20% chance on ships to spawn an `IndEvo_riftgun_minelayer` mine behind the impact (rift mine, `RiftBeamMineExplosion`) |
| `data/scripts/weapons/IndEvo_targetingBeamEffect.java` | `EveryFrameWeaponEffectPlugin` of `IndEvo_artillery_railgun`: MagicLib fake targeting beam and up to 6 cosmetic EMP arcs while charging |
| `data/scripts/weapons/IndEvo_mortarProjectileOnFireEffect.java` | On fire of `IndEvo_mortar_projectile`: sets max flight time to reach the current target (autofire target or ship target) |
| `data/scripts/weapons/IndEvo_missileProjectileOnFireEffect.java` | On fire of `IndEvo_missile_projectile`: launch smoke through the engine's internal smoke particle group |
| `data/scripts/weapons/ai/IndEvo_mortarProjectileAI.java` | `MissileAIPlugin` for `IndEvo_mortar_projectile`: becomes collidable near enemies; at end of flight a large HE `DamagingExplosionSpec` (radius 1000, core 200, 3500/750 damage, sound `IndEvo_mortar_hit`) plus MagicRender visuals; blinks while flying |
| `data/scripts/weapons/ai/IndEvo_missileProjectileAI.java` | `MissileAIPlugin` for `IndEvo_missile_projectile`: detonates at end of flight, with an enemy within 100, or with no enemy ahead and one beside within 500; HE explosion (sound `IndEvo_missile_hit`) and an `IndEvo_CombatSlowFieldTerrain` |
| `data/scripts/weapons/IndEvo_plasmaOnFireEffect.java` | On fire of `IndEvo_plasma_projectile`: spawns `IndEvo_CombatPlasmaBarrage` (shells leave from `getFirePoint(0)`) at the target (else the aim point) with the target's velocity, removes the shell |
| `data/scripts/weapons/IndEvo_singularityOnFireEffect.java` | On fire of `IndEvo_singularity_projectile`: spawns `IndEvo_CombatSingularity` at target + velocity x `IndEvo_CombatSingularity.WARNING_SECONDS`, removes the shot |
| `data/scripts/weapons/ai/IndEvo_concussiveProjectileAI.java` | `MissileAIPlugin` for `IndEvo_concussive_projectile`: at end of flight or with an enemy within 120, spawns `IndEvo_CombatBladeCharge` with the apex 700 behind the shell along its facing, removes the shell |
| `data/scripts/weapons/ai/IndEvo_dangerMineAI.java` | No-op `MissileAIPlugin` for `IndEvo_artillery_danger_mine` |
| `data/scripts/weapons/combatEntities/IndEvo_DangerMines.java` | Invisible primed mines that mark a danger zone for the ship AI; one instance per effect |
| `data/scripts/weapons/combatEntities/IndEvo_ArtilleryCombatEffect.java` | Base of the three artillery combat effects (`BaseCombatLayeredRenderingPlugin`): warning under ships, effect above ships and missiles, `ArtyFx` without a campaign location, `IndEvo_DangerMines`, shove table by hull size, `target`, `aimPoint`, `isImmune`, `push`, `aimTurret` |
| `data/scripts/weapons/combatEntities/IndEvo_CombatBladeCharge.java` | Concussive: three blade outlines for 2.5 s, then a wave down each blade (length 2500, 0.55 s) that shoves ships away from the apex and flames out missiles; a ship without a shield facing the apex takes HE damage like a mortar shell (`IndEvo_mortarProjectileAI.EXPLOSION_MAX_DAMAGE` 3500 at the apex to `EXPLOSION_MIN_DAMAGE` 750 at the blade end), a shield facing the apex cuts the shove to 25% and takes hard flux by hull size instead. During the warning each non fighter ship within 300 of a blade gets one danger mine on the nearest point of that blade axis, sized to the blade width there (`placeMines`, at most 64) |
| `data/scripts/weapons/combatEntities/IndEvo_CombatPlasmaBarrage.java` | Plasma: the campaign volley at 2x scale; one drawn warning per cluster instead of a reticule sprite per pool (`PlasmaField.renderClusterWarning`: a thin dashed ring at the cluster's reach, slowly turning, and a small ring on its centre, `CLUSTER_RING_WIDTH` 4 su, yellow to red, like the singularity's rings), shown from the moment of firing and faded out by the landing; burning ships cannot vent, gain soft flux by hull size on top of their own dissipation (net 150 to 600 per second) and take 120 HE damage per second while unshielded. Each cluster shell leaving the muzzle (`PlasmaField.Host.launched`) gets a pressure vent (look P1 A of the combat VFX page, project files `ie/artillery_combat/`): a fire jet along the barrel (`indevo_arty_fire` jet mode, `JET_LENGTH` 175 su for `JET_SECONDS` 0.3 s, `burnGlow` sprites without the shader), a flash, sparks, smoke and sparks out of both side ports (`SIDE_PORT_FORWARD`, `SIDE_PORT_SIDE`), a small GraphicsLib ripple and a muzzle glow that builds by `HEAT_PER_SHELL` and fades at `HEAT_FADE_PER_SECOND`. Nothing is drawn once the station or module is dead. The weapon has no vanilla muzzle flash (`animationType` `NONE`), since the shells leave after the shot |
| `data/scripts/weapons/combatEntities/IndEvo_CombatSingularity.java` | Singularity: the campaign hole and timeline, projector link from `getFirePoint(0)`, with the lock phase (0 to `OPEN`) stretched to `WARNING_SECONDS` (7 s) so ships and the AI have time to leave. Ships drift toward the centre like a current (`drift` moves the location, no velocity, so nothing slingshots through) at `flowShare` of their max speed without boost, counted as at least `FLOW_MIN_SPEED` (100 su/s) so slow ships are moved too: `HORIZON / d` (`FLOW_EXP` 1), so 1 at `HORIZON` (350 su), up to `PULL_MAX` (2) inside, fading out to `PULL_RANGE` (1300 su), times the pull ramp, eased over the last `CENTER_EASE` (60 su). Outside the horizon full speed away gets a ship of 100 su/s or more out; a slower ship only where the drift is below its speed (a 60 su/s ship beyond about 580 su, a 30 su/s capital not at all inside 1100 su); boost, burn drives and zero flux help. Hulks, missiles and shots are bent by velocity (shots turn to it). The lock warning's inner ring shows the horizon. Count in (`renderCountIn`, look S2 B of the combat VFX page, picked as shown 2026-12-11): during the warning one ring per real second (`COUNT_RING_WIDTH` 3.5 su, later ones brighter) closes from `PULL_RANGE` to the horizon, the last one on the point, each gone just before it arrives, with a small glow pop on the point each second. At the collapse ships inside the horizon take `COLLAPSE_DAMAGE` (4000 energy) that bypasses shields (`applyDamage`, the explosion skips them through `addDamagedAlready`); the energy explosion (`PROJECTILE_FF`) hits the rest out to `COLLAPSE_RADIUS` (600 su), 4000 at the horizon falling to `COLLAPSE_MIN_DAMAGE` (1000), shields block it. Ships within 1500 are flung outward. The collapse look's bright ring stops at `COLLAPSE_RADIUS` and its faint ring at `FLING_RANGE` (`SingularityField.blastRadius`, `throwRadius`, see [Artillery VFX](../industries/ARTILLERY.md#artillery-vfx)). The turret plays the draw in (look S1 A of the combat VFX page, project files `ie/artillery_combat/`, `renderTurret`) in real seconds after the shot: the two purple lines of the turret sprite (`TURRET_LINES`) glow from the shot, at full strength while the link is on (`LINK_SECONDS` 5 s to 7 s), and cool down with the vent (`lineGlow`); six fog threads curl into the fire point over the last `WINDUP_SECONDS` (1.2 s) before the link with a black pinpoint there, the link eats them and a ring closes on the point; `VENT_DELAY` (0.45 s) after the hole opens threads leave the rear and side ports (`VENT_PORTS`) for `VENT_SECONDS` (2.55 s). Offsets are in sprite pixels from the turret pivot, forward and left. Nothing is drawn once the station, module or weapon is dead or disabled |
| `data/scripts/weapons/combatEntities/IndEvo_CombatSlowFieldTerrain.java` | `BaseEveryFrameCombatPlugin`: 15 s field, radius 1200 with 1 s ramp up; ships inside get max speed x0.5 (`IndEvo_slowfield_speed_mult`) and nebula flag; during ramp up ships hit are overloaded 0.5 s through `IndEvo_ForcedOverload` |
| `data/scripts/weapons/combatEntities/IndEvo_ForcedOverload.java` | `BaseEveryFrameCombatPlugin`: `forceOverload(dur)` on init, `stopOverload()` after `dur` |

## Data and ids

| Weapon id | Type / size | Script binding | Used by |
|---|---|---|---|
| `IndEvo_cryoartillery` | ballistic medium | proj `IndEvo_Cryo_Shot`: on hit vanilla `CryoblasterEffect`, on fire `IndEvo_cryoOnFireEffect`; MagicLib trails | Research `Ids.PROJ_SNOWBLIND` (`ResearchProjectTemplateRepo.java:258`) |
| `IndEvo_degrader` | ballistic small | proj `IndEvo_degrader_shot`: on hit `IndEvo_degradeEffect` | Research `PROJ_SPITFIRE` (`:295`) |
| `IndEvo_causalitygun` | energy beam large | `beamEffect` `IndEvo_causalityGunEffect`; GraphicsLib light | Research `PROJ_EUREKA` (`:332`) |
| `IndEvo_pulsedcarbine` | ballistic medium | none | Research `PROJ_PARALLAX` (`:369`) |
| `IndEvo_riftgun` | ballistic small | proj `IndEvo_riftgun_shot`: on hit and on fire riftgun effects; MagicLib trails | Research `PROJ_KEYHOLE` (`:406`) |
| `IndEvo_riftgun_minelayer` | missile medium, hint `SYSTEM` | proj `IndEvo_riftgun_minelayer_mine`, vanilla `RiftBeamMineExplosion` | `IndEvo_riftgunOnHitEffect.java:35` only |
| `hartpulse` | energy large | none; MagicLib trail | Research `PROJ_PULSE` (`:79`) |
| `IndEvo_artillery_mortar` | ballistic large, `SYSTEM` | proj `IndEvo_mortar_projectile` (missile): on fire effect, AI from `ModPlugin.pickMissileAI` | `data/hulls/IndEvo_artilleryStation_base.ship:21`, `skins/IndEvo_artilleryStation_mortar.skin:17` |
| `IndEvo_artillery_railgun` | ballistic large, `SYSTEM` | `everyFrameEffect` `IndEvo_targetingBeamEffect`; proj `IndEvo_railgun_projectile` (no script) | `skins/IndEvo_artilleryStation_railgun.skin:17` |
| `IndEvo_artillery_missile` | missile large, `SYSTEM` | proj `IndEvo_missile_projectile` (missile): on fire effect, AI from `ModPlugin.pickMissileAI` | `skins/IndEvo_artilleryStation_missile.skin:17` |
| `IndEvo_artillery_concussive` | missile large, `SYSTEM` | proj `IndEvo_concussive_projectile` (missile, collision `NONE`): on fire `IndEvo_mortarProjectileOnFireEffect`, AI from `ModPlugin.pickMissileAI` | `skins/IndEvo_artilleryStation_concussive.skin:17` |
| `IndEvo_artillery_plasma` | ballistic large, `SYSTEM`; 3 shots stored, one back every 25 s, chargedown 18 s so a new volley comes once the last fire burns down (`HEAT_END` 14.2 s) | proj `IndEvo_plasma_projectile` (collision `NONE`): on fire `IndEvo_plasmaOnFireEffect` | `skins/IndEvo_artilleryStation_plasma.skin:17` |
| `IndEvo_artillery_singularity` | energy large, `SYSTEM` | proj `IndEvo_singularity_projectile` (collision `NONE`): on fire `IndEvo_singularityOnFireEffect` | `skins/IndEvo_artilleryStation_singularity.skin:17` |
| `IndEvo_artillery_danger_minelayer` | missile small, hint `SYSTEM` | proj `IndEvo_artillery_danger_mine`, AI `IndEvo_dangerMineAI` | `IndEvo_DangerMines.add` only |

All rows in `data/weapons/weapon_data.csv`. Player weapons are tagged `no_dealer, restricted, codex_unlockable`; artillery weapons also `no_drop, no_drop_salvage`.

| Other id | Where |
|---|---|
| Sounds `IndEvo_mortar_hit`, `IndEvo_missile_hit`, `IndEvo_hartpulse` | `data/config/sounds.json:101`, `:109`, `:113` |
| Sounds `IndEvo_concussive_*`, `IndEvo_plasma_*`, `IndEvo_singularity_*` | `data/config/sounds.json:114` to `:151`, shared with the campaign shots |
| Sprites `fx/IndEvo_arty_glow`, `_ring`, `_line`, `_streak`, `IndEvo_plasma_canister` | `data/config/settings.json:186` to `:192`, shared with the campaign shots |
| Sprites `fx/IndEvo_mortar_wave`, `_smoke`, `_glow`, `_burn` | `data/config/settings.json:81` to `:84` |
| Projectile trails | `data/config/modFiles/magicTrail_data.csv` (MagicLib) |
| Lights and normal maps | `data/lights/IndEvo_lights.csv`, `IndEvo_textures.csv` (GraphicsLib) |
| Stat modifier id | `IndEvo_slowfield_speed_mult` |

## Registration and lifecycle

- `.wpn` / `.proj` plugin keys -> engine instantiates the effect classes.
- `ModPlugin.pickMissileAI` (`indevo/utils/ModPlugin.java:391`): projectile spec `IndEvo_mortar_projectile` -> `IndEvo_mortarProjectileAI`, `IndEvo_missile_projectile` -> `IndEvo_missileProjectileAI`, `IndEvo_concussive_projectile` -> `IndEvo_concussiveProjectileAI`, `IndEvo_artillery_danger_mine` -> `IndEvo_dangerMineAI`, priority `MOD_SPECIFIC`.
- `IndEvo_concussiveProjectileAI`, `IndEvo_plasmaOnFireEffect`, `IndEvo_singularityOnFireEffect` -> static `spawn` of the effect -> `engine.addLayeredRenderingPlugin`. The effect expires through `isExpired` and clears its mines in `cleanup`.
- `IndEvo_DangerMines.add` -> `engine.spawnProjectile(source, null, IndEvo_artillery_danger_minelayer, ...)`; mines are removed with `engine.removeEntity` when the danger hits or the effect ends.
- `IndEvo_missileProjectileAI.splode()` -> `engine.addPlugin(new IndEvo_CombatSlowFieldTerrain(...))` -> per ship hit during ramp up `engine.addPlugin(new IndEvo_ForcedOverload(...))`.
- `IndEvo_degradeEffect.onHit` -> `engine.addLayeredRenderingPlugin(new IndEvo_degradeEffect(proj, target, offset))`.

## Contracts

- `EveryFrameCombatPlugin.advance` runs while paused with real frame time (knowledge base `docs/concepts/combat-frame.md`, `CombatEngine.java:1231`). `IndEvo_CombatSlowFieldTerrain`, `IndEvo_ForcedOverload` and `IndEvo_ArtilleryCombatEffect` skip their timers while `engine.isPaused()`; a new combat plugin with a timer must do the same.
- Danger mines: the ship AI steers around primed mines in its collision analysis, so each artillery combat effect marks its zone with `IndEvo_DangerMines`. A mine has collision class `NONE` (no damage, ignored by point defense and autofire), the mine flags, `setMineExplosionRange` set to the zone radius and `setUntilMineExplosion` set to the seconds until the danger hits, at most `AI_SOON` (2.5 s): the AI ignores a mine it sits in until the mine is 3 s from going off, so a longer timer kept ships in the zone. `update` resets the flight time every frame so a mine never expires. The 4000 damage in the weapon row only sets how seriously the AI takes it. The AI pads a mine range by max(50, 25%) plus its own collision radius; `IndEvo_DangerMines.aiRange` takes that padding off. Inside overlapping mines the AI blocks up to 170 degrees toward each, and with no free heading left it stops dodging (`CollisionAnalysisModule`, translation of obfuscated code), so a long zone needs mines that leave the escape direction open, as the blade charge does with one mine per ship. Plasma puts one mine per pool at `aiRange(pool radius + 60)`, the singularity one mine on the centre at `aiRange(COLLAPSE_RADIUS)` from the shot to the collapse: it marks the damage zone, not the pull reach, since outside the horizon the drift is slower than any ship.
- Effects that move or kill missiles skip danger mines (`IndEvo_DangerMines.isDangerMine`); the concussive wave also skips `IndEvo_concussive_projectile`.
- The weapon's own aim leads the target for the csv projectile speed (600 su/s), the plasma and singularity effects aim at their own predicted point, so the turret does not point along the shot. `IndEvo_ArtilleryCombatEffect.aimTurret` turns it there with `WeaponAPI.setCurrAngle` at `TURRET_AIM_RATE` (40 degrees per second) each frame, skipped when the point is outside the slot arc: the singularity turret onto the hole centre until `OPEN` (the link is a straight line from the fire point), the plasma turret onto the middle of the three clusters until the last shell has left. Plasma shells still fan out to their clusters and fly drawn arcs, so only the middle of the volley matches the barrel. The engine turns the turret back to its own aim at the weapon's turn rate afterwards.
- Stations, station modules and ships with a parent station are immune to artillery pushes and pulls (`IndEvo_ArtilleryCombatEffect.isImmune`). The singularity collapse explosion (`PROJECTILE_FF`) is not filtered by `isImmune`.
- Combat distortion uses GraphicsLib `RippleDistortion` through `DistortionShader.addDistortion`. `ArtyFx` built with a null location skips the campaign distortion pass (`ArtyFx.java:104`).
- `IndEvo_missileProjectileOnFireEffect` uses non API classes `com.fs.starfarer.combat.CombatEngine`, `com.fs.graphics.particle.DynamicParticleGroup`, `SmoothParticle` (`IndEvo_missileProjectileOnFireEffect.java:3`, `:4`, `:10`). Recheck after a game update.
- The campaign side of artillery (shots from stations on the campaign map) does not use these classes; it has its own projectile entities and a campaign `IndEvo_slowfield` terrain (`data/campaign/terrain.json:25`). See [Artillery](../industries/ARTILLERY.md).
- MagicLib (`MagicRender`, `MagicFakeBeamPlugin`, trails) and LazyLib are required at runtime by these scripts. See [Compatibility](COMPATIBILITY.md).

## Known issues and dormant code

| Item | State |
|---|---|
| `IndEvo_CombatSlowFieldTerrain` end (`:112`) | Unmodifies speed on every ship within 99999, also ships inside another active field |
| `IndEvo_mortarProjectileAI`, `IndEvo_missileProjectileAI` | `target` is stored but never used for guidance |
| Concussive, plasma, singularity weapons | Placeholder sounds, concussive turret sprite and descriptions; numbers untested in game |

## Maintenance

Update this doc when a weapon, projectile binding, effect plugin or missile AI changes. Research rewards belong in [Research](../dialogue/RESEARCH.md); station hulls and campaign artillery in [Artillery](../industries/ARTILLERY.md). Follow [CLAUDE.md](../../CLAUDE.md#documentation-upkeep).
