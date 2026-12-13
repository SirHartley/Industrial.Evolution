package data.scripts.weapons.ai;

import com.fs.starfarer.api.combat.MissileAIPlugin;

// danger mines never move or fire, IndEvo_DangerMines drives them
public class IndEvo_dangerMineAI implements MissileAIPlugin {

    @Override
    public void advance(float amount) {
    }
}
