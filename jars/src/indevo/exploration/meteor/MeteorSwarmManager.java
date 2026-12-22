package indevo.exploration.meteor;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.PlanetSpecAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.util.DelayedActionScript;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import indevo.config.Setting;
import indevo.exploration.meteor.intel.MeteorShowerLocationIntel;
import indevo.exploration.meteor.renderers.MeteorSwarmWarningPathRenderer;
import indevo.exploration.meteor.rogue.RogueAsteroidSpawner;
import indevo.exploration.meteor.rogue.RogueDrizzleSpawner;
import indevo.exploration.meteor.rogue.RogueFormation;
import indevo.exploration.meteor.scripts.TutorialEncounterScript;
import indevo.exploration.meteor.spawners.*;
import indevo.utils.ModPlugin;
import indevo.utils.helper.*;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

import java.util.Map;
import java.util.Random;

//roll when player enters system
//never when inhabited
//roll again once a week
//chance 0.05 on system visit, 0.1 every 7 days means 2 months = guaranteed, then at least 5 months cd on system, 1 month overall

//pick centerpoint
//angle face away from sun
//create angles beween 10 and 30 drg
//add pre-swarm asteroid spawner

public class MeteorSwarmManager implements EconomyTickListener {

    //on every meteor, catch.release harpoons find meteors by this value
    public static final String METEOR_TAG = "IndEvo_MeteorSwarm";

    public static final String MEM_METEOR_TUTORIAL = "$IndEvo_MeteorTutorialComplete";
    public static final String MEM_RANDOM = "$IndEvo_MeteorRandom";
    public static final String MEM_TIMEOUT = "$IndEvo_MeteorTimeout";
    public static final String MEM_ROGUE_TIMEOUT = "$IndEvo_RogueMeteorTimeout";
    public static final String MEM_SHOWER_PENDING = "$IndEvo_MeteorShowerPending";
    public static final String MEM_TUTORIAL_FLEET = "$IndEvo_MeteorTutorialFleet";
    public static final String MEM_TUTORIAL_FLEET_DONE = "$IndEvo_roider_tutorial_complete";
    public static final float ROGUE_TIMEOUT_DAYS = 60f;
    public static final float SHOWER_PENDING_MARGIN_DAYS = 1f;

    public static class MeteorShowerData {
        public float chance;
        public float treasureModifier;

        public MeteorShowerData(float chance, float treasureModifier) {
            this.treasureModifier = treasureModifier;
            this.chance = chance;
        }
    }

    public enum MeteroidShowerType {
        ASTEROID(12, 1f),
        ICEROID(3, 5f),
        IRRADIOID(3, 0.3f),
        PLANETOID(3, 1f);

        public float chance;
        public float treasureModifier;

        MeteroidShowerType(float chance, float treasureModifier) {
            this.chance = chance;
            this.treasureModifier = treasureModifier;
        }
    }

    public static void register(){
        Global.getSector().getListenerManager().addListener(new MeteorSwarmManager(), true);
    }

    public static MeteorSwarmManager getInstance(){
       return Global.getSector().getListenerManager().getListeners(MeteorSwarmManager.class).get(0);
    }

    @Override
    public void reportEconomyTick(int iterIndex) {
        if (!Setting.METEOR_ENABLED.enabled()) return;

        LocationAPI loc = Global.getSector().getCurrentLocation();
        Random random = getRandom();
        boolean validMeteorLoc = isValidMeteorLoc(loc);

        //spawn tutorial if none has been spawned yet
        MemoryAPI mem = Global.getSector().getMemoryWithoutUpdate();
        if (validMeteorLoc && !mem.getBoolean(MEM_METEOR_TUTORIAL)) {
            Global.getSector().addScript(new TutorialEncounterScript());
            mem.set(MEM_METEOR_TUTORIAL, true);
            return;
        }

        // the tutorial shower skips isValidMeteorLoc, so nothing else may roll until the roiders are answered
        if (isTutorialOpen()) return;

        if (validMeteorLoc && random.nextFloat() < (Global.getSettings().isDevMode() ? 0.1f : Setting.METEOR_BASE_CHANCE_PER_ECONOMY_TICK.value())) {
            spawnShower(loc);
            return;
        }

        if (isValidRogueLoc(loc) && random.nextFloat() < Setting.METEOR_ROGUE_CHANCE_PER_ECONOMY_TICK.value()) {
            spawnRogue((StarSystemAPI) loc, random);
        }
    }

    public static boolean isTutorialOpen(){
        if (Global.getSector().hasScript(TutorialEncounterScript.class)) return true;

        SectorEntityToken fleet = Global.getSector().getMemoryWithoutUpdate().getEntity(MEM_TUTORIAL_FLEET);
        return fleet != null && fleet.isAlive() && !fleet.getMemoryWithoutUpdate().getBoolean(MEM_TUTORIAL_FLEET_DONE);
    }

    public static boolean isValidMeteorLoc(LocationAPI loc){
        MemoryAPI locMem = loc.getMemoryWithoutUpdate();
        MemoryAPI globalMem = Global.getSector().getMemoryWithoutUpdate();

        return isSuitableForRocks(loc)
                && !globalMem.getBoolean(MEM_TIMEOUT)
                && !locMem.getBoolean(MEM_TIMEOUT)
                && Misc.getMarketsInLocation(loc).isEmpty();
    }

    //inhabited systems and shower timeouts are fine, a pending or running shower or a recent rogue anywhere is not
    public static boolean isValidRogueLoc(LocationAPI loc){
        MemoryAPI locMem = loc.getMemoryWithoutUpdate();

        return loc instanceof StarSystemAPI
                && isSuitableForRocks(loc)
                && !locMem.contains(MeteorSwarmWarningPathRenderer.MEM_INSTANCE)
                && !locMem.getBoolean(MEM_SHOWER_PENDING)
                && !Global.getSector().getMemoryWithoutUpdate().getBoolean(MEM_ROGUE_TIMEOUT);
    }

    private static boolean isSuitableForRocks(LocationAPI loc){
        //no pulsar systems
        for (PlanetAPI p : loc.getPlanets()) {
            PlanetSpecAPI spec = ((PlanetAPI) p).getSpec();
            if (spec.isPulsar()) return false;
        }

        return !loc.isHyperspace()
                && !loc.hasTag(Tags.SYSTEM_CUT_OFF_FROM_HYPER)
                && !loc.hasTag(Tags.THEME_HIDDEN)
                && !loc.hasTag(Tags.THEME_SPECIAL)
                && !loc.hasTag(Tags.SYSTEM_ABYSSAL);
    }

    public void spawnRogue(StarSystemAPI system, Random random){
        MeteroidShowerType type = pickRogueType(random);
        MemoryAPI globalMem = Global.getSector().getMemoryWithoutUpdate();

        if (isDrizzleRoll(random)) {
            RogueDrizzleSpawner drizzle = RogueDrizzleSpawner.start(system, type, random);
            globalMem.set(MEM_ROGUE_TIMEOUT, true, drizzle.durationDays + ROGUE_TIMEOUT_DAYS);
            return;
        }

        RogueFormation formation = pickRogueFormation(random);
        if (RogueAsteroidSpawner.spawn(system, formation, type, random)) {
            globalMem.set(MEM_ROGUE_TIMEOUT, true, ROGUE_TIMEOUT_DAYS);
        }
    }

    public static boolean isDrizzleRoll(Random random){
        float total = RogueDrizzleSpawner.WEIGHT;
        for (RogueFormation formation : RogueFormation.values()) total += formation.weight;
        return random.nextFloat() * total < RogueDrizzleSpawner.WEIGHT;
    }

    public static RogueFormation pickRogueFormation(Random random){
        WeightedRandomPicker<RogueFormation> picker = new WeightedRandomPicker<>(random);
        for (RogueFormation formation : RogueFormation.values()) picker.add(formation, formation.weight);
        return picker.pick();
    }

    //planetoids are a shower, not a rock type
    public static MeteroidShowerType pickRogueType(Random random){
        WeightedRandomPicker<MeteroidShowerType> picker = new WeightedRandomPicker<>(random);
        for (MeteroidShowerType type : MeteroidShowerType.values()) if (type != MeteroidShowerType.PLANETOID) picker.add(type, type.chance);
        return picker.pick();
    }

    public void spawnShower(LocationAPI loc){
      spawnShower(loc, -1f, null, true);
    }

    public void spawnShower(LocationAPI loc, float intensityOverride, MeteroidShowerType forceType, boolean withIntel){
        Random random = getRandom();

        WeightedRandomPicker<MeteroidShowerType> picker = new WeightedRandomPicker<>(random);
        for (MeteroidShowerType type : MeteroidShowerType.values()) picker.add(type, type.chance);
        MeteroidShowerType type = forceType != null ? forceType : picker.pick();

        //parameters
        float intensity = intensityOverride > 0 ? intensityOverride : MiscIE.getRandomInRange(Setting.METEOR_MIN_INTENSITY.value(), Setting.METEOR_MAX_INTENSITY.value(), random);
        float width = Setting.METEOR_BASE_SHOWER_WIDTH.value() + Setting.METEOR_INTENSITY_WIDTH_MODIFIER.value() * intensity;
        int lootAmt = Math.max(1, Math.round(intensity * type.treasureModifier));
        float density = Math.min(Setting.METEOR_MAX_DENSITY.value(), intensity);
        float runtime = Setting.METEOR_BASE_RUNTIME.value() * Math.min(Setting.METEOR_MAX_RUNTIME_MULT.value(), intensity);

        //location
        float radius = MiscIE.getRandomInRange(Setting.METEOR_MIN_DISTANCE_FROM_SUN.value(), Setting.METEOR_MAX_DISTANCE_FROM_SUN.value(), random) + width / 2;
        float centerAngle = 360f * random.nextFloat();
        Vector2f arcCenterLoc = MathUtils.getPointOnCircumference(null, radius, centerAngle);

        float angleToCenter = Misc.getAngleInDegrees(arcCenterLoc, new Vector2f(0,0));
        float adjustment = MiscIE.getRandomInRange(Setting.METEOR_MIN_ANGLE.value(), Setting.METEOR_MAX_ANGLE.value(), random);
        float startAngle = MathUtils.clampAngle(angleToCenter + adjustment);
        float endAngle = MathUtils.clampAngle(angleToCenter - adjustment);

        Vector2f startLoc = intersectWithGridBoundary(arcCenterLoc, startAngle);
        Vector2f endloc = intersectWithGridBoundary(arcCenterLoc, endAngle);

        Circle circle = TrigHelper.findThreePointCircle(startLoc,arcCenterLoc, endloc);
        CircularArc arc = new CircularArc(circle, circle.getAngleForPoint(startLoc), circle.getAngleForPoint(endloc));

        ModPlugin.log("Spawning asteroid swarm: \nintensity " + intensity + " \nlootAmt " + lootAmt + " \ndensity " + density + " \nruntime " + runtime + " \nwidth " + width + " \nstartAngle " + startAngle + " \nendAngle " + endAngle);
        //if (devmode) Global.getSector().getPlayerFleet().addScript(new YeetScript(Global.getSector().getPlayerFleet(), arcCenterLoc));

        BaseArcingSwarmSpawner spawner = switch (type) {
            case ASTEROID -> new StandardSwarmSpawner((StarSystemAPI) loc, intensity, lootAmt, density, runtime, arc, width, random.nextLong());
            case ICEROID -> new IceSwarmSpawner((StarSystemAPI) loc, intensity, lootAmt, density, runtime, arc, width, random.nextLong());
            case IRRADIOID -> new RadioactiveSwarmSpawner((StarSystemAPI) loc, intensity, lootAmt, density, runtime, arc, width, random.nextLong());
            //case METHEROID -> new StandardSwarmSpawner((StarSystemAPI) loc, intensity, lootAmt, density, runtime, arc, width, random.nextLong());
            case PLANETOID -> new PlanetoidSwarmSpawner((StarSystemAPI) loc, arc, runtime, random.nextLong(), density, lootAmt);
        };

        boolean immediateMode = Setting.METEOR_IMMEDIATE_MODE.enabled();
        int daysLeft = immediateMode ? 0 : Math.max(2, random.nextInt(6));

        loc.addScript(new DelayedActionScript(daysLeft) {
            @Override
            public void doAction() {
                loc.addScript(spawner);
            }
        });

        reserveForShower(loc, daysLeft);

        if (withIntel) Global.getSector().getIntelManager().addIntel(new MeteorShowerLocationIntel(loc, intensity, type, daysLeft));
    }

    public static void reserveForShower(LocationAPI loc, float daysUntilStart){
        MemoryAPI locMem = loc.getMemoryWithoutUpdate();

        Global.getSector().getMemoryWithoutUpdate().set(MEM_TIMEOUT, true, Setting.METEOR_GENERAL_TIMEOUT_AFTER_SPAWN_DAYS.value());
        locMem.set(MEM_TIMEOUT, true, Setting.METEOR_LOCATION_TIMEOUT_AFTER_SPAWN_DAYS.value());

        // $IndEvo_warningRenderer only exists once the spawner runs, this covers the days before; getExpire is -1 when unset
        locMem.set(MEM_SHOWER_PENDING, true, Math.max(daysUntilStart + SHOWER_PENDING_MARGIN_DAYS, locMem.getExpire(MEM_SHOWER_PENDING)));
    }

    @Override
    public void reportEconomyMonthEnd() {

    }

    public Random getRandom() {
        Random random;
        Map<String, Object> mem = Global.getSector().getPersistentData();

        if (mem.containsKey(MEM_RANDOM)) random = (Random) mem.get(MEM_RANDOM);
        else {
            random = new Random();
            mem.put(MEM_RANDOM, random);
        }

        return random;
    }

    public static Vector2f intersectWithGridBoundary(Vector2f loc, float angleToCenter) {
        angleToCenter = (float) Math.toRadians(angleToCenter);
        float dx = (float) Math.cos(angleToCenter);
        float dy = (float) Math.sin(angleToCenter);

        float tMax = Float.POSITIVE_INFINITY;
        float gridLimit = Setting.METEOR_GRID_LIMIT.value();

        if (dx != 0) {
            float tx1 = (-gridLimit - loc.x) / dx;
            float tx2 = (gridLimit - loc.x) / dx;
            tMax = Math.min(tMax, Math.max(tx1, tx2));
        }

        if (dy != 0) {
            float ty1 = (-gridLimit - loc.y) / dy;
            float ty2 = (gridLimit - loc.y) / dy;
            tMax = Math.min(tMax, Math.max(ty1, ty2));
        }

        return new Vector2f(loc.x + dx * tMax, loc.y + dy * tMax);
    }
}
