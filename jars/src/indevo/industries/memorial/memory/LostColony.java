package indevo.industries.memorial.memory;

import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;

public class LostColony extends MemorialEntry {

    public enum Cause {
        TAKEN, DECIVILIZED, ABANDONED
    }

    public final SectorEntityToken entity;
    public final String type;
    public final int size;
    public final String system;
    public final Cause cause;
    // the new owner, null unless taken
    public final String factionId;
    public final String factionName;
    public final String factionArticle;
    public final int held;

    public LostColony(MarketAPI market, Cause cause, long timestamp) {
        super(market.getId(), market.getName(), timestamp);
        entity = market.getPrimaryEntity();
        PlanetAPI planet = market.getPlanetEntity();
        type = planet != null ? planet.getTypeNameWithWorld() : "Orbital Station";
        size = market.getSize();
        LocationAPI loc = market.getContainingLocation();
        system = loc instanceof StarSystemAPI s ? s.getBaseName() : loc != null ? loc.getName() : "";
        this.cause = cause;

        FactionAPI faction = cause == Cause.TAKEN ? market.getFaction() : null;
        factionId = faction != null ? faction.getId() : null;
        factionName = faction != null ? faction.getDisplayName() : null;
        factionArticle = faction != null ? faction.getDisplayNameWithArticle() : null;
        held = Math.round(market.getDaysInExistence());
    }

    @Override
    public Kind kind() {
        return Kind.COLONY;
    }

    @Override
    public String tagline() {
        return how() + " on " + date() + ".";
    }

    @Override
    protected String defaultPrefix() {
        return "To the people of ";
    }

    public String word() {
        return switch (cause) {
            case TAKEN -> "Taken";
            case DECIVILIZED -> "Decivilized";
            case ABANDONED -> "Abandoned";
        };
    }

    public String how() {
        return cause == Cause.TAKEN && factionArticle != null ? "Taken by " + factionArticle : word();
    }

    public String about() {
        return type + ", size " + size;
    }
}
