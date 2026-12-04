package indevo.industries.petshop.codex;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.ModSpecAPI;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.impl.codex.CodexDataV2;
import com.fs.starfarer.api.impl.codex.CodexDialogAPI;
import com.fs.starfarer.api.impl.codex.CodexEntryV2;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.ui.UIPanelAPI;
import com.fs.starfarer.api.util.Pair;
import indevo.config.PlayerSettings;
import indevo.ids.Ids;
import indevo.ids.ItemIds;
import indevo.industries.petshop.memory.PetBestiaryFile;
import indevo.industries.petshop.memory.PetData;
import indevo.industries.petshop.memory.PetDataRepo;
import indevo.industries.petshop.plugins.PetBestiary;
import indevo.industries.petshop.plugins.PetCard;
import indevo.industries.petshop.plugins.PetPlaceDialog;
import indevo.utils.ui.Ui;
import indevo.utils.ui.UiCanvas;
import indevo.utils.ui.UiData;
import indevo.utils.ui.UiData.GridRow;
import indevo.utils.ui.UiDraw;
import indevo.utils.ui.UiImages;

import java.awt.Color;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

// one species: Description and Keeping left, portrait with the looks tooltip and related entries right; nothing of one game on the page
public class PetCodexEntry extends CodexEntryV2 {

    // the related entries widget
    static final float RIGHT_W = 290f;
    static final float GAP = 10f;
    // wrapTooltipWithBox puts the content 10 in and adds 20 on the right
    static final float BOX_PAD = 30f;
    static final float FACTS_W = 320f;
    static final float ART = 128f;
    static final float CARD = ART + 32f;
    static final float CARD_ALPHA = 0.75f;

    private final String speciesId;

    PetCodexEntry(PetData data) {
        // data only makes it a leaf for isCategory; the page reads the repo
        super(PetCodex.entryId(data.id), data.species, data.icon, data);
        speciesId = data.id;

        addRelatedEntry(CodexDataV2.getAbilityEntryId(Ids.ABILITY_PET_MANAGEMENT));
        addRelatedEntry(CodexDataV2.getIndustryEntryId(Ids.PET_STORE));
        addRelatedEntry(CodexDataV2.getItemEntryId(ItemIds.PET_CHAMBER));
        addRelatedEntry(CodexDataV2.getItemEntryId(ItemIds.LONGEVITY_SYRINGE));
        setRetainOrderOfRelatedEntries(true);
    }

    String className() {
        return PetBestiary.className(PetDataRepo.get(speciesId));
    }

    @Override
    public boolean isLocked() {
        return !CodexDataV2.codexFullyUnlocked() && !PetBestiaryFile.get().getSpecies().contains(speciesId);
    }

    @Override
    public boolean matchesTags(Set<String> tags) {
        return tags.contains(className());
    }

    // the mod badge on the title bar; the list row also needs it to catch a failed row instead of crashing
    @Override
    public ModSpecAPI getSourceMod() {
        return Global.getSettings().getModManager().getModSpec(PlayerSettings.MOD_ID);
    }

    @Override
    public boolean hasCustomDetailPanel() {
        return true;
    }

    @Override
    public CustomUIPanelPlugin getCustomPanelPlugin() {
        return new UiCanvas();
    }

    @Override
    public void createCustomDetail(CustomPanelAPI panel, UIPanelAPI relatedEntries, CodexDialogAPI codex) {
        PetData data = PetDataRepo.get(speciesId);
        float w = panel.getPosition().getWidth();
        float leftW = w - RIGHT_W - 2f * GAP;
        float factsW = Math.min(FACTS_W, leftW - BOX_PAD - 2f * Ui.INSET);
        Pair<String, Color> rarity = data.getRarityDesc();

        UIPanelAPI description = box(panel, leftW, "Description", t -> {
            CustomPanelAPI facts = facts(factsW, 2);
            UiData.grid(facts, 0f, 0f, factsW, UiData.GRID_ROW_H, List.of(
                    GridRow.of("Class", className(), Ui.text()),
                    GridRow.of("Rarity", rarity.one, rarity.two)));
            t.addCustom(facts, GAP);
            if (data.desc != null && !data.desc.isEmpty()) t.addPara(data.desc, GAP);
        });
        panel.addComponent(description).inTL(0f, 0f);
        float left = description.getPosition().getHeight();

        UIPanelAPI keeping = box(panel, leftW, "Keeping", t -> {
            CustomPanelAPI facts = facts(factsW, 3);
            float y = UiData.grid(facts, 0f, 0f, factsW, UiData.GRID_ROW_H, List.of(
                    GridRow.of("Life span", PetPlaceDialog.lifeSpan(data), Ui.text()),
                    PetBestiary.incubation(data)));
            PetCard.eats(facts, y, factsW, data, data.foodPerMonth, true);
            t.addCustom(facts, GAP);
        });
        panel.addComponent(keeping).inTL(0f, left + GAP);
        left += GAP + keeping.getPosition().getHeight();

        float x = leftW + GAP;
        UIPanelAPI portrait = portrait(panel, data);
        panel.addComponent(portrait).inTL(x, 0f);
        float right = portrait.getPosition().getHeight();

        if (relatedEntries != null) {
            panel.addComponent(relatedEntries).inTL(x, right + GAP);
            right += GAP + relatedEntries.getPosition().getHeight();
        }

        panel.getPosition().setSize(w, Math.max(left, right));
    }

    private static CustomPanelAPI facts(float w, int rows) {
        return Global.getSettings().createCustom(w, rows * UiData.GRID_ROW_H, new UiCanvas());
    }

    private static UIPanelAPI box(CustomPanelAPI panel, float w, String title, Consumer<TooltipMakerAPI> content) {
        TooltipMakerAPI t = panel.createUIElement(w - BOX_PAD, 0f, false);
        t.setParaSmallInsignia();
        t.addSectionHeading(title, Alignment.MID, 0f);
        content.accept(t);
        panel.updateUIElementSizeAndMakeItProcessInput(t);
        return panel.wrapTooltipWithBox(t);
    }

    // tooltip items sit 5 px in, so the holder keeps 5 px clear on both sides and the card stays centred
    private static UIPanelAPI portrait(CustomPanelAPI panel, PetData data) {
        float tw = RIGHT_W - BOX_PAD;
        float cw = tw - 2f * Ui.INSET;
        TooltipMakerAPI t = panel.createUIElement(tw, CARD, false);
        CustomPanelAPI holder = Global.getSettings().createCustom(cw, CARD, new UiCanvas());
        CustomPanelAPI card = Ui.painted(holder, (float) Math.floor((cw - CARD) / 2f), 0f, CARD, CARD,
                (pos, a) -> UiDraw.quad(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), Color.BLACK, CARD_ALPHA * a), null);
        UiImages.img(card, (CARD - ART) / 2f, (CARD - ART) / 2f, ART, ART, data.icon);
        Ui.tooltip(holder, card, PetBestiary.LOOKS_W, TooltipMakerAPI.TooltipLocation.BELOW,
                tip -> PetBestiary.looksTip(tip, data, false, null, PetBestiaryFile.get().getLooks()));
        t.addCustom(holder, 0f);
        panel.updateUIElementSizeAndMakeItProcessInput(t);
        return panel.wrapTooltipWithBox(t);
    }
}
