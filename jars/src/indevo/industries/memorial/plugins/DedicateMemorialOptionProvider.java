package indevo.industries.memorial.plugins;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.listeners.DialogCreatorUI;
import com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.ids.Ids;
import indevo.industries.memorial.memory.Dedication;
import indevo.industries.worldwonder.industry.WorldWonder;
import indevo.utils.plugins.SingleIndustrySimpifiedOptionProvider;

public class DedicateMemorialOptionProvider extends SingleIndustrySimpifiedOptionProvider {

    public static void register() {
        ListenerManagerAPI listeners = Global.getSector().getListenerManager();
        if (!listeners.hasListenerOfClass(DedicateMemorialOptionProvider.class)) {
            listeners.addListener(new DedicateMemorialOptionProvider(), true);
        }
    }

    @Override
    public String getTargetIndustryId() {
        return Ids.MEMORIAL;
    }

    @Override
    public String getOptionLabel(Industry ind) {
        return "Dedicate " + ind.getCurrentName() + "...";
    }

    // no docked check, vanilla also lists industry options on remote colony screens
    @Override
    public boolean isSuitable(Industry ind, boolean allowUnderConstruction) {
        return ind instanceof WorldWonder
                && ind.getMarket() != null
                && Ids.MEMORIAL.equals(ind.getId())
                && ind.isFunctional()
                && ind.getMarket().isPlayerOwned();
    }

    @Override
    public boolean optionEnabled(IndustryOptionData opt) {
        return dedication(opt) != null || DedicationPanel.hasEntries();
    }

    @Override
    public void onClick(IndustryOptionData opt, DialogCreatorUI ui) {
        DedicationPanel.show(ui, (WorldWonder) opt.ind);
    }

    @Override
    public void createTooltip(TooltipMakerAPI tooltip, IndustryOptionData opt) {
        tooltip.addPara("Dedicate this Memorial to a lost ship, a pet that died or a lost colony.", 0f);

        Dedication dedication = dedication(opt);
        if (dedication != null) tooltip.addPara("Dedicated to %s.", 10f, Misc.getHighlightColor(), dedication.entry.name);
        else if (!DedicationPanel.hasEntries()) tooltip.addPara("No lost ship, pet or colony on record.", Misc.getNegativeHighlightColor(), 10f);
    }

    private static Dedication dedication(IndustryOptionData opt) {
        return opt.ind instanceof WorldWonder wonder ? wonder.getDedication() : null;
    }
}
