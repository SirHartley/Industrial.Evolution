package data.scripts.weapons.combatEntities;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.loading.DamagingExplosionSpec;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.artillery.projectiles.SingularityField;
import org.dark.shaders.distortion.DistortionShader;
import org.dark.shaders.distortion.RippleDistortion;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.util.ArrayList;

import static indevo.industries.artillery.projectiles.SingularityField.*;
import static indevo.industries.artillery.vfx.ArtyDraw.sstep;

// combat side of the singularity artillery: the campaign hole with the same timeline, it drags ships, bends missiles and shots, then collapses
public class IndEvo_CombatSingularity extends IndEvo_ArtilleryCombatEffect implements SingularityField.Host {

    // real seconds from the shot to the hole opening, the lock phase of the timeline is stretched to fit
    public static final float WARNING_SECONDS = 7f;
    public static final float HORIZON = 350f;
    public static final float PULL_MAX = 2f;
    public static final float CENTER_EASE = 60f;
    public static final float PULL_ACCEL = 260f;
    public static final float SHOT_PULL_MULT = 1.5f;
    public static final float COLLAPSE_RADIUS = 600f;
    public static final float COLLAPSE_DAMAGE = 4000f;
    public static final float COLLAPSE_MIN_DAMAGE = 1000f;
    public static final float FLING_RANGE = 1500f;
    // pull taken by hulks by hull size: fighter, frigate, destroyer, cruiser, capital
    public static final float[] PULL_MULT = {1.4f, 1f, 0.8f, 0.6f, 0.45f};

    private final SingularityField field;
    private final WeaponAPI weapon;
    private boolean collapsed = false;

    public IndEvo_CombatSingularity(ShipAPI source, WeaponAPI weapon, Vector2f center) {
        super(source);
        this.weapon = weapon;
        field = new SingularityField(center, (long) (Math.random() * Long.MAX_VALUE), null);
        field.origin.set(weapon != null ? weapon.getFirePoint(0) : source.getLocation());
        field.innerRing = HORIZON;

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
        if (weapon != null && field.elapsed < OPEN) field.origin.set(weapon.getFirePoint(0));
        float t0 = field.elapsed;
        field.advance(field.elapsed < OPEN ? amount * OPEN / WARNING_SECONDS : amount, this, true);
        if (t0 < OPEN && field.elapsed >= OPEN) openRipple();

        if (!collapsed) mines.update(COLLAPSE - field.elapsed);
        pull(amount, field.pull());
        if (!collapsed && field.elapsed >= COLLAPSE + 0.12f) collapse();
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

    // drift speed as a share of the ship's max speed, 1 at the horizon: outside it full speed away still gets out
    public static float flowShare(float d) {
        return Math.min(PULL_MAX, (float) Math.pow(HORIZON / Math.max(d, 1f), PULL_EXP)) * (1f - sstep(PULL_FADE, PULL_RANGE, d));
    }

    // moves the ship like a current instead of adding velocity, so it never slingshots through the centre
    private void drift(ShipAPI s, Vector2f c, float amount, float pull) {
        Vector2f l = s.getLocation();
        float dx = c.x - l.x, dy = c.y - l.y, d = (float) Math.hypot(dx, dy);
        if (d >= PULL_RANGE || d < 1f) return;

        float step = flowShare(d) * pull * s.getMaxSpeedWithoutBoost() * Math.min(1f, d / CENTER_EASE) * amount;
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

    @Override
    protected void renderWarning(float alpha, float viewMult) {
        field.renderWarning(alpha, viewMult);
    }

    @Override
    protected void renderEffect(float alpha, float viewMult) {
        field.render(alpha);
    }
}
