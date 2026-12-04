package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.impl.campaign.econ.impl.BaseIndustry;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import indevo.ids.Ids;
import indevo.industries.worldwonder.industry.WorldWonder;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// mirrors vok 5.0.6 ResearchInfoUI.createOnHoverTooltipForReward and CurrentResearchShowcase on a market without a primary entity
public final class AotdPreviewChecks {
    private static final String PREVIEW_ID = "to_delete";
    private static final String[] VANILLA = {
            Industries.COMMERCE, Industries.MINING, Industries.REFINING, Industries.TECHMINING, Industries.FARMING,
            Industries.LIGHTINDUSTRY, Industries.HEAVYINDUSTRY, Industries.ORBITALWORKS, Industries.FUELPROD,
            Industries.PATROLHQ, Industries.MILITARYBASE, Industries.HIGHCOMMAND, Industries.WAYSTATION,
            Industries.GROUNDDEFENSES, Industries.ORBITALSTATION
    };

    private AotdPreviewChecks() {
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            Colony.pair(c, 6);
            c.days(1f);
        });
        steps.add(c -> {
            int wonders = systemsWithTag(WorldWonder.TAG_SYSTEM_HAS_WONDER);
            int artillery = systemsWithTag(Ids.TAG_SYSTEM_HAS_ARTILLERY);
            int relays = relayEntities();

            Set<String> ids = rewardIds();
            c.expect(ids.size() >= 40, "reads the ie research rewards (" + ids.size() + ")");
            for (String id : VANILLA) ids.add(id);

            for (String id : ids) {
                c.expect(rewardHover(c, id), "reward hover on a preview market without a planet: " + id);
                c.expect(researchShowcase(c, id), "current research tooltip on a preview market without a planet: " + id);
            }

            c.expect(systemsWithTag(WorldWonder.TAG_SYSTEM_HAS_WONDER) == wonders, "previews tag no star system with a wonder");
            c.expect(systemsWithTag(Ids.TAG_SYSTEM_HAS_ARTILLERY) == artillery, "previews tag no star system with artillery");
            c.expect(relayEntities() == relays, "previews spawn no interstellar relay entity");
        });
        return steps;
    }

    private static Set<String> rewardIds() throws Exception {
        Set<String> ids = new LinkedHashSet<>();
        JSONArray rows = Global.getSettings().loadCSV("data/campaign/aotd_tech_options.csv", "IndEvo");
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            for (String reward : row.optString("rewards", "").split("\\s+")) {
                if (reward.endsWith(":industry")) ids.add(reward.substring(0, reward.indexOf(':')));
            }
        }
        return ids;
    }

    private static boolean rewardHover(Ctx c, String id) {
        MarketAPI market = previewMarket();
        try {
            market.addIndustry(Industries.POPULATION);
            market.addIndustry(Industries.SPACEPORT);
            market.getStability().modifyFlat("test", 1000f, "test");
            market.getIncomeMult().modifyFlat("test", 1f, "test");
            market.reapplyConditions();
            market.reapplyIndustries();
            Industry ind = market.instantiateIndustry(id);
            market.reapplyConditions();
            market.reapplyIndustries();
            ind.reapply();

            ind.getBuildCost();
            ind.getBuildTime();
            ind.getCurrentName();
            ind.getCurrentImage();
            if (!ind.isAvailableToBuild()) ind.getUnavailableReason();
            ind.showWhenUnavailable();

            ind.createTooltip(Industry.IndustryTooltipMode.ADD_INDUSTRY, tooltip(), false);
            ind.createTooltip(Industry.IndustryTooltipMode.ADD_INDUSTRY, tooltip(), true);
            market.removeIndustry(id, MarketAPI.MarketInteractionMode.REMOTE, false);
            return true;
        } catch (Throwable t) {
            report(c, "reward hover " + id, t);
            return false;
        } finally {
            clearListeners();
        }
    }

    private static boolean researchShowcase(Ctx c, String id) {
        MarketAPI market = previewMarket();
        try {
            market.addIndustry(Industries.POPULATION);
            market.addIndustry(id);
            market.reapplyConditions();
            Industry ind = market.getIndustry(id);
            ind.createTooltip(Industry.IndustryTooltipMode.NORMAL, tooltip(), true);
            market.reapplyIndustries();
            market.reapplyConditions();
            ind.createTooltip(Industry.IndustryTooltipMode.NORMAL, tooltip(), true);
            market.removeIndustry(id, MarketAPI.MarketInteractionMode.REMOTE, false);
            return true;
        } catch (Throwable t) {
            report(c, "current research " + id, t);
            return false;
        } finally {
            clearListeners();
        }
    }

    // AoTDPreviewMarket.createMarket without the aotd only conditions and the vok dummy industry
    private static MarketAPI previewMarket() {
        MarketAPI market = Global.getFactory().createMarket(PREVIEW_ID, "TEst", 6);
        market.addCondition("farmland_adequate");
        market.addCondition("ore_moderate");
        market.addCondition("rare_ore_moderate");
        market.addCondition("organics_common");
        market.addCondition("volatiles_diffuse");
        market.setFactionId(Global.getSector().getPlayerFaction().getId());
        market.reapplyConditions();
        market.setFreePort(true);
        market.getConditions().forEach(x -> x.setSurveyed(true));
        market.setUseStockpilesForShortages(true);
        return market;
    }

    private static TooltipMakerAPI tooltip() {
        return Global.getSettings().createCustom(500f, 500f, null).createUIElement(500f, 500f, false);
    }

    private static void report(Ctx c, String what, Throwable t) {
        StringBuilder frames = new StringBuilder();
        int n = 0;
        for (StackTraceElement e : t.getStackTrace()) {
            if (!e.getClassName().startsWith("indevo.") && n > 0) continue;
            frames.append(" at ").append(e);
            if (++n >= 3) break;
        }
        c.note(what + ": " + t + frames);
    }

    // vok AoTDVokModPlugin.clearListenersFromTemporaryMarket
    private static void clearListeners() {
        for (BaseIndustry ind : new ArrayList<>(Global.getSector().getListenerManager().getListeners(BaseIndustry.class))) {
            if (ind.getMarket() != null && PREVIEW_ID.equals(ind.getMarket().getId())) Global.getSector().getListenerManager().removeListener(ind);
        }
    }


    private static int systemsWithTag(String tag) {
        int n = 0;
        for (StarSystemAPI system : Global.getSector().getStarSystems()) if (system.hasTag(tag)) n++;
        return n;
    }

    private static int relayEntities() {
        int n = 0;
        for (StarSystemAPI system : Global.getSector().getStarSystems()) {
            for (SectorEntityToken ignored : system.getCustomEntitiesWithTag(Ids.INTARRAY_ENTITY_TAG)) n++;
        }
        return n;
    }
}
