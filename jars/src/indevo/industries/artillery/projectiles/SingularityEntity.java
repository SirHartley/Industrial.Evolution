package indevo.industries.artillery.projectiles;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;
import com.fs.starfarer.api.util.Misc;
import indevo.achievements.Achievements;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.renderers.ArtilleryFireRenderer;
import indevo.industries.artillery.renderers.StationFireEffect;
import indevo.industries.artillery.scripts.ArtilleryThrowScript;
import indevo.industries.artillery.scripts.DroneNetScript;
import indevo.industries.artillery.utils.ArtilleryMeteors;
import indevo.industries.artillery.utils.ArtilleryStrike;
import indevo.industries.artillery.vfx.ArtyDraw;
import indevo.items.consumables.itemAbilities.missiles.ArtilleryRemoteAbilityPlugin;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static indevo.industries.artillery.projectiles.SingularityField.*;
import static indevo.industries.artillery.vfx.ArtyDraw.*;

// no projectile: the station's projector opens a singularity on the target's path, it pulls, flashes and collapses; the look is SingularityField
public class SingularityEntity extends BaseCustomEntityPlugin implements SingularityField.Host {

    public static final String ENTITY_ID = "IndEvo_SingularityEntity";

    public static final float SWALLOW_RANGE = 75f;
    public static final float THROW_SWALLOWED = 2400f, THROW_SWALLOWED_DECAY = 2.6f, THROW_RANGE = 1500f, THROW_NEAR = 900f;
    public static final float SWALLOW_DAMAGE = 0.6f;
    public static final String DAMAGE_ID = "IndEvo_singularity";
    public static final String DAMAGE_DESC = "[placeholder]";

    public SectorEntityToken origin;
    public Vector2f center;
    public float elapsed = 0f;
    public boolean remote, collapsed = false, playerReported = false;
    public long seed;
    public List<CampaignFleetAPI> swallowed = new ArrayList<>();

    transient private SingularityField field;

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

    public static Vector2f getAnticipatedTargetLoc(SectorEntityToken target) {
        return MortarShotScript.predict(target, AIM_LEAD);
    }

    @Override
    public void init(SectorEntityToken entity, Object pluginParams) {
        super.init(entity, pluginParams);
        if (pluginParams instanceof Params p) {
            origin = p.origin;
            remote = ArtilleryRemoteAbilityPlugin.isRemoteTarget(p.target);
            seed = (long) (Math.random() * Long.MAX_VALUE);
            center = getAnticipatedTargetLoc(p.target);
            entity.setLocation(center.x, center.y);
        }
    }

    private SingularityField field() {
        if (field == null) {
            field = new SingularityField(center, seed, entity.getContainingLocation());
            field.elapsed = elapsed;
            field.runningBeam = true;
        }
        return field;
    }

    private boolean visible() {
        return entity.isInCurrentLocation();
    }

    @Override
    public void sound(String id, float pitch, float volume, Vector2f at) {
        Global.getSoundPlayer().playSound(id, pitch, volume, at, Misc.ZERO);
    }

    @Override
    public void loop(String id, float pitch, float volume, Vector2f at) {
        Global.getSoundPlayer().playLoop(id, entity, pitch, volume, at, Misc.ZERO);
    }

    private boolean at(float t0, float time) {
        return t0 < time && elapsed >= time;
    }

    @Override
    public void advance(float amount) {
        if (center == null) return;
        SingularityField f = field();
        float t0 = elapsed;
        elapsed += amount;
        float aim = Misc.getAngleInDegrees(origin.getLocation(), center);
        Vector2f muzzle = Misc.getUnitVectorAtDegreeAngle(aim);
        f.origin.set(origin.getLocation().x + muzzle.x * StationFireEffect.MUZZLE_DIST, origin.getLocation().y + muzzle.y * StationFireEffect.MUZZLE_DIST);

        if (elapsed < COLLAPSE) MortarProjectileEntityPlugin.warnFleetsAround(entity.getContainingLocation(), MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + entity.getId(), center, PULL_RANGE - 100f, COLLAPSE + 0.5f - elapsed);
        if (elapsed < BEAM) ArtilleryFireRenderer.reportIncoming(origin, ArtilleryStationEntityPlugin.TYPE_SINGULARITY, aim, BEAM - elapsed);
        if (at(t0, BEAM)) ArtilleryFireRenderer.reportShot(origin, ArtilleryStationEntityPlugin.TYPE_SINGULARITY, aim);

        f.advance(amount, this, visible());
        pullFleets(amount, f.pull());
        if (!collapsed && elapsed >= COLLAPSE + 0.12f) collapse();

        if (elapsed > END && (!visible() || f.isDone() || elapsed > END + 5f)) Misc.fadeAndExpire(entity, 0.1f);
    }

    private void pullFleets(float amount, float pull) {
        if (pull <= 0f) return;

        for (CampaignFleetAPI f : entity.getContainingLocation().getFleets()) {
            if (f.getBattle() != null) continue;
            if (swallowed.contains(f)) {
                f.setLocation(center.x, center.y);
                f.setVelocity(0f, 0f);
                continue;
            }

            Vector2f l = f.getLocation();
            float dx = l.x - center.x, dy = l.y - center.y, d = (float) Math.hypot(dx, dy);
            if (d >= PULL_RANGE) continue;

            if (d < SWALLOW_RANGE) {
                swallowed.add(f);
                f.setOrbit(null);
                if (visible()) field.fx().glowPop(l.x, l.y, 120f, SingularityField.SWALLOW, 0.2f, 0.9f);
                continue;
            }

            float pv = field.pullSpeed(d, pull) * (1f - sstep(PULL_FADE, PULL_RANGE, d));
            float in = Math.min(pv * amount, d - 1f), side = pv * TANGENT * amount;
            f.setOrbit(null);
            f.setLocation(l.x - dx / d * in - dy / d * side, l.y - dy / d * in + dx / d * side);
            if (f.isPlayerFleet()) reportPlayer();
        }
    }

    private void reportPlayer() {
        if (playerReported) return;
        playerReported = true;
        Achievements.artilleryHit(ArtilleryStationEntityPlugin.TYPE_SINGULARITY, remote);
    }

    private void collapse() {
        collapsed = true;
        DroneNetScript.reportBlast(entity.getContainingLocation(), center, THROW_RANGE);
        ArtilleryMeteors.breakRocks(entity.getContainingLocation(), center, PULL_RANGE);

        Random r = new Random(seed);
        for (CampaignFleetAPI f : swallowed) {
            if (!f.isAlive() || f.getContainingLocation() != entity.getContainingLocation()) continue;
            float a = r.nextFloat() * TAU;
            f.setLocation(center.x + (float) Math.cos(a) * 40f, center.y + (float) Math.sin(a) * 40f);
            ArtilleryStrike.damage(f, SWALLOW_DAMAGE, DAMAGE_ID, DAMAGE_DESC);
            ArtilleryThrowScript.throwFleet(f, a, THROW_SWALLOWED, THROW_SWALLOWED_DECAY);
            if (f.isPlayerFleet()) reportPlayer();
        }

        for (CampaignFleetAPI f : entity.getContainingLocation().getFleets()) {
            if (swallowed.contains(f) || f.getBattle() != null) continue;
            float d = Misc.getDistance(center, f.getLocation());
            if (d >= THROW_RANGE) continue;
            ArtilleryThrowScript.throwFleet(f, (float) Math.atan2(f.getLocation().y - center.y, f.getLocation().x - center.x), THROW_NEAR * (1f - d / 1700f));
            if (f.isPlayerFleet()) reportPlayer();
        }
        swallowed.clear();

        if (visible()) field.collapseFx(this);
    }

    @Override
    public float getRenderRange() {
        return 1000000f;
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        float alpha = viewport.getAlphaMult();
        if (alpha <= 0f || center == null || field == null) return;
        ArtyDraw.load();

        if (layer == CampaignEngineLayers.TERRAIN_7) field.renderWarning(alpha, viewport.getViewMult());
        else field.render(alpha);
    }
}
