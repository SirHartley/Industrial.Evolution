package indevo.industries.artillery.patches;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.impl.campaign.missions.cb.CBRemnantStation;
import indevo.industries.artillery.scripts.ArtilleryStationScript;
import patchlib.api.context.AfterContext;
import patchlib.api.match.ClassMatch;
import patchlib.api.match.MethodMatch;
import patchlib.api.patch.After;
import patchlib.api.patch.Patch;

import java.util.ArrayList;
import java.util.List;

@Patch(target = @ClassMatch(subtype = CBRemnantStation.class))
public class RemnantStationBountyPatch {

    // a remnant artillery is a remnant station mode fleet too, but never despawns, so its bounty can not end
    @After(target = @MethodMatch(methodName = "getStations", parameterCount = 2))
    public static void afterGetStations(AfterContext context) {
        if (!(context.getReturnValue() instanceof List<?> stations)) return;

        List<Object> kept = new ArrayList<>(stations.size());
        for (Object station : stations) {
            if (station instanceof CampaignFleetAPI fleet && ArtilleryStationScript.isArtilleryFleet(fleet)) continue;
            kept.add(station);
        }

        if (kept.size() != stations.size()) context.setReturnValue(kept);
    }
}
