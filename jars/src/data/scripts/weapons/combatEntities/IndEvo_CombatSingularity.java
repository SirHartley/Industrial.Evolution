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

import static indevo.industries.artillery.projectiles.SingularityField.*;
import static indevo.industries.artillery.vfx.ArtyDraw.sstep;

// combat side of the singularity artillery: the campaign hole with the same timeline, it bends ships, missiles and shots, then collapses
public class IndEvo_CombatSingularity extends IndEvo_ArtilleryCombatEffect implements SingularityField.Host {

    public static final float PULL_ACCEL = 260f;
    public static final float SHOT_PULL_MULT = 1.5f;
    public static final float COLLAPSE_RADIUS = 400f;
    public static final float COLLAPSE_DAMAGE = 4000f;
    public static final float COLLAPSE_MIN_DAMAGE = 1500f;
    public static final float FLING_RANGE = 1500f;
    public static final int RING_MINES = 6;
    public static final float RING_RADIUS = 800f;
    // pull taken by hull size: fighter, frigate, destroyer, cruiser, capital
    public static final float[] PULL_MULT = {1.4f, 1f, 0.8f, 0.6f, 0.45f};

    private final SingularityField field;
    private final WeaponAPI weapon;
    private boolean collapsed = false;

    public IndEvo_CombatSingularity(ShipAPI source, WeaponAPI weapon, Vector2f center) {
        super(source);
        this.weapon = weapon;
        field = new SingularityField(center, (long) (Math.random() * Long.MAX_VALUE), null);
        field.origin.set(weapon != null ? weapon.getLocation() : source.getLocation());

        mines.add(source, center, COLLAPSE_RADIUS + 150f);
        for (int i = 0; i < RING_MINES; i++) {
            float a = (float) (i / (float) RING_MINES * Math.PI * 2f);
            mines.add(source, new Vector2f(center.x + (float) Math.cos(a) * RING_RADIUS, center.y + (float) Math.sin(a) * RING_RADIUS), PULL_RANGE - RING_RADIUS + 100f);
        }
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
        if (weapon != null && field.elapsed < OPEN) field.origin.set(weapon.getLocation());
        float t0 = field.elapsed;
        field.advance(amount, this, true);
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
            bend(s, c, amount, pull * PULL_MULT[sizeIndex(s)], false);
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

        DamagingExplosionSpec spec = new DamagingExplosionSpec(0.3f, COLLAPSE_RADIUS, COLLAPSE_RADIUS * 0.5f, COLLAPSE_DAMAGE, COLLAPSE_MIN_DAMAGE,
                CollisionClass.PROJECTILE_FF, CollisionClass.PROJECTILE_FIGHTER, 2f, 4f, 0.6f, 0, new Color(200, 140, 255, 0), new Color(150, 110, 255, 0));
        spec.setDamageType(DamageType.ENERGY);
        spec.setShowGraphic(false);
        engine.spawnDamagingExplosion(spec, source, c, false);

        for (ShipAPI s : engine.getShips()) {
            if (isImmune(s)) continue;
            float d = Misc.getDistance(c, s.getLocation());
            if (d >= FLING_RANGE) continue;
            push(s, c, SHOVE[sizeIndex(s)] * (1f - d / 1700f));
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
