package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.JumpPointAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.terrain.ArtilleryTerrain;
import indevo.industries.artillery.utils.ArtilleryStationPlacer.VisionType;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.List;

import static iecheck.ArtilleryChecks.*;

// artillery range terrain after leaving its system: a gate style transit and a dev mode jump
public final class ArtyGateChecks {
    private ArtyGateChecks() {
    }

    static final String DEST = "Arty Gate Dest";

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> make(c, "g", VisionType.WATCHTOWER, ArtilleryStationEntityPlugin.TYPE_MORTAR));
        steps.add(c -> {
            StarSystemAPI s = sys(c, "g");
            unpinAll();
            realTime();
            player().setLocation(planet(s, 2).getLocation().x + 600f, planet(s, 2).getLocation().y);
            dest();
            dump(c, "G1 before");
            c.expect(rangeTerrains(s, true) > 0, "G1 range terrain holds the player in its system");
            hold(c, 0.1f, "G1 settle");
        });
        steps.add(c -> c.shot("artygate-before"));
        steps.add(c -> {
            SectorEntityToken origin = token(sys(c, "g"), "ieart_g_gate", player().getLocation());
            JumpPointAPI.JumpDestination to = new JumpPointAPI.JumpDestination(dest().getStar(), null);
            to.setMinDistFromToken(800f);
            to.setMaxDistFromToken(900f);
            Global.getSector().doHyperspaceTransition(player(), origin, to, 2f);
            c.until(() -> player().getContainingLocation() == dest() && !player().isInHyperspaceTransition(), 3f, "G2 gate style transit arrives");
        });
        steps.add(c -> {
            dump(c, "G2 after transit");
            c.expect(rangeTerrains(dest(), true) == 0, "G2 no range terrain holds the player in the new system");
            hold(c, 0.1f, "G2 settle");
        });
        steps.add(c -> {
            dump(c, "G2 settled");
            c.expect(rangeTerrains(dest(), true) == 0, "G2 still none after 0.1 days");
            c.shot("artygate-after-transit");
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, "g");
            Colony.jump(s, planet(s, 2).getLocation().x + 600f, planet(s, 2).getLocation().y);
            hold(c, 0.1f, "G3 back in the artillery system");
        });
        steps.add(c -> {
            dump(c, "G3 back");
            Colony.jump(dest(), 900f, 0f);
            Global.getSector().reportFleetJumped(player(), player(), new JumpPointAPI.JumpDestination(player(), "devmode style jump"));
            hold(c, 0.1f, "G3 dev mode style jump");
        });
        steps.add(c -> {
            dump(c, "G3 after dev jump");
            c.expect(rangeTerrains(dest(), true) == 0, "G3 no range terrain holds the player after a dev mode jump");
            c.shot("artygate-after-devjump");
        });
        steps.add(c -> {
            unpinAll();
            fastTime();
            c.note("artygate done");
        });
        return steps;
    }

    static StarSystemAPI dest() {
        StarSystemAPI d = Global.getSector().getStarSystem(DEST);
        if (d != null) return d;
        d = Global.getSector().createStarSystem(DEST);
        d.setBackgroundTextureFilename("graphics/backgrounds/background4.jpg");
        d.setLightColor(new java.awt.Color(255, 245, 225));
        PlanetAPI star = d.initStar("ieart_dest_star", "star_yellow", 500f, -60000f, -60000f, 300f);
        d.addPlanet("ieart_dest_p1", star, DEST + " I", "barren", 0f, 200f, 4000f, 200f);
        d.autogenerateHyperspaceJumpPoints(false, false);
        return d;
    }

    static int rangeTerrains(LocationAPI loc, boolean holdingPlayer) {
        int n = 0;
        for (CampaignTerrainAPI t : loc.getTerrainCopy()) {
            if (!(t.getPlugin() instanceof ArtilleryTerrain)) continue;
            if (!holdingPlayer || t.getPlugin().containsEntity(player())) n++;
        }
        return n;
    }

    static void dump(Ctx c, String label) {
        LocationAPI here = player().getContainingLocation();
        c.note(label + ": player in " + here.getName() + ", current " + Global.getSector().getCurrentLocation().getName()
                + ", transit " + player().isInHyperspaceTransition());
        StringBuilder held = new StringBuilder();
        for (CampaignTerrainAPI t : here.getTerrainCopy()) {
            if (t.getPlugin().containsEntity(player())) held.append(t.getPlugin().getTerrainId()).append(" '").append(t.getPlugin().getTerrainName()).append("' ");
        }
        c.note(label + ": terrain holding the player: " + held.toString().trim());
        for (LocationAPI loc : List.of(here, sys(c, "g"))) {
            for (CampaignTerrainAPI t : loc.getTerrainCopy()) {
                if (!(t.getPlugin() instanceof ArtilleryTerrain p)) continue;
                SectorEntityToken r = p.getRelatedEntity();
                Vector2f at = t.getLocation();
                c.note(label + ": range terrain " + t.getId() + " in " + name(t.getContainingLocation()) + " at " + (int) at.x + "," + (int) at.y
                        + ", station " + (r == null ? "null" : r.getId() + " in " + name(r.getContainingLocation())) + ", expired " + t.isExpired()
                        + ", holds player " + p.containsEntity(player()) + ", name '" + p.getTerrainName() + "'");
            }
        }
    }

    static String name(LocationAPI loc) {
        return loc == null ? "null" : loc.getName();
    }
}
