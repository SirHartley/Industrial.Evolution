package indevo.industries.artillery.projectiles;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.characters.AbilityPlugin;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.BaseCustomEntityPlugin;
import com.fs.starfarer.api.impl.campaign.ids.Abilities;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.impl.campaign.terrain.CRLossPerSecondBuff;
import com.fs.starfarer.api.impl.campaign.terrain.PeakPerformanceBuff;
import com.fs.starfarer.api.impl.campaign.terrain.StarCoronaTerrainPlugin;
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

import java.util.Random;

import static indevo.industries.artillery.projectiles.SingularityField.*;
import static indevo.industries.artillery.vfx.ArtyDraw.*;

// no projectile: the station's projector opens a singularity on the target's path, it pulls, flashes and collapses; the look is SingularityField
public class SingularityEntity extends BaseCustomEntityPlugin implements SingularityField.Host {

    public static final String ENTITY_ID = "IndEvo_SingularityEntity";

    // vanilla black hole: star_gen_data.csv black_hole radius 150 to 200, solarWind -10, crLossMult 25
    public static final float HORIZON_RADIUS = 175f, WIND_BURN = 10f, CR_LOSS_MULT = 25f;
    // share of the vanilla black hole wind push
    public static final float PULL_MULT = 0.85f;
    // vanilla pushes the same at every distance; here the push grows to this multiple at the horizon
    public static final float CENTER_PULL = 3f;
    public static final float CORE_RANGE = 150f, BURN_OUT_INTENSITY = 0.25f;
    public static final float THROW_CORE = 2400f, THROW_CORE_DECAY = 2.6f, THROW_RANGE = 1500f, THROW_NEAR = 900f;
    public static final float COLLAPSE_DAMAGE = 0.6f, COLLAPSE_DAMAGE_RANGE = 600f;
    public static final String DAMAGE_ID = "IndEvo_singularity";
    public static final String DAMAGE_DESC = "Singularity collapse";
    public static final String PULL_ID = "IndEvo_singularity_pull";
    public static final String SHOT_SOUND_ID = "IndEvo_singularity_shot";
    public static final String PULL_DESC = "Singularity horizon";

    public SectorEntityToken origin;
    public Vector2f center;
    public float elapsed = 0f;
    public boolean remote, collapsed = false, playerReported = false;
    public long seed;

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
            field.slowImplode = true;
            field.blastRadius = COLLAPSE_DAMAGE_RANGE;
            field.throwRadius = THROW_RANGE;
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

    // played once per shot from the beam point nearest the listener, like the railgun, so station and target never both get one
    public static Vector2f shotSoundLoc(Vector2f from, Vector2f to) {
        return Misc.closestPointOnSegmentToPoint(from, to, Global.getSoundPlayer().getListenerPos());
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
        if (at(t0, BEAM)) {
            ArtilleryFireRenderer.reportShot(origin, ArtilleryStationEntityPlugin.TYPE_SINGULARITY, aim);
            if (visible()) sound(SHOT_SOUND_ID, 1f, 1f, shotSoundLoc(f.origin, center));
        }

        f.advance(amount, this, visible());
        pullFleets(amount, f.pull());
        if (!collapsed && elapsed >= COLLAPSE + COLLAPSE_DELAY) collapse();

        if (elapsed > END && (!visible() || f.isDone() || elapsed > END + 5f)) Misc.fadeAndExpire(entity, 0.1f);
    }

    // StarCoronaTerrainPlugin.applyEffect with the black hole's numbers, ramped in by pull; vanilla skips it off screen too
    private void pullFleets(float amount, float pull) {
        if (pull <= 0f || !visible()) return;
        float days = Global.getSector().getClock().convertToDays(amount);

        for (CampaignFleetAPI f : entity.getContainingLocation().getFleets()) {
            if (f.getBattle() != null || f.isStationMode() || f.hasTag(Tags.FLEET_IGNORES_CORONA)) continue;
            float d = Misc.getDistance(center, f.getLocation());
            if (d >= PULL_RANGE) continue;

            float depth = Math.min(1f, 1f - (d - HORIZON_RADIUS) / (PULL_RANGE - HORIZON_RADIUS)), intensity = depth * pull;
            drainCR(f, intensity, days);
            wind(f, intensity, depth, pull, days);
            if (f.isPlayerFleet()) reportPlayer();
            else if (intensity > BURN_OUT_INTENSITY) burnOut(f, d);
        }
    }

    private void drainCR(CampaignFleetAPI f, float intensity, float days) {
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) {
            float resistance = m.getStats().getDynamic().getValue(Stats.CORONA_EFFECT_MULT);
            float recovery = m.getStats().getBaseCRRecoveryRatePercentPerDay().getModifiedValue();
            float base = m.getStats().getBaseCRRecoveryRatePercentPerDay().getBaseValue();
            float loss = (recovery + base * CR_LOSS_MULT * intensity * resistance * StarCoronaTerrainPlugin.CR_LOSS_MULT_GLOBAL) * days * 0.01f;
            loss = Math.min(loss, m.getRepairTracker().getBaseCR());
            if (loss > 0f && resistance > 0f) m.getRepairTracker().applyCREvent(-loss, PULL_ID, PULL_DESC);

            float peakLost = (1f - 1f / Math.max(1.3333f, 1f + CR_LOSS_MULT * intensity)) * resistance;
            m.getBuffManager().addBuffOnlyUpdateStat(new PeakPerformanceBuff(PULL_ID + "_1", 1f - peakLost, 0.1f));
            m.getBuffManager().addBuffOnlyUpdateStat(new CRLossPerSecondBuff(PULL_ID + "_2", 1f + CR_LOSS_MULT * intensity * resistance / 2f, 0.1f));
        }
    }

    // vanilla wind: an inward push, harder once the fleet burns outward faster than its max burn minus the wind; depth is 0 at the rim, 1 at the horizon
    private void wind(CampaignFleetAPI f, float intensity, float depth, float pull, float days) {
        Vector2f in = Misc.getUnitVectorAtDegreeAngle(Misc.getAngleInDegreesStrict(f.getLocation(), center));
        Vector2f vel = Misc.normalise(new Vector2f(f.getVelocity()));
        vel.scale(f.getCurrBurnLevel());

        float intoWind = f.getFleetData().getBurnLevel() - intensity * WIND_BURN;
        float against = -Vector2f.dot(in, vel);
        float accelMult = 0.5f;
        if (against > intoWind) accelMult += 0.75f + 0.25f * (against - intoWind);
        float fleetAccelMult = f.getStats().getAccelerationMult().getModifiedValue();
        if (fleetAccelMult > 0f) accelMult /= fleetAccelMult;

        in.scale(days * Global.getSector().getClock().getSecondsPerDay() * f.getAcceleration() * accelMult * pull * PULL_MULT * (1f + (CENTER_PULL - 1f) * depth * depth));
        f.setVelocity(f.getVelocity().x + in.x, f.getVelocity().y + in.y);
    }

    // npc fleets the nav avoid has turned outward use emergency burn, which gets a player out too; on the core they burn
    // whatever their heading, as EmergencyBurnAbilityAI does inside a black hole (Misc.isInsideBlackHole)
    private void burnOut(CampaignFleetAPI f, float d) {
        AbilityPlugin eb = f.getAbility(Abilities.EMERGENCY_BURN);
        if (eb == null || !eb.isUsable() || eb.isActiveOrInProgress() || f.getAI() == null) return;
        Vector2f out = Vector2f.sub(f.getLocation(), center, new Vector2f());
        if (d < HORIZON_RADIUS + f.getRadius() || Vector2f.dot(out, f.getVelocity()) > 0f) eb.activate();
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
        for (CampaignFleetAPI f : entity.getContainingLocation().getFleets()) {
            if (f.getBattle() != null || f.isStationMode()) continue;
            float d = Misc.getDistance(center, f.getLocation());
            if (d >= THROW_RANGE) continue;

            float a = d > 1f ? (float) Math.atan2(f.getLocation().y - center.y, f.getLocation().x - center.x) : r.nextFloat() * TAU;
            if (d < COLLAPSE_DAMAGE_RANGE) ArtilleryStrike.damage(f, COLLAPSE_DAMAGE, 1f - d / COLLAPSE_DAMAGE_RANGE, true, DAMAGE_ID, DAMAGE_DESC);
            if (d < CORE_RANGE) ArtilleryThrowScript.throwFleet(f, a, THROW_CORE, THROW_CORE_DECAY);
            else ArtilleryThrowScript.throwFleet(f, a, THROW_NEAR * (1f - d / 1700f));
            if (f.isPlayerFleet()) reportPlayer();
        }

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
