package indevo.industries.changeling.industry.population;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.BaseIndustryOptionProvider;
import com.fs.starfarer.api.campaign.listeners.ColonyPlayerHostileActListener;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.PlayerFleetPersonnelTracker;
import com.fs.starfarer.api.impl.campaign.ids.*;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.MarketCMD;
import com.fs.starfarer.api.impl.campaign.submarkets.LocalResourcesSubmarketPlugin;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.industries.changeling.hullmods.Hellpods;
import indevo.industries.changeling.conditions.GovernmentCondition;
import indevo.industries.changeling.industry.SubIndustry;
import indevo.industries.changeling.industry.SubIndustryData;
import indevo.utils.helper.MiscIE;
import indevo.utils.helper.StringHelper;
import indevo.utils.timers.NewDayListener;
import org.lazywizard.lazylib.MathUtils;

import java.util.*;

import static com.fs.starfarer.api.impl.campaign.intel.bases.LuddicPathBaseManager.AI_CORE_ADMIN_INTEREST;

public class HelldiversSubIndustry extends SubIndustry implements EconomyTickListener, ColonyPlayerHostileActListener, NewDayListener {

    /*
Managed Democracy
•	x-50% positive income
•	xNo luddic cells
.   no luddic subpop
•	xStability can’t fall below 3 or go above 7
•	xLocked at size 5
•	xMilitary industries -upkeep
•   xMarines stored here passively gather experience

reduce income penalty by 10% for 365d for every successful raid or invasion
refit cruisers left in storage here with a "hellpods" hullmod that increases raid effectiveness and doubles casualties if possible (done)
increase marine stockpile limit and rate (+ 50% * market size)
s3: +1 small patrol, s4: +1 med patrol, s5: +1 large patrol
*/

    public static final int MAX_STAB = 7;
    public static final int MIN_STAB = 3;
    public static final float INCOME_RED = 50f;
    public static final int MAX_MARKET_SIZE = 5;
    public static final float HELLDIVERS_UPKEEP_RED = 0.7f;
    public static final float MAX_MARINES_AMT = 500f;
    public static final float MARINES_GAIN_EXP = 3f;
    public static final float MARINE_STOCKPILE_BONUS = 1.5f;
    public static final int DAYS_TO_HELLPOD_REFIT = 62;
    private Map<String, Integer> daysToApplicationForFleetMember = new LinkedHashMap<>();
    private Map<String, RaidMod> raidMods = new LinkedHashMap<>();

    public static class RaidMod {
        public int daysRemaining;
        public String source;
        public float mod;

        public RaidMod(int daysRemaining, String source, float mod) {
            this.daysRemaining = daysRemaining;
            this.source = source;
            this.mod = mod;
        }

        public void setDaysRemaining(int daysRemaining) {
            this.daysRemaining = daysRemaining;
        }

        public int getDaysRemaining() {
            return daysRemaining;
        }

        public boolean isExpired(){
            return daysRemaining <= 0;
        }

        public String getSource() {
            return source;
        }

        public float getMod() {
            return mod;
        }
    }

    public static class HelldiversTooltipAdder extends BaseIndustryOptionProvider {

        public static void register() {
            ListenerManagerAPI manager = Global.getSector().getListenerManager();
            if (!manager.hasListenerOfClass(HelldiversTooltipAdder.class))
                manager.addListener(new HelldiversTooltipAdder(), true);
        }

        @Override
        public boolean isUnsuitable(Industry ind, boolean allowUnderConstruction) {
            return !isSuitable(ind);
        }

        public boolean isSuitable(Industry ind) {
            boolean isTarget = GovernmentCondition.getGovernment(ind.getMarket()) instanceof HelldiversSubIndustry;
            return !Setting.GOVERNMENT_LARP_MODE.enabled() && isTarget && !Industries.POPULATION.equals(ind.getId());
        }

        @Override
        public void addToIndustryTooltip(Industry ind, Industry.IndustryTooltipMode mode, TooltipMakerAPI tooltip, float width, boolean expanded) {
            if (isUnsuitable(ind, true)) return;
            float opad = 10f;

            tooltip.addSectionHeading("Governance Effects: Managed Democracy", Alignment.MID, opad);

            if (MiscIE.isMilitary(ind)) {
                tooltip.addPara("Military buildings: %s decreased by %s", opad, Misc.getTextColor(), Misc.getPositiveHighlightColor(), "upkeep", StringHelper.getAbsPercentString(HELLDIVERS_UPKEEP_RED, true));
            } else {
                tooltip.addPara("No effect on this building.", opad);
            }
        }
    }

    @Override
    public void reportEconomyTick(int iterIndex) {
        if (!market.isPlayerOwned()) return;

        PlayerFleetPersonnelTracker.PersonnelAtEntity e = PlayerFleetPersonnelTracker.getInstance().getDroppedOffAt(Commodities.MARINES, market.getPrimaryEntity(), Misc.getStorage(market).getSubmarket(), true);

        if (e != null) {
            SubmarketPlugin cargo = Misc.getStorage(market);

            float num = e.data.num;
            if (num == 0f && cargo.getCargo().getMarines() > 0) {
                e.data.add(cargo.getCargo().getMarines());
                num = e.data.num;
            }

            float addition = calculateExperienceBonus(Math.round(num));;
            e.data.addXP(addition);
        }
    }

    public static float calculateExperienceBonus(int numMarines) {
        // Maximum bonus percentage when there are 500 or fewer marines

        if (false){
            float maxBonusPercentagePerTick = MARINES_GAIN_EXP;

            if (numMarines <= MAX_MARINES_AMT) {
                return maxBonusPercentagePerTick;
            } else {
                float relativeNumMarines = MAX_MARINES_AMT / numMarines;
                float bonusPercentage = maxBonusPercentagePerTick * relativeNumMarines;
                return Math.min(bonusPercentage, maxBonusPercentagePerTick);
            }
        }

        return MARINES_GAIN_EXP;
    }

    @Override
    public void reportEconomyMonthEnd() {

    }

    public void addMemberToHellpodApplicationListIfNeeded(FleetMemberAPI member){
        if (daysToApplicationForFleetMember.containsKey(member.getId()) || member.getVariant().hasHullMod(Hellpods.HULLMOD_ID) || member.getVariant().getHullSize() != ShipAPI.HullSize.DESTROYER) return;
        daysToApplicationForFleetMember.put(member.getId(), DAYS_TO_HELLPOD_REFIT);
    }

    @Override
    public void onNewDay() {
        MiscIE.getStorageCargo(market).initMothballedShips(market.getFactionId());
        List<FleetMemberAPI> membersInStorage = MiscIE.getStorageCargo(market).getMothballedShips().getMembersListCopy();
        List<String> expired = new ArrayList<>();

        //iterate members and add hellpods if needed
        for (Map.Entry<String, Integer> entry : daysToApplicationForFleetMember.entrySet()) {
            int daysLeft = entry.getValue() -1;
            entry.setValue(daysLeft);

            if (daysLeft < 1) {
                for (FleetMemberAPI m : membersInStorage) if (m.getId().equals(entry.getKey())) {
                    m.getVariant().addPermaMod(Hellpods.HULLMOD_ID);
                    break;
                }

                expired.add(entry.getKey());
            }
        }

        //add new members
        for (FleetMemberAPI m : membersInStorage) addMemberToHellpodApplicationListIfNeeded(m);

        //remove expired
        for (String s : expired) daysToApplicationForFleetMember.remove(s);

        //raid mods
        for (Iterator<Map.Entry<String, RaidMod>> it = raidMods.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, RaidMod> e = it.next();
            e.getValue().setDaysRemaining(e.getValue().getDaysRemaining() - 1);

            if (e.getValue().isExpired()) {
                market.getIncomeMult().unmodify(e.getKey());
                it.remove();
            }
        }
    }

    @Override
    public boolean hasOngoing() {
        return true;
    }

    @Override
    public void addOngoing(TooltipMakerAPI tooltip, float width, boolean expanded) {
        float opad = 10f;
        int size = market.getSize();

        int small = size > 4 ? 2 : 1;
        int med = size > 3 ? 1 : 0;
        int large = size > 4 ? 1 : 0;

        FactionAPI faction = market.getFaction();
        StringBuilder patrols = new StringBuilder("Extra patrols: %s " + faction.getFleetTypeName(FleetTypes.PATROL_SMALL) + (small > 1 ? "s" : ""));
        List<String> counts = new ArrayList<>(List.of("" + small));
        if (med > 0) {
            patrols.append(", %s ").append(faction.getFleetTypeName(FleetTypes.PATROL_MEDIUM));
            counts.add("" + med);
        }
        if (large > 0) {
            patrols.append(", %s ").append(faction.getFleetTypeName(FleetTypes.PATROL_LARGE));
            counts.add("" + large);
        }
        if (hasPatrolBase()) tooltip.addPara(patrols.toString(), opad, Misc.getHighlightColor(), counts.toArray(new String[0]));
        else tooltip.addPara("Extra patrols need a Patrol HQ or better", Misc.getGrayColor(), opad);

        Map<FleetMemberAPI, Integer> validMembersWithRefitTime = new LinkedHashMap<>();
        CargoAPI storage = MiscIE.getStorageCargo(market);
        if (storage != null) {
            storage.initMothballedShips(market.getFactionId());
            for (FleetMemberAPI m : storage.getMothballedShips().getMembersListCopy()) {
                if (daysToApplicationForFleetMember.containsKey(m.getId())) validMembersWithRefitTime.put(m, daysToApplicationForFleetMember.get(m.getId()));
            }
        }

        // the F1 form with the table is taller than a 900 px screen
        if (expanded) {
            int n = validMembersWithRefitTime.size();
            if (n > 0) tooltip.addPara("Hellpod installation progress: %s", opad, Misc.getHighlightColor(), n + (n == 1 ? " ship" : " ships"));
            return;
        }

        tooltip.addPara("Hellpod installation progress", opad);
        tooltip.beginTable(faction, 20f, "Ship", 270f, "Days remaining", 120f);

        int i = 0;
        int max = 10;

        for (Map.Entry<FleetMemberAPI, Integer > e : validMembersWithRefitTime.entrySet()) {
            tooltip.addRow(e.getKey().getHullSpec().getNameWithDesignationWithDashClass(), e.getValue() +" "+ StringHelper.getDayOrDays(e.getValue()));
            i++;
            if (i == max) break;
        }

        tooltip.addTable("Add Destroyers to storage to have them refit.", validMembersWithRefitTime.size() - 10, 6f);
    }

    // only the patrol spawning buildings read the PATROL_NUM mods this government sets
    private boolean hasPatrolBase() {
        for (Industry ind : market.getIndustries()) if (ind.isFunctional() && MiscIE.isMilitary(ind)) return true;
        return false;
    }

    //repeat raids in 3 months don't do anything
    //give minor bonus for tac bombs
    //more for sat bombing
    //raiding to disrupt should give more than raiding for valuables

    public void reportPrivateerBaseRaidFinished(StarSystemAPI system, boolean success) {
        String id = system.getId() + "_getPrivateerSamples";
        raidMods.put(id, new RaidMod(31*2, "Raid (Privateers)", success ? 10f : 5f));
    }

    @Override
    public void reportRaidForValuablesFinishedBeforeCargoShown(InteractionDialogAPI dialog, MarketAPI market, MarketCMD.TempData actionData, CargoAPI cargo) {
        String id = market.getId() + "_getSamples";
        raidMods.put(id, new RaidMod(31*3, "Raid (Valuables)", 10f));
    }

    @Override
    public void reportRaidToDisruptFinished(InteractionDialogAPI dialog, MarketAPI market, MarketCMD.TempData actionData, Industry industry) {
        String id = market.getId() + "_clearOutposts";
        raidMods.put(id, new RaidMod(31*3, "Raid (Disrupt)", 15f));
    }

    @Override
    public void reportTacticalBombardmentFinished(InteractionDialogAPI dialog, MarketAPI market, MarketCMD.TempData actionData) {
        String id = market.getId() + "_^>vvv";
        raidMods.put(id, new RaidMod(31*6, "Tactical Bombardment", 10f));
    }

    @Override
    public void reportSaturationBombardmentFinished(InteractionDialogAPI dialog, MarketAPI market, MarketCMD.TempData actionData) {
        String id = market.getId() + "_>v^^<vv";
        raidMods.put(id, new RaidMod(31*12, "Saturation Bombardment", 25f));
    }

    public void reportNexerelinInvasionSuccess(MarketAPI market) {
        String id = market.getId() + "_nexInvasion";
        raidMods.put(id, new RaidMod(31*12, "Successful Invasion", 20f));
    }

    public HelldiversSubIndustry(SubIndustryData data) {
        super(data);
    }

    @Override
    public void apply() {
        HelldiversTooltipAdder.register();
        if (!Global.getSector().getListenerManager().hasListener(this)) Global.getSector().getListenerManager().addListener(this);
        correctStability();

        String modID = modId();

        int size = market.getSize();
        market.getStats().getDynamic().getMod(Stats.PATROL_NUM_LIGHT_MOD).modifyFlat(modID, market.getSize() > 4 ? 2 : 1);
        if (size > 3) market.getStats().getDynamic().getMod(Stats.PATROL_NUM_MEDIUM_MOD).modifyFlat(modID, 1);
        if (size > 4) market.getStats().getDynamic().getMod(Stats.PATROL_NUM_HEAVY_MOD).modifyFlat(modID, 1);


        market.getIncomeMult().modifyPercent(modId(), -INCOME_RED, getName());

        for (Map.Entry<String, RaidMod> raidModEntry : raidMods.entrySet()){
            if (raidModEntry.getValue().isExpired()) continue;
            RaidMod mod = raidModEntry.getValue();
            market.getIncomeMult().modifyPercent(raidModEntry.getKey(), mod.getMod(), mod.getSource() + " ("+ mod.getDaysRemaining() + " " + StringHelper.getDayOrDays(mod.getDaysRemaining()) + ")");
        }

        if (Misc.getMaxMarketSize(market) > MAX_MARKET_SIZE){
            int maxSize = Misc.getMaxMarketSize(market);
            int mod = MAX_MARKET_SIZE - maxSize;
            market.getStats().getDynamic().getMod(Stats.MAX_MARKET_SIZE).modifyFlat(getId(), mod, getName());
        }

        if (market.isPlayerOwned()) {
            SubmarketPlugin sub = Misc.getLocalResources(market);

            if (sub instanceof LocalResourcesSubmarketPlugin) {
                LocalResourcesSubmarketPlugin lr = (LocalResourcesSubmarketPlugin) sub;

                if(market.getCommodityData(Commodities.MARINES).getAvailable() > 0){
                    lr.getStockpilingBonus(Commodities.MARINES).modifyFlat(getId() + "_MARINES", size * MARINE_STOCKPILE_BONUS);
                }
            }
        }
    }

    @Override
    public void applyToOther(Industry ind) {
        if (MiscIE.isMilitary(ind)) ind.getUpkeep().modifyMult(getId(), HELLDIVERS_UPKEEP_RED, getName());
    }

    @Override
    public void unapplyFromOther(Industry ind) {
        ind.getUpkeep().unmodify(getId());
    }

    @Override
    public boolean isAvailableToBuild() {
        return Global.getSettings().isDevMode() ||
                (super.isAvailableToBuild()
                        && market.getSize() <= MAX_MARKET_SIZE
                        && market.getPrimaryEntity() instanceof PlanetAPI);
    }

    @Override
    public String getUnavailableReason() {
        if (market.getSize() > MAX_MARKET_SIZE) return "This planet is too populated";
        if (!(market.getPrimaryEntity() instanceof PlanetAPI)) return "Unavailable on stations";
        return super.getUnavailableReason();
    }

    @Override
    public void unapply() {
        super.unapply();
        String id = modId();
        market.getStability().unmodify(id);
        market.getIncomeMult().unmodify(id);

        market.getStats().getDynamic().getMod(Stats.PATROL_NUM_LIGHT_MOD).unmodifyFlat(id);
        market.getStats().getDynamic().getMod(Stats.PATROL_NUM_MEDIUM_MOD).unmodifyFlat(id);
        market.getStats().getDynamic().getMod(Stats.PATROL_NUM_HEAVY_MOD).unmodifyFlat(id);
        market.getStats().getDynamic().getMod(Stats.MAX_MARKET_SIZE).unmodify(getId());

        Global.getSector().getListenerManager().removeListener(this);

        SubmarketPlugin sub = Misc.getLocalResources(market);
        if (sub instanceof LocalResourcesSubmarketPlugin) {
            LocalResourcesSubmarketPlugin lr = (LocalResourcesSubmarketPlugin) sub;
            lr.getStockpilingBonus(Commodities.MARINES).unmodify(getId() + "_MARINES");
        }

        for (Map.Entry<String, RaidMod> raidModEntry : raidMods.entrySet()) {
            market.getIncomeMult().unmodify(raidModEntry.getKey());
        }
    }

    public void correctStability() {
        int current = market.getStability().getModifiedInt();
        int absDiff = Math.abs(MathUtils.clamp(current, MIN_STAB, MAX_STAB) - current);
        int mod = current > MAX_STAB ? absDiff * -1 : current < MIN_STAB ? absDiff : 0;
        market.getStability().modifyFlat(modId(), mod, "Base value");
    }

    //negate pather interest
    @Override
    public float getPatherInterest(Industry industry) {
        return -getLuddicPathMarketInterest(industry.getMarket());
    }

    public static float getLuddicPathMarketInterest(MarketAPI market) {
        if (market.getFactionId().equals(Factions.LUDDIC_PATH)) return 0f;
        float total = 0f;

        String aiCoreId = market.getAdmin().getAICoreId();
        if (aiCoreId != null) {
            total += AI_CORE_ADMIN_INTEREST;
        }

        for (Industry ind : market.getIndustries()) {
            // Wisp: Fixes an infinite loop with TASC, which _also_ calls getPatherInterest on industries.
            // <https://fractalsoftworks.com/forum/index.php?topic=18011.msg416817#msg416817>
            if (ind.getId().equals(Industries.POPULATION) || ind.getId().equals("BOGGLED_CHAMELEON")) continue;
            total += ind.getPatherInterest();
        }

        if (total > 0) {
            total += new Random(market.getName().hashCode()).nextFloat() * 0.1f;
        }

        if (market.getFactionId().equals(Factions.LUDDIC_CHURCH)) {
            total *= 0.1f;
        }

        return total;
    }
}