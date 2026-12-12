package data.scripts.weapons.combatEntities;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.graphics.SpriteAPI;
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

    // muzzle blast, one per cluster shell: sizes in su, spikes run forward and to both sides
    public static final float FLASH_SECONDS = 0.3f, FLASH_SIZE = 320f, FLASH_SPIKE = 118f, FLASH_SIDE_SPIKE = 62f;
    public static final float RECOIL = 7f, RECOIL_IN_SECONDS = 0.03f, RECOIL_OUT_SECONDS = 0.3f;
    public static final float RIPPLE_SIZE = 140f, RIPPLE_SECONDS = 0.2f;
    public static final float HEAT_PER_SHELL = 0.5f, HEAT_FADE_PER_SECOND = 0.45f;
    public static final int SMOKE_PUFFS = 12, SIDE_PUFFS = 4, SPRAY_STREAKS = 36, SPRAY_BEADS = 14, SPRAY_SHEETS = 3;
    // smoke wisps and drips off the hot muzzle, seconds after the last shell
    public static final float AFTER_START = 0.2f, AFTER_END = 2.6f, AFTER_INTERVAL = 0.09f, DRIP_CHANCE = 0.45f;

    private static final float[] FLASH_GLOW = {255, 160, 80}, FLASH_SPRITE = {255, 235, 200}, MUZZLE_HEAT = {255, 95, 30}, MUZZLE_CORE = {255, 215, 150};
    private static final float[] SMOKE_HOT = {190, 150, 120}, SMOKE = {112, 106, 103}, WISP = {128, 120, 116};
    private static final float[] STREAK = {255, 240, 200}, STREAK_END = {255, 70, 12}, BEAD = {255, 225, 150}, BEAD_END = {200, 28, 8}, BEAD_HALO = {255, 100, 25};
    private static final float[] SHEET = {255, 190, 100}, SHEET_END = {255, 60, 10}, DRIP = {255, 190, 100}, DRIP_END = {190, 30, 8};

    private final PlasmaField field;
    private final WeaponAPI weapon;
    // middle of the three clusters, the turret points there while the shells leave
    private final Vector2f volley = new Vector2f();
    private final IntervalUtil damageTick = new IntervalUtil(DAMAGE_TICK, DAMAGE_TICK);
    // drawn under the flash and the spray, which use the base fx
    private final ArtyFx muzzleSmoke = new ArtyFx(null, (long) (Math.random() * Long.MAX_VALUE));
    // start time and noise seed per shell, below 0 until it leaves
    private final float[] shotStart = {-1f, -1f, -1f}, shotSeed = new float[3];
    private float lastShot = -1f, muzzleHeat = 0f, afterTick = 0f, restCenterY;
    private boolean volleyOut = false, kicked = false;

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
        Vector2f fp = weapon.getFirePoint(0);
        float aim = (float) Math.toRadians(weapon.getCurrAngle()), c = (float) Math.cos(aim), s = (float) Math.sin(aim);

        shotStart[shell] = time;
        shotSeed[shell] = fx.rnd() * 40f;
        lastShot = time;
        volleyOut = shell == 2;
        muzzleHeat = Math.min(1f, muzzleHeat + HEAT_PER_SHELL);

        for (int i = 0; i < SMOKE_PUFFS; i++) puff(fp.x + c * 6f, fp.y + s * 6f, aim + fx.r(-0.3f, 0.3f), fx.r(160f, 560f), 3.6f, fx.r(46f, 84f), 0.22f, fx.r(1.7f, 2.9f), 0.36f, 0.5f);
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < SIDE_PUFFS; i++) puff(fp.x, fp.y, aim + side * fx.r(1.25f, 1.5f), fx.r(90f, 300f), 4.2f, fx.r(26f, 44f), 0.25f, fx.r(1.1f, 1.8f), 0.32f, 0.6f);
        }

        for (int i = 0; i < SPRAY_STREAKS; i++) {
            float sp = fx.r(-1f, 1f), a = aim + sp * Math.abs(sp) * 0.42f, v = fx.r(350f, 1500f) * (1f - 0.45f * Math.abs(sp));
            ArtyFx.Part p = fx.add(ArtyDraw.streak, fp.x, fp.y, fx.r(1.6f, 3f), 1.2f, fx.r(0.22f, 0.6f), STREAK, 1f);
            p.vx = (float) Math.cos(a) * v;
            p.vy = (float) Math.sin(a) * v;
            p.drag = fx.r(4.5f, 7f);
            p.stretch = fx.r(5f, 10f);
            p.col2 = STREAK_END;
            p.colSpeed = 1.6f;
            p.fin = 0f;
            p.fout = 0.45f;
        }
        for (int i = 0; i < SPRAY_BEADS; i++) {
            float a = aim + fx.r(-0.5f, 0.5f), v = fx.r(200f, 800f);
            bead(fp.x, fp.y, (float) Math.cos(a) * v, (float) Math.sin(a) * v, fx.r(3f, 4.5f), fx.r(3f, 6f), 0.45f, fx.r(0.8f, 1.7f), BEAD, BEAD_END, 1.4f, 0f, 0.5f);
        }
        for (int i = 0; i < SPRAY_SHEETS; i++) {
            float v = 300f + i * 240f;
            ArtyFx.Part p = fx.add(ArtyDraw.spatter, fp.x + c * 20f, fp.y + s * 20f, 40f, 150f + i * 40f, 0.5f + i * 0.12f, SHEET, 1f);
            p.vx = c * v;
            p.vy = s * v;
            p.drag = 5f;
            p.asp = 0.62f;
            p.rot = aim + (float) Math.PI / 2f + fx.r(-0.15f, 0.15f);
            p.col2 = SHEET_END;
            p.colSpeed = 1.3f;
            p.fin = 0f;
            p.fout = 0.25f;
            p.ease = true;
        }

        RippleDistortion r = new RippleDistortion(fp, Misc.ZERO);
        r.setSize(RIPPLE_SIZE);
        r.setIntensity(12f);
        r.setFrameRate(60f / RIPPLE_SECONDS);
        r.fadeInSize(RIPPLE_SECONDS);
        r.fadeOutIntensity(RIPPLE_SECONDS);
        DistortionShader.addDistortion(r);
    }

    private boolean turretAlive() {
        return weapon != null && weapon.getShip() != null && weapon.getShip().isAlive();
    }

    private void puff(float x, float y, float dir, float speed, float drag, float size, float startShare, float life, float alpha, float spin) {
        ArtyFx.Part p = muzzleSmoke.add(ArtyDraw.smoke, x, y, size * startShare, size, life, SMOKE_HOT, alpha);
        p.vx = (float) Math.cos(dir) * speed;
        p.vy = (float) Math.sin(dir) * speed;
        p.drag = drag;
        p.delay = 0.03f;
        p.col2 = SMOKE;
        p.colSpeed = 5f;
        p.add = false;
        p.fin = 0.12f;
        p.rot = fx.rnd() * ArtyDraw.TAU;
        p.spin = fx.r(-spin, spin);
        p.ease = true;
    }

    // molten bead with a soft halo of 5.5 times its size
    private void bead(float x, float y, float vx, float vy, float drag, float size, float endShare, float life, float[] col, float[] col2, float colSpeed, float fin, float fout) {
        ArtyFx.Part halo = fx.add(ArtyDraw.glow, x, y, size * 5.5f, size * 5.5f, life, BEAD_HALO, 0.32f);
        halo.fin = 0f;
        halo.fout = 0f;
        ArtyFx.Part p = fx.add(ArtyDraw.glow, x, y, size, size * endShare, life, col, 1f);
        p.col2 = col2;
        p.colSpeed = colSpeed;
        p.fin = fin;
        p.fout = fout;
        halo.vx = p.vx = vx;
        halo.vy = p.vy = vy;
        halo.drag = p.drag = drag;
    }

    private void afterVolley(float amount) {
        float t = time - lastShot;
        if (!volleyOut || t < AFTER_START || t > AFTER_END || !turretAlive()) return;
        afterTick += amount;
        if (afterTick < AFTER_INTERVAL) return;
        afterTick = 0f;

        Vector2f fp = weapon.getFirePoint(0);
        float aim = (float) Math.toRadians(weapon.getCurrAngle()), c = (float) Math.cos(aim), s = (float) Math.sin(aim), k = 1f - t / AFTER_END;
        float v = fx.r(10f, 30f);
        ArtyFx.Part p = muzzleSmoke.add(ArtyDraw.smoke, fp.x + fx.r(-2f, 2f), fp.y + fx.r(-2f, 2f), 5f, fx.r(16f, 26f), fx.r(1.2f, 1.9f), WISP, 0.2f * k);
        p.vx = c * v + fx.r(-7f, 7f);
        p.vy = s * v + fx.r(-7f, 7f);
        p.drag = 0.4f;
        p.add = false;
        p.fin = 0.15f;
        p.fout = 0.4f;
        p.rot = fx.rnd() * ArtyDraw.TAU;
        p.spin = fx.r(-0.6f, 0.6f);
        p.ease = true;

        if (fx.rnd() > DRIP_CHANCE) return;
        float off = fx.r(-5f, 5f);
        v = fx.r(12f, 38f);
        bead(fp.x - s * off, fp.y + c * off, c * v, s * v, 0.6f, 3f + 3f * k, 0.5f, fx.r(0.7f, 1.2f), DRIP, DRIP_END, 1f, 0.05f, 0.4f);
    }

    // the engine draws the turret sprite around its centre, a centre further up the sprite puts the turret back along its aim
    private void recoil() {
        SpriteAPI sprite = weapon == null ? null : weapon.getSprite();
        if (sprite == null) return;
        float t = time - lastShot, back = 0f;
        if (lastShot >= 0f && t < RECOIL_IN_SECONDS) back = RECOIL * t / RECOIL_IN_SECONDS;
        else if (lastShot >= 0f) back = RECOIL * (float) Math.pow(Math.max(0f, 1f - (t - RECOIL_IN_SECONDS) / RECOIL_OUT_SECONDS), 2);
        if (back <= 0f && !kicked) return;
        if (!kicked) restCenterY = sprite.getCenterY();
        kicked = back > 0f;
        sprite.setCenterY(restCenterY + back);
    }

    @Override
    public void cleanup() {
        super.cleanup();
        if (kicked && weapon != null && weapon.getSprite() != null) weapon.getSprite().setCenterY(restCenterY);
        kicked = false;
    }

    @Override
    protected void tick(float amount) {
        if (field.elapsed < field.launchSeconds + 2f * PlasmaField.SHELL_INTERVAL + FLASH_SECONDS) aimTurret(weapon, volley, amount);
        if (weapon != null && field.elapsed < field.launchSeconds) field.origin.set(weapon.getFirePoint(0));
        field.advance(amount, this, true, null);
        muzzleSmoke.advance(amount);
        muzzleHeat = Math.max(0f, muzzleHeat - HEAT_FADE_PER_SECOND * amount);
        afterVolley(amount);
        recoil();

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
        field.render(alpha, Global.getCombatEngine().getViewport());
        renderMuzzle(alpha);
    }

    private void renderMuzzle(float alpha) {
        muzzleSmoke.render(alpha);
        fx.render(alpha);
        if (!turretAlive()) return;
        Vector2f fp = weapon.getFirePoint(0);
        float aim = (float) Math.toRadians(weapon.getCurrAngle()), c = (float) Math.cos(aim), s = (float) Math.sin(aim);

        if (muzzleHeat > 0.01f) {
            float flicker = 0.85f + 0.15f * (float) Math.sin(time * 23f);
            ArtyDraw.sprite(ArtyDraw.glow, fp.x, fp.y, 38f, 38f, 0f, MUZZLE_HEAT, 0.65f * muzzleHeat * flicker * alpha, true);
            ArtyDraw.sprite(ArtyDraw.glow, fp.x, fp.y, 12f, 12f, 0f, MUZZLE_CORE, 0.6f * muzzleHeat * muzzleHeat * alpha, true);
        }

        for (int i = 0; i < 3; i++) {
            float t = time - shotStart[i];
            if (shotStart[i] < 0f || t >= FLASH_SECONDS) continue;
            ArtyDraw.sprite(ArtyDraw.glow, fp.x + c * 26f, fp.y + s * 26f, FLASH_SIZE, FLASH_SIZE, 0f, FLASH_GLOW, 0.32f * (float) Math.exp(-t / 0.045f) * alpha, true);
            if (ArtyShaders.has(ArtyShaders.MUZZLE)) {
                float[] u = {t, shotSeed[i], 0f, 1f, FLASH_SIZE / 2f, FLASH_SPIKE, FLASH_SIDE_SPIKE, 0f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
                ArtyShaders.draw(ArtyShaders.MUZZLE, fp.x, fp.y, FLASH_SIZE, FLASH_SIZE, weapon.getCurrAngle(), time, alpha, ArtyShaders.ADDITIVE, u);
            } else {
                float env = (float) Math.exp(-t / 0.036f) * alpha;
                spike(fp, aim, FLASH_SPIKE, 20f, env);
                spike(fp, aim + 1.36f, FLASH_SIDE_SPIKE, 13f, env);
                spike(fp, aim - 1.36f, FLASH_SIDE_SPIKE, 13f, env);
                ArtyDraw.sprite(ArtyDraw.glow, fp.x, fp.y, 60f, 60f, 0f, FLASH_SPRITE, env, true);
            }
        }
    }

    // sprite stand in for one shader spike at low fidelity, the streak's bright end sits on the muzzle
    private void spike(Vector2f fp, float dir, float length, float width, float alpha) {
        float x = fp.x + (float) Math.cos(dir) * length / 2f, y = fp.y + (float) Math.sin(dir) * length / 2f;
        ArtyDraw.sprite(ArtyDraw.streak, x, y, length, width, dir + (float) Math.PI, FLASH_SPRITE, alpha, true);
    }
}
