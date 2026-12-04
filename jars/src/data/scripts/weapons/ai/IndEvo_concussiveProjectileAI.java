package data.scripts.weapons.ai;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.*;
import com.fs.starfarer.api.util.Misc;
import data.scripts.weapons.combatEntities.IndEvo_CombatBladeCharge;
import org.lazywizard.lazylib.combat.AIUtils;
import org.lwjgl.util.vector.Vector2f;

// flies straight like the mortar shell, the blade apex sits behind the landing point so the fan sweeps over the target
public class IndEvo_concussiveProjectileAI implements MissileAIPlugin, GuidedMissileAI {

    public static final float APEX_BACK = 700f;
    public static final float EARLY_BURST_RANGE = 120f;

    private final MissileAPI missile;
    private CombatEntityAPI target;

    public IndEvo_concussiveProjectileAI(MissileAPI missile, ShipAPI launchingShip) {
        this.missile = missile;
    }

    @Override
    public void advance(float amount) {
        CombatEngineAPI engine = Global.getCombatEngine();
        if (engine.isPaused() || missile.isFading()) return;

        boolean end = missile.getFlightTime() > missile.getMaxFlightTime() - 0.1f;
        if (!end && AIUtils.getNearbyEnemies(missile, EARLY_BURST_RANGE).isEmpty()) return;

        float axis = (float) Math.toRadians(missile.getFacing());
        Vector2f l = missile.getLocation();
        Vector2f apex = new Vector2f(l.x - (float) Math.cos(axis) * APEX_BACK, l.y - (float) Math.sin(axis) * APEX_BACK);
        IndEvo_CombatBladeCharge.spawn(missile.getSource(), apex, axis);
        engine.addHitParticle(l, Misc.ZERO, 300f, 1f, 0.2f, new java.awt.Color(205, 224, 255));
        engine.removeEntity(missile);
    }

    @Override
    public CombatEntityAPI getTarget() {
        return target;
    }

    @Override
    public void setTarget(CombatEntityAPI target) {
        this.target = target;
    }
}
