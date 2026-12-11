package data.scripts.weapons.combatEntities;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import indevo.industries.artillery.vfx.ArtyDraw;
import indevo.industries.artillery.vfx.ArtyFx;
import org.lwjgl.util.vector.Vector2f;

import java.util.EnumSet;

// shared frame for the station weapons of the new artillery types: warning under ships, effect above, danger mines for the ai
public abstract class IndEvo_ArtilleryCombatEffect extends BaseCombatLayeredRenderingPlugin {

    // fighter, frigate, destroyer, cruiser, capital
    public static final float[] SHOVE = {1100f, 800f, 600f, 450f, 320f};
    // degrees per second
    public static final float TURRET_AIM_RATE = 40f;

    protected final ShipAPI source;
    protected final ArtyFx fx = new ArtyFx(null, (long) (Math.random() * Long.MAX_VALUE));
    protected final IndEvo_DangerMines mines = new IndEvo_DangerMines();
    protected float time = 0f;
    protected boolean done = false;

    protected IndEvo_ArtilleryCombatEffect(ShipAPI source) {
        this.source = source;
    }

    public static int sizeIndex(ShipAPI ship) {
        if (ship.isFighter()) return 0;
        return switch (ship.getHullSize()) {
            case DESTROYER -> 2;
            case CRUISER -> 3;
            case CAPITAL_SHIP -> 4;
            default -> 1;
        };
    }

    // autofire target, else the ship's target
    public static CombatEntityAPI target(WeaponAPI weapon) {
        ShipAPI ship = weapon.getShip();
        WeaponGroupAPI group = ship.getWeaponGroupFor(weapon);
        if (group != null && group.isAutofiring() && ship.getSelectedGroupAPI() != group && group.getAutofirePlugin(weapon) != null) {
            ShipAPI t = group.getAutofirePlugin(weapon).getTargetShip();
            if (t != null) return t;
        }
        return ship.getShipTarget();
    }

    public static Vector2f aimPoint(WeaponAPI weapon, CombatEntityAPI target) {
        if (target != null) return new Vector2f(target.getLocation());
        float a = (float) Math.toRadians(weapon.getCurrAngle()), r = weapon.getRange();
        return new Vector2f(weapon.getLocation().x + (float) Math.cos(a) * r, weapon.getLocation().y + (float) Math.sin(a) * r);
    }

    public static boolean isImmune(ShipAPI ship) {
        return ship.isStation() || ship.isStationModule() || ship.getParentStation() != null;
    }

    // the weapon's own aim leads the target for its csv projectile speed, not for the effect: turn the turret onto the shot path
    public static void aimTurret(WeaponAPI weapon, Vector2f at, float amount) {
        if (weapon == null || weapon.getShip() == null || !weapon.getShip().isAlive() || weapon.isDisabled()) return;
        if (weapon.distanceFromArc(at) > 0f) return;
        Vector2f l = weapon.getLocation();
        float want = (float) Math.toDegrees(Math.atan2(at.y - l.y, at.x - l.x)), curr = weapon.getCurrAngle();
        float turn = ((want - curr) % 360f + 540f) % 360f - 180f, step = TURRET_AIM_RATE * amount;
        weapon.setCurrAngle(curr + Math.max(-step, Math.min(step, turn)));
    }

    public static void push(CombatEntityAPI e, Vector2f from, float dv) {
        Vector2f l = e.getLocation();
        float dx = l.x - from.x, dy = l.y - from.y, d = (float) Math.sqrt(dx * dx + dy * dy);
        if (d < 1f) return;
        e.getVelocity().x += dx / d * dv;
        e.getVelocity().y += dy / d * dv;
    }

    @Override
    public void advance(float amount) {
        CombatEngineAPI engine = Global.getCombatEngine();
        if (engine == null || engine.isPaused() || done) return;
        time += amount;
        fx.advance(amount);
        tick(amount);
        if (finished()) {
            done = true;
            mines.clear();
        }
    }

    protected abstract void tick(float amount);

    protected abstract boolean finished();

    protected abstract void renderWarning(float alpha, float viewMult);

    protected abstract void renderEffect(float alpha, float viewMult);

    @Override
    public boolean isExpired() {
        return done;
    }

    @Override
    public void cleanup() {
        mines.clear();
    }

    @Override
    public EnumSet<CombatEngineLayers> getActiveLayers() {
        return EnumSet.of(CombatEngineLayers.UNDER_SHIPS_LAYER, CombatEngineLayers.ABOVE_SHIPS_AND_MISSILES_LAYER);
    }

    @Override
    public float getRenderRadius() {
        return 1000000f;
    }

    @Override
    public void render(CombatEngineLayers layer, ViewportAPI viewport) {
        float alpha = viewport.getAlphaMult();
        if (alpha <= 0f) return;
        ArtyDraw.load();
        if (layer == CombatEngineLayers.UNDER_SHIPS_LAYER) renderWarning(alpha, viewport.getViewMult());
        else renderEffect(alpha, viewport.getViewMult());
    }
}
