package indevo.ambience.shuttletraffic.movement;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import org.lwjgl.util.vector.Vector2f;

public class ShuttleOrbits {

    // CampaignClock.SECONDS_PER_GAME_DAY
    public static final float SECONDS_PER_DAY = 10f;
    private static final int MAX_DEPTH = 6;

    // true when predict is exact: no orbit, or vanilla circular orbits all the way up
    public static boolean isPredictable(SectorEntityToken entity) {
        return isPredictable(entity, 0);
    }

    // where the entity is in seconds from now, negative for the past
    public static void predict(SectorEntityToken entity, float seconds, Vector2f out) {
        if (entity == null) out.set(0f, 0f);
        else predict(entity, seconds, out, 0);
    }

    // position relative to frame in seconds from now, the plain position for a null frame
    public static void predict(SectorEntityToken entity, SectorEntityToken frame, float seconds, Vector2f out) {
        if (frame == null || frame == entity) {
            if (frame == entity) out.set(0f, 0f);
            else predict(entity, seconds, out, 0);
            return;
        }

        predict(frame, seconds, out, 0);
        float fx = out.x;
        float fy = out.y;
        predict(entity, seconds, out, 0);
        out.set(out.x - fx, out.y - fy);
    }

    // the lowest entity both orbit, each counted as its own first ancestor; null when they share none
    public static SectorEntityToken getCommonFrame(SectorEntityToken a, SectorEntityToken b) {
        if (a == null || b == null) return null;

        SectorEntityToken up = a;
        for (int i = 0; i < MAX_DEPTH && up != null; i++) {
            SectorEntityToken other = b;
            for (int j = 0; j < MAX_DEPTH && other != null; j++) {
                if (other == up) return up;
                other = getFocus(other);
            }

            up = getFocus(up);
        }

        return null;
    }

    private static SectorEntityToken getFocus(SectorEntityToken entity) {
        return entity.getOrbit() != null ? entity.getOrbitFocus() : null;
    }

    private static boolean isPredictable(SectorEntityToken entity, int depth) {
        if (entity == null || entity instanceof CampaignFleetAPI || depth > MAX_DEPTH) return false;
        if (entity.getOrbit() == null) return true;
        // the circular getters answer 0 for any orbit class but the three vanilla circular ones
        if (entity.getCircularOrbitPeriod() == 0f || entity.getCircularOrbitRadius() <= 0f) return false;
        return isPredictable(entity.getOrbitFocus(), depth + 1);
    }

    private static void predict(SectorEntityToken entity, float seconds, Vector2f out, int depth) {
        float period = entity.getOrbit() != null ? entity.getCircularOrbitPeriod() : 0f;
        SectorEntityToken focus = period != 0f ? entity.getOrbitFocus() : null;
        if (seconds == 0f || focus == null || depth > MAX_DEPTH) {
            out.set(entity.getLocation());
            return;
        }

        predict(focus, seconds, out, depth + 1);
        // CircularOrbit.advance: the angle falls by 360 degrees per period
        double angle = Math.toRadians(entity.getCircularOrbitAngle() - 360f * (seconds / SECONDS_PER_DAY) / period);
        float radius = entity.getCircularOrbitRadius();
        out.set(out.x + (float) Math.cos(angle) * radius, out.y + (float) Math.sin(angle) * radius);
    }
}
