package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.FleetEventListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.impl.campaign.rulecmd.IsSeenByAnyFleet;
import com.fs.starfarer.api.util.Misc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public final class SpySatChecks {
    private static final int MAX_MARKETS = 10;

    private SpySatChecks() {
    }

    // mirrors IsSeenByAnyFleet so every fleet that trips it can be named
    private static String seenBy() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        StringBuilder out = new StringBuilder();
        for (CampaignFleetAPI fleet : player.getContainingLocation().getFleets()) {
            if (fleet.getFaction().isPlayerFaction() || fleet.getBattle() != null || fleet.isStationMode()) continue;
            SectorEntityToken.VisibilityLevel level = player.getVisibilityLevelTo(fleet);
            MemoryAPI mem = fleet.getMemoryWithoutUpdate();
            boolean saw = mem.contains(MemFlags.MEMORY_KEY_SAW_PLAYER_WITH_TRANSPONDER_OFF);
            boolean pursue = mem.contains(MemFlags.MEMORY_KEY_PURSUE_PLAYER);
            if (!saw && !pursue && level == SectorEntityToken.VisibilityLevel.NONE) continue;
            float dist = Misc.getDistance(fleet.getLocation(), player.getLocation());
            if (dist > 1000f) continue;

            List<String> listeners = new ArrayList<>();
            for (FleetEventListener l : fleet.getEventListeners()) listeners.add(l.getClass().getName());
            out.append("\n  ").append(fleet.getName())
                    .append(" | faction ").append(fleet.getFaction().getId())
                    .append(" | type ").append(mem.getString(MemFlags.MEMORY_KEY_FLEET_TYPE))
                    .append(" | dist ").append((int) dist)
                    .append(" | player seen as ").append(level)
                    .append(" | player sees it as ").append(fleet.getVisibilityLevelToPlayerFleet())
                    .append(" | sawOff ").append(saw).append(" pursue ").append(pursue)
                    .append(" | members ").append(fleet.getNumMembersFast())
                    .append(" | ai ").append(fleet.getAI() == null ? "null" : fleet.getAI().getClass().getName())
                    .append(" | assignment ").append(fleet.getCurrentAssignment() == null ? "none" : fleet.getCurrentAssignment().getAssignment())
                    .append(" | tags ").append(fleet.getTags())
                    .append(" | listeners ").append(listeners);
        }
        return out.toString();
    }

    private static boolean vanillaSeen() {
        return new IsSeenByAnyFleet().execute(null, null, new ArrayList<>(), new HashMap<>());
    }

    private static List<MarketAPI> targets() {
        List<MarketAPI> out = new ArrayList<>();
        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            if (out.size() >= MAX_MARKETS) break;
            if (m.isPlayerOwned() || m.isHidden() || m.isInHyperspace() || m.getPrimaryEntity() == null) continue;
            if (!Misc.isMilitary(m)) continue;
            out.add(m);
        }
        return out;
    }

    private static void probe(Ctx c, String where) {
        boolean seen = vanillaSeen();
        String by = seenBy();
        c.note("spysat " + where + ": IsSeenByAnyFleet " + seen + (by.isEmpty() ? " (no fleet in the mirror)" : by));
        c.expect(!seen, "spysat not seen at " + where);
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> c.put("spysat", targets()));
        for (int i = 0; i < MAX_MARKETS; i++) {
            final int index = i;
            steps.add(c -> {
                @SuppressWarnings("unchecked")
                List<MarketAPI> markets = (List<MarketAPI>) c.get("spysat");
                if (index >= markets.size()) return;
                SectorEntityToken entity = markets.get(index).getPrimaryEntity();
                Colony.jump(entity.getContainingLocation(), entity.getLocation().x + entity.getRadius() + 250f, entity.getLocation().y);
                Global.getSector().getPlayerFleet().setTransponderOn(false);
                c.days(1f);
            });
            steps.add(c -> {
                @SuppressWarnings("unchecked")
                List<MarketAPI> markets = (List<MarketAPI>) c.get("spysat");
                if (index >= markets.size()) return;
                MarketAPI m = markets.get(index);
                probe(c, m.getName() + " (" + m.getFactionId() + ", " + m.getStarSystem().getBaseName() + ")");
            });
        }
        steps.add(c -> {
            SectorEntityToken sindria = Global.getSector().getEntityById("sindria");
            Colony.jump(sindria.getContainingLocation(), 30000f, 30000f);
            Global.getSector().getPlayerFleet().setTransponderOn(false);
            c.days(1f);
        });
        steps.add(c -> probe(c, "deep space control"));
        return steps;
    }
}
