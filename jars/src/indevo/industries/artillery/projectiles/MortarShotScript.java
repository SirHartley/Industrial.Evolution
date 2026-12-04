package indevo.industries.artillery.projectiles;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.items.consumables.itemAbilities.missiles.ArtilleryRemoteAbilityPlugin;
import org.lwjgl.util.vector.Vector2f;

import static java.lang.Math.*;

public class MortarShotScript implements EveryFrameScript {

    // shells cover the course from PATH_MIN of the lead to the lead point: holding course or braking straight is always hit
    public static final float PATH_MIN = 0.25f;
    public static final float JITTER_SHARE = 0.25f;

    public SectorEntityToken target;
    public SectorEntityToken origin;
    public int amt;
    public boolean remote;

    public boolean done = false;

    public MortarShotScript(SectorEntityToken origin, SectorEntityToken target, int amt) {
        this.origin = origin;
        this.target = target;
        this.amt = amt;
        this.remote = ArtilleryRemoteAbilityPlugin.isRemoteTarget(target);
    }

    @Override
    public boolean isDone() {
        return done;
    }

    @Override
    public boolean runWhilePaused() {
        return false;
    }

    @Override
    public void advance(float amount) {
        if (isDone()) return;

        SectorEntityToken track = target.isPlayerFleet() ? target : null;
        float jitter = Setting.ARTILLERY_MORTAR_EXPLOSION_SIZE.value() * JITTER_SHARE;

        for (int i = 0; i < amt; i++) {
            float warningSeconds = (float) (Setting.ARTILLERY_MORTAR_PROJECTILES_IMPACT_TIME.value() + MortarProjectileEntityPlugin.WARNING_SPREAD * random());
            float fraction = amt > 1 ? 1f - (1f - PATH_MIN) * i / (amt - 1f) : 1f;
            float lead = getLeadSeconds(origin, target, warningSeconds, fraction);

            float r = (float) (jitter * Math.sqrt(random())), a = (float) (random() * 2 * Math.PI);
            Vector2f offset = new Vector2f((float) cos(a) * r, (float) sin(a) * r);
            Vector2f t = Vector2f.add(predict(target, lead * fraction), offset, null);
            MortarProjectileEntityPlugin.spawn(origin.getContainingLocation(), origin, t, warningSeconds, track, offset, fraction, remote);
        }

        done = true;
    }

    public static Vector2f getAnticipatedTargetLoc(SectorEntityToken origin, SectorEntityToken entity) {
        return predict(entity, getLeadSeconds(origin, entity));
    }

    public static float getLeadSeconds(SectorEntityToken origin, SectorEntityToken entity) {
        return getLeadSeconds(origin, entity, Setting.ARTILLERY_MORTAR_PROJECTILES_IMPACT_TIME.value(), 1f);
    }

    // the shell's own impact time (MortarProjectileEntityPlugin.init), which depends on the flight to the point it aims at
    public static float getLeadSeconds(SectorEntityToken origin, SectorEntityToken entity, float warningSeconds, float fraction) {
        float launchDelay = MortarProjectileEntityPlugin.MIN_LAUNCH_DELAY + Math.max(0f, warningSeconds - Setting.ARTILLERY_MORTAR_PROJECTILES_IMPACT_TIME.value());
        float lead = Math.max(warningSeconds, launchDelay + Misc.getDistance(origin, entity) / MortarProjectileEntityPlugin.PROJECTILE_VELOCITY);
        for (int i = 0; i < 2; i++) {
            float flight = Misc.getDistance(origin.getLocation(), predict(entity, lead * fraction)) / MortarProjectileEntityPlugin.PROJECTILE_VELOCITY;
            lead = Math.max(warningSeconds, launchDelay + flight);
        }
        return lead;
    }

    public static Vector2f predict(SectorEntityToken entity, float seconds) {
        Vector2f vel = entity.getVelocity();
        return new Vector2f(entity.getLocation().x + vel.x * seconds, entity.getLocation().y + vel.y * seconds);
    }
}
