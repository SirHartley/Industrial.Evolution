package indevo.industries.petshop.submarket;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.econ.CommodityOnMarketAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.submarkets.BaseSubmarketPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import indevo.ids.Ids;
import indevo.ids.ItemIds;
import indevo.industries.petshop.industry.PetShop;
import indevo.industries.petshop.item.PetItemPlugin;
import indevo.industries.petshop.memory.PetData;
import indevo.industries.petshop.memory.PetDataRepo;
import indevo.utils.ModPlugin;

public class PetSubMarket extends BaseSubmarketPlugin {

    public static final float BASE_AMOUNT_PER_ANIMAL = 3f;

    public void updateCargoPrePlayerInteraction() {
        float seconds = Global.getSector().getClock().convertToSeconds(sinceLastCargoUpdate);
        addAndRemoveStockpiledResources(seconds, false, true, true); //This clears commodities for us, uses shouldHaveCommodity/getStockpileLimit
        sinceLastCargoUpdate = 0f;

        if (okToUpdateShipsAndWeapons()) {
            sinceSWUpdate = 0f;

            String aiCoreId = getLocalAICoreId();

            getCargo().clear();

            WeightedRandomPicker<PetData> picker = new WeightedRandomPicker<>(itemGenRandom);
            for (PetData petData : PetDataRepo.getAll()){
                if (petData.isNoSell()) continue;
                picker.add(petData, PetShop.stockWeight(petData, aiCoreId));
            }

            if (Global.getSettings().isDevMode()) ModPlugin.log("updating petshop cargo, choices in picker: " + picker.getItems().size());

            for (int i= 0; i < market.getSize(); i++){
                if (picker.isEmpty()) break;

                PetData data = picker.pickAndRemove();

                int amt = Math.max(1, (int) Math.floor(data.rarity * BASE_AMOUNT_PER_ANIMAL));
                cargo.addSpecial(new SpecialItemData(ItemIds.PET_CHAMBER, data.id),  amt);
            }
        }

        getCargo().sort();
    }

    @Override
    public float getTariff() {
        return getLocalAICoreId().equals(Commodities.BETA_CORE) ? 0f : 0.2f;
    }

    public boolean isParticipatesInEconomy() {
        return false;
    }

    private String getLocalAICoreId() {
        String id = "none";

        if (market.hasIndustry(Ids.PET_STORE) && market.getIndustry(Ids.PET_STORE).getAICoreId() != null) {
            id = market.getIndustry(Ids.PET_STORE).getAICoreId();
        }

        return id;
    }

    public void init(SubmarketAPI submarket) {
        super.init(submarket);
        this.submarket.setFaction(Global.getSector().getFaction("petStoreColour"));
    }

    public boolean showInFleetScreen() {
        return false;
    }

    @Override
    public boolean isOpenMarket() {
        return true;
    }

    @Override
    public boolean isIllegalOnSubmarket(CargoStackAPI stack, TransferAction action) {
        return action == TransferAction.PLAYER_SELL && PetItemPlugin.chamberPet(stack) == null;
    }

    @Override
    public String getIllegalTransferText(CargoStackAPI stack, TransferAction action) {
        return "You can only sell young specimen here.";
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
        int days = Math.max(1, (int) Math.ceil(minSWUpdateInterval - sinceSWUpdate));
        tooltip.addPara("New stock in %s " + (days == 1 ? "day." : "days."), 10f, Misc.getHighlightColor(), String.valueOf(days));
        tooltip.addPara("Buys only Cryochambers with a young inside.", 10f);

        if (market.getIndustry(Ids.PET_STORE) instanceof PetShop shop && shop.hasAdoption()) {
            tooltip.addPara("Named pets up for adoption at the Animal Center.", Misc.getGrayColor(), 10f);
        }
    }
}
