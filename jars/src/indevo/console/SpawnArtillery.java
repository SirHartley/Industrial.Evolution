package indevo.console;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.ids.Ids;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.scripts.ArtilleryStationScript;
import indevo.industries.artillery.utils.ArtilleryStationPlacer;
import indevo.industries.artillery.utils.ArtilleryStationPlacer.VisionType;
import org.lazywizard.console.BaseCommand;
import org.lazywizard.console.CommonStrings;
import org.lazywizard.console.Console;

import java.util.List;
import java.util.Locale;
import java.util.Random;

public class SpawnArtillery implements BaseCommand {
    private static final List<String> TYPES = List.of(
            ArtilleryStationEntityPlugin.TYPE_RAILGUN,
            ArtilleryStationEntityPlugin.TYPE_MORTAR,
            ArtilleryStationEntityPlugin.TYPE_MISSILE,
            ArtilleryStationEntityPlugin.TYPE_CONCUSSIVE,
            ArtilleryStationEntityPlugin.TYPE_NAPALM,
            ArtilleryStationEntityPlugin.TYPE_SINGULARITY);
    private static final String USAGE = "indevo_spawnArtillery <type> [vision], types: " + String.join(", ", TYPES)
            + ", vision: lighthouse, drones, searchlight, watchtower";

    @Override
    public CommandResult runCommand(String args, CommandContext context) {
        if (!context.isInCampaign()) {
            Console.showMessage(CommonStrings.ERROR_CAMPAIGN_ONLY);
            return CommandResult.WRONG_CONTEXT;
        }

        String[] parts = args.trim().toLowerCase(Locale.ROOT).split("\\s+");
        if (parts.length < 1 || parts.length > 2 || !TYPES.contains(parts[0])) {
            Console.showMessage(USAGE);
            return CommandResult.BAD_SYNTAX;
        }

        String type = parts[0];
        VisionType vision = null;
        if (parts.length == 2) {
            try {
                vision = VisionType.valueOf(parts[1].toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                Console.showMessage(USAGE);
                return CommandResult.BAD_SYNTAX;
            }
        }

        CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();
        StarSystemAPI system = fleet.getStarSystem();
        if (system == null) {
            Console.showMessage("Artillery can only be spawned in a star system.");
            return CommandResult.WRONG_CONTEXT;
        }

        PlanetAPI planet = nearestFreePlanet(system, fleet);
        if (planet == null) {
            Console.showMessage("No free uncolonized planet in " + system.getName() + ".");
            return CommandResult.ERROR;
        }

        if (planet.getMarket() == null) Misc.initConditionMarket(planet);
        planet.getMarket().getMemoryWithoutUpdate().set(ArtilleryStationScript.TYPE_KEY, type);

        boolean hadVision = ArtilleryStationPlacer.hasVision(system);
        if (!hadVision && vision != null) ArtilleryStationPlacer.placeVision(system, Ids.DERELICT_FACTION_ID, vision, new Random());
        ArtilleryStationPlacer.addArtilleryToPlanet(planet, false);
        // the script spawns the station on its first frame, do it now so it shows while the console pauses the game
        if (planet.getMemoryWithoutUpdate().get(ArtilleryStationScript.SCRIPT_KEY) instanceof ArtilleryStationScript script) script.aliveActions();

        String net = system.getMemoryWithoutUpdate().getString(Ids.MEM_SYSTEM_ARTILLERY_VISION);
        if (net == null) net = VisionType.WATCHTOWER.name();
        Console.showMessage("Added a " + type + " artillery at " + planet.getName() + ", "
                + (hadVision ? "kept the existing vision (" : "vision (") + net.toLowerCase(Locale.ROOT) + ").");
        return CommandResult.SUCCESS;
    }

    private static PlanetAPI nearestFreePlanet(StarSystemAPI system, CampaignFleetAPI fleet) {
        PlanetAPI planet = null;
        float best = Float.MAX_VALUE;

        for (PlanetAPI p : system.getPlanets()) {
            if (p.isStar() || p.hasTag(Ids.TAG_ENTITY_HAS_ARTILLERY_STATION)) continue;
            if (p.getMarket() != null && !p.getMarket().isPlanetConditionMarketOnly()) continue;

            float dist = Misc.getDistance(fleet, p);
            if (dist < best) {
                best = dist;
                planet = p;
            }
        }

        return planet;
    }
}
