package indevo.items;

import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.campaign.CargoTransferHandlerAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.impl.items.BaseSpecialItemPlugin;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.embassy.AmbassadorItemHelper;

public class AmbassadorItemPlugin extends BaseSpecialItemPlugin {

    private PersonAPI person;
    private boolean preview;

    @Override
    public void init(CargoStackAPI stack) {
        super.init(stack);

        SpecialItemData data = stack.getSpecialDataIfSpecial();
        preview = AmbassadorItemHelper.isPreview(data);
        if (preview) person = AmbassadorItemHelper.createPreviewPerson();
        else person = AmbassadorItemHelper.isPersonMissing(data) ? null : AmbassadorItemHelper.getPersonForItem(data);
    }

    @Override
    public void createTooltip(TooltipMakerAPI tooltip, boolean expanded, CargoTransferHandlerAPI transferHandler, Object stackSource) {
        float pad = 3f;
        float spad = 5f;
        float opad = 10f;

        tooltip.addTitle(getName());

        if (preview) {
            TooltipMakerAPI text = tooltip.beginImageWithText(person.getPortraitSprite(), 48);
            text.addPara("An official faction representative.", pad);
            text.addPara("Treat them well, or face the consequences.", pad);
            tooltip.addImageWithText(opad);
            addTransportNote(tooltip, opad);
            return;
        }

        if (person == null) {
            tooltip.addPara("Invalid item: the person %s is missing. Please report this.", opad, Misc.getNegativeHighlightColor(), String.valueOf(stack.getSpecialDataIfSpecial().getData()));
            return;
        }

        tooltip.addPara("Faction: %s", pad, Misc.getGrayColor(), person.getFaction().getColor(), person.getFaction().getDisplayName());

        TooltipMakerAPI text = tooltip.beginImageWithText(person.getPortraitSprite(), 48);
        text.addPara(person.getNameString() + " is an official faction representative.", pad);
        text.addPara("Treat them well, or face the consequences.", pad);
        tooltip.addImageWithText(opad);

        TooltipMakerAPI crest = tooltip.beginImageWithText(person.getFaction().getCrest(), 48);
        crest.addPara("Take them to their post as soon as possible to avoid a diplomatic incident with " + person.getFaction().getDisplayNameWithArticle(), opad);
        tooltip.addImageWithText(spad);

        addTransportNote(tooltip, opad);
    }

    private void addTransportNote(TooltipMakerAPI tooltip, float opad) {
        tooltip.addPara("Ambassadors should be transported to their destination within two to three months, or you will suffer relationship penalties.", Misc.getGrayColor(), opad);
    }

    @Override
    public String getName() {
        return person != null && !preview ? person.getNameString() : super.getName();
    }
}
