package data.scripts.weapons;

import com.fs.starfarer.api.combat.*;
import data.scripts.weapons.combatEntities.IndEvo_ArtilleryCombatEffect;
import data.scripts.weapons.combatEntities.IndEvo_CombatSingularity;
import indevo.industries.artillery.projectiles.SingularityField;
import org.lwjgl.util.vector.Vector2f;

// no projectile: the shot only marks the moment the projector locks, the hole opens on the target's path
public class IndEvo_singularityOnFireEffect implements OnFireEffectPlugin {

    public static final float MAX_LEAD = SingularityField.OPEN;

    @Override
    public void onFire(DamagingProjectileAPI projectile, WeaponAPI weapon, CombatEngineAPI engine) {
        CombatEntityAPI target = IndEvo_ArtilleryCombatEffect.target(weapon);
        Vector2f at = IndEvo_ArtilleryCombatEffect.aimPoint(weapon, target);
        if (target != null) {
            at.x += target.getVelocity().x * MAX_LEAD;
            at.y += target.getVelocity().y * MAX_LEAD;
        }
        IndEvo_CombatSingularity.spawn(weapon.getShip(), weapon, at);
        engine.removeEntity(projectile);
    }
}
