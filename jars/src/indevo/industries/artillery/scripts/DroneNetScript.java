package indevo.industries.artillery.scripts;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CustomCampaignEntityAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ExplosionEntityPlugin;
import com.fs.starfarer.api.impl.campaign.abilities.InterdictionPulseAbility;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec;
import com.fs.starfarer.api.impl.campaign.procgen.themes.MiscellaneousThemeGenerator;
import com.fs.starfarer.api.impl.campaign.terrain.BaseRingTerrain;
import com.fs.starfarer.api.impl.campaign.terrain.DebrisFieldTerrainPlugin;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.ids.Ids;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.entities.VariableExplosionEntityPlugin;
import indevo.industries.artillery.entities.WatchtowerEntityPlugin;
import indevo.industries.artillery.terrain.DroneConeTerrain;
import indevo.industries.artillery.utils.ArtilleryStationPlacer;
import indevo.industries.artillery.utils.VisionBlockers;
import indevo.items.consumables.entityAbilities.DecoyMineAbility;
import indevo.items.consumables.fleet.MissileMemFlags;
import indevo.utils.trails.MagicCampaignTrailPlugin;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

import java.awt.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

public class DroneNetScript implements EveryFrameScript {

    public static class Spotter {
        public SectorEntityToken entity;
        public SectorEntityToken nest;
        public SectorEntityToken decoy;
        public Vector2f waypoint;
        public Vector2f lastSeen;
        public float heading;
        public float turnRate;
        public float speed;
        public float coneAngle;
        public float sweep;
        public float noticed;
        public float unseen;
        public float fuse = -1f;
        public boolean seesPlayer;
        public boolean following;
        public long lostAt;
        public transient float alert;
        public transient float pingCooldown;
        public transient float[] trailIds;
    }

    public static class NestLights {
        public final boolean[] sees = new boolean[NEST_LIGHTS];
        public final boolean[] locked = new boolean[NEST_LIGHTS];
        public final float[] alert = new float[NEST_LIGHTS];
        public final float[] angle = new float[NEST_LIGHTS];
        public final float[] reach = {1f, 1f, 1f};
        public final float[] unseen = new float[NEST_LIGHTS];
        public final Vector2f[] lastSeen = new Vector2f[NEST_LIGHTS];
        public float pingCooldown;
    }

    public static class NestRespawn {
        public final float radius;
        public final float orbitDays;
        public final long destroyedAt;

        public NestRespawn(float radius, float orbitDays, long destroyedAt) {
            this.radius = radius;
            this.orbitDays = orbitDays;
            this.destroyedAt = destroyedAt;
        }
    }

    public static final String MEM_KEY = "$IndEvo_droneNet";
    public static final String NEST_ENTITY_ID = "IndEvo_DroneNest";
    public static final String SPOTTER_ENTITY_ID = "IndEvo_SpotterDrone";
    public static final String DECOY_ENTITY_ID = "IndEvo_decoy_mine";
    public static final String NEST_DROP_GROUP = "IndEvo_droneNest";
    public static final String NEST_MACHINERY_GROUP = "IndEvo_droneNest_machinery";
    public static final String NEST_METALS_GROUP = "IndEvo_droneNest_metals";
    public static final String EXPLOSION_SOUND_ID = "IndEvo_mortar_hit";
    public static final String LOCK_SOUND_ID = "ui_neutrino_detector_ping";
    public static final float LOCK_SOUND_VOLUME = 3f;
    public static final String LOCK_PING_ID = "noticed_player";
    public static final float LOCK_PING_COOLDOWN = 3f;
    public static final Color EXPLOSION_COLOR = new Color(255, 160, 60);
    public static final Color ENGINE_COLOR = new Color(255, 125, 25);

    public static final float CHECK_SECONDS = 0.25f;
    public static final float FADE_SECONDS = 1f;
    public static final int SPOTTERS_PER_NEST = 2;
    public static final int NEST_LIGHTS = 3;
    public static final float NEST_LIGHT_ARC = 39f;
    public static final float NEST_LIGHT_LENGTH = 1000f;
    public static final float NEST_SWING_ARC = 45f;
    public static final float NEST_SWING_SECONDS = 11.4f;
    public static final float NEST_TURN_RATE = 45f;
    public static final float NEST_TRACK_REACH = 1.3f;
    public static final float RELAUNCH_DAYS = 3f;
    public static final float NEST_RESPAWN_DAYS = 60f;
    public static final int MIN_NEST_RELICS = 1;
    public static final int MAX_NEST_RELICS = 4;
    public static final int NEST_MACHINERY_VALUE = 1500;
    public static final int NEST_METALS_VALUE = 1200;
    public static final float DEBRIS_RADIUS = 150f;
    public static final float DEBRIS_DAYS = 30f;
    public static final long DEBRIS_SALVAGE_XP = 250;

    public static final float CONE_ARC = 50f;
    public static final float SWEEP_ARC = 30f;
    public static final float SWEEP_SECONDS = 8f;
    public static final float CONE_TURN_RATE = 30f;
    public static final float CONE_TURN_GAIN = 2f;
    public static final float NOTICE_SECONDS = 0.5f;
    public static final float LOSE_SECONDS = 3f;
    public static final float ALERT_SECONDS = 0.6f;
    public static final float FOLLOW_FRACTION = 0.45f;
    public static final float MIN_PROFILE_MULT = 0.5f;
    public static final float MAX_PROFILE_MULT = 1.5f;
    public static final float PROFILE_BASE = 1000f;
    public static final float CONE_RESIZE_SECONDS = 0.5f;

    public static final float ROAM_BURN = 6f;
    public static final float FOLLOW_BURN = 7f;
    public static final float ACCELERATION = 90f;
    public static final float TURN_RATE = 50f;
    public static final float TURN_GAIN = 1.5f;
    public static final float TURN_ACCELERATION = 150f;
    public static final float TURN_SLOWDOWN = 0.5f;
    public static final float SLOW_DISTANCE = 300f;
    public static final float ROAM_RADIUS = 4000f;
    public static final float WAYPOINT_REACHED = 250f;
    public static final float DECOY_STANDOFF = 300f;
    public static final float MIN_ZOOM = 0.5f;
    public static final float MAX_ZOOM = 3f;
    public static final float MIN_ZOOM_SCALE = 0.3f;
    public static final float ENGINE_BACK = 6f;
    public static final float ENGINE_SIDE = 6f;
    public static final float TRAIL_WIDTH = 2.5f;
    public static final float TRAIL_SECONDS = 0.45f;
    public static final float TRAIL_MIN_SPEED = 20f;

    public static final float CHAIN_RADIUS = 400f;
    public static final float CHAIN_DELAY = 0.2f;
    public static final float SPOTTER_EXPLOSION_SIZE = 70f;
    public static final float NEST_EXPLOSION_SIZE = 140f;

    private final StarSystemAPI system;
    private final String factionId;
    private final List<SectorEntityToken> nests = new ArrayList<>();
    private final List<Spotter> spotters = new ArrayList<>();
    private final List<NestRespawn> respawns = new ArrayList<>();
    private SectorEntityToken cones;

    private boolean active;
    private boolean done;
    private float playerFraction = -1f;
    private float coneLength = Setting.ARTILLERY_DRONE_CONE_LENGTH.value();
    private transient float coneTarget;
    private transient float coneRate;
    private float visibility;
    private float sinceCheck;
    private float nestSweep;
    private transient List<VisionBlockers.Blocker> blockers;
    private transient Map<SectorEntityToken, NestLights> nestLights;

    public DroneNetScript(StarSystemAPI system, String factionId) {
        this.system = system;
        this.factionId = factionId;
    }

    public static DroneNetScript getInstanceOrRegister(StarSystemAPI system, String factionId) {
        DroneNetScript script = get(system);
        if (script != null) return script;

        script = new DroneNetScript(system, factionId);
        system.addScript(script);
        system.getMemoryWithoutUpdate().set(MEM_KEY, script);
        return script;
    }

    public static DroneNetScript get(LocationAPI loc) {
        return loc.getMemoryWithoutUpdate().get(MEM_KEY) instanceof DroneNetScript script ? script : null;
    }

    public static void reportBlast(LocationAPI loc, Vector2f point, float radius) {
        DroneNetScript net = get(loc);
        if (net != null) net.light(point, radius, 0f);
    }

    public void addNest(float angle, float radius, float orbitDays, Random random) {
        SectorEntityToken center = system.getCenter();
        SectorEntityToken nest = system.addCustomEntity(Misc.genUID(), null, NEST_ENTITY_ID, factionId, null);
        nest.setOrbit(Global.getFactory().createCircularOrbitWithSpin(center, angle, radius, orbitDays, random.nextFloat() * 10f + 1f));
        if (Misc.getMarketsInLocation(system).isEmpty()) MiscellaneousThemeGenerator.makeDiscoverable(nest, 200f, 2000f);

        // the orbit has not moved the nest yet at placement
        Vector2f loc = Misc.getUnitVectorAtDegreeAngle(angle);
        loc.scale(radius);
        Vector2f.add(loc, center.getLocation(), loc);
        nest.setLocation(loc.x, loc.y);
        nests.add(nest);

        for (int i = 0; i < SPOTTERS_PER_NEST; i++) {
            Spotter spotter = new Spotter();
            spotter.nest = nest;
            spotters.add(spotter);
            launch(spotter);
        }
    }

    public void destroyNest(SectorEntityToken nest, boolean withDebris) {
        if (!nests.remove(nest)) return;
        if (nestLights != null) nestLights.remove(nest);

        float radius = Misc.getDistance(nest, system.getCenter());
        respawns.add(new NestRespawn(radius, nest.getOrbit().getOrbitalPeriod(), Global.getSector().getClock().getTimestamp()));

        spawnExplosion(nest.getLocation(), NEST_EXPLOSION_SIZE);
        if (withDebris) addDebris(nest);
        Misc.fadeAndExpire(nest, 1f);
    }

    public void addDebris(SectorEntityToken nest) {
        DebrisFieldTerrainPlugin.DebrisFieldParams params = new DebrisFieldTerrainPlugin.DebrisFieldParams(DEBRIS_RADIUS, 1f, DEBRIS_DAYS, 0f);
        params.source = DebrisFieldTerrainPlugin.DebrisFieldSource.MIXED;
        params.baseSalvageXP = DEBRIS_SALVAGE_XP;

        SectorEntityToken debris = Misc.addDebrisField(system, params, Misc.random);
        debris.setDiscoverable(null);
        debris.setDiscoveryXP(null);
        debris.getDropValue().clear();
        for (SalvageEntityGenDataSpec.DropData drop : createNestDrops()) debris.addDropRandom(drop);

        if (nest.getOrbit() != null) debris.setOrbit(nest.getOrbit().makeCopy());
        debris.setLocation(nest.getLocation().x, nest.getLocation().y);
    }

    public static List<SalvageEntityGenDataSpec.DropData> createNestDrops() {
        SalvageEntityGenDataSpec.DropData relics = new SalvageEntityGenDataSpec.DropData();
        relics.group = NEST_DROP_GROUP;
        relics.chances = MIN_NEST_RELICS;
        relics.maxChances = MAX_NEST_RELICS;
        relics.unaffectedByExtMode = true;

        return List.of(relics, createValueDrop(NEST_MACHINERY_GROUP, NEST_MACHINERY_VALUE), createValueDrop(NEST_METALS_GROUP, NEST_METALS_VALUE));
    }

    // one roll of value / base price units, times 0.5 to 1.5
    private static SalvageEntityGenDataSpec.DropData createValueDrop(String group, int value) {
        SalvageEntityGenDataSpec.DropData drop = new SalvageEntityGenDataSpec.DropData();
        drop.group = group;
        drop.chances = 1;
        drop.value = value;
        return drop;
    }

    public boolean isActive() {
        return active;
    }

    public float getPlayerFraction() {
        return playerFraction;
    }

    public List<Spotter> getSpotters() {
        return Collections.unmodifiableList(spotters);
    }

    public List<SectorEntityToken> getNests() {
        return Collections.unmodifiableList(nests);
    }

    public List<VisionBlockers.Blocker> getBlockers() {
        if (blockers == null) blockers = VisionBlockers.collect(system);
        return blockers;
    }

    public float getConeLength() {
        return coneLength;
    }

    public float getVisibility() {
        return visibility;
    }

    // same eased profile scaling as the spotter cones
    public float getNestLightLength() {
        return NEST_LIGHT_LENGTH * coneLength / Setting.ARTILLERY_DRONE_CONE_LENGTH.value();
    }

    public float getNestLightAngle(SectorEntityToken nest, int index) {
        return getNestLights(nest).angle[index];
    }

    // lights 120 degrees apart, each a third of a swing behind the last; base and phase per nest from its id
    public float getNestSweepAngle(SectorEntityToken nest, int index) {
        float phase = nestSweep / NEST_SWING_SECONDS + (getNestHash(nest) % 1000) / 1000f - (float) index / NEST_LIGHTS;
        return Misc.normalizeAngle(getNestLightBase(nest, index) + (float) Math.sin(phase * 2f * Math.PI) * NEST_SWING_ARC);
    }

    public static float getNestLightBase(SectorEntityToken nest, int index) {
        return Misc.normalizeAngle(getNestHash(nest) % 360 + index * 360f / NEST_LIGHTS);
    }

    private static int getNestHash(SectorEntityToken nest) {
        return nest.getId().hashCode() & Integer.MAX_VALUE;
    }

    public NestLights getNestLights(SectorEntityToken nest) {
        if (nestLights == null) nestLights = new HashMap<>();

        NestLights lights = nestLights.get(nest);
        if (lights != null) return lights;

        lights = new NestLights();
        nestLights.put(nest, lights);
        for (int i = 0; i < NEST_LIGHTS; i++) lights.angle[i] = getNestSweepAngle(nest, i);
        return lights;
    }

    @Override
    public void advance(float amount) {
        if (done) return;

        if (!system.isCurrentLocation()) {
            playerFraction = -1f;
            return;
        }

        sinceCheck += amount;
        if (sinceCheck >= CHECK_SECONDS) {
            check(sinceCheck);
            sinceCheck = 0f;
            if (done) return;
        }

        visibility = MathUtils.clamp(visibility + (active ? amount : -amount) / FADE_SECONDS, 0f, 1f);
        nestSweep += amount;

        for (SectorEntityToken nest : nests) moveNestLights(nest, amount);

        float gap = coneTarget - coneLength;
        float step = coneRate * amount;
        if (coneRate > 0f) coneLength = Math.abs(gap) <= step ? coneTarget : coneLength + Math.signum(gap) * step;

        for (Spotter spotter : spotters) {
            if (spotter.entity == null) continue;

            if (spotter.fuse >= 0f) {
                spotter.fuse -= amount;
                if (spotter.fuse < 0f) {
                    explode(spotter);
                    continue;
                }
            }

            spotter.pingCooldown -= amount;
            spotter.alert = MathUtils.clamp(spotter.alert + (spotter.seesPlayer ? amount : -amount) / ALERT_SECONDS, 0f, 1f);
            move(spotter, amount);
        }
    }

    private void check(float elapsed) {
        if (hasPlayerMarket()) {
            convertToWatchtowers();
            return;
        }

        CampaignFleetAPI player = Global.getSector().getPlayerFleet();

        popBonked();
        popPulsed();
        relaunch();
        respawnNests();

        if (nests.isEmpty() && getLiveSpotterCount() == 0 && respawns.isEmpty()) {
            finish();
            return;
        }

        active = !system.getMemoryWithoutUpdate().getBoolean(Ids.MEM_SYSTEM_DISABLE_WATCHTOWERS)
                && ArtilleryStationEntityPlugin.needsVisionAgainstPlayer(system);
        blockers = VisionBlockers.collect(system);
        setConeTarget(getConeLengthFor(player));
        playerFraction = -1f;

        List<SectorEntityToken> decoys = getDecoys();
        for (Spotter spotter : spotters) {
            if (spotter.entity == null) continue;
            spotter.decoy = pickDecoy(spotter, decoys);
            look(spotter, player, elapsed);
        }

        ensureCones();

        float nestLength = getNestLightLength();
        for (SectorEntityToken nest : nests) lookFromNest(nest, player, nestLength, elapsed);

        if (!active) return;
        markHostileFleets();
    }

    private boolean hasPlayerMarket() {
        for (MarketAPI market : Misc.getMarketsInLocation(system)) {
            if (market.isPlayerOwned()) return true;
        }

        return false;
    }

    private void convertToWatchtowers() {
        for (SectorEntityToken nest : nests) Misc.fadeAndExpire(nest, 1f);
        for (Spotter spotter : spotters) {
            if (spotter.entity != null) Misc.fadeAndExpire(spotter.entity, 1f);
        }

        nests.clear();
        spotters.clear();
        respawns.clear();
        finish();

        system.getMemoryWithoutUpdate().set(Ids.MEM_SYSTEM_ARTILLERY_VISION, ArtilleryStationPlacer.VisionType.WATCHTOWER.name());
        ArtilleryStationPlacer.placeTowers(system, factionId, WatchtowerEntityPlugin.ENTITY_ID, new Random());
    }

    private void popBonked() {
        for (Spotter spotter : spotters) {
            if (spotter.entity != null && spotter.entity.getMemoryWithoutUpdate().contains(MissileMemFlags.MEM_CAUGHT_BY_MISSILE)) light(spotter, 0f);
        }

        for (SectorEntityToken nest : new ArrayList<>(nests)) {
            if (nest.getMemoryWithoutUpdate().contains(MissileMemFlags.MEM_CAUGHT_BY_MISSILE)) destroyNest(nest, true);
        }
    }

    // no listener or target flag for the vanilla pulse, the pulsing fleet carries this flag for 0.1 days
    private void popPulsed() {
        for (CampaignFleetAPI fleet : system.getFleets()) {
            if (fleet.getMemoryWithoutUpdate().getBoolean(MemFlags.JUST_DID_INTERDICTION_PULSE))
                light(fleet.getLocation(), InterdictionPulseAbility.getRange(fleet), 0f);
        }
    }

    private void light(Vector2f point, float radius, float delay) {
        for (Spotter spotter : spotters) {
            if (spotter.entity != null && Misc.getDistance(point, spotter.entity.getLocation()) <= radius) light(spotter, delay);
        }
    }

    private void light(Spotter spotter, float delay) {
        if (spotter.fuse < 0f || spotter.fuse > delay) spotter.fuse = delay;
    }

    private void explode(Spotter spotter) {
        Vector2f loc = new Vector2f(spotter.entity.getLocation());

        spawnExplosion(loc, SPOTTER_EXPLOSION_SIZE);
        Misc.fadeAndExpire(spotter.entity, 0.1f);

        spotter.entity = null;
        spotter.decoy = null;
        spotter.fuse = -1f;
        spotter.seesPlayer = false;
        spotter.following = false;
        spotter.lastSeen = null;
        spotter.lostAt = Global.getSector().getClock().getTimestamp();

        light(loc, CHAIN_RADIUS, CHAIN_DELAY);
    }

    private void spawnExplosion(Vector2f loc, float size) {
        VariableExplosionEntityPlugin.VariableExplosionParams params = new VariableExplosionEntityPlugin.VariableExplosionParams(
                EXPLOSION_SOUND_ID, false, 0f, EXPLOSION_COLOR, system, loc, size, 0.5f);
        params.damage = ExplosionEntityPlugin.ExplosionFleetDamage.NONE;

        SectorEntityToken explosion = system.addCustomEntity(Misc.genUID(), "Explosion", "IndEvo_VariableExplosion", Factions.NEUTRAL, params);
        explosion.setLocation(loc.x, loc.y);
    }

    private void relaunch() {
        Iterator<Spotter> iterator = spotters.iterator();
        while (iterator.hasNext()) {
            Spotter spotter = iterator.next();
            if (spotter.entity != null) continue;

            if (!nests.contains(spotter.nest)) iterator.remove();
            else if (Global.getSector().getClock().getElapsedDaysSince(spotter.lostAt) >= RELAUNCH_DAYS) launch(spotter);
        }
    }

    // same orbit radius and period as the destroyed nest, at a new angle
    private void respawnNests() {
        Iterator<NestRespawn> iterator = respawns.iterator();
        while (iterator.hasNext()) {
            NestRespawn respawn = iterator.next();
            if (Global.getSector().getClock().getElapsedDaysSince(respawn.destroyedAt) < NEST_RESPAWN_DAYS) continue;

            iterator.remove();
            addNest(Misc.random.nextFloat() * 360f, respawn.radius, respawn.orbitDays, Misc.random);
        }
    }

    private void launch(Spotter spotter) {
        Vector2f loc = spotter.nest.getLocation();
        SectorEntityToken drone = system.addCustomEntity(Misc.genUID(), null, SPOTTER_ENTITY_ID, factionId, null);
        drone.setLocation(loc.x, loc.y);

        spotter.entity = drone;
        spotter.waypoint = null;
        spotter.lastSeen = null;
        spotter.heading = Misc.random.nextFloat() * 360f;
        spotter.turnRate = 0f;
        spotter.speed = 0f;
        spotter.coneAngle = spotter.heading;
        spotter.noticed = 0f;
        spotter.unseen = 0f;
        spotter.fuse = -1f;
        spotter.seesPlayer = false;
        spotter.following = false;
        drone.setFacing(spotter.heading);
    }

    private int getLiveSpotterCount() {
        int count = 0;
        for (Spotter spotter : spotters) if (spotter.entity != null) count++;
        return count;
    }

    private float getConeLengthFor(CampaignFleetAPI fleet) {
        float profile = fleet.getStats().getDetectedRangeMod().computeEffective(PROFILE_BASE) / PROFILE_BASE;
        return Setting.ARTILLERY_DRONE_CONE_LENGTH.value() * MathUtils.clamp(profile, MIN_PROFILE_MULT, MAX_PROFILE_MULT);
    }

    // drawing and sight use the same length, so the cone on screen is the cone that sees
    private void setConeTarget(float target) {
        if (target == coneTarget) return;

        coneTarget = target;
        coneRate = Math.abs(target - coneLength) / CONE_RESIZE_SECONDS;
    }

    private void ensureCones() {
        if (cones != null && !cones.isExpired() && cones.getContainingLocation() == system) return;

        cones = system.addTerrain(DroneConeTerrain.TERRAIN_ID, new BaseRingTerrain.RingParams(1f, 0f, system.getCenter(), "Spotter Cones"));
        cones.setCircularOrbit(system.getCenter(), 0f, 0f, 100f);
    }

    private List<SectorEntityToken> getDecoys() {
        List<SectorEntityToken> decoys = new ArrayList<>();
        for (CustomCampaignEntityAPI entity : system.getCustomEntities()) {
            if (DECOY_ENTITY_ID.equals(entity.getCustomEntityType()) && !entity.isExpired()) decoys.add(entity);
        }

        return decoys;
    }

    private SectorEntityToken pickDecoy(Spotter spotter, List<SectorEntityToken> decoys) {
        SectorEntityToken closest = null;
        float closestDist = DecoyMineAbility.BASE_RANGE;

        for (SectorEntityToken decoy : decoys) {
            float dist = Misc.getDistance(decoy, spotter.entity);
            if (dist > closestDist) continue;

            closestDist = dist;
            closest = decoy;
        }

        return closest;
    }

    private void look(Spotter spotter, CampaignFleetAPI player, float elapsed) {
        boolean saw = spotter.seesPlayer;
        spotter.seesPlayer = active && sees(spotter, player, coneLength);

        if (spotter.seesPlayer) {
            if (!saw) pingLock(spotter);

            float dist = Misc.getDistance(spotter.entity, player);
            playerFraction = Math.max(playerFraction, MathUtils.clamp(1f - dist / coneLength, 0f, 1f));
            spotter.noticed += elapsed;
            spotter.unseen = 0f;

            // a short graze fills the eye but does not pull the spotter off its route
            if (spotter.noticed >= NOTICE_SECONDS) {
                spotter.following = true;
                spotter.lastSeen = new Vector2f(player.getLocation());
            }
            return;
        }

        spotter.noticed = 0f;
        if (!spotter.following) return;

        spotter.unseen += elapsed;
        if (!active || spotter.unseen >= LOSE_SECONDS) {
            spotter.following = false;
            spotter.unseen = 0f;
            spotter.waypoint = spotter.lastSeen;
            spotter.lastSeen = null;
        }
    }

    // a light that sees the player turns to follow and reaches NEST_TRACK_REACH further until it loses him for LOSE_SECONDS
    private void moveNestLights(SectorEntityToken nest, float amount) {
        NestLights lights = getNestLights(nest);
        Vector2f from = nest.getLocation();
        Vector2f player = Global.getSector().getPlayerFleet().getLocation();
        lights.pingCooldown -= amount;

        for (int i = 0; i < NEST_LIGHTS; i++) {
            lights.alert[i] = MathUtils.clamp(lights.alert[i] + (lights.sees[i] ? amount : -amount) / ALERT_SECONDS, 0f, 1f);
            float reachTarget = lights.locked[i] ? NEST_TRACK_REACH : 1f;
            float reachStep = (NEST_TRACK_REACH - 1f) / CONE_RESIZE_SECONDS * amount;
            lights.reach[i] += MathUtils.clamp(reachTarget - lights.reach[i], -reachStep, reachStep);

            Vector2f focus = lights.sees[i] ? player : lights.locked[i] ? lights.lastSeen[i] : null;
            float wanted = focus != null ? Misc.getAngleInDegrees(from, focus) : getNestSweepAngle(nest, i);
            float turn = MathUtils.getShortestRotation(lights.angle[i], wanted);
            lights.angle[i] = Misc.normalizeAngle(lights.angle[i] + MathUtils.clamp(turn, -NEST_TURN_RATE * amount, NEST_TURN_RATE * amount));
        }
    }

    private void lookFromNest(SectorEntityToken nest, CampaignFleetAPI player, float length, float elapsed) {
        NestLights lights = getNestLights(nest);
        boolean saw = false;
        boolean sees = false;

        for (int i = 0; i < NEST_LIGHTS; i++) {
            saw |= lights.sees[i];
            float reach = length * lights.reach[i];
            lights.sees[i] = active && nestLightSees(nest, i, player, reach);
            sees |= lights.sees[i];

            if (lights.sees[i]) {
                lights.locked[i] = true;
                lights.unseen[i] = 0f;
                lights.lastSeen[i] = new Vector2f(player.getLocation());
                playerFraction = Math.max(playerFraction, MathUtils.clamp(1f - Misc.getDistance(nest, player) / reach, 0f, 1f));
            } else if (lights.locked[i]) {
                lights.unseen[i] += elapsed;
                if (!active || lights.unseen[i] >= LOSE_SECONDS) {
                    lights.locked[i] = false;
                    lights.lastSeen[i] = null;
                }
            }
        }

        if (!sees) return;

        if (saw || lights.pingCooldown > 0f) return;
        lights.pingCooldown = LOCK_PING_COOLDOWN;
        Global.getSoundPlayer().playUISound(LOCK_SOUND_ID, 1f, LOCK_SOUND_VOLUME);
        Global.getSector().addPing(nest, LOCK_PING_ID, DroneConeTerrain.LOCK_COLOR);
    }

    private boolean nestLightSees(SectorEntityToken nest, int index, SectorEntityToken target, float length) {
        Vector2f from = nest.getLocation();
        float dist = Misc.getDistance(from, target.getLocation());
        if (dist > length + target.getRadius()) return false;
        if (dist > target.getRadius() + nest.getRadius() && !Misc.isInArc(getNestLightAngle(nest, index), NEST_LIGHT_ARC, from, target.getLocation())) return false;

        return !VisionBlockers.isBlocked(blockers, from, target.getLocation());
    }

    // the cone turns red now; the cooldown keeps a fleet on the cone edge from pinging every check
    private void pingLock(Spotter spotter) {
        if (spotter.pingCooldown > 0f || spotter.following) return;

        spotter.pingCooldown = LOCK_PING_COOLDOWN;
        Global.getSoundPlayer().playUISound(LOCK_SOUND_ID, 1f, LOCK_SOUND_VOLUME);
        Global.getSector().addPing(spotter.entity, LOCK_PING_ID, DroneConeTerrain.LOCK_COLOR);
    }

    private boolean sees(Spotter spotter, SectorEntityToken target, float length) {
        Vector2f from = spotter.entity.getLocation();
        float dist = Misc.getDistance(from, target.getLocation());
        if (dist > length + target.getRadius()) return false;
        if (dist > target.getRadius() + spotter.entity.getRadius() && !Misc.isInArc(spotter.coneAngle, CONE_ARC, from, target.getLocation())) return false;

        return !VisionBlockers.isBlocked(blockers, from, target.getLocation());
    }

    private void markHostileFleets() {
        float length = Setting.ARTILLERY_DRONE_CONE_LENGTH.value();

        for (CampaignFleetAPI fleet : system.getFleets()) {
            if (fleet.isPlayerFleet() || fleet.isStationMode() || fleet.getAI() == null) continue;
            if (!fleet.getFaction().isHostileTo(factionId)) continue;

            MemoryAPI mem = fleet.getMemoryWithoutUpdate();
            if (mem.getBoolean(EyeIndicatorScript.WAS_SEEN_BY_HOSTILE_ENTITY)) continue;

            String source = getSourceSeeing(fleet, length);
            if (source == null) continue;

            mem.set(EyeIndicatorScript.WAS_SEEN_BY_HOSTILE_ENTITY, true, EyeIndicatorScript.BASE_NPC_KNOWN_DURATION);
            fleet.addFloatingText("Detected by " + source, Misc.getNegativeHighlightColor(), 1f);
        }
    }

    private String getSourceSeeing(CampaignFleetAPI fleet, float length) {
        for (Spotter spotter : spotters) {
            if (spotter.entity != null && sees(spotter, fleet, length)) return "Spotter Drone";
        }

        for (SectorEntityToken nest : nests) {
            for (int i = 0; i < NEST_LIGHTS; i++) {
                if (nestLightSees(nest, i, fleet, NEST_LIGHT_LENGTH)) return "Drone Nest";
            }
        }

        return null;
    }

    private void finish() {
        done = true;
        active = false;
        playerFraction = -1f;
        if (cones != null) system.removeEntity(cones);
        system.getMemoryWithoutUpdate().unset(MEM_KEY);
    }

    // the spotter only knows where it last saw the player, never where the player is now
    private void move(Spotter spotter, float amount) {
        SectorEntityToken drone = spotter.entity;
        Vector2f loc = drone.getLocation();
        Vector2f focus = spotter.decoy != null ? spotter.decoy.getLocation() : spotter.following ? spotter.lastSeen : null;
        Vector2f dest;
        float wantedSpeed;

        if (focus != null) {
            float standoff = spotter.decoy != null ? DECOY_STANDOFF : coneLength * FOLLOW_FRACTION;
            dest = focus;
            // closes to the standoff and then holds, it never backs off from an approaching fleet
            wantedSpeed = Misc.getSpeedForBurnLevel(FOLLOW_BURN) * MathUtils.clamp((Misc.getDistance(loc, focus) - standoff) / SLOW_DISTANCE, 0f, 1f);
        } else {
            if (spotter.waypoint == null || Misc.getDistance(loc, spotter.waypoint) < WAYPOINT_REACHED) spotter.waypoint = pickWaypoint(spotter);
            dest = spotter.waypoint;
            wantedSpeed = Misc.getSpeedForBurnLevel(ROAM_BURN);
        }

        float coneOffset = MathUtils.getShortestRotation(spotter.heading, spotter.coneAngle);
        float turn = Misc.getDistance(loc, dest) > 1f ? MathUtils.getShortestRotation(spotter.heading, Misc.getAngleInDegrees(loc, dest)) : 0f;
        wantedSpeed *= 1f - TURN_SLOWDOWN * Math.min(1f, Math.abs(turn) / 90f);

        // TURN_ACCELERATION above TURN_GAIN * TURN_RATE, or the heading overshoots and swings back
        float wantedTurnRate = MathUtils.clamp(turn * TURN_GAIN, -TURN_RATE, TURN_RATE);
        spotter.turnRate += MathUtils.clamp(wantedTurnRate - spotter.turnRate, -TURN_ACCELERATION * amount, TURN_ACCELERATION * amount);
        spotter.heading = Misc.normalizeAngle(spotter.heading + spotter.turnRate * amount);
        spotter.speed += MathUtils.clamp(wantedSpeed - spotter.speed, -ACCELERATION * amount, ACCELERATION * amount);

        Vector2f step = Misc.getUnitVectorAtDegreeAngle(spotter.heading);
        step.scale(spotter.speed * amount);
        drone.setLocation(loc.x + step.x, loc.y + step.y);
        drone.setFacing(spotter.heading);

        float wantedOffset;
        if (focus != null) {
            wantedOffset = MathUtils.getShortestRotation(spotter.heading, Misc.getAngleInDegrees(loc, focus));
        } else {
            spotter.sweep += amount;
            wantedOffset = (float) Math.sin(spotter.sweep * 2f * Math.PI / SWEEP_SECONDS) * SWEEP_ARC;
        }

        // the lamp turns on the hull, so the cone swings with the heading and no faster than CONE_TURN_RATE on top
        coneOffset += MathUtils.clamp(MathUtils.getShortestRotation(coneOffset, wantedOffset) * CONE_TURN_GAIN, -CONE_TURN_RATE, CONE_TURN_RATE) * amount;
        spotter.coneAngle = Misc.normalizeAngle(spotter.heading + coneOffset);

        if (spotter.speed < TRAIL_MIN_SPEED) return;

        if (spotter.trailIds == null) spotter.trailIds = new float[]{MagicCampaignTrailPlugin.getUniqueID(), MagicCampaignTrailPlugin.getUniqueID()};
        for (int i = 0; i < 2; i++) {
            MagicCampaignTrailPlugin.AddTrailMemberSimple(drone, spotter.trailIds[i], Global.getSettings().getSprite("fx", "IndEvo_stream_core"),
                    getEnginePoint(spotter, ENGINE_BACK, i == 0 ? ENGINE_SIDE : -ENGINE_SIDE), 0f, spotter.heading, TRAIL_WIDTH * getZoomScale(), 0.5f, ENGINE_COLOR, 0.5f, TRAIL_SECONDS, true, new Vector2f(0f, 0f));
        }
    }

    // vanilla minCampaignZoom and maxCampaignZoom, fixed so a mod that raises the limit keeps full size past 3
    public static float getZoomScale() {
        float zoom = Global.getSector().getCampaignUI().getZoomFactor();
        return MIN_ZOOM_SCALE + (1f - MIN_ZOOM_SCALE) * MathUtils.clamp((zoom - MIN_ZOOM) / (MAX_ZOOM - MIN_ZOOM), 0f, 1f);
    }

    // selkie_gazer sprite px from its center at 0.4 sprite scale, rear pods 15 px back and 15 px to each side; scaled by getZoomScale
    public static Vector2f getEnginePoint(Spotter spotter, float back, float side) {
        float scale = getZoomScale();
        back *= scale;
        side *= scale;
        Vector2f loc = spotter.entity.getLocation();
        double rad = Math.toRadians(spotter.heading);
        float cos = (float) Math.cos(rad);
        float sin = (float) Math.sin(rad);
        return new Vector2f(loc.x - cos * back - sin * side, loc.y - sin * back + cos * side);
    }

    public static float getThrottle(Spotter spotter) {
        return MathUtils.clamp(spotter.speed / Misc.getSpeedForBurnLevel(FOLLOW_BURN), 0f, 1f);
    }

    private Vector2f pickWaypoint(Spotter spotter) {
        Vector2f home = nests.contains(spotter.nest) ? spotter.nest.getLocation() : spotter.entity.getLocation();
        return Misc.getPointWithinRadius(home, ROAM_RADIUS);
    }

    @Override
    public boolean isDone() {
        return done;
    }

    @Override
    public boolean runWhilePaused() {
        return false;
    }
}
