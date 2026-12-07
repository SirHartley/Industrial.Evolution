package indevo.industries.compatibility;

import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import data.kaysaar.aotd.vok.scripts.research.AoTDMainResearchManager;
import data.kaysaar.aotd.vok.scripts.specialprojects.projects.shroud.ShroudBasedProject;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.industry.ArtilleryStation;

// vok black site project, row in data/campaign/aotd_projects.csv; vok loads it by name, so it never loads without vok
public class AotdSingularityProject extends ShroudBasedProject {

    public static final String ARTILLERY_NODE = "IndEvo_research_orbital_artillery";
    public static final int SHROUD_LEVEL = 3;

    @Override
    public int getRequiredShroudExpertLevel() {
        return SHROUD_LEVEL;
    }

    @Override
    public boolean checkIfProjectShouldUnlock() {
        return super.checkIfProjectShouldUnlock()
                && ArtilleryStation.hasFiredAtPlayer(ArtilleryStationEntityPlugin.TYPE_SINGULARITY)
                && AoTDMainResearchManager.getInstance().isResearchedForPlayer(ARTILLERY_NODE);
    }

    @Override
    public void createRewardSection(TooltipMakerAPI tooltip, float width) {
        tooltip.addPara("Unlock Orbital Artillery - Singularity on colonies with a Domain Artillery Station.", Misc.getPositiveHighlightColor(), 5f);
    }

    @Override
    public Object grantReward() {
        ArtilleryStation.unlock(ArtilleryStationEntityPlugin.TYPE_SINGULARITY);
        return super.grantReward();
    }
}
