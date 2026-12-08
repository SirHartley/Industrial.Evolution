package indevo.industries.memorial.plugins;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.memorial.memory.Dedication;
import indevo.industries.memorial.memory.LostColony;
import indevo.industries.memorial.memory.LostPet;
import indevo.industries.memorial.memory.LostShip;
import indevo.industries.memorial.memory.MemorialEntry;
import indevo.industries.petshop.plugins.PetMemorial;
import indevo.utils.ui.Ui;
import indevo.utils.ui.UiCanvas;
import indevo.utils.ui.UiData;

// section Dedicated to of the Memorial tooltip, right after the description: picture, four lines, the inscription under it
public final class DedicationSection {

    static final float TEXT_X = 84f;
    static final float LINE_W = PetMemorial.TOOLTIP_W - TEXT_X;
    static final float INSCRIPTION_PAD = 8f;

    private DedicationSection() {
    }

    public static void add(TooltipMakerAPI tooltip, FactionAPI faction, Dedication dedication) {
        tooltip.addSectionHeading("Dedicated to", faction.getBaseUIColor(), faction.getDarkUIColor(), Alignment.MID, 10f);

        MemorialEntry e = dedication.entry;
        CustomPanelAPI panel = Global.getSettings().createCustom(PetMemorial.TOOLTIP_W, MemorialPictures.BIG, new UiCanvas());
        if (e instanceof LostPet pet) PetMemorial.still(panel, pet.icon, pet.grey, pet.name, pet.star, pet.hearts, pet.about(), pet.how, pet.titles);
        else lines(panel, e);
        tooltip.addCustom(panel, 4f);

        if (!dedication.inscription.isEmpty()) tooltip.addPara("\"" + dedication.inscription + "\"", INSCRIPTION_PAD);
    }

    private static void lines(CustomPanelAPI p, MemorialEntry e) {
        MemorialPictures.picture(p, 0f, 0f, MemorialPictures.BIG, e, false);
        Ui.text(p, TEXT_X, 0f, LINE_W, e.name, Ui.hl());

        float row = UiData.GRID_ROW_H;
        if (e instanceof LostShip ship) {
            Ui.text(p, TEXT_X, row, LINE_W, ship.hull, Ui.text());
            Ui.text(p, TEXT_X, 2f * row, LINE_W, "Lost at " + ship.system + cycle(e), Ui.gray());
            Ui.text(p, TEXT_X, 3f * row, LINE_W, ship.crewLine(), Ui.gray());
            return;
        }

        LostColony colony = (LostColony) e;
        Ui.text(p, TEXT_X, row, LINE_W, colony.about(), Ui.text());
        Ui.text(p, TEXT_X, 2f * row, LINE_W, colony.how() + cycle(e), Ui.gray());
        Ui.text(p, TEXT_X, 3f * row, LINE_W, "Held for " + Misc.getWithDGS(colony.held) + " days", Ui.gray());
    }

    private static String cycle(MemorialEntry e) {
        int c = e.cycle();
        return c >= 0 ? " in cycle " + c : "";
    }
}
