package indevo.industries.artillery.projectiles;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;
import com.fs.starfarer.api.util.Misc;
import indevo.achievements.Achievements;
import indevo.exploration.meteor.MeteorSwarmManager;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.renderers.ArtilleryFireRenderer;
import indevo.industries.artillery.scripts.ArtilleryThrowScript;
import indevo.industries.artillery.scripts.DroneNetScript;
import indevo.industries.artillery.utils.ArtilleryMeteors;
import indevo.industries.artillery.utils.ArtilleryStrike;
import indevo.industries.artillery.vfx.ArtyDraw;
import indevo.industries.artillery.vfx.ArtyFx;
import indevo.industries.artillery.vfx.ArtyShaders;
import indevo.items.consumables.itemAbilities.missiles.ArtilleryRemoteAbilityPlugin;
import indevo.utils.trails.MagicCampaignTrailPlugin;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.List;

import static indevo.industries.artillery.vfx.ArtyDraw.*;

// one missile flies to the apex, a fan of three blades bursts from it and throws every fleet inside a blade
public class ConcussiveShotEntity extends BaseCustomEntityPlugin {

    public static final String ENTITY_ID = "IndEvo_ConcussiveShotEntity";
    public static final String HIT_ID = "IndEvo_concussive";
    public static final String HIT_DESC = "[placeholder]";

    public static final float PROJECTILE_VELOCITY = 700f;
    public static final float MIN_LAUNCH_DELAY = 0.3f;
    public static final float WARNING_SECONDS = 4f;
    public static final float APEX_LEAD = 600f;
    public static final float BLADE_LENGTH = 1500f;
    public static final float BLADE_HALF = 0.12f;
    public static final float BLADE_SPREAD = 0.5f;
    public static final float THROW_DISTANCE = 1500f;
    // one mortar shell: vanilla's low explosion level, scaled like the throw
    public static final float HIT_DAMAGE = 0.1f;
    public static final float WAVE_SECONDS = 0.55f;
    public static final float DUST_SECONDS = 3.4f;
    public static final float WARNING_ALPHA = 0.5f;
    public static final float WARNING_LINE = 4f;
    public static final float WARNING_GAP = 190f, WARNING_SIGN_AT = 0.75f;

    private static final float[] TRAIL = {170, 195, 255}, SHELL = {190, 215, 255}, FRONT = {205, 224, 255}, BACK = {125, 160, 250}, PALE = {220, 232, 255}, GLOW = {235, 242, 255}, MOTE = {200, 220, 255}, DUST = {0.72f, 0.8f, 1f};

    public static class Hit {
        public CampaignFleetAPI fleet;
        public SectorEntityToken rock;
        public float at, distance, angle;

        public Hit(CampaignFleetAPI fleet, float at, float distance, float angle) {
            this.fleet = fleet;
            this.at = at;
            this.distance = distance;
            this.angle = angle;
        }

        public static Hit rock(SectorEntityToken rock, float at) {
            Hit h = new Hit(null, at, 0f, 0f);
            h.rock = rock;
            return h;
        }
    }

    public SectorEntityToken origin;
    public SectorEntityToken track;
    public Vector2f apex;
    public float axis;
    public float elapsed = 0f, impactSeconds, launchSeconds, revealSeconds;
    public float velocity = PROJECTILE_VELOCITY;
    public boolean revealed = false, launched = false, burst = false, remote;
    public float trailId;
    public long seed;
    public List<Hit> hits = new ArrayList<>();

    transient private ArtyFx fx;

    public static class Params {
        public SectorEntityToken origin, target;

        public Params(SectorEntityToken origin, SectorEntityToken target) {
            this.origin = origin;
            this.target = target;
        }
    }

    public static void spawn(SectorEntityToken origin, SectorEntityToken target) {
        SectorEntityToken t = origin.getContainingLocation().addCustomEntity(null, null, ENTITY_ID, null, new Params(origin, target));
        t.setLocation(origin.getLocation().x, origin.getLocation().y);
    }

    public static float getLeadSeconds(SectorEntityToken origin, SectorEntityToken target) {
        float flight = Math.max(0f, Misc.getDistance(origin, target) - APEX_LEAD) / PROJECTILE_VELOCITY;
        return Math.max(WARNING_SECONDS, MIN_LAUNCH_DELAY + flight);
    }

    public static Vector2f getAnticipatedTargetLoc(SectorEntityToken origin, SectorEntityToken target) {
        return MortarShotScript.predict(target, getLeadSeconds(origin, target));
    }

    @Override
    public void init(SectorEntityToken entity, Object pluginParams) {
        super.init(entity, pluginParams);
        if (pluginParams instanceof Params p) {
            origin = p.origin;
            track = p.target.isPlayerFleet() ? p.target : null;
            remote = ArtilleryRemoteAbilityPlugin.isRemoteTarget(p.target);
            seed = (long) (Math.random() * Long.MAX_VALUE);
            trailId = MagicCampaignTrailPlugin.getUniqueID();
            aim(getAnticipatedTargetLoc(origin, p.target));

            float flight = Misc.getDistance(origin.getLocation(), apex) / PROJECTILE_VELOCITY;
            impactSeconds = Math.max(WARNING_SECONDS, MIN_LAUNCH_DELAY + flight);
            launchSeconds = impactSeconds - flight;
            revealSeconds = impactSeconds - WARNING_SECONDS;
        }
        readResolve();
    }

    Object readResolve() {
        fx = null;
        return this;
    }

    private void aim(Vector2f predicted) {
        axis = (float) Math.atan2(predicted.y - origin.getLocation().y, predicted.x - origin.getLocation().x);
        apex = new Vector2f(predicted.x - (float) Math.cos(axis) * APEX_LEAD, predicted.y - (float) Math.sin(axis) * APEX_LEAD);
    }

    private ArtyFx fx() {
        if (fx == null) fx = new ArtyFx(entity.getContainingLocation(), seed);
        return fx;
    }

    private boolean visible() {
        return entity.isInCurrentLocation();
    }

    @Override
    public void advance(float amount) {
        float t0 = elapsed;
        elapsed += amount;
        if (visible()) fx().advance(amount);

        if (!revealed && elapsed >= revealSeconds) reveal();
        if (revealed && !burst) warnFleets();

        if (!launched) {
            entity.setLocation(origin.getLocation().x, origin.getLocation().y);
            ArtilleryFireRenderer.reportIncoming(origin, ArtilleryStationEntityPlugin.TYPE_CONCUSSIVE, (float) Math.toDegrees(axis), launchSeconds - elapsed);
            if (elapsed >= launchSeconds) launch();
        } else if (!burst) fly(amount);

        if (!burst && visible() && t0 < impactSeconds - 0.14f && elapsed >= impactSeconds - 0.14f)
            fx().ringPart(apex.x, apex.y, 420f, 30f, 0.14f, new float[]{200, 225, 255}, 0.9f, 0.3f, 0.9f, false);

        if (!burst && elapsed >= impactSeconds) burst();

        for (Hit h : hits) if (t0 < h.at && elapsed >= h.at) applyHit(h);

        if (burst && elapsed > impactSeconds + DUST_SECONDS + 0.5f && (fx == null || fx.isEmpty()) && hitsDone()) Misc.fadeAndExpire(entity, 0.1f);
    }

    private boolean hitsDone() {
        for (Hit h : hits) if (elapsed < h.at) return false;
        return true;
    }

    private void reveal() {
        revealed = true;
        if (track == null || !track.isAlive() || track.getContainingLocation() != entity.getContainingLocation()) return;

        float remaining = impactSeconds - elapsed;
        aim(MortarShotScript.predict(track, remaining));

        if (launched) {
            float speed = Misc.getDistance(entity.getLocation(), apex) / Math.max(remaining, 0.1f);
            velocity = MathUtils.clamp(speed, PROJECTILE_VELOCITY * 0.25f, PROJECTILE_VELOCITY * 3f);
        } else launchSeconds = Math.max(elapsed, impactSeconds - Misc.getDistance(origin.getLocation(), apex) / PROJECTILE_VELOCITY);
    }

    private void launch() {
        launched = true;
        ArtilleryFireRenderer.reportShot(origin, ArtilleryStationEntityPlugin.TYPE_CONCUSSIVE, (float) Math.toDegrees(axis));
        Global.getSoundPlayer().playSound("IndEvo_concussive_fire", MathUtils.getRandomNumberInRange(0.9f, 1.1f), 0.5f, origin.getLocation(), Misc.ZERO);
    }

    private void fly(float amount) {
        Vector2f loc = entity.getLocation();
        float d = Misc.getDistance(loc, apex), step = velocity * amount;
        if (step >= d) entity.setLocation(apex.x, apex.y);
        else entity.setLocation(loc.x + (apex.x - loc.x) / d * step, loc.y + (apex.y - loc.y) / d * step);

        if (visible()) MagicCampaignTrailPlugin.AddTrailMemberSimple(entity, trailId, Global.getSettings().getSprite("fx", "IndEvo_trail_foggy"), entity.getLocation(), 0f,
                Misc.getAngleInDegrees(entity.getLocation(), apex), 38f, 16f, ArtyDraw.color(TRAIL, 1f), 0.5f, 0.37f, true, new Vector2f());
    }

    private void burst() {
        burst = true;
        entity.setLocation(apex.x, apex.y);
        LocationAPI loc = entity.getContainingLocation();

        for (float off : new float[]{-BLADE_SPREAD, 0f, BLADE_SPREAD}) {
            float dir = axis + off;
            for (CampaignFleetAPI f : loc.getFleets()) {
                if (f.getBattle() != null) continue;
                float d = Misc.getDistance(apex, f.getLocation());
                if (d > BLADE_LENGTH || !inBlade(dir, f.getLocation())) continue;
                float a = (float) Math.atan2(f.getLocation().y - apex.y, f.getLocation().x - apex.x);
                hits.add(new Hit(f, impactSeconds + d / (BLADE_LENGTH / WAVE_SECONDS), d, a));
            }
        }

        if (visible()) {
            int rocks = 0;
            for (SectorEntityToken t : loc.getEntitiesWithTag(MeteorSwarmManager.METEOR_TAG)) {
                float d = Misc.getDistance(apex, t.getLocation());
                if (rocks >= ArtilleryMeteors.MAX_ROCKS_PER_BLAST * 3 || d > BLADE_LENGTH || !ArtilleryMeteors.isBreakable(t)) continue;
                if (!inBlade(axis - BLADE_SPREAD, t.getLocation()) && !inBlade(axis, t.getLocation()) && !inBlade(axis + BLADE_SPREAD, t.getLocation())) continue;
                hits.add(Hit.rock(t, impactSeconds + d / (BLADE_LENGTH / WAVE_SECONDS)));
                rocks++;
            }
        }

        DroneNetScript.reportBlast(loc, apex, BLADE_LENGTH * 0.5f);
        if (!visible()) return;

        Global.getSoundPlayer().playSound("IndEvo_concussive_hit", 1f, 1f, apex, Misc.ZERO);
        burstFx(fx(), apex, axis, BLADE_LENGTH);
    }

    public static void burstFx(ArtyFx f, Vector2f apex, float axis, float length) {
        for (float off : new float[]{-BLADE_SPREAD, 0f, BLADE_SPREAD}) {
            float dir = axis + off;
            f.shock(apex.x, apex.y, length * 1.37f, 0.85f, FRONT, 1.25f, 1f, 0f, dir, BLADE_HALF * 1.25f, true);
            f.shock(apex.x, apex.y, length * 1.05f, 1.1f, BACK, 0.5f, 0.7f, 0.16f, dir, BLADE_HALF * 1.25f, true);
            f.rip(apex.x, apex.y, length, 0.75f, 80f, 52f, dir, BLADE_HALF);
            for (int i = 0; i < 26; i++) {
                float a = dir + f.r(-BLADE_HALF, BLADE_HALF) * 0.9f, v = f.r(350, 1700) * length / 1500f;
                ArtyFx.Part p = f.add(ArtyDraw.glow, apex.x, apex.y, f.r(8, 20), 4f, f.r(0.6f, 1.3f), MOTE, 0.5f);
                p.vx = (float) Math.cos(a) * v;
                p.vy = (float) Math.sin(a) * v;
                p.drag = 1.5f;
                p.fin = 0.05f;
                p.fout = 0.6f;
            }
        }
        f.shock(apex.x, apex.y, 260f, 0.35f, PALE, 0.8f, 0f, 0f);
        f.blast(apex.x, apex.y, 120f, 1f, ArtyFx.COLD, 0f, 0.25f, 2.2f, 0f, 1f, 3.2f);
        f.glowPop(apex.x, apex.y, 520f, GLOW, 0.14f, 1f);
        f.starFlash(apex.x, apex.y, 520f, 0.22f, 0.9f, null);
        f.shakeAtLeast(1f);
        f.shakeX = apex.x;
        f.shakeY = apex.y;
    }

    public static void hitFx(ArtyFx f, Vector2f loc) {
        f.glowPop(loc.x, loc.y, 160f, FRONT, 0.2f, 0.8f);
    }

    private boolean inBlade(float dir, Vector2f l) {
        float a = (float) Math.atan2(l.y - apex.y, l.x - apex.x);
        return Math.abs(MathUtils.getShortestRotation((float) Math.toDegrees(dir), (float) Math.toDegrees(a))) < Math.toDegrees(BLADE_HALF);
    }

    private void applyHit(Hit h) {
        if (h.rock != null) {
            ArtilleryMeteors.breakRock(h.rock, apex);
            return;
        }

        CampaignFleetAPI f = h.fleet;
        if (f == null || !f.isAlive() || f.getContainingLocation() != entity.getContainingLocation()) return;
        float fall = 1f - 0.55f * h.distance / BLADE_LENGTH;
        ArtilleryThrowScript.throwFleet(f, h.angle, THROW_DISTANCE * fall);
        ArtilleryStrike.damage(f, HIT_DAMAGE * fall, HIT_ID, HIT_DESC);
        if (f.isPlayerFleet()) Achievements.artilleryHit(ArtilleryStationEntityPlugin.TYPE_CONCUSSIVE, remote);
        if (visible()) hitFx(fx(), f.getLocation());
    }

    private void warnFleets() {
        Vector2f center = new Vector2f(apex.x + (float) Math.cos(axis) * BLADE_LENGTH * 0.5f, apex.y + (float) Math.sin(axis) * BLADE_LENGTH * 0.5f);
        MortarProjectileEntityPlugin.warnFleetsAround(entity.getContainingLocation(), MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + entity.getId(), center, BLADE_LENGTH * 0.6f, impactSeconds - elapsed + WAVE_SECONDS);
    }

    @Override
    public float getRenderRange() {
        return 1000000f;
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        float alpha = viewport.getAlphaMult();
        if (alpha <= 0f || apex == null) return;
        ArtyDraw.load();

        if (layer == CampaignEngineLayers.TERRAIN_7) {
            renderWarning(alpha);
            return;
        }

        if (launched && !burst) {
            float shellAlpha = alpha * entity.getSensorFaderBrightness() * entity.getSensorContactFaderBrightness();
            renderShell(entity.getLocation(), apex, shellAlpha);
        }

        if (burst) renderDust(apex, axis, BLADE_LENGTH, elapsed - impactSeconds, elapsed, alpha);

        if (fx != null) fx.render(alpha);
    }

    private void renderWarning(float alpha) {
        if (!revealed || burst) return;
        float shown = elapsed - revealSeconds, warn = impactSeconds - revealSeconds;
        renderBlades(apex, axis, BLADE_LENGTH, Math.min(1f, shown / warn), warnFade(shown, warn) * alpha);
    }

    public static void renderDust(Vector2f apex, float axis, float length, float dt, float time, float alpha) {
        if (dt < 0f || dt >= DUST_SECONDS || !ArtyShaders.has(ArtyShaders.CONEDUST)) return;
        for (float off : new float[]{-BLADE_SPREAD, 0f, BLADE_SPREAD}) {
            float s = length * 2.2f, bs = 3f + off;
            float[] u = {dt / DUST_SECONDS, bs * 3f + 11f, axis + off, BLADE_HALF * 1.25f, Math.min(1f, dt / 0.55f) / 1.1f, dt * 0.5f, 1.35f, 1f, DUST[0], DUST[1], DUST[2], 1f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
            ArtyShaders.draw(ArtyShaders.CONEDUST, apex.x, apex.y, s, s, 0f, time, alpha, ArtyShaders.ADDITIVE, u);
        }
    }

    // plain line art in the mortar reticule's colour rule: three open wedges that start clear of the apex marker; k is the warning progress
    public static void renderBlades(Vector2f apex, float axis, float length, float k, float fade) {
        float a = WARNING_ALPHA * fade;
        if (a <= 0.002f) return;
        float[] col = {255, 200 * (1f - k), 100 * (1f - k)};

        for (float off : new float[]{-BLADE_SPREAD, 0f, BLADE_SPREAD}) {
            float d = axis + off;
            sprite(danger, apex.x + (float) Math.cos(d) * length * WARNING_SIGN_AT, apex.y + (float) Math.sin(d) * length * WARNING_SIGN_AT, 110f, 110f, 0f, col, a * 1.4f, true);
            for (int sg = -1; sg <= 1; sg += 2) {
                float c = (float) Math.cos(d + sg * BLADE_HALF), s = (float) Math.sin(d + sg * BLADE_HALF);
                line(apex.x + c * WARNING_GAP, apex.y + s * WARNING_GAP, apex.x + c * length, apex.y + s * length, WARNING_LINE, col, a);
            }
        }
        sprite(missileTarget, apex.x, apex.y, 150f, 150f, axis - (float) Math.PI / 2f, col, a * 0.8f, true);
    }

    public static void renderShell(Vector2f at, Vector2f to, float alpha) {
        float dir = (float) Math.atan2(to.y - at.y, to.x - at.x);
        shellGlow(at.x, at.y, SHELL, 46f, alpha);
        sprite(missile, at.x, at.y, 12f, 42f, dir - (float) Math.PI / 2f, null, alpha, false);
    }
}
