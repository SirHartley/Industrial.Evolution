package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.fleet.FleetMemberType;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl;
import com.fs.starfarer.api.impl.campaign.FleetInteractionDialogPluginImpl.OptionId;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.List;

import static iecheck.ArtilleryChecks.*;

// real battles against the concussive, plasma and singularity station skins, checked by ArtyBattlePlugin
public final class ArtyCombatChecks {
    private ArtyCombatChecks() {
    }

    static final OptionId[] INTO_BATTLE = {OptionId.ENGAGE, OptionId.PURSUE, OptionId.CONTINUE_INTO_BATTLE, OptionId.INITIATE_BATTLE};
    static final String[] TEST_SHIPS = {"wolf_Assault", "wolf_Assault", "hammerhead_Balanced", "eagle_Assault"};

    static CampaignFleetAPI parked;
    static FleetMemberAPI oldFlagship;
    static FleetInteractionDialogPluginImpl fid;

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        battle(steps, "bc", ArtyNewChecks.CONCUSSIVE);
        battle(steps, "bn", ArtyNewChecks.PLASMA);
        battle(steps, "bs", ArtyNewChecks.SINGULARITY);
        steps.add(c -> {
            ArtyBattlePlugin.type = null;
            unpinAll();
            fastTime();
        });
        return steps;
    }

    private static void pickBattleOption(Ctx c) {
        InteractionDialogAPI dialog = Global.getSector().getCampaignUI().getCurrentInteractionDialog();
        if (ArtyBattlePlugin.fought || dialog == null) return;
        for (OptionId option : INTO_BATTLE) {
            if (dialog.getOptionPanel().hasOption(option)) {
                c.note("encounter option " + option);
                fid.optionSelected(null, option);
                break;
            }
        }
        c.frames(90);
    }

    private static void battle(List<Step> steps, String key, String type) {
        steps.add(c -> ArtyNewChecks.setup(c, key, type));
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            CampaignFleetAPI sf = ArtyNewChecks.stationFleet(s);
            c.expect(sf != null, "B " + type + " station fleet present");
            c.note("B " + type + " station fleet " + sf.getFleetData().getMembersListCopy().get(0).getVariant().getHullVariantId());

            // only the test ships fight, the base fleet waits in a holding fleet until the battle is over
            CampaignFleetAPI player = player();
            oldFlagship = player.getFlagship();
            parked = Global.getFactory().createEmptyFleet(Factions.PLAYER, "Arty check parking", true);
            for (FleetMemberAPI m : player.getFleetData().getMembersListCopy()) {
                player.getFleetData().removeFleetMember(m);
                parked.getFleetData().addFleetMember(m);
            }
            int i = 0;
            for (String v : TEST_SHIPS) {
                FleetMemberAPI m = Global.getFactory().createFleetMember(FleetMemberType.SHIP, v);
                m.setShipName("ISS Arty " + ++i);
                player.getFleetData().addFleetMember(m);
                m.getRepairTracker().setCR(0.7f);
            }
            player.getFleetData().setFlagship(player.getFleetData().getMembersListCopy().get(0));
            player.getFleetData().setSyncNeeded();
            player.getFleetData().syncIfNeeded();

            Vector2f near = at(st, 0f, 300f);
            unpinAll();
            pinPlayer(() -> near);
            ArtyBattlePlugin.type = type;
            ArtyBattlePlugin.fought = false;
            fid = new FleetInteractionDialogPluginImpl();
            c.keepDialog(true);
            Global.getSector().getCampaignUI().showInteractionDialog(fid, sf);
            c.frames(60);
        });
        for (int i = 0; i < 4; i++) steps.add(ArtyCombatChecks::pickBattleOption);
        steps.add(c -> {
            c.expect(ArtyBattlePlugin.fought, "B " + type + " a real battle ran");
            CampaignFleetAPI player = player();
            for (FleetMemberAPI m : player.getFleetData().getMembersListCopy()) player.getFleetData().removeFleetMember(m);
            for (FleetMemberAPI m : parked.getFleetData().getMembersListCopy()) {
                parked.getFleetData().removeFleetMember(m);
                player.getFleetData().addFleetMember(m);
            }
            if (oldFlagship != null) player.getFleetData().setFlagship(oldFlagship);
            player.getFleetData().setSyncNeeded();
            player.getFleetData().syncIfNeeded();
            c.keepDialog(false);
            unpinAll();
            c.frames(30);
        });
    }
}
