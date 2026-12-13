package indevo.industries.artillery.projectiles;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;
import com.fs.starfarer.api.util.Misc;
import indevo.achievements.Achievements;
import indevo.exploration.fog.terrain.FogTerrainPlugin;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.renderers.ArtilleryFireRenderer;
import indevo.industries.artillery.scripts.DroneNetScript;
import indevo.industries.artillery.terrain.PlasmaFireTerrain;
import indevo.industries.artillery.utils.ArtilleryMeteors;
import indevo.industries.artillery.utils.ArtilleryStrike;
import indevo.industries.artillery.vfx.ArtyDraw;
import indevo.industries.artillery.vfx.ArtyFx;
import indevo.items.consumables.itemAbilities.missiles.ArtilleryRemoteAbilityPlugin;
import indevo.utils.trails.MagicCampaignTrailPlugin;
import org.lwjgl.util.vector.Vector2f;

// three cluster shells in a triangle across the target's course, each splits into three pools of burning fuel; the volley itself is PlasmaField
public class PlasmaVolleyEntity extends BaseCustomEntityPlugin implements PlasmaField.Host {

    public static final String ENTITY_ID = "IndEvo_PlasmaVolleyEntity";

    // the fire plays at this speed from the first landing, most players run 2x; shells fly at full speed so the lead stays like the mortar's
    public static final float ANIM_SPEED = 0.5f;
    public static final float SHELL_VELOCITY = 1150f;
    public static final float MIN_LAUNCH_DELAY = 0.5f;
    public static final float WARNING_SECONDS = 3f;
    public static final float CR_LOSS_PER_SECOND = 0.04f;
    public static final float HULL_LOSS_PER_SECOND = 0.04f;
    public static final float BURN_SPEED_MULT = 0.5f;
    public static final String BURN_ID = "IndEvo_plasma";
    public static final String BURN_DESC = "Superheated plasma";
    // fire terrain reach past the farthest cluster centre: pools, flung gobs and their splats
    public static final float FIRE_REACH = 1000f;

    public SectorEntityToken origin;
    public SectorEntityToken track;
    public PlasmaField field;
    public SectorEntityToken fire;
    public boolean revealed = false, launched = false, burnReported = false, remote;

    public static class Params {
        public SectorEntityToken origin, target;

        public Params(SectorEntityToken origin, SectorEntityToken target) {
            this.origin = origin;
            this.target = target;
        }
    }

    public static void spawn(SectorEntityToken origin, SectorEntityToken target) {
        SectorEntityToken t = origin.getContainingLocation().addCustomEntity(null, null, ENTITY_ID, null, new Params(origin, target));
        t.setLocation(origin.getLocation().x, origin.getLocation().y);
    }

    public static float getLeadSeconds(SectorEntityToken origin, SectorEntityToken target) {
        return Math.max(WARNING_SECONDS, MIN_LAUNCH_DELAY + Math.max(PlasmaField.MIN_FLIGHT, Misc.getDistance(origin, target) / SHELL_VELOCITY));
    }

    public static Vector2f getAnticipatedTargetLoc(SectorEntityToken origin, SectorEntityToken target) {
        return MortarShotScript.predict(target, getLeadSeconds(origin, target));
    }

    @Override
    public void init(SectorEntityToken entity, Object pluginParams) {
        super.init(entity, pluginParams);
        if (pluginParams instanceof Params p) {
            origin = p.origin;
            track = p.target.isPlayerFleet() ? p.target : null;
            remote = ArtilleryRemoteAbilityPlugin.isRemoteTarget(p.target);
            field = new PlasmaField((long) (Math.random() * Long.MAX_VALUE), 1f, SHELL_VELOCITY);
            field.onTarget = true;
            field.setup(this, origin.getLocation(), MortarShotScript.predict(p.target, getLeadSeconds(origin, p.target)), course(p.target), WARNING_SECONDS, MIN_LAUNCH_DELAY);
        }
    }

    @Override
    public void trail(float id, Vector2f at, float angle, float startWidth, float endWidth, float[] col, float alpha, float duration) {
        MagicCampaignTrailPlugin.AddTrailMemberSimple(entity, id, Global.getSettings().getSprite("fx", "IndEvo_trail_foggy"), at, 0f,
                angle, startWidth, endWidth, ArtyDraw.color(col, 1f), alpha, duration / speed(), true, new Vector2f());
    }

    @Override
    public void sound(String id, float pitch, float volume, Vector2f at) {
        Global.getSoundPlayer().playSound(id, pitch, volume, at, Misc.ZERO);
    }

    @Override
    public void ignited(Vector2f at, float radius) {
        DroneNetScript.reportBlast(entity.getContainingLocation(), at, radius);
        ArtilleryMeteors.breakRocks(entity.getContainingLocation(), at, radius);
    }

    @Override
    public float newTrailId() {
        return MagicCampaignTrailPlugin.getUniqueID();
    }

    @Override
    public void advance(float amount) {
        if (field == null) return;
        field.origin.set(origin.getLocation());
        float dt = amount * speed();

        if (!revealed && field.elapsed + dt >= field.revealSeconds) reveal();
        if (revealed) warnFleets();

        if (!launched) {
            float angle = Misc.getAngleInDegrees(origin.getLocation(), field.cluster(2));
            ArtilleryFireRenderer.reportIncoming(origin, ArtilleryStationEntityPlugin.TYPE_PLASMA, angle, field.launchSeconds - field.elapsed);
            if (field.elapsed + dt >= field.launchSeconds) {
                launched = true;
                ArtilleryFireRenderer.reportShot(origin, ArtilleryStationEntityPlugin.TYPE_PLASMA, angle);
            }
        }

        field.advance(dt, this, entity.isInCurrentLocation(), entity.getContainingLocation());
        if (entity.isInCurrentLocation() && field.tLand() > 0f) field.plumeMult = 1f - FogTerrainPlugin.PLASMA_PLUME_CUT * fogDensity();
        if (fire == null && field.tLand() > 0f) addFire();
        if (field.isDone()) {
            if (fire != null) Misc.fadeAndExpire(fire, 0f);
            Misc.fadeAndExpire(entity, 0.1f);
        }
    }

    // also runs on the first frame after loading a save made before the fire existed
    private void addFire() {
        Vector2f mid = new Vector2f();
        for (int i = 0; i < 3; i++) Vector2f.add(mid, field.cluster(i), mid);
        mid.scale(1f / 3f);
        float spread = 0f;
        for (int i = 0; i < 3; i++) spread = Math.max(spread, Misc.getDistance(mid, field.cluster(i)));
        fire = entity.getContainingLocation().addTerrain(PlasmaFireTerrain.TERRAIN_ID, new PlasmaFireTerrain.Params(this, spread + FIRE_REACH));
        fire.setLocation(mid.x, mid.y);
    }

    private float fogDensity() {
        float sum = 0f;
        for (int i = 0; i < 3; i++) sum += FogTerrainPlugin.getDensityAt(entity.getContainingLocation(), field.cluster(i));
        return sum / 3f;
    }

    private float course(SectorEntityToken target) {
        Vector2f v = target.getVelocity();
        return v.length() > 20f ? (float) Math.atan2(v.y, v.x) : (float) Math.toRadians(Misc.getAngleInDegrees(origin.getLocation(), target.getLocation()));
    }

    private float speed() {
        return field.tLand() < 0f ? 1f : ANIM_SPEED;
    }

    private void reveal() {
        revealed = true;
        if (!launched && track != null && track.isAlive() && track.getContainingLocation() == entity.getContainingLocation()) {
            field.course = course(track);
            field.place(this, MortarShotScript.predict(track, field.firstLand - field.elapsed));
        }
    }

    // every frame until the heat ends so fleets that arrive late steer clear too, once per fleet and cluster
    private void warnFleets() {
        float tLand = field.tLand(), until = Math.max(0f, -tLand) + (PlasmaField.HEAT_END - Math.max(0f, tLand)) / ANIM_SPEED;
        if (until <= 0f) return;
        for (int i = 0; i < 3; i++) {
            MortarProjectileEntityPlugin.warnFleetsAround(entity.getContainingLocation(), MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + entity.getId() + "_" + i,
                    field.cluster(i), 450f, until);
        }
    }

    public boolean isGone() {
        return entity == null || entity.isExpired() || !entity.isAlive();
    }

    public boolean isBurning(Vector2f loc, float radius) {
        return field != null && field.tLand() > 0f && field.isBurning(loc, radius);
    }

    // called by PlasmaFireTerrain.applyEffect for each fleet in the fire, seconds of campaign time
    public void burn(CampaignFleetAPI f, float seconds) {
        ArtilleryStrike.burnCR(f, CR_LOSS_PER_SECOND, seconds, BURN_ID, BURN_DESC);
        ArtilleryStrike.burnHull(f, HULL_LOSS_PER_SECOND, seconds);
        f.getStats().addTemporaryModMult(0.1f, BURN_ID, BURN_DESC, BURN_SPEED_MULT, f.getStats().getFleetwideMaxBurnMod());
        if (f.isPlayerFleet() && !burnReported) {
            burnReported = true;
            Achievements.artilleryHit(ArtilleryStationEntityPlugin.TYPE_PLASMA, remote);
        }
        ArtyFx fx = field.fx();
        if (entity.isInCurrentLocation() && fx != null && fx.rnd() < seconds * ANIM_SPEED * 16f) fx.ember(f.getLocation().x + fx.r(-30, 30), f.getLocation().y + fx.r(-30, 30), 40f, 0.9f, null);
    }

    @Override
    public float getRenderRange() {
        return 1000000f;
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        float alpha = viewport.getAlphaMult();
        if (alpha <= 0f || field == null) return;
        ArtyDraw.load();

        if (layer == CampaignEngineLayers.TERRAIN_7) field.renderWarning(alpha);
        else field.render(alpha, viewport);
    }
}
