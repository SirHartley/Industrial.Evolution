package data.scripts.weapons.combatEntities;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.artillery.projectiles.PlasmaField;
import indevo.industries.artillery.vfx.ArtyDraw;
import indevo.industries.artillery.vfx.ArtyFx;
import indevo.industries.artillery.vfx.ArtyShaders;
import org.dark.shaders.distortion.DistortionShader;
import org.dark.shaders.distortion.RippleDistortion;
import org.lwjgl.util.vector.Vector2f;
import org.magiclib.plugins.MagicTrailPlugin;

// combat side of the plasma artillery: the campaign volley at ship scale, rings from the moment of firing, burning pools build soft flux and block venting
public class IndEvo_CombatPlasmaBarrage extends IndEvo_ArtilleryCombatEffect implements PlasmaField.Host {

    public static final float SCALE = 2f;
    public static final float SHELL_VELOCITY = 1400f;
    public static final float MIN_LAUNCH_DELAY = 0.3f;
    public static final float MIN_WARNING = 3.5f;
    public static final float BURN_DAMAGE_PER_SECOND = 120f;
    public static final float DAMAGE_TICK = 0.5f;
    // net soft flux per second on top of the ship's own dissipation: fighter, frigate, destroyer, cruiser, capital
    public static final float[] FLUX_PER_SECOND = {0f, 150f, 250f, 400f, 600f};

    // pressure vent at the muzzle, one per cluster shell
    public static final float JET_SECONDS = 0.3f, JET_LENGTH = 175f, JET_WIDTH = 40f, JET_GROW_SECONDS = 0.07f;
    public static final float HEAT_PER_SHELL = 0.42f, HEAT_FADE_PER_SECOND = 0.3f, HEAT_GLOW_SIZE = 96f;
    // side ports of the turret sprite: forward and to each side of the pivot
    public static final float SIDE_PORT_FORWARD = 56f, SIDE_PORT_SIDE = 20f;

    private static final float[] JET_POP = {255, 205, 140}, JET_STAR = {255, 230, 190}, JET_SPARK = {255, 215, 130}, PORT_SPARK = {255, 200, 120}, SPARK_END = {255, 70, 15};
    private static final float[] PORT_SMOKE = {150, 138, 130}, MUZZLE_HEAT = {255, 125, 45}, MUZZLE_CORE = {255, 215, 150};

    private final PlasmaField field;
    private final WeaponAPI weapon;
    // middle of the three clusters, the turret points there while the shells leave
    private final Vector2f volley = new Vector2f();
    private final IntervalUtil damageTick = new IntervalUtil(DAMAGE_TICK, DAMAGE_TICK);
    // start time and noise seed per shell, below 0 until it leaves
    private final float[] jetStart = {-1f, -1f, -1f}, jetSeed = new float[3];
    private float muzzleHeat = 0f;

    public IndEvo_CombatPlasmaBarrage(ShipAPI source, WeaponAPI weapon, Vector2f target, Vector2f targetVel) {
        super(source);
        this.weapon = weapon;
        field = new PlasmaField((long) (Math.random() * Long.MAX_VALUE), SCALE, SHELL_VELOCITY);

        Vector2f from = weapon != null ? weapon.getFirePoint(0) : source.getLocation();
        float lead = Math.max(MIN_WARNING, MIN_LAUNCH_DELAY + field.flightSeconds(Misc.getDistance(from, target)));
        Vector2f predicted = new Vector2f(target.x + targetVel.x * lead, target.y + targetVel.y * lead);
        float course = targetVel.length() > 20f ? (float) Math.atan2(targetVel.y, targetVel.x) : (float) Math.toRadians(Misc.getAngleInDegrees(from, target));
        field.setup(this, from, predicted, course, MIN_WARNING, MIN_LAUNCH_DELAY);
        field.revealSeconds = 0f;
        for (float[] c : field.clusters) Vector2f.add(volley, new Vector2f(c[0] / 3f, c[1] / 3f), volley);

        for (PlasmaField.Pool q : field.pools) mines.add(source, new Vector2f(q.x, q.y), IndEvo_DangerMines.aiRange(q.r + 60f));
    }

    public static void spawn(ShipAPI source, WeaponAPI weapon, Vector2f target, Vector2f targetVel) {
        Global.getCombatEngine().addLayeredRenderingPlugin(new IndEvo_CombatPlasmaBarrage(source, weapon, target, targetVel));
    }

    @Override
    public void trail(float id, Vector2f at, float angle, float startWidth, float endWidth, float[] col, float alpha, float duration) {
        if (entity == null) return;
        MagicTrailPlugin.addTrailMemberSimple(entity, id, Global.getSettings().getSprite("fx", "IndEvo_trail_foggy"), at, 0f, angle, startWidth, endWidth,
                ArtyDraw.color(col, 1f), alpha, 0f, 0f, duration, true);
    }

    @Override
    public void sound(String id, float pitch, float volume, Vector2f at) {
        Global.getSoundPlayer().playSound(id, pitch, volume, at, Misc.ZERO);
    }

    @Override
    public void ignited(Vector2f at, float radius) {
    }

    @Override
    public float newTrailId() {
        return MagicTrailPlugin.getUniqueID();
    }

    @Override
    public void launched(int shell) {
        if (!turretAlive()) return;
        ArtyFx f = field.fx();
        Vector2f fp = weapon.getFirePoint(0);
        float aim = (float) Math.toRadians(weapon.getCurrAngle()), c = (float) Math.cos(aim), s = (float) Math.sin(aim);

        jetStart[shell] = time;
        jetSeed[shell] = f.rnd() * 30f;
        muzzleHeat = Math.min(1f, muzzleHeat + HEAT_PER_SHELL);
        f.glowPop(fp.x, fp.y, 200f, JET_POP, 0.14f, 0.95f);
        f.starFlash(fp.x + c * 24f, fp.y + s * 24f, 180f, 0.14f, 0.8f, JET_STAR);
        sparks(f, fp.x, fp.y, 16, aim, 0.3f, 300f, 950f, 0.35f, 5f, JET_SPARK);

        for (int side = -1; side <= 1; side += 2) {
            float px = weapon.getLocation().x + c * SIDE_PORT_FORWARD - s * side * SIDE_PORT_SIDE, py = weapon.getLocation().y + s * SIDE_PORT_FORWARD + c * side * SIDE_PORT_SIDE;
            for (int i = 0; i < 4; i++) {
                float v = f.r(70f, 190f);
                ArtyFx.Part p = f.smokePuff(px, py, f.r(50f, 84f), f.r(0.8f, 1.5f), 0.34f, -s * side * v, c * side * v, PORT_SMOKE);
                p.s0 = 14f;
                p.drag = 2.2f;
                p.fin = 0.1f;
            }
            sparks(f, px, py, 4, aim + side * (float) Math.PI / 2f, 0.35f, 120f, 380f, 0.3f, 3.5f, PORT_SPARK);
        }

        RippleDistortion r = new RippleDistortion(fp, Misc.ZERO);
        r.setSize(200f);
        r.setIntensity(12f);
        r.setFrameRate(60f / JET_SECONDS);
        r.fadeInSize(JET_SECONDS);
        r.fadeOutIntensity(JET_SECONDS);
        DistortionShader.addDistortion(r);
    }

    private boolean turretAlive() {
        return weapon != null && weapon.getShip() != null && weapon.getShip().isAlive();
    }

    private void sparks(ArtyFx f, float x, float y, int n, float dir, float spread, float v0, float v1, float life, float size, float[] col) {
        for (int i = 0; i < n; i++) {
            float a = dir + f.r(-spread, spread), v = f.r(v0, v1);
            ArtyFx.Part p = f.add(ArtyDraw.streak, x, y, size, size * 0.4f, life * f.r(0.6f, 1.2f), col, 0.9f);
            p.vx = (float) Math.cos(a) * v;
            p.vy = (float) Math.sin(a) * v;
            p.drag = 1.5f;
            p.stretch = 5f;
            p.col2 = SPARK_END;
            p.fin = 0f;
            p.fout = 0.3f;
        }
    }

    @Override
    protected void tick(float amount) {
        if (field.elapsed < field.launchSeconds + 2f * PlasmaField.SHELL_INTERVAL + JET_SECONDS) aimTurret(weapon, volley, amount);
        if (weapon != null && field.elapsed < field.launchSeconds) field.origin.set(weapon.getFirePoint(0));
        field.advance(amount, this, true, null);
        muzzleHeat = Math.max(0f, muzzleHeat - HEAT_FADE_PER_SECOND * amount);

        for (int i = 0; i < mines.size(); i++) {
            PlasmaField.Pool q = field.pools.get(i);
            mines.update(i, field.elapsed < q.land ? q.land - field.elapsed : 0.01f);
        }
        if (field.tLand() > PlasmaField.HEAT_END) mines.clear();

        if (field.tLand() > 0f) burn(amount);
    }

    private void burn(float amount) {
        damageTick.advance(amount);
        boolean tick = damageTick.intervalElapsed();
        CombatEngineAPI engine = Global.getCombatEngine();

        for (ShipAPI s : engine.getShips()) {
            if (!s.isAlive() || isImmune(s) || s.isPhased()) continue;
            if (!field.isBurning(s.getLocation(), s.getCollisionRadius() * 0.5f)) continue;

            s.blockCommandForOneFrame(ShipCommand.VENT_FLUX);
            float net = FLUX_PER_SECOND[sizeIndex(s)];
            if (net > 0f) s.getFluxTracker().increaseFlux((net + s.getMutableStats().getFluxDissipation().getModifiedValue()) * amount, false);

            ShieldAPI shield = s.getShield();
            boolean bare = shield == null || shield.isOff();
            if (tick && bare) engine.applyDamage(s, s.getLocation(), BURN_DAMAGE_PER_SECOND * DAMAGE_TICK, DamageType.HIGH_EXPLOSIVE, 0f, false, true, source, false);
            if (fx.rnd() < amount * 6f) field.fx().ember(s.getLocation().x + fx.r(-30, 30), s.getLocation().y + fx.r(-30, 30), 40f, 0.9f, null);
        }
    }

    @Override
    protected boolean finished() {
        return field.isDone();
    }

    @Override
    protected void renderWarning(float alpha, float viewMult) {
        field.renderClusterWarning(alpha, viewMult);
    }

    @Override
    protected void renderEffect(float alpha, float viewMult) {
        field.render(alpha);
        renderMuzzle(alpha);
    }

    private void renderMuzzle(float alpha) {
        if (!turretAlive()) return;
        Vector2f fp = weapon.getFirePoint(0);
        float aim = (float) Math.toRadians(weapon.getCurrAngle()), c = (float) Math.cos(aim), s = (float) Math.sin(aim);

        for (int i = 0; i < 3; i++) {
            float t = time - jetStart[i], k = t / JET_SECONDS;
            if (jetStart[i] < 0f || k >= 1f) continue;
            float grow = Math.min(1f, t / JET_GROW_SECONDS), env = 1f - ArtyDraw.sstep(0.25f, 1f, k);
            float cx = fp.x + c * JET_LENGTH / 2f, cy = fp.y + s * JET_LENGTH / 2f;
            if (ArtyShaders.has(ArtyShaders.FIRE)) {
                float[] u = {1f, env, jetSeed[i], 1f, JET_LENGTH / 95f, grow, 1f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
                ArtyShaders.draw(ArtyShaders.FIRE, cx, cy, JET_LENGTH, JET_WIDTH * 3f, weapon.getCurrAngle(), time, alpha, ArtyShaders.NORMAL, u);
                u[8] = 1f;
                ArtyShaders.draw(ArtyShaders.FIRE, cx, cy, JET_LENGTH, JET_WIDTH * 3f, weapon.getCurrAngle(), time, alpha, ArtyShaders.ADDITIVE, u);
            } else {
                for (int j = 0; j < 6 * grow; j++) {
                    float d = JET_LENGTH * (j + 0.5f) / 6f;
                    ArtyDraw.sprite(ArtyDraw.burnGlow, fp.x + c * d, fp.y + s * d, JET_WIDTH * 1.5f, JET_WIDTH * 1.5f, jetSeed[i] + j, null, 0.7f * env * alpha, false);
                }
            }
        }

        if (muzzleHeat > 0.01f) {
            ArtyDraw.sprite(ArtyDraw.glow, fp.x, fp.y, HEAT_GLOW_SIZE, HEAT_GLOW_SIZE, 0f, MUZZLE_HEAT, 0.75f * muzzleHeat * alpha, true);
            ArtyDraw.sprite(ArtyDraw.glow, fp.x, fp.y, HEAT_GLOW_SIZE * 0.35f, HEAT_GLOW_SIZE * 0.35f, 0f, MUZZLE_CORE, 0.6f * muzzleHeat * alpha, true);
        }
    }
}
