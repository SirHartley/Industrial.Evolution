package indevo.industries.artillery.plugins;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.BaseEveryFrameCombatPlugin;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import indevo.industries.artillery.terrain.PlasmaFireTerrain;

import java.util.List;

// status lines for a battle that starts in a plasma fire; the effect itself is the member buffs PlasmaFireTerrain sets, as vanilla does for coronas
public class PlasmaFireCombatPlugin extends BaseEveryFrameCombatPlugin {

    private final Object peakKey = new Object(), degradeKey = new Object();
    private CombatEngineAPI engine;
    private String name;

    @Override
    public void init(CombatEngineAPI engine) {
        this.engine = engine;
        name = null;
        if (!engine.isInCampaign()) return;
        PlasmaFireTerrain fire = PlasmaFireTerrain.getFireFor(Global.getSector().getPlayerFleet());
        if (fire != null) name = fire.getTerrainName();
    }

    @Override
    public void advance(float amount, List<InputEventAPI> events) {
        if (name == null || engine == null) return;
        String icon = Global.getSettings().getSpriteName("ui", "icon_tactical_cr_penalty");
        engine.maintainStatusForPlayerShip(peakKey, icon, name, "reduced peak time", true);
        engine.maintainStatusForPlayerShip(degradeKey, icon, name, "faster CR degradation", true);
    }
}
