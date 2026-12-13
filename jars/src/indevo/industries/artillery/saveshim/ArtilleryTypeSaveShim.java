package indevo.industries.artillery.saveshim;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.ids.Ids;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.scripts.ArtilleryStationScript;
import indevo.industries.artillery.utils.ArtilleryStationPlacer;
import indevo.utils.ModPlugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static indevo.industries.artillery.scripts.ArtilleryStationScript.SCRIPT_KEY;
import static indevo.industries.artillery.scripts.ArtilleryStationScript.TYPE_KEY;

// temporary save shim: gives saves from before plasma and singularity artillery the new game station types once, delete this package and its ModPlugin.onGameLoad line together
public final class ArtilleryTypeSaveShim {

    private static final String DONE_KEY = "$IndEvo_artilleryTypeShimDone";
    private static final String PLACED_DERELICT_KEY = "$IndEvo_placedDerelictArtilleries";
    private static final String SINDRIA = "sindria";

    private record Station(SectorEntityToken planet, ArtilleryStationScript script) {
    }

    private ArtilleryTypeSaveShim() {
    }

    public static void run(boolean newGame) {
        MemoryAPI mem = Global.getSector().getMemoryWithoutUpdate();
        if (mem.contains(DONE_KEY)) return;

        if (newGame) {
            mem.set(DONE_KEY, true);
            return;
        }

        if (!Setting.ENABLE_ARTILLERY.enabled() || !mem.contains(PLACED_DERELICT_KEY)) return;

        List<Station> derelicts = new ArrayList<>();
        MarketAPI sindria = Global.getSector().getEconomy().getMarket(SINDRIA);
        boolean oldPool = sindria == null || !sindria.hasIndustry(Ids.ARTILLERY_PLASMA);

        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            for (SectorEntityToken planet : system.getEntitiesWithTag(Ids.TAG_ENTITY_HAS_ARTILLERY_STATION)) {
                MarketAPI market = planet.getMarket();
                if (market == null) continue;

                String type = market.getMemoryWithoutUpdate().getString(TYPE_KEY);
                if (ArtilleryStationEntityPlugin.TYPE_PLASMA.equals(type) || ArtilleryStationEntityPlugin.TYPE_SINGULARITY.equals(type)) oldPool = false;

                if (planet.getMemoryWithoutUpdate().get(SCRIPT_KEY) instanceof ArtilleryStationScript script
                        && !script.isDestroyed && market.isPlanetConditionMarketOnly()) derelicts.add(new Station(planet, script));
            }
        }

        boolean swapped = swapSindria(sindria);

        int retyped = 0;
        for (Station station : derelicts) if (retype(station, oldPool)) retyped++;

        int added = 0;
        Random random = new Random();
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            if (!system.hasTag(Tags.HAS_CORONAL_TAP) || system.hasTag(Ids.TAG_SYSTEM_HAS_ARTILLERY) || !Misc.getMarketsInLocation(system).isEmpty()) continue;
            if (ArtilleryStationPlacer.placeHypershuntArtillery(system, random)) added++;
        }

        mem.set(DONE_KEY, true);
        ModPlugin.log("artillery save shim: old pool " + oldPool + ", sindria swapped " + swapped + ", retyped " + retyped + ", added " + added);
    }

    // same rules as ArtilleryStationPlacer.placeDerelictArtilleries: hypershunt forces singularity, a remnant station forces missile
    private static boolean retype(Station station, boolean oldPool) {
        StarSystemAPI system = station.planet().getStarSystem();
        MemoryAPI mem = station.planet().getMarket().getMemoryWithoutUpdate();
        String old = mem.getString(TYPE_KEY);

        if (system.hasTag(Tags.HAS_CORONAL_TAP)) mem.set(TYPE_KEY, ArtilleryStationEntityPlugin.TYPE_SINGULARITY);
        else if (ArtilleryStationScript.hasRemnantStation(system)) mem.set(TYPE_KEY, ArtilleryStationEntityPlugin.TYPE_MISSILE);
        else if (oldPool || old == null || ArtilleryStationEntityPlugin.TYPE_MISSILE.equals(old) || !ArtilleryStationEntityPlugin.ENABLED_TYPES.contains(old)) station.script().setType();

        String type = mem.getString(TYPE_KEY);
        if (type.equals(old)) return false;

        // the script spawns the station of the new type on the player's next visit
        station.script().removeStationEntityAndFleetIfNeeded();
        ModPlugin.log("artillery save shim: " + station.planet().getName() + " " + old + " -> " + type);
        return true;
    }

    private static boolean swapSindria(MarketAPI m) {
        if (m == null || m.isPlayerOwned() || !m.hasIndustry(Ids.ARTILLERY_MISSILE) || m.hasIndustry(Ids.ARTILLERY_PLASMA)) return false;

        String core = m.getIndustry(Ids.ARTILLERY_MISSILE).getAICoreId();
        m.removeIndustry(Ids.ARTILLERY_MISSILE, null, false);
        m.addIndustry(Ids.ARTILLERY_PLASMA);
        if (core != null) m.getIndustry(Ids.ARTILLERY_PLASMA).setAICoreId(core);

        return true;
    }
}
