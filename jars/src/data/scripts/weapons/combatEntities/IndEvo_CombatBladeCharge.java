package data.scripts.weapons.combatEntities;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.artillery.vfx.ArtyDraw;
import org.dark.shaders.distortion.DistortionShader;
import org.dark.shaders.distortion.RippleDistortion;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

import java.util.HashSet;
import java.util.Set;

import static data.scripts.weapons.ai.IndEvo_mortarProjectileAI.EXPLOSION_MAX_DAMAGE;
import static data.scripts.weapons.ai.IndEvo_mortarProjectileAI.EXPLOSION_MIN_DAMAGE;
import static indevo.industries.artillery.projectiles.ConcussiveShotEntity.*;

// combat side of the concussive artillery: three blade outlines, then a wave down each blade that shoves ships and kills missile engines
public class IndEvo_CombatBladeCharge extends IndEvo_ArtilleryCombatEffect {

    public static final float LENGTH = 2500f;
    public static final float WARNING = 2.5f;
    public static final float WAVE = 0.55f;
    public static final float MINE_STEP = 330f;
    public static final float SHIELD_SHOVE_MULT = 0.25f;
    // hard flux on a shield that faces the wave: fighter, frigate, destroyer, cruiser, capital
    public static final float[] FLUX = {0f, 1200f, 2000f, 3500f, 5000f};

    private final Vector2f apex;
    private final float axis;
    private final Set<CombatEntityAPI> hit = new HashSet<>();
    private final float[] mineDist = new float[64];
    private boolean burst = false;

    public IndEvo_CombatBladeCharge(ShipAPI source, Vector2f apex, float axisRad) {
        super(source);
        this.apex = new Vector2f(apex);
        this.axis = axisRad;

        float half = (float) Math.tan(BLADE_HALF);
        for (float off : new float[]{-BLADE_SPREAD, 0f, BLADE_SPREAD}) {
            for (float d = MINE_STEP; d <= LENGTH; d += MINE_STEP) {
                if (mines.size() >= mineDist.length) break;
                mineDist[mines.size()] = d;
                mines.add(source, at(axis + off, d), Math.max(120f, d * half) + 60f);
            }
        }
    }

    public static void spawn(ShipAPI source, Vector2f apex, float axisRad) {
        Global.getCombatEngine().addLayeredRenderingPlugin(new IndEvo_CombatBladeCharge(source, apex, axisRad));
    }

    private Vector2f at(float dir, float d) {
        return new Vector2f(apex.x + (float) Math.cos(dir) * d, apex.y + (float) Math.sin(dir) * d);
    }

    @Override
    protected void tick(float amount) {
        if (!burst) {
            for (int i = 0; i < mines.size(); i++) mines.update(i, WARNING + mineDist[i] / LENGTH * WAVE - time);
            if (time >= WARNING) burst();
            return;
        }

        float front = Math.min(LENGTH, (time - WARNING) / WAVE * LENGTH);
        if (time - WARNING > WAVE + 0.1f) return;

        CombatEngineAPI engine = Global.getCombatEngine();
        for (ShipAPI s : engine.getShips()) {
            if (s == source || isImmune(s) || s.isPhased() || hit.contains(s)) continue;
            float d = inBlade(s, front);
            if (d < 0f) continue;
            hit.add(s);
            hitShip(s, d);
        }
        for (MissileAPI m : engine.getMissiles()) {
            if (hit.contains(m) || IndEvo_DangerMines.isDangerMine(m) || "IndEvo_concussive_projectile".equals(m.getProjectileSpecId())) continue;
            float d = inBlade(m, front);
            if (d < 0f) continue;
            hit.add(m);
            if (!m.isFizzling() && !m.isFading()) m.flameOut();
            push(m, apex, SHOVE[0] * fall(d));
        }
    }

    // distance from the apex if the entity is inside a blade and the wave reached it, else -1
    private float inBlade(CombatEntityAPI e, float front) {
        Vector2f l = e.getLocation();
        float d = Misc.getDistance(apex, l);
        if (d > front + e.getCollisionRadius() || d > LENGTH + e.getCollisionRadius()) return -1f;
        float ang = Misc.getAngleInDegrees(apex, l);
        float tol = (float) Math.toDegrees(BLADE_HALF + Math.atan2(e.getCollisionRadius(), Math.max(d, 1f)));
        for (float off : new float[]{-BLADE_SPREAD, 0f, BLADE_SPREAD}) {
            if (Math.abs(MathUtils.getShortestRotation((float) Math.toDegrees(axis + off), ang)) < tol) return d;
        }
        return -1f;
    }

    private float fall(float d) {
        return 1f - 0.55f * Math.min(d, LENGTH) / LENGTH;
    }

    private void hitShip(ShipAPI s, float d) {
        int size = sizeIndex(s);
        float fall = fall(d);
        ShieldAPI shield = s.getShield();
        boolean blocked = shield != null && shield.isOn() && shield.isWithinArc(apex);

        push(s, apex, SHOVE[size] * fall * (blocked ? SHIELD_SHOVE_MULT : 1f));
        if (blocked && FLUX[size] > 0f) s.getFluxTracker().increaseFlux(FLUX[size] * fall, true);
        if (!blocked) {
            float dmg = EXPLOSION_MIN_DAMAGE + (EXPLOSION_MAX_DAMAGE - EXPLOSION_MIN_DAMAGE) * (1f - Math.min(d, LENGTH) / LENGTH);
            Global.getCombatEngine().applyDamage(s, s.getLocation(), dmg, DamageType.HIGH_EXPLOSIVE, 0f, true, false, source, false);
        }
        hitFx(fx, s.getLocation());
    }

    private void burst() {
        burst = true;
        mines.clear();
        Global.getSoundPlayer().playSound("IndEvo_concussive_hit", 1f, 1f, apex, Misc.ZERO);
        burstFx(fx, apex, axis, LENGTH);

        for (float off : new float[]{-BLADE_SPREAD, 0f, BLADE_SPREAD}) {
            RippleDistortion r = new RippleDistortion(apex, Misc.ZERO);
            float dir = (float) Math.toDegrees(axis + off), half = (float) Math.toDegrees(BLADE_HALF * 1.25f);
            r.setArc(dir - half, dir + half);
            r.setSize(LENGTH);
            r.setIntensity(60f);
            r.setFrameRate(60f / WAVE);
            r.fadeInSize(WAVE);
            r.fadeOutIntensity(WAVE + 0.3f);
            DistortionShader.addDistortion(r);
        }
    }

    @Override
    protected boolean finished() {
        return burst && time > WARNING + DUST_SECONDS + 0.5f && fx.isEmpty();
    }

    @Override
    protected void renderWarning(float alpha, float viewMult) {
        if (burst) return;
        float k = Math.min(1f, time / WARNING);
        renderBlades(apex, axis, LENGTH, k, ArtyDraw.warnFade(time, WARNING) * alpha);
    }

    @Override
    protected void renderEffect(float alpha, float viewMult) {
        if (burst) renderDust(apex, axis, LENGTH, time - WARNING, time, alpha);
        fx.render(alpha);
    }
}
