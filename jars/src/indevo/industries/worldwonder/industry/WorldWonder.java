package indevo.industries.worldwonder.industry;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.MarketImmigrationModifier;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.econ.RecentUnrest;
import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.population.PopulationComposition;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.achievements.Achievements;
import indevo.config.Setting;
import indevo.ids.Ids;
import indevo.industries.compatibility.AotdManager;
import indevo.industries.memorial.memory.Dedication;
import indevo.industries.memorial.plugins.DedicationSection;
import indevo.industries.petshop.plugins.PetMemorial;

import java.awt.*;

public class WorldWonder extends BaseIndustry implements MarketImmigrationModifier, EconomyTickListener {

    public static final float IMMIGRATION_BONUS = 10f;
    public static final float STABILITY_BONUS = 1f;

    public static final String HAS_AWARDED_SP = "$IndEvo_hasAwardedSP";
    public static final String ALTERNATE_VISUAL = "$IndEvo_alternateWonderVisual";

    public static final String TAG_SYSTEM_HAS_WONDER = "IndEvo_hasWonder";

    public boolean isAlternateVisual = false;
    // Memorial only, null until dedicated; Memorials in saves are WorldWonder, so it lives here
    private Dedication dedication = null;
    private transient boolean expanded = false;

    @Override
    public String getCurrentImage() {
        if (market.getMemoryWithoutUpdate().getBoolean(ALTERNATE_VISUAL) || isAlternateVisual) {
            if (getAlternateImagePath() != null) return getAlternateImagePath();
        }

        return super.getCurrentImage();
    }

    public String getAlternateImagePath() {
        String path = null;

        try {
            path = Global.getSettings().getSpriteName("IndEvo", spec.getData());
        } catch (RuntimeException e) {
            return null;
        }

        return path;
    }

    public boolean hasAlternateImage() {
        return getAlternateImagePath() != null;
    }

    @Override
    public void apply() {
        super.apply(true);

        if (isFunctional() && currTooltipMode != IndustryTooltipMode.ADD_INDUSTRY) {
            Global.getSector().getListenerManager().addListener(this, true);

            // aotd research previews apply industries on a market without a primary entity
            if (market.getStarSystem() == null) return;

            market.getStarSystem().addTag(TAG_SYSTEM_HAS_WONDER);

            for (MarketAPI market : Misc.getMarketsInLocation(this.market.getStarSystem(), this.market.getFactionId())) {
                if (!market.hasCondition(Ids.COND_WORLD_WONDER)) market.addCondition(Ids.COND_WORLD_WONDER);
            }
        }
    }

    @Override
    public void finishBuildingOrUpgrading() {
        super.finishBuildingOrUpgrading();

        MemoryAPI memory = market.getMemoryWithoutUpdate();
        if (!memory.getBoolean(HAS_AWARDED_SP) && market.isPlayerOwned()) {
            Global.getSector().getCampaignUI().addMessage("Constructing the " + getCurrentName() + " on " + market.getName() + " has awarded you an additional story point.",
                    Misc.getPositiveHighlightColor());
            Global.getSector().getPlayerStats().addStoryPoints(1);
            memory.set(HAS_AWARDED_SP, true);
        }

        if (market.isPlayerOwned()) Achievements.setTarget(Achievements.TOURIST_TRAP, getId());
    }

    @Override
    protected void upgradeFinished(Industry previous) {
        super.upgradeFinished(previous);
    }

    @Override
    public boolean canInstallAICores() {
        return false;
    }

    @Override
    public boolean isAvailableToBuild() {
        return super.isAvailableToBuild() && AotdManager.isResearched(this);
    }

    @Override
    public String getUnavailableReason() {
        String research = AotdManager.getMissingResearchReason(this);
        return research != null ? research : super.getUnavailableReason();
    }

    @Override
    public void unapply() {
        super.unapply();
        if (market.getStarSystem() != null) market.getStarSystem().removeTag(TAG_SYSTEM_HAS_WONDER);
        Global.getSector().getListenerManager().removeListener(this);
    }

    public void modifyIncoming(MarketAPI market, PopulationComposition incoming) {
        if (isFunctional()) {
            incoming.add(Factions.INDEPENDENT, IMMIGRATION_BONUS);
            incoming.getWeight().modifyFlat(getModId(), IMMIGRATION_BONUS, getNameForModifier());
        }
    }

    @Override
    public void reportEconomyTick(int iterIndex) {

    }

    @Override
    public void reportEconomyMonthEnd() {
        RecentUnrest unrest = RecentUnrest.get(market);

        if (unrest.getPenalty() > 0) {
            unrest.add(-1, getNameForModifier());
        }
    }

    @Override
    protected void addRightAfterDescriptionSection(TooltipMakerAPI tooltip, IndustryTooltipMode mode) {
        super.addRightAfterDescriptionSection(tooltip, mode);
        MemoryAPI memory = market.getMemoryWithoutUpdate();

        if (IndustryTooltipMode.ADD_INDUSTRY.equals(mode) && !memory.getBoolean(HAS_AWARDED_SP))
            tooltip.addPara("Constructing a World Symbol will award you a Story Point.", Misc.getPositiveHighlightColor(), 10f);
        else if (IndustryTooltipMode.ADD_INDUSTRY.equals(mode) && memory.getBoolean(HAS_AWARDED_SP))
            tooltip.addPara("A story point has already been awarded for building a Symbol on this world.", Misc.getHighlightColor(), 10f);

        //if(IndustryTooltipMode.ADD_INDUSTRY.equals(mode) && isAvailableToBuild()) tooltip.addPara("Only one can exist at a time", 10f, MiscIE.getHighlightColor());

        if (mode != IndustryTooltipMode.ADD_INDUSTRY && isDedicated()) DedicationSection.add(tooltip, market.getFaction(), dedication);
    }

    @Override
    public void createTooltip(IndustryTooltipMode mode, TooltipMakerAPI tooltip, boolean expanded) {
        this.expanded = expanded;
        if (remembers()) tooltip.setBgAlpha(1f);
        super.createTooltip(mode, tooltip, expanded);
    }

    @Override
    public boolean isTooltipExpandable() {
        return remembers();
    }

    @Override
    public float getTooltipWidth() {
        return remembers() || isDedicated() ? PetMemorial.TOOLTIP_W : super.getTooltipWidth();
    }

    public Dedication getDedication() {
        return Ids.MEMORIAL.equals(getId()) ? dedication : null;
    }

    public void setDedication(Dedication dedication) {
        this.dedication = dedication;
    }

    private boolean isDedicated() {
        return getDedication() != null;
    }

    // the Memorial keeps the player's dead pets, by industry id so Memorials already in saves keep this plugin
    private boolean remembers() {
        return Ids.MEMORIAL.equals(getId()) && Setting.PETS.enabled() && market.isPlayerOwned() && isFunctional() && !PetMemorial.remembered().isEmpty();
    }

    @Override
    protected void addPostDemandSection(TooltipMakerAPI tooltip, boolean hasDemand, IndustryTooltipMode mode) {
        if (mode != IndustryTooltipMode.NORMAL || isFunctional()) {
            Color h = Misc.getHighlightColor();
            float opad = 10f;

            tooltip.addPara("Population growth bonus: %s", opad, h, "+" + Math.round(IMMIGRATION_BONUS));
        }

        if (mode != IndustryTooltipMode.ADD_INDUSTRY && remembers()) PetMemorial.addSection(tooltip, market.getFaction(), expanded);
    }
}
