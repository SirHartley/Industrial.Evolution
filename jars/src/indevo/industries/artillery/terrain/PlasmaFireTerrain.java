package indevo.industries.artillery.terrain;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.terrain.BaseTerrain;
import com.fs.starfarer.api.impl.campaign.terrain.CRLossPerSecondBuff;
import com.fs.starfarer.api.impl.campaign.terrain.PeakPerformanceBuff;
import com.fs.starfarer.api.loading.Description;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.industries.artillery.projectiles.PlasmaVolleyEntity;
import org.lwjgl.util.vector.Vector2f;

import java.awt.*;
import java.util.EnumSet;

// burning area of one campaign plasma volley; the volley spawns, draws and expires it, the burn runs here as the terrain effect
public class PlasmaFireTerrain extends BaseTerrain {

    public static final String TERRAIN_ID = "IndEvo_plasma_fire";
    public static final String NAME = "Plasma Fire";
    // a full strength star corona: peak time halved, cr degradation x1.5, both times solar shielding
    public static final float PEAK_TIME_LOST = 0.5f, CR_DEGRADATION_ADD = 0.5f;
    public static final float BUFF_DAYS = 0.1f;
    // positional loop at the nearest fire edge while the player fleet edge is this close
    public static final String FAR_LOOP_ID = "IndEvo_plasma_far_loop";
    public static final float FAR_SOUND_RANGE = 300f;
    private static final Color NAME_COLOR = new Color(255, 150, 60);

    public PlasmaVolleyEntity volley;
    public float range;

    public static class Params {
        public PlasmaVolleyEntity volley;
        public float range;

        public Params(PlasmaVolleyEntity volley, float range) {
            this.volley = volley;
            this.range = range;
        }
    }

    public static PlasmaFireTerrain getFireFor(CampaignFleetAPI fleet) {
        if (fleet == null || fleet.getContainingLocation() == null) return null;
        for (CampaignTerrainAPI t : fleet.getContainingLocation().getTerrainCopy()) {
            if (t.getPlugin() instanceof PlasmaFireTerrain fire && fire.containsEntity(fleet)) return fire;
        }
        return null;
    }

    @Override
    public void init(String terrainId, SectorEntityToken entity, Object param) {
        super.init(terrainId, entity, param);
        if (param instanceof Params p) {
            volley = p.volley;
            range = p.range;
        }
        name = NAME;
    }

    @Override
    public void advance(float amount) {
        if (volley == null || volley.isGone()) {
            Misc.fadeAndExpire(entity, 0f);
            return;
        }
        super.advance(amount);
        playFarLoop();
    }

    private void playFarLoop() {
        CampaignFleetAPI player = Global.getSector().getPlayerFleet();
        if (player == null || volley.field == null || !entity.isInCurrentLocation()) return;
        if (!containsPoint(player.getLocation(), player.getRadius() + FAR_SOUND_RANGE)) return;
        Vector2f at = volley.field.nearestFirePoint(player.getLocation());
        if (at != null) Global.getSoundPlayer().playLoop(FAR_LOOP_ID, entity, 1f, 1f, at, Misc.ZERO);
    }

    // fleet centre only, as the burn always tested; the base pads by the fleet radius
    @Override
    public boolean containsEntity(SectorEntityToken other) {
        return containsPoint(other.getLocation(), 0f) && !isPreventedFromAffecting(other);
    }

    @Override
    public boolean containsPoint(Vector2f point, float radius) {
        return volley != null && volley.isBurning(point, radius);
    }

    @Override
    public void applyEffect(SectorEntityToken entity, float days) {
        if (!(entity instanceof CampaignFleetAPI fleet) || fleet.getBattle() != null) return;

        volley.burn(fleet, Global.getSector().getClock().convertToSeconds(days));
        for (FleetMemberAPI member : fleet.getFleetData().getMembersListCopy()) {
            // added at shielding 0 too so the buffs drop to nothing at once
            float shielding = member.getStats().getDynamic().getValue(Stats.CORONA_EFFECT_MULT);
            member.getBuffManager().addBuffOnlyUpdateStat(new PeakPerformanceBuff(getModId() + "_1", 1f - PEAK_TIME_LOST * shielding, BUFF_DAYS));
            member.getBuffManager().addBuffOnlyUpdateStat(new CRLossPerSecondBuff(getModId() + "_2", 1f + CR_DEGRADATION_ADD * shielding, BUFF_DAYS));
        }
    }

    @Override
    public String getEffectCategory() {
        return TERRAIN_ID;
    }

    @Override
    public EnumSet<CampaignEngineLayers> getActiveLayers() {
        return EnumSet.of(CampaignEngineLayers.TERRAIN_1);
    }

    @Override
    public float getRenderRange() {
        return range;
    }

    @Override
    public boolean hasMapIcon() {
        return false;
    }

    @Override
    public boolean hasTooltip() {
        return true;
    }

    @Override
    public Color getNameColor() {
        return NAME_COLOR;
    }

    @Override
    public float getTooltipWidth() {
        return 350f;
    }

    @Override
    protected void createFirstSection(TooltipMakerAPI tooltip, boolean expanded) {
        tooltip.addTitle(NAME);
        tooltip.addPara(Global.getSettings().getDescription(TERRAIN_ID, Description.Type.TERRAIN).getText1(), 10f);
    }

    @Override
    protected void createTravelSection(TooltipMakerAPI tooltip, boolean expanded, float firstPad) {
        Color h = Misc.getHighlightColor();
        tooltip.addPara("Burns away %s of each ship's hull and %s combat readiness per second, down to %s hull.", firstPad, h,
                Math.round(PlasmaVolleyEntity.HULL_LOSS_PER_SECOND * 100f) + "%",
                Math.round(PlasmaVolleyEntity.CR_LOSS_PER_SECOND * 100f) + "%", "1%");
        tooltip.addPara("Halves the maximum burn of fleets inside.", 10f);
    }

    @Override
    protected void createCombatSection(TooltipMakerAPI tooltip, boolean expanded) {
        tooltip.addPara("Reduces the peak performance time of ships and increases the rate of combat readiness degradation in protracted engagements.", 5f);
    }
}
