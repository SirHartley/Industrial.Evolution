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
import indevo.industries.artillery.utils.ArtilleryMeteors;
import indevo.industries.artillery.utils.ArtilleryStrike;
import indevo.industries.artillery.vfx.ArtyDraw;
import indevo.industries.artillery.vfx.ArtyFx;
import indevo.items.consumables.itemAbilities.missiles.ArtilleryRemoteAbilityPlugin;
import indevo.utils.trails.MagicCampaignTrailPlugin;
import org.lwjgl.util.vector.Vector2f;

// three cluster shells in a triangle across the target's course, each splits into three pools of burning fuel; the volley itself is NapalmField
public class NapalmVolleyEntity extends BaseCustomEntityPlugin implements NapalmField.Host {

    public static final String ENTITY_ID = "IndEvo_NapalmVolleyEntity";

    // the campaign volley plays at this speed, field seconds are real seconds times ANIM_SPEED; most players run 2x
    public static final float ANIM_SPEED = 0.5f;
    public static final float SHELL_VELOCITY = 1150f;
    public static final float MIN_LAUNCH_DELAY = 0.5f;
    // real seconds, not slowed by ANIM_SPEED
    public static final float WARNING_SECONDS = 3.5f;
    // star coronas run 0.25 to 6.25 (StarCoronaTerrainPlugin, crLossMult x CR_LOSS_MULT_GLOBAL), a neutron star 3.75
    public static final float CR_LOSS_MULT = 2f;
    public static final float HULL_LOSS_PER_SECOND = 0.04f;
    public static final float BURN_SPEED_MULT = 0.5f;
    public static final String BURN_ID = "IndEvo_napalm";
    public static final String BURN_DESC = "[placeholder]";

    public SectorEntityToken origin;
    public SectorEntityToken track;
    public NapalmField field;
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
        return Math.max(WARNING_SECONDS, (MIN_LAUNCH_DELAY + Math.max(NapalmField.MIN_FLIGHT, Misc.getDistance(origin, target) / SHELL_VELOCITY)) / ANIM_SPEED);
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
            field = new NapalmField((long) (Math.random() * Long.MAX_VALUE), 1f, SHELL_VELOCITY);
            field.onTarget = true;
            field.setup(this, origin.getLocation(), MortarShotScript.predict(p.target, getLeadSeconds(origin, p.target)), course(p.target), WARNING_SECONDS * ANIM_SPEED, MIN_LAUNCH_DELAY);
        }
    }

    @Override
    public void trail(float id, Vector2f at, float angle, float startWidth, float endWidth, float[] col, float alpha, float duration) {
        MagicCampaignTrailPlugin.AddTrailMemberSimple(entity, id, Global.getSettings().getSprite("fx", "IndEvo_trail_foggy"), at, 0f,
                angle, startWidth, endWidth, ArtyDraw.color(col, 1f), alpha, duration / ANIM_SPEED, true, new Vector2f());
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
        float dt = amount * ANIM_SPEED;

        if (!revealed && field.elapsed + dt >= field.revealSeconds) revealed = true;
        if (revealed) warnFleets();

        if (!launched) {
            boolean fire = field.elapsed + dt >= field.launchSeconds;
            if (fire) reaim();
            float angle = Misc.getAngleInDegrees(origin.getLocation(), field.cluster(2));
            ArtilleryFireRenderer.reportIncoming(origin, ArtilleryStationEntityPlugin.TYPE_NAPALM, angle, (field.launchSeconds - field.elapsed) / ANIM_SPEED);
            if (fire) {
                launched = true;
                ArtilleryFireRenderer.reportShot(origin, ArtilleryStationEntityPlugin.TYPE_NAPALM, angle);
            }
        }

        field.advance(dt, this, entity.isInCurrentLocation(), entity.getContainingLocation());
        if (entity.isInCurrentLocation() && field.tLand() > 0f) field.plumeMult = 1f - FogTerrainPlugin.NAPALM_PLUME_CUT * fogDensity();
        if (field.tLand() > 0f) burnFleets(amount);
        if (field.isDone()) Misc.fadeAndExpire(entity, 0.1f);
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

    // the slowed shells always leave before the warning shows, so the last look at the player is at launch
    private void reaim() {
        if (track == null || !track.isAlive() || track.getContainingLocation() != entity.getContainingLocation()) return;
        field.course = course(track);
        field.place(this, MortarShotScript.predict(track, (field.firstLand - field.elapsed) / ANIM_SPEED));
    }

    // every frame until the heat ends so fleets that arrive late steer clear too, once per fleet and cluster
    private void warnFleets() {
        float until = (field.firstLand - field.elapsed + NapalmField.HEAT_END) / ANIM_SPEED;
        if (until <= 0f) return;
        for (int i = 0; i < 3; i++) {
            MortarProjectileEntityPlugin.warnFleetsAround(entity.getContainingLocation(), MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + entity.getId() + "_" + i,
                    field.cluster(i), 450f, until);
        }
    }

    private void burnFleets(float amount) {
        boolean vis = entity.isInCurrentLocation();
        ArtyFx fx = field.fx();
        for (CampaignFleetAPI f : entity.getContainingLocation().getFleets()) {
            if (f.getBattle() != null || !field.isBurning(f.getLocation(), 0f)) continue;

            ArtilleryStrike.burnCR(f, CR_LOSS_MULT, amount, BURN_ID, BURN_DESC);
            ArtilleryStrike.burnHull(f, HULL_LOSS_PER_SECOND, amount);
            f.getStats().addTemporaryModMult(0.1f, BURN_ID, BURN_DESC, BURN_SPEED_MULT, f.getStats().getFleetwideMaxBurnMod());
            if (f.isPlayerFleet() && !burnReported) {
                burnReported = true;
                Achievements.artilleryHit(ArtilleryStationEntityPlugin.TYPE_NAPALM, remote);
            }
            if (vis && fx != null && fx.rnd() < amount * ANIM_SPEED * 16f) fx.ember(f.getLocation().x + fx.r(-30, 30), f.getLocation().y + fx.r(-30, 30), 40f, 0.9f, null);
        }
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
        else field.render(alpha);
    }
}
