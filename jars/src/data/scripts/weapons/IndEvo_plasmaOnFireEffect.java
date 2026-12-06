package data.scripts.weapons;

import com.fs.starfarer.api.combat.*;
import data.scripts.weapons.combatEntities.IndEvo_ArtilleryCombatEffect;
import data.scripts.weapons.combatEntities.IndEvo_CombatPlasmaBarrage;
import org.lwjgl.util.vector.Vector2f;

// the shot is a carrier for the barrage plugin, which flies and draws the shells itself
public class IndEvo_plasmaOnFireEffect implements OnFireEffectPlugin {

    @Override
    public void onFire(DamagingProjectileAPI projectile, WeaponAPI weapon, CombatEngineAPI engine) {
        CombatEntityAPI target = IndEvo_ArtilleryCombatEffect.target(weapon);
        Vector2f vel = target != null ? new Vector2f(target.getVelocity()) : new Vector2f();
        IndEvo_CombatPlasmaBarrage.spawn(weapon.getShip(), weapon, IndEvo_ArtilleryCombatEffect.aimPoint(weapon, target), vel);
        engine.removeEntity(projectile);
    }
}
