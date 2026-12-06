package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.ArmorGridAPI;
import com.fs.starfarer.api.combat.AutofireAIPlugin;
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.CollisionClass;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.CombatFleetManagerAPI;
import com.fs.starfarer.api.combat.DamageType;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ShipAIConfig;
import com.fs.starfarer.api.combat.ShipAIPlugin;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipCommand;
import com.fs.starfarer.api.combat.ShipwideAIFlags;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.combat.WeaponGroupAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.mission.FleetSide;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.combat.CombatEngine;
import data.scripts.weapons.combatEntities.IndEvo_ArtilleryCombatEffect;
import data.scripts.weapons.combatEntities.IndEvo_CombatBladeCharge;
import data.scripts.weapons.combatEntities.IndEvo_CombatSingularity;
import data.scripts.weapons.combatEntities.IndEvo_DangerMines;
import indevo.industries.artillery.projectiles.ConcussiveShotEntity;
import indevo.industries.artillery.projectiles.SingularityField;
import org.apache.log4j.Logger;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// registered in data/config/settings.json, only active in the artycombat group: a real battle against one artillery station skin
public class ArtyBattlePlugin extends BaseEveryFrameCombatPlugin {
    private static final Logger log = Global.getLogger(ArtyBattlePlugin.class);
    // set by the campaign step before the battle, read here
    static volatile String type = null;
    static volatile boolean fought = false;

    static final float MAX_SECONDS = 110f;
    static final float CAM_WIDTH = 6000f;

    private final Ctx c = new Ctx();
    private CombatEngineAPI engine;
    private boolean active;
    private int frame = 0;
    private float t = 0f;
    private long holdUntil = 0L;
    private ShipAPI station;
    private WeaponAPI gun;
    private Vector2f stationStart;
    private boolean gunWasCooling = false;
    private int fires = 0;
    private int autofireOnMines = 0;
    private float endAt = -1f;
    private boolean ended = false;

    private final Set<MissileAPI> knownMines = new HashSet<>();
    private final List<Effect> effects = new ArrayList<>();
    private final Map<String, ShipAPI> dummies = new HashMap<>();
    private final Map<String, Float> num = new HashMap<>();
    private final Set<String> done = new HashSet<>();
    private final List<MissileAPI> testMissiles = new ArrayList<>();

    static final class Effect {
        final int n;
        final float start;
        final List<MissileAPI> mines = new ArrayList<>();
        final List<Vector2f> pos = new ArrayList<>();
        final List<Float> range = new ArrayList<>();
        float hitAt = -1f;
        float end = -1f;
        int insideStart = -1, insideHit = -1, insideNow = 0, aiShips = 0;
        String insideStartNames = "", insideHitNames = "";
        Vector2f focus;
        float axis;

        Effect(int n, float start) {
            this.n = n;
            this.start = start;
        }
    }

    // keeps a test ship still and silent
    static final class Idle implements ShipAIPlugin {
        private final ShipwideAIFlags flags = new ShipwideAIFlags();

        public void setDoNotFireDelay(float amount) {
        }

        public void forceCircumstanceEvaluation() {
        }

        public void advance(float amount) {
        }

        public boolean needsRefit() {
            return false;
        }

        public ShipwideAIFlags getAIFlags() {
            return flags;
        }

        public void cancelCurrentManeuver() {
        }

        public ShipAIConfig getConfig() {
            return new ShipAIConfig();
        }
    }

    @Override
    public void init(CombatEngineAPI engine) {
        this.engine = engine;
        String groups = System.getProperty("ie.check", "");
        active = Arrays.asList(groups.split(",")).contains("artycombat") && type != null && !engine.isSimulation() && engine.isInCampaign();
        if (!active) return;
        ((CombatEngine) engine).setShowDeploymentDialog(false);
        c.note("arty battle plugin active for " + type);
    }

    private int deploy(int owner, Vector2f at, float spacing, float facing) {
        CombatFleetManagerAPI fm = engine.getFleetManager(owner);
        int i = 0;
        for (FleetMemberAPI m : fm.getReservesCopy()) {
            fm.spawnFleetMember(m, new Vector2f(at.x + (i - 1.5f) * spacing, at.y), facing, 0f);
            i++;
        }
        return i;
    }

    private void shot(String name) {
        log.info("LIVE_CHECK shot " + name);
        holdUntil = System.currentTimeMillis() + 3000L;
        engine.setPaused(true);
    }

    private void camera(Vector2f at) {
        float h = CAM_WIDTH * Global.getSettings().getScreenHeight() / Global.getSettings().getScreenWidth();
        engine.getViewport().setExternalControl(true);
        engine.getViewport().set(at.x - CAM_WIDTH / 2f, at.y - h / 2f, CAM_WIDTH, h);
    }

    @Override
    public void advance(float amount, List<InputEventAPI> events) {
        if (!active || ended) return;
        frame++;
        if (holdUntil > 0L) {
            if (System.currentTimeMillis() < holdUntil) {
                engine.setPaused(true);
                return;
            }
            holdUntil = 0L;
        }
        if (engine.isPaused()) engine.setPaused(false);

        if (frame == 2) {
            int b = deploy(1, new Vector2f(0f, 2500f), 1500f, 270f);
            int a = deploy(0, new Vector2f(0f, -1200f), 500f, 90f);
            c.note("arty battle deployed " + a + " player and " + b + " station side ships");
            for (ShipAPI s : engine.getShips()) {
                if (s.getOwner() != 1 || s.isHulk()) continue;
                if (s.isStation() && s.getParentStation() == null) station = s;
            }
            if (station != null) {
                stationStart = new Vector2f(station.getLocation());
                for (WeaponAPI w : station.getAllWeapons()) if (w.getId().equals("IndEvo_artillery_" + type)) gun = w;
                if (gun == null) for (ShipAPI m : station.getChildModulesCopy()) for (WeaponAPI w : m.getAllWeapons()) if (w.getId().equals("IndEvo_artillery_" + type)) gun = w;
            }
            c.expect(station != null && station.getHullSpec().getHullId().contains(type), "B " + type + " station skin deployed (" + (station == null ? "none" : station.getHullSpec().getHullId()) + ")");
            c.expect(gun != null, "B " + type + " station carries IndEvo_artillery_" + type);
            return;
        }
        if (frame < 2) return;

        ShipAPI player = engine.getPlayerShip();
        if (player != null && player.getShipAI() == null && !dummies.containsValue(player)) player.resetDefaultAI();

        if (engine.isPaused()) return;
        t += amount;

        trackGun();
        trackMines();
        for (Effect e : effects) if (e.end < 0f) occupancy(e);
        if (frame % 10 == 0) autofireCheck();
        if (!effects.isEmpty()) dummyWork(effects.get(0));

        long ended = effects.stream().filter(e -> e.end > 0f).count();
        if (endAt < 0f && ((ended >= 2 && done.contains("dummies")) || t > MAX_SECONDS)) finish();
        if (endAt > 0f && t >= endAt) {
            this.ended = true;
            engine.getViewport().setExternalControl(false);
            fought = true;
            engine.endCombat(1f, FleetSide.PLAYER);
            c.note("arty battle ended by the plugin at " + t + " s");
        }
    }

    private void trackGun() {
        if (gun == null) return;
        boolean cooling = gun.getCooldownRemaining() > 0f;
        if (cooling && !gunWasCooling) {
            fires++;
            c.note("B " + type + " gun fired at " + t + " s (shot " + fires + ")");
        }
        gunWasCooling = cooling;
    }

    private void trackMines() {
        List<MissileAPI> now = new ArrayList<>();
        for (MissileAPI m : engine.getMissiles()) if (IndEvo_DangerMines.isDangerMine(m)) now.add(m);

        List<MissileAPI> fresh = new ArrayList<>();
        for (MissileAPI m : now) if (!knownMines.contains(m)) fresh.add(m);
        if (!fresh.isEmpty()) {
            Effect e = new Effect(effects.size() + 1, t);
            for (MissileAPI m : fresh) {
                e.mines.add(m);
                e.pos.add(new Vector2f(m.getLocation()));
                e.range.add(m.getMineExplosionRange());
            }
            knownMines.addAll(fresh);
            effects.add(e);
            focus(e);
            boolean flags = true;
            for (MissileAPI m : fresh) flags &= m.getCollisionClass() == CollisionClass.NONE && m.isMine() && m.isMinePrimed();
            c.note("B " + type + " effect " + e.n + " at " + t + " s: " + fresh.size() + " danger mines, focus " + e.focus + ", ranges " + e.range);
            if (e.n == 1) {
                c.expect(flags, "B " + type + " danger mines are primed mines with collision NONE");
                c.expect(fresh.size() == wantMines(), "B " + type + " danger mine count " + fresh.size() + " (want " + wantMines() + ")");
                camera(e.focus);
            }
        }

        for (Effect e : effects) {
            if (e.end > 0f) continue;
            boolean alive = false;
            float minUntil = Float.MAX_VALUE;
            for (MissileAPI m : e.mines) {
                if (!engine.isEntityInPlay(m)) continue;
                alive = true;
                minUntil = Math.min(minUntil, m.getUntilMineExplosion());
            }
            if (e.hitAt < 0f && (!alive || minUntil <= 0.06f)) {
                e.hitAt = t;
                e.insideHit = e.insideNow;
                e.insideHitNames = names(e);
                c.note("B " + type + " effect " + e.n + " hits at " + t + " s, ai ships in the zone: " + e.insideStart + " at warning (" + e.insideStartNames + "), " + e.insideHit + " at hit (" + e.insideHitNames + ") of " + e.aiShips);
            }
            if (!alive) {
                e.end = t;
                c.note("B " + type + " effect " + e.n + " mines gone at " + t + " s");
            }
        }
    }

    private int wantMines() {
        return switch (type) {
            case "concussive" -> 3 * (int) (IndEvo_CombatBladeCharge.LENGTH / IndEvo_CombatBladeCharge.MINE_STEP);
            case "plasma" -> 9;
            default -> 1 + IndEvo_CombatSingularity.RING_MINES;
        };
    }

    private void focus(Effect e) {
        if (type.equals("concussive")) {
            int n = e.pos.size() / 3;
            Vector2f a = e.pos.get(n), b = e.pos.get(2 * n - 1);
            e.axis = (float) Math.atan2(b.y - a.y, b.x - a.x);
            Vector2f apex = new Vector2f(a.x - (float) Math.cos(e.axis) * IndEvo_CombatBladeCharge.MINE_STEP, a.y - (float) Math.sin(e.axis) * IndEvo_CombatBladeCharge.MINE_STEP);
            e.focus = apex;
        } else if (type.equals("plasma")) {
            Vector2f sum = new Vector2f();
            for (Vector2f p : e.pos) Vector2f.add(sum, p, sum);
            sum.scale(1f / e.pos.size());
            e.focus = sum;
        } else e.focus = new Vector2f(e.pos.get(0));
    }

    private boolean isTestShip(ShipAPI s) {
        return dummies.containsValue(s);
    }

    private void occupancy(Effect e) {
        int inside = 0, ai = 0;
        for (ShipAPI s : engine.getShips()) {
            if (s.getOwner() != 0 || s.isHulk() || s.isFighter() || isTestShip(s)) continue;
            ai++;
            for (int i = 0; i < e.pos.size(); i++) {
                if (Misc.getDistance(s.getLocation(), e.pos.get(i)) < e.range.get(i) + s.getCollisionRadius() * 0.5f) {
                    inside++;
                    break;
                }
            }
        }
        e.insideNow = inside;
        e.aiShips = Math.max(e.aiShips, ai);
        if (e.insideStart < 0) {
            e.insideStart = inside;
            e.insideStartNames = names(e);
        }
    }

    private String names(Effect e) {
        StringBuilder b = new StringBuilder();
        for (ShipAPI s : engine.getShips()) {
            if (s.getOwner() != 0 || s.isHulk() || s.isFighter() || isTestShip(s)) continue;
            for (int i = 0; i < e.pos.size(); i++) {
                if (Misc.getDistance(s.getLocation(), e.pos.get(i)) < e.range.get(i) + s.getCollisionRadius() * 0.5f) {
                    b.append(s.getHullSpec().getHullId()).append(' ');
                    break;
                }
            }
        }
        return b.toString().trim();
    }

    private void autofireCheck() {
        for (ShipAPI s : engine.getShips()) {
            if (s.isHulk()) continue;
            for (WeaponGroupAPI g : s.getWeaponGroupsCopy()) {
                for (AutofireAIPlugin p : g.getAIPlugins()) {
                    MissileAPI m = p.getTargetMissile();
                    if (IndEvo_DangerMines.isDangerMine(m)) autofireOnMines++;
                }
            }
        }
    }

    private ShipAPI dummy(String key, String variant, Vector2f at, float facing) {
        ShipAPI s = engine.getFleetManager(0).spawnShipOrWing(variant, at, facing);
        s.setShipAI(new Idle());
        s.getVelocity().set(0f, 0f);
        s.setAngularVelocity(0f);
        dummies.put(key, s);
        return s;
    }

    private static float armor(ShipAPI s) {
        ArmorGridAPI g = s.getArmorGrid();
        float sum = 0f;
        float[][] grid = g.getGrid();
        for (float[] row : grid) for (float v : row) sum += v;
        return sum;
    }

    private static float health(ShipAPI s) {
        return s.getHitpoints() + armor(s);
    }

    private void shields(String key, boolean on, Vector2f lookAt) {
        ShipAPI s = dummies.get(key);
        if (s == null || s.getShield() == null) return;
        if (lookAt != null) s.setFacing(Misc.getAngleInDegrees(s.getLocation(), lookAt));
        if (on && s.getShield().isOff()) s.getShield().toggleOn();
        if (!on && s.getShield().isOn()) s.getShield().toggleOff();
        if (on) s.getShield().forceFacing(s.getFacing());
    }

    private void dummyWork(Effect e) {
        float since = t - e.start;
        switch (type) {
            case "concussive" -> concussive(e, since);
            case "plasma" -> plasma(e, since);
            default -> singularity(e, since);
        }
    }

    private boolean once(String k) {
        return done.add(k);
    }

    private void concussive(Effect e, float since) {
        Vector2f apex = e.focus;
        float W = IndEvo_CombatBladeCharge.WARNING, S = ConcussiveShotEntity.BLADE_SPREAD;
        if (once("dummies")) {
            dummy("bare", "wolf_Assault", along(apex, e.axis, 800f), (float) Math.toDegrees(e.axis) + 180f);
            dummy("shield", "wolf_Assault", along(apex, e.axis + S, 800f), (float) Math.toDegrees(e.axis + S) + 180f);
            dummy("gap", "wolf_Assault", along(apex, e.axis + S * 0.5f, 900f), 0f);
            num.put("shieldFlux0", dummies.get("shield").getFluxTracker().getHardFlux());
        }
        if (since < W + IndEvo_CombatBladeCharge.WAVE + 0.3f) {
            shields("bare", false, apex);
            shields("shield", true, apex);
            shields("gap", false, null);
            for (String k : List.of("bare", "shield", "gap")) {
                ShipAPI s = dummies.get(k);
                if (since < W - 0.05f) s.getVelocity().set(0f, 0f);
                num.merge(k + "Peak", s.getVelocity().length(), Math::max);
            }
        }
        if (since >= 1f && once("shotWarn")) shot("bc-warn");
        if (since >= W - 0.3f && once("missiles")) {
            for (float d : new float[]{1300f, 1700f}) {
                Vector2f at = along(apex, e.axis, d);
                MissileAPI m = (MissileAPI) engine.spawnProjectile(dummies.get("bare"), null, "harpoon", at, (float) Math.toDegrees(e.axis) + 90f, null);
                if (m != null) testMissiles.add(m);
            }
            c.note("B concussive spawned " + testMissiles.size() + " harpoons in the centre blade");
        }
        if (since >= W + 0.15f && once("shotHit")) shot("bc-hit");
        if (since >= W + IndEvo_CombatBladeCharge.WAVE + 0.3f && once("check")) {
            float fall = 1f - 0.55f * 800f / IndEvo_CombatBladeCharge.LENGTH;
            float bare = num.get("barePeak"), shield = num.get("shieldPeak"), gap = num.get("gapPeak");
            float wantBare = IndEvo_ArtilleryCombatEffect.SHOVE[1] * fall;
            ShipAPI sb = dummies.get("bare");
            float dir = Math.abs(Misc.getAngleDiff(Misc.getAngleInDegrees(sb.getVelocity()), (float) Math.toDegrees(e.axis)));
            c.expect(bare > wantBare * 0.6f && bare < wantBare * 1.2f, "B concussive wave shoves a bare frigate " + bare + " su/s (want about " + wantBare + ")");
            c.expect(dir < 15f, "B concussive shove points down the blade (" + dir + " deg off)");
            c.expect(shield < bare * 0.4f, "B concussive shield facing the apex cuts the shove (" + shield + " vs " + bare + ")");
            float flux = dummies.get("shield").getFluxTracker().getHardFlux() - num.get("shieldFlux0");
            float wantFlux = IndEvo_CombatBladeCharge.FLUX[1] * fall;
            c.expect(flux > wantFlux * 0.7f, "B concussive shield takes hard flux " + flux + " (want about " + wantFlux + ")");
            c.expect(gap < 30f, "B concussive ship between blades not shoved (" + gap + " su/s)");
            int fizz = 0;
            for (MissileAPI m : testMissiles) if (m.isFizzling() || m.isFading() || !engine.isEntityInPlay(m)) fizz++;
            c.expect(!testMissiles.isEmpty() && fizz == testMissiles.size(), "B concussive wave flames out missiles in the blade (" + fizz + " of " + testMissiles.size() + ")");
        }
        if (since >= W + 2f && once("shotAfter")) shot("bc-after");
    }

    private void plasma(Effect e, float since) {
        if (once("dummies")) {
            float course = Misc.getAngleInDegrees(e.focus, e.pos.get(0));
            dummy("bare", "wolf_Assault", e.pos.get(0), 0f);
            dummy("shield", "wolf_Assault", e.pos.get(4), 0f);
            dummy("safe", "wolf_Assault", along(e.focus, (float) Math.toRadians(course + 180f), 2600f), 0f);
            for (ShipAPI s : dummies.values()) s.getFluxTracker().increaseFlux(300f, false);
        }
        for (ShipAPI s : dummies.values()) s.getVelocity().set(0f, 0f);
        shields("bare", false, null);
        shields("shield", true, null);
        shields("safe", false, null);
        if (since >= 1f && once("shotWarn")) shot("bn-warn");
        if (e.hitAt < 0f) return;
        float burn = t - e.hitAt;
        if (burn >= 1f && once("burnStart")) {
            for (String k : List.of("bare", "shield", "safe")) {
                ShipAPI s = dummies.get(k);
                num.put(k + "Flux", s.getFluxTracker().getCurrFlux());
                num.put(k + "Health", health(s));
            }
            dummies.get("safe").getFluxTracker().increaseFlux(300f, false);
            shot("bn-burn");
        }
        if (burn >= 1f && burn < 6f) {
            for (String k : List.of("bare", "shield", "safe")) {
                ShipAPI s = dummies.get(k);
                s.giveCommand(ShipCommand.VENT_FLUX, null, 0);
                if (s.getFluxTracker().isVenting()) num.merge(k + "Vent", 1f, Float::sum);
            }
        }
        if (burn >= 6f && once("check")) {
            ShipAPI bare = dummies.get("bare"), shield = dummies.get("shield"), safe = dummies.get("safe");
            float bareFlux = bare.getFluxTracker().getCurrFlux() - num.get("bareFlux");
            float shieldHealth = health(shield) - num.get("shieldHealth"), bareHealth = health(bare) - num.get("bareHealth");
            c.note("B plasma 5 s in the fire: bare flux " + bareFlux + " (dissipation " + bare.getMutableStats().getFluxDissipation().getModifiedValue() + "/s), bare hull+armor " + bareHealth + ", shielded hull+armor " + shieldHealth);
            c.expect(num.getOrDefault("bareVent", 0f) == 0f && num.getOrDefault("shieldVent", 0f) == 0f, "B plasma burning ships cannot vent (" + num.getOrDefault("bareVent", 0f) + ", " + num.getOrDefault("shieldVent", 0f) + " frames venting)");
            c.expect(num.getOrDefault("safeVent", 0f) > 0f, "B plasma a ship outside the fire vents on the same command");
            c.expect(bareFlux > 100f, "B plasma burning builds flux on a frigate net of dissipation (" + bareFlux + ")");
            c.expect(bareHealth < -50f, "B plasma unshielded ship takes damage (" + bareHealth + ")");
            c.expect(shieldHealth > -1f, "B plasma shielded ship takes no hull or armor damage (" + shieldHealth + ")");
            c.expect(health(safe) >= num.get("safeHealth") - 1f, "B plasma ship outside the fire untouched");
            shot("bn-after");
        }
    }

    private void singularity(Effect e, float since) {
        Vector2f center = e.focus;
        if (once("dummies")) {
            dummy("small", "wolf_Assault", new Vector2f(center.x + 500f, center.y), 0f);
            dummy("big", "onslaught_Elite", new Vector2f(center.x - 500f, center.y), 0f);
            dummy("out", "wolf_Assault", new Vector2f(center.x, center.y + 1400f), 0f);
            for (String k : List.of("small", "big", "out")) num.put(k + "H", health(dummies.get(k)));
        }
        if (since < SingularityField.OPEN) for (ShipAPI s : dummies.values()) s.getVelocity().set(0f, 0f);
        for (String k : List.of("small", "big", "out")) shields(k, false, null);
        if (since >= SingularityField.BEAM + 0.3f && once("shotLink")) shot("bs-link");
        if (since >= SingularityField.OPEN + 2f && once("pull")) {
            float small = 500f - Misc.getDistance(center, dummies.get("small").getLocation());
            float big = 500f - Misc.getDistance(center, dummies.get("big").getLocation());
            float out = Misc.getDistance(dummies.get("out").getLocation(), new Vector2f(center.x, center.y + 1400f));
            c.note("B singularity after 2 s open: frigate pulled " + small + " su, capital " + big + " su, ship at 1400 su moved " + out + " su");
            c.expect(small > 50f, "B singularity pulls a frigate at 500 su (" + small + ")");
            c.expect(big > 5f && big < small, "B singularity pulls a capital less (" + big + " vs " + small + ")");
            c.expect(out < 10f, "B singularity no pull past PULL_RANGE (" + out + ")");
            shot("bs-open");
        }
        if (since >= SingularityField.COLLAPSE - 0.2f && once("preCollapse")) {
            num.put("outD", Misc.getDistance(center, dummies.get("out").getLocation()));
            num.put("outHc", health(dummies.get("out")));
            for (String k : List.of("small", "big")) num.put(k + "Dc", Misc.getDistance(center, dummies.get(k).getLocation()));
        }
        if (since >= SingularityField.COLLAPSE + 0.3f && once("shotCollapse")) shot("bs-collapse");
        if (since >= SingularityField.COLLAPSE + 1.2f && once("check")) {
            ShipAPI out = dummies.get("out");
            float outV = Misc.getDistance(center, out.getLocation()) - num.get("outD");
            c.expect(outV > 20f, "B singularity collapse flings a ship at 1400 su outward (" + outV + " su)");
            for (String k : List.of("small", "big")) {
                float d = num.get(k + "Dc"), dh = health(dummies.get(k)) - num.get(k + "H");
                c.note("B singularity " + k + " was " + d + " su from the centre at collapse, hull+armor change " + dh);
                if (d < IndEvo_CombatSingularity.COLLAPSE_RADIUS * 0.5f) c.expect(dh < -500f, "B singularity collapse damages a ship at " + d + " su (" + dh + ")");
            }
            // station guns and fighters keep shooting the dummies, only collapse sized damage counts
            float outDh = health(out) - num.get("outHc");
            c.expect(outDh > -300f, "B singularity ship outside COLLAPSE_RADIUS takes no collapse damage (" + outDh + ")");
            c.expect(station == null || Misc.getDistance(station.getLocation(), stationStart) < 5f, "B singularity station not moved (" + (station == null ? 0f : Misc.getDistance(station.getLocation(), stationStart)) + ")");
            shot("bs-after");
        }
    }

    private static Vector2f along(Vector2f from, float rad, float dist) {
        return new Vector2f(from.x + (float) Math.cos(rad) * dist, from.y + (float) Math.sin(rad) * dist);
    }

    private void finish() {
        int ended = (int) effects.stream().filter(e -> e.end > 0f).count();
        c.expect(!effects.isEmpty(), "B " + type + " station fired in a real battle (" + fires + " gun cycles, " + effects.size() + " effects in " + t + " s)");
        c.expect(done.contains("check"), "B " + type + " test ship checks ran");
        c.expect(autofireOnMines == 0, "B " + type + " no autofire ai targets a danger mine (" + autofireOnMines + " samples)");
        int start = 0, hit = 0, n = 0;
        for (Effect e : effects) {
            if (e.hitAt < 0f || e.insideStart < 0) continue;
            start += e.insideStart;
            hit += e.insideHit;
            n++;
        }
        c.note("B " + type + " ai steering over " + n + " effects: " + start + " ships in a zone at warning, " + hit + " at hit, " + ended + " effects ended");
        c.expect(n > 0 && hit <= start, "B " + type + " ai ships leave or avoid the danger zones (" + start + " at warning, " + hit + " at hit)");
        for (ShipAPI s : dummies.values()) if (engine.isEntityInPlay(s)) engine.removeEntity(s);
        for (ShipAPI s : new ArrayList<>(engine.getShips())) {
            if (s.getOwner() != 1 || s.isHulk()) continue;
            engine.applyDamage(s, s.getLocation(), 1000000f, DamageType.HIGH_EXPLOSIVE, 0f, true, false, null);
        }
        endAt = t + 2f;
    }
}
