package data.scripts.weapons.combatEntities;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.util.IntervalUtil;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.artillery.projectiles.PlasmaField;
import indevo.industries.artillery.vfx.ArtyDraw;
import org.lwjgl.util.vector.Vector2f;
import org.magiclib.plugins.MagicTrailPlugin;

// combat side of the plasma artillery: the campaign volley at ship scale, rings from the moment of firing, burning pools build soft flux and block venting
public class IndEvo_CombatPlasmaBarrage extends IndEvo_ArtilleryCombatEffect implements PlasmaField.Host {

    public static final float SCALE = 2f;
    public static final float SHELL_VELOCITY = 1400f;
    public static final float MIN_LAUNCH_DELAY = 0.3f;
    public static final float MIN_WARNING = 3.5f;
    public static final float BURN_DAMAGE_PER_SECOND = 120f;
    public static final float WARNING_ALPHA = 0.4f;
    public static final float DAMAGE_TICK = 0.5f;
    // net soft flux per second on top of the ship's own dissipation: fighter, frigate, destroyer, cruiser, capital
    public static final float[] FLUX_PER_SECOND = {0f, 150f, 250f, 400f, 600f};

    private final PlasmaField field;
    private final WeaponAPI weapon;
    private final IntervalUtil damageTick = new IntervalUtil(DAMAGE_TICK, DAMAGE_TICK);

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
    protected void tick(float amount) {
        if (weapon != null && field.elapsed < field.launchSeconds) field.origin.set(weapon.getFirePoint(0));
        field.advance(amount, this, true, null);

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
        field.renderClusterWarning(WARNING_ALPHA * alpha);
    }

    @Override
    protected void renderEffect(float alpha, float viewMult) {
        field.render(alpha);
    }
}
