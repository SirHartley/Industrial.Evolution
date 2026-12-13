package indevo.utils.helper;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.ids.ItemIds;

import java.awt.*;

public class RelicHelper {

    public static final String REMOTE_MANAGEMENT_SETTING = "allowRemoteIndustryItemManagement";
    public static final String REMOTE_REASON = "Must be present at colony to manage";

    public static String getName() {
        return Global.getSettings().getCommoditySpec(ItemIds.RARE_PARTS).getName();
    }

    public static int getAvailable(MarketAPI market) {
        return (int) (getInStorage(market) + MiscIE.getPlayerCargo().getCommodityQuantity(ItemIds.RARE_PARTS));
    }

    // vanilla rule (OutpostListPanel): local while docked there, the remote colony screen has no dialog
    public static boolean isPresent(MarketAPI market) {
        if (market == null || Global.getSettings().getBoolean(REMOTE_MANAGEMENT_SETTING)) return true;
        MarketAPI docked = MiscIE.getCurrentInteractionTargetMarket();
        return docked != null && docked.getId().equals(market.getId());
    }

    public static boolean canAfford(MarketAPI market, int amount) {
        return isPresent(market) && getAvailable(market) >= amount;
    }

    public static boolean hasEnough(MarketAPI market, int amount) {
        return getAvailable(market) >= amount;
    }

    public static String getBlockedReason(MarketAPI market, int amount) {
        if (!isPresent(market)) return REMOTE_REASON;
        return getAvailable(market) >= amount ? null : "Not enough " + getName() + ".";
    }

    public static void take(MarketAPI market, int amount) {
        if (!canAfford(market, amount)) throw new IllegalStateException("took " + amount + " relics remotely or with only " + getAvailable(market) + " available, caller skipped canAfford");

        float remaining = amount;
        float inStorage = getInStorage(market);

        if (inStorage > 0) {
            float take = Math.min(remaining, inStorage);
            MiscIE.getStorageCargo(market).removeCommodity(ItemIds.RARE_PARTS, take);
            remaining -= take;
        }

        if (remaining > 0) MiscIE.getPlayerCargo().removeCommodity(ItemIds.RARE_PARTS, remaining);
    }

    public static LabelAPI addCostLine(TooltipMakerAPI info, MarketAPI market, int cost, float pad) {
        int available = getAvailable(market);
        Color color = available >= cost ? Misc.getPositiveHighlightColor() : Misc.getNegativeHighlightColor();
        return info.addPara("Cost: %s (Available: " + available + ")", pad, color, cost + " " + getName());
    }

    private static float getInStorage(MarketAPI market) {
        CargoAPI storage = MiscIE.getStorageCargo(market);
        return storage != null ? storage.getCommodityQuantity(ItemIds.RARE_PARTS) : 0f;
    }
}
