package indevo.submarkets.impl;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.Script;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.CommodityOnMarketAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.econ.SubmarketAPI;
import com.fs.starfarer.api.combat.WeaponAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Submarkets;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.submarkets.BaseSubmarketPlugin;
import com.fs.starfarer.api.loading.WeaponSpecAPI;
import com.fs.starfarer.api.plugins.impl.CoreAutofitPlugin;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Highlights;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;
import indevo.ids.Ids;
import indevo.industries.RequisitionCenter;
import indevo.industries.embassy.listeners.AmbassadorPersonManager;
import indevo.utils.helper.MiscIE;
import indevo.utils.helper.BillingHelper;
import indevo.config.Setting;
import indevo.industries.ratsettlement.RatSettlements;
import indevo.items.consumables.listeners.ConsumableItemMarketAdder;

import java.util.*;

public class RequisitionsCenterSubmarketPlugin extends BaseSubmarketPlugin {

    private static final float MIN_STANDING = 0.35f;
    private static final float RARE_STANDING_BONUS = 0.2f;
    private static final float ALPHA_STORED_LIMIT = 10f;
    private static final float ALPHA_STORED_WEIGHT = 0.01f;
    private static final float LAST_STOCK_WEIGHT = 0.25f;
    private static final int MAX_TIER = 3;
    private static final float[] ODDS_STANDING = {0.35f, 0.5f, 0.7f, 0.9f};
    // percent for tier 0 to 3 at each ODDS_STANDING, linear between rows
    private static final float[][] TIER_ODDS = {
            {50f, 35f, 12f, 3f},
            {35f, 40f, 19f, 6f},
            {20f, 35f, 30f, 15f},
            {10f, 30f, 32f, 28f}
    };
    private static final List<String> CATEGORIES = Arrays.asList(CoreAutofitPlugin.PD, CoreAutofitPlugin.KINETIC, CoreAutofitPlugin.MISSILE, CoreAutofitPlugin.HE, CoreAutofitPlugin.STRIKE);

    private boolean playerPaidToUnlock = false;

    public void updateCargoPrePlayerInteraction() {
        if (ownedByPlayer() && !playerPaidToUnlock) {
            setPlayerPaidToUnlock(true);
        }

        if (!playerPaidToUnlock) return;

        float seconds = Global.getSector().getClock().convertToSeconds(sinceLastCargoUpdate);
        addAndRemoveStockpiledResources(seconds, false, true, true); //This clears commodities for us, uses shouldHaveCommodity/getStockpileLimit
        sinceLastCargoUpdate = 0f;

        if (okToUpdateShipsAndWeapons()) {
            sinceSWUpdate = 0f;

            // read before the prune, writeReplace already emptied it if a save fell in between
            Set<String> lastStock = getStockedWeaponIds();
            pruneWeapons(0f); //clears current weapons to make space for new ones

            //if gamma core or no local ambassador
            if (getLocalAICoreId().equals(Commodities.GAMMA_CORE) || !AmbassadorPersonManager.hasAmbassador(market)) {
                //do a mixed selection
                List<FactionAPI> factions = getActiveFactionList(MIN_STANDING, Global.getSector().getPlayerFaction());
                int factAmt = factions.size();

                int weapons = 5
                        + Math.max(0, market.getSize() - 1 + factAmt)
                        + (Misc.isMilitary(market) ? 5 : 0)
                        + (getLocalAICoreId().equals(Commodities.ALPHA_CORE) ? 5 : 0);

                int fighters = 1
                        + Math.max(0, (market.getSize() - 1 + factAmt) / 2)
                        + (Misc.isMilitary(market) ? 2 : 0);

                addWeapons(weapons, weapons + 5, factions, lastStock);
                //addFighters(fighters, fighters + 5);

            } else if (AmbassadorPersonManager.hasAmbassador(market)) {

                //do a single faction selection
                FactionAPI faction = AmbassadorPersonManager.getAmbassador(market).getFaction();
                int weapons = 7
                        + Math.max(0, market.getSize() - 1)
                        + (Misc.isMilitary(market) ? 5 : 0)
                        + (getLocalAICoreId().equals(Commodities.ALPHA_CORE) ? 5 : 0);

                int fighters = 3
                        + Math.max(0, (market.getSize() - 1) / 2)
                        + (Misc.isMilitary(market) ? 2 : 0);

                if (faction.getRelationship(Global.getSector().getPlayerFaction().getId()) >= MIN_STANDING)
                    addWeapons(weapons, weapons + 2, Collections.singletonList(faction), lastStock);
                //addFighters(fighters, fighters + 2, faction.getId());
            }

            getCargo().getMothballedShips().clear();

            // whether rat's settlement cargo screen fires reportPlayerOpenedMarketAndCargoUpdated is unchecked, so stock here; the adder marks the update so the listener skips it
            if (RatSettlements.isSettlementMarket(market) && Setting.CONSUMABLE_ADD_TO_MARKETS.enabled())
                ConsumableItemMarketAdder.updateSubmarketCargo(submarket);
        }

        getCargo().sort();
    }

    // the rat settlement market is never player owned but counts as the player's here
    private boolean ownedByPlayer() {
        return market.isPlayerOwned() || RatSettlements.isSettlementMarket(market);
    }

    public boolean isParticipatesInEconomy() {
        return false;
    }

    public static List<FactionAPI> getActiveFactionList(float minimumStanding, FactionAPI toFaction) {
        List<FactionAPI> list = new ArrayList<>();
        List<FactionAPI> inactiveFactions = AmbassadorPersonManager.getListOfIncativeFactions();
        Set<String> blacklist = MiscIE.getCSVSetFromMemory(Ids.ORDER_LIST);

        for (FactionAPI faction : Global.getSector().getAllFactions()) {
            if (inactiveFactions.contains(faction)
                    || toFaction.getRelationship(faction.getId()) < minimumStanding
                    || faction == toFaction
                    || blacklist.contains(faction.getId())) {
                continue;
            }

            list.add(faction);
        }

        return list;
    }

    private String getLocalAICoreId() {
        String id = "none";

        if (market.hasIndustry(Ids.REQCENTER) && market.getIndustry(Ids.REQCENTER).getAICoreId() != null) {
            id = market.getIndustry(Ids.REQCENTER).getAICoreId();
        }

        return id;
    }

    public void init(SubmarketAPI submarket) {
        super.init(submarket);
        this.submarket.setFaction(Global.getSector().getFaction("reqSellStorageColour"));
    }

    private Set<String> getStockedWeaponIds() {
        Set<String> ids = new HashSet<>();
        for (CargoAPI.CargoItemQuantity<String> stack : getCargo().getWeapons()) ids.add(stack.getItem());

        return ids;
    }

    protected void addWeapons(int min, int max, List<FactionAPI> factions, Set<String> lastStock) {
        String playerFactionId = Global.getSector().getPlayerFaction().getId();
        WeightedRandomPicker<FactionAPI> factionPicker = new WeightedRandomPicker<>(itemGenRandom);
        Map<FactionAPI, List<List<WeaponSpecAPI>>> pools = new HashMap<>();

        for (FactionAPI faction : factions) {
            factionPicker.add(faction, faction.getRelationship(playerFactionId));
            pools.put(faction, getSellableWeaponsByTier(faction));
        }

        if (factionPicker.isEmpty()) return;

        String coreId = getLocalAICoreId();
        boolean betaCore = coreId.equals(Commodities.BETA_CORE);
        boolean rareBonus = betaCore || !ownedByPlayer();
        Map<String, Float> stored = coreId.equals(Commodities.ALPHA_CORE) ? getWeaponsInCargo() : null;
        Set<String> picked = new HashSet<>();

        int num = min + itemGenRandom.nextInt(max - min + 1);

        for (String category : CATEGORIES) {
            if (num > 0 && addWeapon(factionPicker, pools, category, picked, lastStock, stored, rareBonus, betaCore)) num--;
        }

        for (int i = 0; i < num; i++) {
            addWeapon(factionPicker, pools, null, picked, lastStock, stored, rareBonus, betaCore);
        }
    }

    private static List<List<WeaponSpecAPI>> getSellableWeaponsByTier(FactionAPI faction) {
        List<List<WeaponSpecAPI>> tiers = new ArrayList<>();
        for (int tier = 0; tier <= MAX_TIER; tier++) tiers.add(new ArrayList<>());

        for (String id : faction.getKnownWeapons()) {
            WeaponSpecAPI spec = Global.getSettings().getWeaponSpec(id);
            if (spec.getAIHints().contains(WeaponAPI.AIHints.SYSTEM) || spec.hasTag(Tags.WEAPON_NO_SELL)) continue;

            tiers.get(Math.max(0, Math.min(MAX_TIER, spec.getTier()))).add(spec);
        }

        return tiers;
    }

    private boolean addWeapon(WeightedRandomPicker<FactionAPI> factionPicker, Map<FactionAPI, List<List<WeaponSpecAPI>>> pools, String category,
                              Set<String> picked, Set<String> lastStock, Map<String, Float> stored, boolean rareBonus, boolean noTierZero) {

        FactionAPI faction = pickFaction(factionPicker, pools, category, noTierZero);
        if (faction == null) return false;

        float standing = faction.getRelationship(Global.getSector().getPlayerFaction().getId()) + (rareBonus ? RARE_STANDING_BONUS : 0f);
        List<List<WeaponSpecAPI>> pool = pools.get(faction);
        int rolledTier = rollTier(standing, noTierZero);

        for (boolean allowRepeat : new boolean[]{false, true}) {
            for (int tier : getTierFallbackOrder(rolledTier)) {
                if (noTierZero && tier == 0) continue;

                WeightedRandomPicker<WeaponSpecAPI> picker = new WeightedRandomPicker<>(itemGenRandom);
                for (WeaponSpecAPI spec : pool.get(tier)) {
                    if (!allowRepeat && picked.contains(spec.getWeaponId())) continue;
                    if (category != null && !category.equals(getCategory(spec))) continue;

                    picker.add(spec, getWeaponWeight(faction, spec, lastStock, stored));
                }

                WeaponSpecAPI spec = picker.pick();
                if (spec == null) continue;

                picked.add(spec.getWeaponId());
                addWeaponStack(spec, stored != null);
                return true;
            }
        }

        return false;
    }

    private FactionAPI pickFaction(WeightedRandomPicker<FactionAPI> factionPicker, Map<FactionAPI, List<List<WeaponSpecAPI>>> pools, String category, boolean noTierZero) {
        if (category == null) return factionPicker.pick();

        WeightedRandomPicker<FactionAPI> picker = new WeightedRandomPicker<>(itemGenRandom);
        for (int i = 0; i < factionPicker.getItems().size(); i++) {
            FactionAPI faction = factionPicker.getItems().get(i);
            if (hasCategory(pools.get(faction), category, noTierZero)) picker.add(faction, factionPicker.getWeight(i));
        }

        return picker.pick();
    }

    private static boolean hasCategory(List<List<WeaponSpecAPI>> pool, String category, boolean noTierZero) {
        for (int tier = noTierZero ? 1 : 0; tier <= MAX_TIER; tier++) {
            for (WeaponSpecAPI spec : pool.get(tier)) {
                if (category.equals(getCategory(spec))) return true;
            }
        }

        return false;
    }

    private static String getCategory(WeaponSpecAPI spec) {
        String cat = spec.getAutofitCategory();
        if (cat == null || spec.getSize() == WeaponAPI.WeaponSize.LARGE) return null;

        if (CoreAutofitPlugin.PD.equals(cat)) return CoreAutofitPlugin.PD;
        if (CoreAutofitPlugin.STRIKE.equals(cat)) return CoreAutofitPlugin.STRIKE;
        if (CoreAutofitPlugin.KINETIC.equals(cat)) return CoreAutofitPlugin.KINETIC;
        if (CoreAutofitPlugin.MISSILE.equals(cat) || CoreAutofitPlugin.ROCKET.equals(cat)) return CoreAutofitPlugin.MISSILE;
        if (CoreAutofitPlugin.HE.equals(cat) || CoreAutofitPlugin.ENERGY.equals(cat)) return CoreAutofitPlugin.HE;

        return null;
    }

    private int rollTier(float standing, boolean noTierZero) {
        float[] odds = getTierOdds(standing);
        WeightedRandomPicker<Integer> picker = new WeightedRandomPicker<>(itemGenRandom);
        for (int tier = noTierZero ? 1 : 0; tier <= MAX_TIER; tier++) picker.add(tier, odds[tier]);

        return picker.pick();
    }

    private static float[] getTierOdds(float standing) {
        if (standing <= ODDS_STANDING[0]) return TIER_ODDS[0];

        for (int i = 1; i < ODDS_STANDING.length; i++) {
            if (standing > ODDS_STANDING[i]) continue;

            float progress = (standing - ODDS_STANDING[i - 1]) / (ODDS_STANDING[i] - ODDS_STANDING[i - 1]);
            float[] odds = new float[MAX_TIER + 1];
            for (int tier = 0; tier <= MAX_TIER; tier++) odds[tier] = Misc.interpolate(TIER_ODDS[i - 1][tier], TIER_ODDS[i][tier], progress);

            return odds;
        }

        return TIER_ODDS[TIER_ODDS.length - 1];
    }

    private static List<Integer> getTierFallbackOrder(int tier) {
        List<Integer> order = new ArrayList<>();
        for (int t = tier; t >= 0; t--) order.add(t);
        for (int t = tier + 1; t <= MAX_TIER; t++) order.add(t);

        return order;
    }

    private static float getWeaponWeight(FactionAPI faction, WeaponSpecAPI spec, Set<String> lastStock, Map<String, Float> stored) {
        String id = spec.getWeaponId();
        float weight = 1f;

        if (faction.getWeaponSellFrequency().containsKey(id)) weight *= faction.getWeaponSellFrequency().get(id);
        if (lastStock.contains(id)) weight *= LAST_STOCK_WEIGHT;
        if (stored != null && stored.containsKey(id) && stored.get(id) >= ALPHA_STORED_LIMIT) weight *= ALPHA_STORED_WEIGHT;

        return weight;
    }

    private void addWeaponStack(WeaponSpecAPI spec, boolean hasAlpha) {
        int count = 2;
        switch (spec.getSize()) {
            case LARGE:
                count = hasAlpha ? 3 : 2;
                break;
            case MEDIUM:
                count = hasAlpha ? 6 : 4;
                break;
            case SMALL:
                count = hasAlpha ? 10 : 8;
                break;
        }

        count = count + itemGenRandom.nextInt(count + 1) - count / 2;
        getCargo().addWeapons(spec.getWeaponId(), count);
    }

    private Map<String, Float> getWeaponsInCargo() {
        Map<String, Float> weaponList = new HashMap<>();

        for (MarketAPI m : Global.getSector().getEconomy().getMarketsCopy()) {
            if (!m.hasSubmarket(Submarkets.SUBMARKET_STORAGE) || MiscIE.getStorageCargo(m).isEmpty()) continue;
            for (CargoAPI.CargoItemQuantity<String> w : MiscIE.getStorageCargo(m).getWeapons()) {
                addToStringMap(w.getItem(), w.getCount(), weaponList);
            }
        }

        return weaponList;
    }

    public static void addToStringMap(String s, int amt, Map<String, Float> map) {
        if (map.containsKey(s)) {
            map.put(s, map.get(s) + amt);
        } else {
            map.put(s, amt * 1f);
        }
    }

    protected void addFighters(int min, int max, int maxTier, WeightedRandomPicker<String> factionPicker) {
        int num = min + itemGenRandom.nextInt(max - min + 1);
        for (int i = 0; i < num; i++) {
            String factionId = factionPicker.pick();
            addFighters(1, 1, maxTier, factionId);
        }
    }

    protected void pruneWeapons(float keepFraction) {
        CargoAPI cargo = getCargo();
        for (CargoStackAPI stack : cargo.getStacksCopy()) {
            if (stack.isWeaponStack() || stack.isFighterWingStack()) {
                float qty = stack.getSize();
                if (qty <= 1) {
                    if (itemGenRandom.nextFloat() > keepFraction) {
                        cargo.removeItems(stack.getType(), stack.getData(), 1);
                    }
                } else {
                    cargo.removeItems(stack.getType(), stack.getData(), Math.round(qty * (1f - keepFraction)));
                }
            }
        }
    }

    protected Object writeReplace() {
        if (okToUpdateShipsAndWeapons()) {
            pruneWeapons(0f);
            getCargo().getMothballedShips().clear();
        }
        return this;
    }

    public boolean shouldHaveCommodity(CommodityOnMarketAPI com) {
        return false; //prohibit commodity spawning
    }

    @Override
    public int getStockpileLimit(CommodityOnMarketAPI com) {
        return 0; //Make extra sure everything gets cleared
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
        return action == TransferAction.PLAYER_SELL;
    }

    @Override
    public String getIllegalTransferText(CargoStackAPI stack, TransferAction action) {
        return "You can not sell anything here.";
    }

    @Override
    public boolean isTooltipExpandable() { // TODO: 18/06/2020 tooltip expand stuff
        return super.isTooltipExpandable();
    }

    @Override
    protected void createTooltipAfterDescription(TooltipMakerAPI tooltip, boolean expanded) {
        super.createTooltipAfterDescription(tooltip, expanded);

        if (!playerPaidToUnlock) {
            tooltip.addPara("Requires a one-time access fee of %s. Unlike normal markets, it will have large and rare weapons for sale if your standing is good enough.", 10f, Misc.getHighlightColor(),
                    "" + Misc.getDGSCredits(getUnlockCost() * 1f));
            return;
        }

        if (market.hasIndustry(Ids.REQCENTER)) {
            ((RequisitionCenter) market.getIndustry(Ids.REQCENTER)).publicAddAfterDescriptionSection(tooltip, Industry.IndustryTooltipMode.NORMAL);
        }
    }

    @Override
    public float getTariff() {
        return ownedByPlayer() ? 0.40f : 0.60f;
    }

    //unlock shit

    public void setPlayerPaidToUnlock(boolean playerPaidToUnlock) {
        this.playerPaidToUnlock = playerPaidToUnlock;
    }

    public OnClickAction getOnClickAction(CoreUIAPI ui) {
        if (playerPaidToUnlock) return OnClickAction.OPEN_SUBMARKET;
        return OnClickAction.SHOW_TEXT_DIALOG;
    }

    private int getUnlockCost() {
        return 35000;
    }

    private boolean canPlayerAffordUnlock() {
        return BillingHelper.canAfford(getUnlockCost());
    }

    public String getDialogText(CoreUIAPI ui) {
        if (canPlayerAffordUnlock()) {
            return "Gaining access to the Requisitions Center requires a one-time fee of " + getUnlockCost() + " credits.";
        } else {
            return "Gaining access to Requisitions Center requires a one-time fee of " + getUnlockCost() + " credits, which you can't afford.";
        }
    }

    public Highlights getDialogTextHighlights(CoreUIAPI ui) {
        Highlights h = new Highlights();
        h.setText("" + getUnlockCost());
        if (canPlayerAffordUnlock()) {
            h.setColors(Misc.getHighlightColor());
        } else {
            h.setColors(Misc.getNegativeHighlightColor());
        }
        return h;
    }

    public DialogOption[] getDialogOptions(CoreUIAPI ui) {
        if (canPlayerAffordUnlock()) {
            return new DialogOption[]{
                    new DialogOption("Pay", new Script() {
                        public void run() {
                            BillingHelper.chargeNow(getUnlockCost());
                            playerPaidToUnlock = true;
                        }
                    }),
                    new DialogOption("Never mind", null)
            };
        } else {
            return new DialogOption[]{
                    new DialogOption("Never mind", null)
            };
        }
    }
}