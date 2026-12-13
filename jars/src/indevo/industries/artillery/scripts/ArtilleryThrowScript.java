package indevo.industries.artillery.scripts;

import com.fs.starfarer.api.EveryFrameScript;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;

// moves the fleet itself, the move decays like a kick so the whole distance is covered in about 2 s
public class ArtilleryThrowScript implements EveryFrameScript {

    public static final float DECAY = 2.2f;

    private final CampaignFleetAPI fleet;
    private final float dx, dy, decay;
    private float elapsed = 0f;
    private boolean done = false;

    public ArtilleryThrowScript(CampaignFleetAPI fleet, float angleRad, float distance, float decay) {
        this.fleet = fleet;
        this.dx = (float) Math.cos(angleRad) * distance;
        this.dy = (float) Math.sin(angleRad) * distance;
        this.decay = decay;
    }

    public static void throwFleet(CampaignFleetAPI fleet, float angleRad, float distance) {
        throwFleet(fleet, angleRad, distance, DECAY);
    }

    public static void throwFleet(CampaignFleetAPI fleet, float angleRad, float distance, float decay) {
        if (fleet == null || !fleet.isAlive() || fleet.getBattle() != null || distance <= 0f) return;
        fleet.setOrbit(null);
        fleet.addScript(new ArtilleryThrowScript(fleet, angleRad, distance, decay));
    }

    @Override
    public void advance(float amount) {
        if (done) return;
        if (!fleet.isAlive() || fleet.getBattle() != null) {
            done = true;
            return;
        }

        float k = (float) (Math.exp(-decay * elapsed) - Math.exp(-decay * (elapsed + amount)));
        elapsed += amount;
        fleet.setLocation(fleet.getLocation().x + dx * k, fleet.getLocation().y + dy * k);
        if (elapsed * decay > 7f) done = true;
    }

    @Override
    public boolean isDone() {
        return done;
    }

    @Override
    public boolean runWhilePaused() {
        return false;
    }
}
