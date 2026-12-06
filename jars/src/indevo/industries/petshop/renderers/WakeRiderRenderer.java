package indevo.industries.petshop.renderers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import indevo.ambience.shuttletraffic.ShuttleTrail;
import indevo.config.Setting;
import indevo.industries.petshop.hullmods.PetHullmod;
import indevo.industries.petshop.listener.PetStatusManager;
import indevo.industries.petshop.memory.Pet;
import lunalib.lunaUtil.campaign.LunaCampaignRenderer;
import lunalib.lunaUtil.campaign.LunaCampaignRenderingPlugin;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// Wake rider: favourite Astral Squids swim beside their fleet in the player's star system, nothing is saved
public class WakeRiderRenderer implements LunaCampaignRenderingPlugin {

    // one layer above planets, rings and stations, below fleets, like shuttle traffic
    private static final EnumSet<CampaignEngineLayers> LAYERS = EnumSet.of(CampaignEngineLayers.TERRAIN_7);
    // past this view mult squids keep their screen size, as shuttle traffic does
    private static final float HOLD_SIZE_ZOOM = 2f;
    // no callback covers a star, a heart or the end of Unsettled
    private static final float SCAN_INTERVAL = 0.5f;
    // fast forward hands in bigger steps than the steering takes
    private static final float MAX_STEP = 0.025f;
    private static final int MAX_STEPS = 8;
    // su past the fleet radius where a squid can be: lap, swell and dart
    private static final float VIEWPORT_MARGIN = 200f;

    private final Map<CampaignFleetAPI, WakePod> pods = new LinkedHashMap<>();
    private final SpriteAPI glow = Global.getSettings().getSprite("campaignEntities", "fusion_lamp_glow");
    private float sinceScan = SCAN_INTERVAL;
    private float sizeMult = 1f;

    public static void register() {
        if (LunaCampaignRenderer.hasRendererOfClass(WakeRiderRenderer.class)) return;
        LunaCampaignRenderer.addTransientRenderer(new WakeRiderRenderer());
    }

    @Override
    public boolean isExpired() {
        return false;
    }

    @Override
    public EnumSet<CampaignEngineLayers> getActiveLayers() {
        return LAYERS;
    }

    @Override
    public void advance(float amount) {
        if (Global.getSector().isPaused()) return;

        LocationAPI here = Global.getSector().getCurrentLocation();
        sinceScan += amount;
        if (sinceScan >= SCAN_INTERVAL) {
            sinceScan = 0f;
            scan(here);
        }

        pods.values().removeIf(pod -> !pod.isIn(here));
        if (pods.isEmpty()) return;

        int steps = Math.min(MAX_STEPS, Math.max(1, (int) Math.ceil(amount / MAX_STEP)));
        float dt = amount / steps;
        for (WakePod pod : pods.values()) {
            for (int i = 0; i < steps; i++) pod.advance(dt, sizeMult);
        }
        pods.values().removeIf(WakePod::isEmpty);
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        if (pods.isEmpty()) return;

        float alphaMult = viewport.getAlphaMult();
        if (alphaMult <= 0.01f) return;

        // view mult is su per screen pixel
        float zoom = viewport.getViewMult();
        sizeMult = Math.max(1f, zoom / HOLD_SIZE_ZOOM);
        LocationAPI here = Global.getSector().getCurrentLocation();

        List<WakePod> near = new ArrayList<>();
        for (WakePod pod : pods.values()) {
            if (pod.isIn(here) && viewport.isNearViewport(pod.fleet.getLocation(), VIEWPORT_MARGIN + pod.fleet.getRadius())) near.add(pod);
        }
        if (near.isEmpty()) return;

        ShuttleTrail.beginRender();
        for (WakePod pod : near) for (WakeRider rider : pod.riders) rider.renderTrail(alphaMult, sizeMult, zoom);
        ShuttleTrail.endRender();

        for (WakePod pod : near) for (WakeRider rider : pod.riders) rider.render(alphaMult, sizeMult, zoom, glow);
    }

    // favourites aboard a fleet in the player's star system with Wake rider switched on and not Unsettled
    private void scan(LocationAPI here) {
        Map<CampaignFleetAPI, List<Pet>> wanted = new HashMap<>();
        if (here != null && !here.isHyperspace() && Setting.PETS.enabled()) {
            for (Pet pet : PetStatusManager.getInstance().getFavourites()) {
                if (!pet.isAboard() || pet.getTalentValue(PetHullmod.WAKE_RIDER) <= 0f) continue;

                CampaignFleetAPI fleet = pet.assignedFleetMember.getFleetData().getFleet();
                if (!fleet.isAlive() || fleet.getContainingLocation() != here) continue;
                wanted.computeIfAbsent(fleet, f -> new ArrayList<>()).add(pet);
            }
        }

        for (CampaignFleetAPI fleet : wanted.keySet()) pods.computeIfAbsent(fleet, WakePod::new);
        for (WakePod pod : pods.values()) pod.sync(wanted.getOrDefault(pod.fleet, List.of()));
    }
}
