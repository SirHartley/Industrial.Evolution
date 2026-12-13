package indevo.ambience.shuttletraffic;

import java.util.Random;

// trailSeconds: the trail shows where the rear was during that time, so its length is speed * trailSeconds
public record ShuttleLook(boolean glow, float trailAlpha, float trailWidth, float trailSeconds, float flicker, float tumbleRate) {

    public static final float CRAFT_TRAIL_SECONDS = 1.5f;
    public static final float POD_TRAIL_SECONDS = 0.8f;
    public static final float SERVICE_TRAIL_SECONDS = 1f;
    public static final float TRAIL_SECONDS_MIN = 0.7f;
    public static final float TRAIL_SECONDS_MAX = 1.4f;
    public static final float TRAIL_WIDTH_MIN = 0.8f;
    public static final float TRAIL_WIDTH_MAX = 1.3f;

    public static final ShuttleLook CRAFT = new ShuttleLook(true, 1f, 3f, CRAFT_TRAIL_SECONDS, 0.2f, 0f);
    public static final ShuttleLook SMUGGLER = new ShuttleLook(false, 0.3f, 3f, CRAFT_TRAIL_SECONDS, 0.2f, 0f);
    // quick hops: shorter trail, steadier glow
    public static final ShuttleLook SERVICE = new ShuttleLook(true, 1f, 3f, SERVICE_TRAIL_SECONDS, 0.05f, 0f);
    // a hull on tow: engines off
    public static final ShuttleLook TOWED = new ShuttleLook(false, 0f, 3f, CRAFT_TRAIL_SECONDS, 0f, 0f);
    public static final ShuttleLook HUNT = new ShuttleLook(true, 0.5f, 3f, CRAFT_TRAIL_SECONDS, 0.6f, 0f);

    // one craft's own trail: time and width as a share of the flight's look
    public ShuttleLook varied(Random random) {
        float seconds = TRAIL_SECONDS_MIN + random.nextFloat() * (TRAIL_SECONDS_MAX - TRAIL_SECONDS_MIN);
        float width = TRAIL_WIDTH_MIN + random.nextFloat() * (TRAIL_WIDTH_MAX - TRAIL_WIDTH_MIN);
        return new ShuttleLook(glow, trailAlpha, trailWidth * width, trailSeconds * seconds, flicker, tumbleRate);
    }

    // tumbleRate in degrees per second at ejection, it decays to 0 over the boost
    public static ShuttleLook pod(float tumbleRate) {
        return new ShuttleLook(true, 1f, 1.5f, POD_TRAIL_SECONDS, 0.2f, tumbleRate);
    }
}
