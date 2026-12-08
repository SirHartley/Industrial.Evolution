package indevo.industries.memorial.memory;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.combat.ShipHullSpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.util.Misc;

public class LostShip extends MemorialEntry {

    public final String hull;
    public final String sprite;
    public final ShipAPI.HullSize size;
    public final int crew;
    // null when no officer commanded it
    public final String captain;
    public final boolean flagship;
    public final String system;
    public final String factionId;
    public final String factionName;
    public final String against;
    // detachment name, null for the player fleet
    public final String fleet;

    public LostShip(FleetMemberAPI member, CampaignFleetAPI from, CampaignFleetAPI enemy, String fleet, long timestamp) {
        super(member.getId(), member.getShipName(), timestamp);
        ShipHullSpecAPI spec = member.getHullSpec();
        hull = spec.getNameWithDesignationWithDashClass();
        sprite = spec.getSpriteName();
        size = spec.getHullSize();
        // the encounter has set the crew to 0 by now, the minimum is what it flew with
        crew = Math.round(member.getMinCrew());

        PersonAPI person = member.getCaptain();
        flagship = person != null && person.isPlayer();
        captain = person != null && !person.isDefault() && !person.isPlayer() ? person.getNameString() : null;

        LocationAPI loc = from.getContainingLocation();
        system = loc instanceof StarSystemAPI s ? s.getBaseName() : loc != null ? loc.getName() : "";
        factionId = enemy != null ? enemy.getFaction().getId() : null;
        factionName = enemy != null ? enemy.getFaction().getDisplayName() : "";
        against = enemy != null ? enemy.getNameWithFactionKeepCase() : "";
        this.fleet = fleet;
    }

    @Override
    public Kind kind() {
        return Kind.SHIP;
    }

    @Override
    public String tagline() {
        return "Lost in battle at " + system + " on " + date() + ".";
    }

    @Override
    protected String defaultPrefix() {
        return "To the crew of the ";
    }

    public String crewLine() {
        String n = Misc.getWithDGS(crew);
        if (flagship) return "Your flagship, crew " + n;
        if (captain != null) return "Captain " + captain + ", crew " + n;
        return "Crew " + n;
    }

    public int sizeOrder() {
        return size == null ? 0 : size.ordinal();
    }
}
