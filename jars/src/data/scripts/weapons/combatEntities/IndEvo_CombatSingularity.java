package data.scripts.weapons.combatEntities;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.loading.DamagingExplosionSpec;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.artillery.projectiles.SingularityEntity;
import indevo.industries.artillery.projectiles.SingularityField;
import org.dark.shaders.distortion.DistortionShader;
import org.dark.shaders.distortion.RippleDistortion;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.util.ArrayList;

import static indevo.industries.artillery.projectiles.SingularityField.*;
import static indevo.industries.artillery.vfx.ArtyDraw.*;

// combat side of the singularity artillery: the campaign hole with the same timeline, it drags ships, bends missiles and shots, then collapses
public class IndEvo_CombatSingularity extends IndEvo_ArtilleryCombatEffect implements SingularityField.Host {

    // real seconds from the shot to the hole opening, the lock phase of the timeline is stretched to fit
    public static final float WARNING_SECONDS = 7f;
    public static final float HORIZON = 350f;
    public static final float PULL_MAX = 2f;
    // the drift counts a ship's max speed as at least FLOW_MIN_SPEED, a share of a capital's own speed barely moves it
    public static final float FLOW_EXP = 1f, FLOW_MIN_SPEED = 100f;
    public static final float CENTER_EASE = 60f;
    public static final float PULL_ACCEL = 260f;
    public static final float SHOT_PULL_MULT = 1.5f;
    public static final float COLLAPSE_RADIUS = 600f;
    public static final float COLLAPSE_DAMAGE = 4000f;
    public static final float COLLAPSE_MIN_DAMAGE = 1000f;
    public static final float FLING_RANGE = 1500f;
    // pull taken by hulks by hull size: fighter, frigate, destroyer, cruiser, capital
    public static final float[] PULL_MULT = {1.4f, 1f, 0.8f, 0.6f, 0.45f};

    // count in: one ring per real second closes from the pull reach to the horizon, the last one on the point
    public static final float COUNT_RING_WIDTH = 3.5f;

    // turret draw in, real seconds: threads curl in before the link, vent after the hole opens
    public static final float LINK_SECONDS = WARNING_SECONDS * BEAM / OPEN;
    public static final float WINDUP_SECONDS = 1.2f, EAT_SECONDS = 0.3f, VENT_DELAY = 0.45f, VENT_SECONDS = 2.55f;
    public static final float THREAD_REACH = 105f, VENT_REACH = 120f, THREAD_REPEAT = 130f;
    public static final int THREADS = 6, THREAD_POINTS = 15;
    // purple lines of the turret sprite: forward, left, half width from the pivot
    public static final float[][] TURRET_LINES = {{73.5f, 2.5f, 11f}, {51.5f, 2.5f, 28f}};
    // vent ports of the turret sprite: forward, left, direction off the aim in radians
    public static final float[][] VENT_PORTS = {{-94f, 0f, (float) Math.PI}, {-14f, 44f, (float) Math.PI / 2f}, {-14f, -44f, -(float) Math.PI / 2f}};

    private static final float[] COUNT_RING = {215, 150, 255}, COUNT_LAST = {255, 215, 255}, COUNT_POP = {235, 180, 255};
    private static final float[] THREAD = {205, 130, 255}, PIN_RIM = {235, 170, 255}, CLOSE_RING = {230, 150, 255}, LINK_POP = {235, 190, 255}, PORT_GLOW = {215, 140, 255};
    private static final float[] LINE_HALO = {215, 90, 255}, LINE_GLOW = {255, 150, 255}, LINE = {255, 170, 255}, LINE_CORE = {255, 240, 255}, DOME_LIGHT = {190, 90, 255}, BLACK = {0, 0, 0};

    private final SingularityField field;
    private final WeaponAPI weapon;
    private boolean collapsed = false;
    private final float[] xs = new float[THREAD_POINTS], ys = new float[THREAD_POINTS], ws = new float[THREAD_POINTS], as = new float[THREAD_POINTS];

    public IndEvo_CombatSingularity(ShipAPI source, WeaponAPI weapon, Vector2f center) {
        super(source);
        this.weapon = weapon;
        field = new SingularityField(center, (long) (Math.random() * Long.MAX_VALUE), null);
        field.origin.set(weapon != null ? weapon.getFirePoint(0) : source.getLocation());
        field.innerRing = HORIZON;
        field.blastRadius = COLLAPSE_RADIUS;
        field.throwRadius = FLING_RANGE;

        // one mine on the centre: a ship inside gets one blocked arc toward the hole and every heading out stays free
        mines.add(source, center, IndEvo_DangerMines.aiRange(COLLAPSE_RADIUS));
    }

    public static void spawn(ShipAPI source, WeaponAPI weapon, Vector2f center) {
        Global.getCombatEngine().addLayeredRenderingPlugin(new IndEvo_CombatSingularity(source, weapon, center));
    }

    @Override
    public void sound(String id, float pitch, float volume, Vector2f at) {
        Global.getSoundPlayer().playSound(id, pitch, volume, at, Misc.ZERO);
    }

    @Override
    public void loop(String id, float pitch, float volume, Vector2f at) {
        Global.getSoundPlayer().playLoop(id, this, pitch, volume, at, Misc.ZERO);
    }

    @Override
    protected void tick(float amount) {
        if (field.elapsed < OPEN) aimTurret(weapon, field.center, amount);
        if (weapon != null && field.elapsed < OPEN) field.origin.set(weapon.getFirePoint(0));
        float t0 = field.elapsed;
        field.advance(field.elapsed < OPEN ? amount * OPEN / WARNING_SECONDS : amount, this, true);
        if (t0 < OPEN && field.elapsed >= OPEN) openRipple();
        for (int n = 0; n < (int) WARNING_SECONDS; n++) {
            float arrive = n + 0.999f;
            if (time - amount < arrive && time >= arrive) field.fx().glowPop(field.center.x, field.center.y, 70f + n * 12f, COUNT_POP, 0.14f, 0.5f + n * 0.07f);
        }
        if (time - amount < LINK_SECONDS && time >= LINK_SECONDS) {
            sound(SingularityEntity.SHOT_SOUND_ID, 1f, 1f, SingularityEntity.shotSoundLoc(field.origin, field.center));
            if (turretAlive()) {
                Vector2f fp = weapon.getFirePoint(0);
                field.fx().glowPop(fp.x, fp.y, 90f, LINK_POP, 0.14f, 0.9f);
            }
        }

        if (!collapsed) mines.update(COLLAPSE - field.elapsed);
        pull(amount, field.pull());
        if (!collapsed && field.elapsed >= COLLAPSE + COLLAPSE_DELAY) collapse();
    }

    private void pull(float amount, float pull) {
        if (pull <= 0f) return;
        CombatEngineAPI engine = Global.getCombatEngine();
        Vector2f c = field.center;

        for (ShipAPI s : engine.getShips()) {
            if (isImmune(s) || s.isPhased()) continue;
            if (s.isHulk()) bend(s, c, amount, pull * PULL_MULT[sizeIndex(s)], false);
            else drift(s, c, amount, pull);
        }
        for (MissileAPI m : engine.getMissiles()) {
            if (IndEvo_DangerMines.isDangerMine(m)) continue;
            bend(m, c, amount, pull * SHOT_PULL_MULT, true);
        }
        for (DamagingProjectileAPI p : engine.getProjectiles()) {
            if (p instanceof MissileAPI) continue;
            bend(p, c, amount, pull * SHOT_PULL_MULT, true);
        }
    }

    // drift speed as a share of the ship's max speed, 1 at the horizon: outside it a ship at least FLOW_MIN_SPEED fast still gets out at full speed
    public static float flowShare(float d) {
        return Math.min(PULL_MAX, (float) Math.pow(HORIZON / Math.max(d, 1f), FLOW_EXP)) * (1f - sstep(PULL_FADE, PULL_RANGE, d));
    }

    // moves the ship like a current instead of adding velocity, so it never slingshots through the centre
    private void drift(ShipAPI s, Vector2f c, float amount, float pull) {
        Vector2f l = s.getLocation();
        float dx = c.x - l.x, dy = c.y - l.y, d = (float) Math.hypot(dx, dy);
        if (d >= PULL_RANGE || d < 1f) return;

        float step = flowShare(d) * pull * Math.max(s.getMaxSpeedWithoutBoost(), FLOW_MIN_SPEED) * Math.min(1f, d / CENTER_EASE) * amount;
        step = Math.min(step, d * 0.5f);
        l.x += (dx / d - dy / d * TANGENT) * step;
        l.y += (dy / d + dx / d * TANGENT) * step;
    }

    private void bend(CombatEntityAPI e, Vector2f c, float amount, float pull, boolean turn) {
        Vector2f l = e.getLocation();
        float dx = c.x - l.x, dy = c.y - l.y, d = (float) Math.hypot(dx, dy);
        if (d >= PULL_RANGE || d < 1f) return;

        float a = PULL_ACCEL * (float) Math.pow(PULL_REF / Math.max(d, 60f), PULL_EXP) * pull * (1f - sstep(PULL_FADE, PULL_RANGE, d)) * amount;
        Vector2f v = e.getVelocity();
        v.x += (dx / d - dy / d * TANGENT) * a;
        v.y += (dy / d + dx / d * TANGENT) * a;
        if (turn && v.lengthSquared() > 1f) e.setFacing(Misc.getAngleInDegrees(v));
    }

    private void openRipple() {
        RippleDistortion r = new RippleDistortion(field.center, Misc.ZERO);
        r.setSize(PULL_RANGE);
        r.setIntensity(40f);
        r.setFrameRate(60f / (COLLAPSE - OPEN));
        r.fadeInIntensity(1.5f);
        r.setLifetime(COLLAPSE - OPEN);
        r.flip(true);
        DistortionShader.addDistortion(r);
    }

    private void collapse() {
        collapsed = true;
        mines.clear();
        CombatEngineAPI engine = Global.getCombatEngine();
        Vector2f c = field.center;

        DamagingExplosionSpec spec = new DamagingExplosionSpec(0.3f, COLLAPSE_RADIUS, HORIZON, COLLAPSE_DAMAGE, COLLAPSE_MIN_DAMAGE,
                CollisionClass.PROJECTILE_FF, CollisionClass.PROJECTILE_FIGHTER, 2f, 4f, 0.6f, 0, new Color(200, 140, 255, 0), new Color(150, 110, 255, 0));
        spec.setDamageType(DamageType.ENERGY);
        spec.setShowGraphic(false);
        DamagingProjectileAPI blast = engine.spawnDamagingExplosion(spec, source, c, false);

        for (ShipAPI s : new ArrayList<>(engine.getShips())) {
            if (isImmune(s)) continue;
            float d = Misc.getDistance(c, s.getLocation());
            if (d < HORIZON && !s.isPhased() && !s.isHulk()) {
                // inside the horizon shields don't help, the explosion skips the ship so it is hit once
                if (blast != null) blast.addDamagedAlready(s);
                float in = Math.min(d, s.getCollisionRadius() * 0.5f);
                Vector2f at = d < 1f ? new Vector2f(c) : new Vector2f(s.getLocation().x + (c.x - s.getLocation().x) / d * in, s.getLocation().y + (c.y - s.getLocation().y) / d * in);
                engine.applyDamage(s, at, COLLAPSE_DAMAGE, DamageType.ENERGY, 0f, true, false, source, true);
            }
            if (d < FLING_RANGE) push(s, c, SHOVE[sizeIndex(s)] * (1f - d / 1700f));
        }

        RippleDistortion r = new RippleDistortion(c, Misc.ZERO);
        r.setSize(FLING_RANGE);
        r.setIntensity(80f);
        r.setFrameRate(60f / 0.8f);
        r.fadeInSize(0.8f);
        r.fadeOutIntensity(0.9f);
        DistortionShader.addDistortion(r);

        field.collapseFx(this);
    }

    @Override
    protected boolean finished() {
        return collapsed && (field.isDone() || field.elapsed > END + 5f);
    }

    private boolean turretAlive() {
        return weapon != null && weapon.getShip() != null && weapon.getShip().isAlive() && !weapon.isDisabled();
    }

    private Vector2f turretPoint(float forward, float left) {
        float a = (float) Math.toRadians(weapon.getCurrAngle()), c = (float) Math.cos(a), s = (float) Math.sin(a);
        Vector2f l = weapon.getLocation();
        return new Vector2f(l.x + c * forward - s * left, l.y + s * forward + c * left);
    }

    // the purple lines charge up from the shot, burn while the link is on and cool down with the vent
    private float lineGlow() {
        float vent = WARNING_SECONDS + VENT_DELAY;
        if (time < LINK_SECONDS) return 0.75f * (float) Math.pow(time / LINK_SECONDS, 1.6f);
        if (time < WARNING_SECONDS) return 1f;
        if (time < vent) return lerp(1f, 0.6f, (time - WARNING_SECONDS) / VENT_DELAY);
        return 0.6f * (1f - sstep(vent, vent + VENT_SECONDS, time));
    }

    private void renderTurret(float alpha) {
        if (!turretAlive() || time >= WARNING_SECONDS + VENT_DELAY + VENT_SECONDS) return;
        float aim = (float) Math.toRadians(weapon.getCurrAngle());
        renderLineGlow(aim, lineGlow() * alpha);

        Vector2f fp = weapon.getFirePoint(0);
        float start = LINK_SECONDS - WINDUP_SECONDS;
        if (time > start && time < LINK_SECONDS + EAT_SECONDS) {
            // threads grow inward over the wind up, the link eats them from the outside
            float grown = sstep(0f, WINDUP_SECONDS * 0.92f, time - start), eaten = sstep(LINK_SECONDS, LINK_SECONDS + EAT_SECONDS, time);
            for (int i = 0; i < THREADS; i++) {
                float angle = i / (float) THREADS * TAU + 0.35f * (float) Math.sin(i * 7.1f), reach = THREAD_REACH * (1f + 0.45f * ((i * 37) % 7) / 6f), curl = ((i & 1) == 1 ? 1f : -1f) * (1.1f + 0.25f * (i % 3));
                thread(fp.x, fp.y, aim + angle, reach, curl * 1.9f, eaten, Math.max(eaten, grown), 0.75f * alpha, 8f, 2.4f, false);
            }
        }
        if (time >= LINK_SECONDS && time < LINK_SECONDS + EAT_SECONDS) {
            float k = (time - LINK_SECONDS) / EAT_SECONDS;
            arc(fp.x, fp.y, lerp(74f, 6f, easeOut(k)), 0f, TAU, 2.5f, CLOSE_RING, 0.85f * (1f - k * k) * alpha, 0, 0f, 1f);
        }

        float pin = 7f * sstep(start + 0.45f, LINK_SECONDS, time) * (1f - sstep(WARNING_SECONDS, WARNING_SECONDS + 0.3f, time));
        if (pin > 0.3f) {
            sprite(glow, fp.x, fp.y, pin * 6f, pin * 6f, 0f, BLACK, 0.95f * alpha, false);
            arc(fp.x, fp.y, pin + 1.5f, 0f, TAU, 1.6f, PIN_RIM, (0.7f + 0.3f * (float) Math.sin(time * 40f)) * alpha, 0, 0f, 1f);
        }

        float vent = WARNING_SECONDS + VENT_DELAY;
        if (time >= vent) {
            float k = (time - vent) / VENT_SECONDS;
            for (int i = 0; i < VENT_PORTS.length; i++) {
                float[] port = VENT_PORTS[i];
                Vector2f p = turretPoint(port[0], port[1]);
                for (int j = 0; j < 2; j++) {
                    thread(p.x, p.y, aim + port[2] + (j == 1 ? 0.5f : -0.5f), VENT_REACH * (1f + 0.3f * j), (j == 1 ? 1f : -1f) * (0.5f + 0.2f * i) * 1.9f,
                            Math.max(0f, k * 1.3f - 0.45f), Math.min(1f, k * 1.7f + 0.05f), 0.7f * (1f - k) * alpha, 3f, 9f, true);
                }
                sprite(glow, p.x, p.y, 34f, 34f, 0f, PORT_GLOW, 0.5f * (1f - k) * alpha, true);
            }
        }
    }

    private void renderLineGlow(float aim, float g) {
        if (g <= 0.01f) return;
        float fl = 0.82f + 0.18f * (float) (Math.sin(time * 41f) * Math.sin(time * 17f)), across = aim + (float) Math.PI / 2f;
        for (float[] l : TURRET_LINES) {
            Vector2f a = turretPoint(l[0], l[1] - l[2]), b = turretPoint(l[0], l[1] + l[2]), m = turretPoint(l[0], l[1]);
            sprite(glow, m.x, m.y, l[2] * 6f, 66f, across, LINE_HALO, 0.7f * g * fl, true);
            sprite(glow, m.x, m.y, l[2] * 3.2f, 20f, across, LINE_GLOW, 0.9f * g * fl, true);
            line(a.x, a.y, b.x, b.y, 3.2f, LINE, g);
            line(a.x, a.y, b.x, b.y, 1.4f, LINE_CORE, g * fl);
        }
        Vector2f dome = turretPoint(64f, 2.5f);
        sprite(glow, dome.x, dome.y, 150f, 150f, 0f, DOME_LIGHT, 0.4f * g * fl, true);
    }

    // one fog thread from u0 to u1: inward threads end on the centre, vent threads start there
    private void thread(float cx, float cy, float angle, float reach, float curl, float u0, float u1, float alpha, float w0, float w1, boolean out) {
        if (u1 - u0 < 0.04f || alpha <= 0.01f) return;
        for (int i = 0; i < THREAD_POINTS; i++) {
            float k = i / (THREAD_POINTS - 1f), u = lerp(u0, u1, k);
            float r = reach * (float) (out ? Math.pow(u, 0.8f) : Math.pow(1f - u, 1.15f)), a = angle + curl * u;
            xs[i] = cx + (float) Math.cos(a) * r;
            ys[i] = cy + (float) Math.sin(a) * r;
            ws[i] = lerp(w0, w1, u);
            as[i] = (float) Math.pow(Math.sin(Math.PI * k), 0.6f);
        }
        strip(foggy, xs, ys, ws, as, THREAD_POINTS, THREAD, alpha, THREAD_REPEAT, (out ? 1f : -1f) * time * 2.2f);
    }

    @Override
    protected void renderWarning(float alpha, float viewMult) {
        field.renderWarning(alpha, viewMult);
        renderCountIn(alpha, viewMult);
    }

    // each ring fades in and is gone just before it arrives, later rings are brighter
    private void renderCountIn(float alpha, float viewMult) {
        int rings = (int) WARNING_SECONDS;
        for (int n = 0; n < rings; n++) {
            float u = time - n;
            if (u < 0f || u >= 1f) continue;
            boolean last = n == rings - 1;
            float r = lerp(PULL_RANGE, last ? 0f : HORIZON, u * u), a = (0.22f + 0.09f * n) * (float) Math.sqrt(Math.sin(Math.PI * Math.min(1f, u * 1.08f)));
            arc(field.center.x, field.center.y, r, 0f, TAU, COUNT_RING_WIDTH, last ? COUNT_LAST : COUNT_RING, a * alpha, 0, 0f, viewMult);
        }
    }

    @Override
    protected void renderEffect(float alpha, float viewMult) {
        field.render(alpha);
        renderTurret(alpha);
    }
}
