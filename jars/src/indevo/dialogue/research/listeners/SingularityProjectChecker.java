package indevo.dialogue.research.listeners;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI;
import indevo.dialogue.research.intel.GalatiaNewProjectsIntel;
import indevo.ids.Ids;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.industry.ArtilleryStation;
import indevo.industries.compatibility.AotdManager;

public class SingularityProjectChecker implements EconomyTickListener {

    public static final String MEM_KEY = "$IndEvo_SingularityProjectNotified";
    // vanilla, set in DwellerCMD when a dweller fight starts
    public static final String ENCOUNTERED_DWELLER = "$encounteredDweller";

    public static void register() {
        ListenerManagerAPI manager = Global.getSector().getListenerManager();
        if (manager.hasListenerOfClass(SingularityProjectChecker.class)) return;
        manager.addListener(new SingularityProjectChecker(), true);
    }

    // vok players get the black site project instead
    public static boolean isVisible() {
        String type = ArtilleryStationEntityPlugin.TYPE_SINGULARITY;
        return !AotdManager.isVokEnabled()
                && !ArtilleryStation.isUnlocked(type)
                && ArtilleryStation.hasFiredAtPlayer(type)
                && Global.getSector().getPlayerMemoryWithoutUpdate().getBoolean(ENCOUNTERED_DWELLER);
    }

    @Override
    public void reportEconomyTick(int iterIndex) {
        if (Global.getSector().getMemoryWithoutUpdate().getBoolean(MEM_KEY) || !isVisible()) return;

        Global.getSector().getMemoryWithoutUpdate().set(MEM_KEY, true);
        GalatiaNewProjectsIntel.notifyNewProjects(Ids.PROJ_SINGULARITY);
    }

    @Override
    public void reportEconomyMonthEnd() {
    }
}
