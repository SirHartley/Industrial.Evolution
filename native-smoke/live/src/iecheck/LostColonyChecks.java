package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.impl.campaign.econ.RecentUnrest;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.intel.deciv.DecivTracker;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.changeling.industry.SubIndustryData;
import indevo.industries.changeling.industry.population.Governments;

import java.util.ArrayList;
import java.util.List;

// a colony founded on a planet that lost a governed one has to match a colony founded after a plain one
public final class LostColonyChecks {
    private static final String[] NAMES = {"stability", "hazard", "income mult", "upkeep mult", "accessibility", "max size", "max industries", "growth modifiers", "light patrols", "ground defenses"};

    private LostColonyChecks() {
    }

    private static float[] values(MarketAPI market) {
        for (int i = 0; i < 5; i++) Global.getSector().getEconomy().tripleStep();
        market.advance(0f);
        market.reapplyConditions();
        market.reapplyIndustries();
        return new float[]{market.getStability().getModifiedValue(), market.getHazardValue(), market.getIncomeMult().getModifiedValue(), market.getUpkeepMult().getModifiedValue(),
                market.getAccessibilityMod().computeEffective(0f), Misc.getMaxMarketSize(market), Misc.getMaxIndustries(market), market.getImmigrationModifiers().size(),
                market.getStats().getDynamic().getMod(Stats.PATROL_NUM_LIGHT_MOD).computeEffective(0f), market.getStats().getDynamic().getMod(Stats.GROUND_DEFENSES_MOD).computeEffective(0f)};
    }

    private static String stability(MarketAPI market) {
        StringBuilder text = new StringBuilder();
        for (MutableStat.StatMod mod : market.getStability().getFlatMods().values()) text.append(mod.getDesc()).append(' ').append(mod.getValue()).append(", ");
        return text.toString();
    }

    private static float[] found(PlanetAPI planet) {
        return values(Colony.make(planet, 3));
    }

    private static void abandon(PlanetAPI planet) {
        DecivTracker.removeColony(planet.getMarket(), false);
    }

    private static void compare(Ctx c, float[] got, float[] want, String what) {
        for (int i = 0; i < NAMES.length; i++) c.near(got[i], want[i], 0.011f, NAMES[i] + " after " + what);
    }

    private static PlanetAPI planet(Ctx c) {
        return (PlanetAPI) c.get("lost_planet");
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            PlanetAPI planet = Colony.planets(1).get(0);
            c.put("lost_planet", planet);
            found(planet);
            abandon(planet);
            float[] plain = found(planet);
            abandon(planet);
            compare(c, found(planet), plain, "a plain colony");

            for (SubIndustryData data : Governments.LIST) {
                if (Governments.BASE_ID.equals(data.id)) continue;
                ColonyChecks.government(planet.getMarket(), data.id);
                float[] governed = values(planet.getMarket());
                boolean differs = false;
                for (int i = 0; i < NAMES.length; i++) differs |= Math.abs(governed[i] - plain[i]) > 0.011f;
                c.expect(differs, data.name + " changes the colony");
                abandon(planet);
                compare(c, found(planet), plain, "an abandoned " + data.name);
                c.note("stability after " + data.name + ": " + stability(planet.getMarket()));
            }
        });
        // the player's report: forge world, abandon, found again, wait over a month end
        steps.add(c -> {
            PlanetAPI planet = planet(c);
            ColonyChecks.government(planet.getMarket(), "warhammer");
            c.days(9f);
        });
        steps.add(c -> {
            PlanetAPI planet = planet(c);
            abandon(planet);
            Colony.make(planet, 3);
            c.days(35f);
        });
        steps.add(c -> {
            PlanetAPI planet = planet(c);
            RecentUnrest unrest = RecentUnrest.get(planet.getMarket(), false);
            c.expect(unrest == null || unrest.getPenalty() == 0, "no unrest a month after an abandoned forge world (" + (unrest == null ? 0 : unrest.getPenalty()) + ")");
            c.expect(!stability(planet.getMarket()).contains("Construction material"), "no construction material line in the stability a month later (" + stability(planet.getMarket()) + ")");
            ColonyChecks.government(planet.getMarket(), "base_population_and_infrastructure");
            ColonyChecks.government(planet.getMarket(), "helldivers");
            c.days(1f);
        });
        // last, a listener left by managed democracy crashes the game on the next day
        steps.add(c -> {
            abandon(planet(c));
            c.days(3f);
        });
        steps.add(c -> c.expect(true, "3 days pass after an abandoned managed democracy"));
        return steps;
    }
}
