package indevo.industries.petshop.renderers;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import indevo.industries.petshop.memory.Pet;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

// the squids of one fleet: laps round it while it idles, flank slots while it moves, steered like the old escort wings (SteerMover)
public class WakePod {

    // su/s along the lap while the fleet idles
    private static final float LAP_SPEED = 16f;
    // su past the fleet radius, long and short axis of the lap
    private static final float LAP_OUT = 46f;
    private static final float LAP_IN = 30f;
    private static final float BREATH = 6f;
    private static final float BREATH_PERIOD = 9f;
    // su past the fleet radius on the flank, share of the radius behind the fleet centre
    private static final float FLANK_OUT = 24f;
    private static final float FLANK_BACK = 0.3f;
    // su past the fleet radius for a squid in the wake
    private static final float BACK_OUT = 34f;
    private static final float WEAVE = 3f;
    // fleet su/s where the lap starts to give way to the flank, and where the flank holds
    private static final float MOVE_LOW = 15f;
    private static final float MOVE_HIGH = 45f;
    private static final float HEADING_TURN = 120f;
    private static final float HEADING_MIN_SPEED = 4f;
    // su/s faster than its slot when it catches up, su/s2
    private static final float DASH = 55f;
    private static final float ACCEL = 240f;
    private static final float ARRIVE_SHARE = 0.8f;
    private static final float ARRIVE_GAIN = 3f;
    // deg/s, slower than TURN_MIN_SPEED keeps the facing
    private static final float TURN = 260f;
    private static final float TURN_MIN_SPEED = 4f;
    // jet pulses a second at rest and when catching up
    private static final float PULSE_IDLE = 0.7f;
    private static final float PULSE_DASH = 1.9f;
    // su forward per jet, more against the slot
    private static final float SURGE = 1.5f;
    private static final float SURGE_SPEED = 0.035f;
    private static final float SURGE_MAX = 4f;
    // further than this from its slot it comes out of the fleet again, after a teleport or a load
    private static final float LOST = 600f;

    final CampaignFleetAPI fleet;
    final List<WakeRider> riders = new ArrayList<>();
    private final Random random = new Random();
    private float heading;
    private float lap = 0f;
    private float time = 0f;
    private int next = 0;

    WakePod(CampaignFleetAPI fleet) {
        this.fleet = fleet;
        heading = fleet.getFacing();
    }

    // a fleet in hyperspace or elsewhere takes its squids aboard at once
    boolean isIn(LocationAPI here) {
        return fleet.isAlive() && here != null && !here.isHyperspace() && fleet.getContainingLocation() == here;
    }

    boolean isEmpty() {
        return riders.isEmpty();
    }

    // new pets come out of the fleet, pets no longer wanted swim back in
    void sync(List<Pet> pets) {
        for (Pet pet : pets) {
            WakeRider rider = find(pet);
            if (rider == null) riders.add(new WakeRider(pet, next++, fleet, random));
            else rider.comeBack();
        }

        for (WakeRider rider : riders) if (!pets.contains(rider.pet)) rider.goHome();
    }

    void advance(float dt, float sizeMult) {
        time += dt;
        Vector2f loc = fleet.getLocation();
        Vector2f vel = fleet.getVelocity();
        float speed = vel.length();
        if (speed > HEADING_MIN_SPEED) {
            float want = (float) Math.toDegrees(Math.atan2(vel.y, vel.x));
            heading += clamp(MathUtils.getShortestRotation(heading, want), -HEADING_TURN * dt, HEADING_TURN * dt);
        }

        float m = smooth(MOVE_LOW, MOVE_HIGH, speed);
        float hr = (float) Math.toRadians(heading);
        float cx = (float) Math.cos(hr);
        float cy = (float) Math.sin(hr);
        float r = fleet.getRadius();
        float a = r + LAP_OUT;
        float b = r + LAP_IN;
        float dTheta = LAP_SPEED / ((a + b) / 2f);
        lap += dTheta * dt;

        List<WakeRider> swim = new ArrayList<>();
        for (WakeRider rider : riders) if (rider.isSwimming()) swim.add(rider);
        if (m <= 0.02f) pickSides(swim, loc, cx, cy);

        for (WakeRider s : riders) {
            if (s.state == WakeRider.State.GONE) continue;

            float tx, ty, tvx, tvy;
            if (s.state == WakeRider.State.HOME) {
                tx = loc.x;
                ty = loc.y;
                tvx = vel.x;
                tvy = vel.y;
            } else {
                int n = Math.max(1, swim.size());
                int k = Math.max(0, swim.indexOf(s));
                // lap: an ellipse round the fleet turned to its heading, swelling slowly, with a dart outward now and then
                float th = lap + k * (float) Math.PI * 2f / n;
                float out = BREATH * (float) Math.sin(2 * Math.PI * time / BREATH_PERIOD + s.index * 2.1f);
                if (s.dart > 0f) {
                    out += s.dartOut * (float) Math.sin(Math.PI * (1f - s.dart / WakeRider.DART_TIME));
                    s.dart -= dt;
                } else if (m < 0.2f) {
                    s.dartWait -= dt;
                    if (s.dartWait <= 0f) {
                        s.dart = WakeRider.DART_TIME;
                        s.dartOut = WakeRider.DART_OUT_MIN + s.random.nextFloat() * (WakeRider.DART_OUT_MAX - WakeRider.DART_OUT_MIN);
                        s.dartWait = WakeRider.DART_MIN + s.random.nextFloat() * (WakeRider.DART_MAX - WakeRider.DART_MIN);
                    }
                }

                float sin = (float) Math.sin(th);
                float cos = (float) Math.cos(th);
                float lx = cos * (a + out);
                float ly = sin * (b + out);
                float lapX = loc.x + lx * cx - ly * cy;
                float lapY = loc.y + lx * cy + ly * cx;
                float lvx = -sin * (a + out) * dTheta;
                float lvy = cos * (b + out) * dTheta;
                float lapVX = vel.x + lvx * cx - lvy * cy;
                float lapVY = vel.y + lvx * cy + lvy * cx;

                // flank: beside the fleet a little behind its centre, a squid without a side in its wake
                float fx, fy;
                if (s.side != 0) {
                    fx = -FLANK_BACK * r;
                    fy = s.side * (r + FLANK_OUT + WEAVE * (float) Math.sin(0.8f * time + s.index * 1.7f));
                } else {
                    fx = -(r + BACK_OUT);
                    fy = WEAVE * (float) Math.sin(0.7f * time + s.index);
                }
                float flankX = loc.x + fx * cx - fy * cy;
                float flankY = loc.y + fx * cy + fy * cx;

                tx = lerp(lapX, flankX, m);
                ty = lerp(lapY, flankY, m);
                tvx = lerp(lapVX, vel.x, m);
                tvy = lerp(lapVY, vel.y, m);
            }

            steer(s, dt, tx, ty, tvx, tvy, loc);
            pulse(s, dt, vel, sizeMult);
        }

        riders.removeIf(s -> s.state == WakeRider.State.GONE);
    }

    private WakeRider find(Pet pet) {
        for (WakeRider rider : riders) if (rider.pet == pet) return rider;
        return null;
    }

    // sides follow where the squids are while the fleet idles, so none crosses the fleet when it sets off
    private static void pickSides(List<WakeRider> swim, Vector2f loc, float cx, float cy) {
        if (swim.isEmpty()) return;

        List<WakeRider> order = new ArrayList<>(swim);
        order.sort(Comparator.comparingDouble(s -> left(s, loc, cx, cy)));
        if (order.size() == 1) order.get(0).side = left(order.get(0), loc, cx, cy) >= 0f ? 1 : -1;
        else if (order.size() == 2) {
            order.get(0).side = -1;
            order.get(1).side = 1;
        } else {
            for (int j = 0; j < order.size(); j++) order.get(j).side = j == 0 ? -1 : j == order.size() - 1 ? 1 : 0;
        }
    }

    private static float left(WakeRider s, Vector2f loc, float cx, float cy) {
        return -(s.x - loc.x) * cy + (s.y - loc.y) * cx;
    }

    // velocity eases toward the slot's velocity plus an arrival speed, limited by acceleration
    private void steer(WakeRider s, float dt, float tx, float ty, float tvx, float tvy, Vector2f loc) {
        float rx = tx - s.x;
        float ry = ty - s.y;
        float dist = (float) Math.sqrt(rx * rx + ry * ry);
        if (dist > LOST && s.state != WakeRider.State.HOME) {
            s.emerge(fleet);
            return;
        }

        float slotSpeed = (float) Math.sqrt(tvx * tvx + tvy * tvy);
        float arrive = Math.min(DASH, Math.min((float) Math.sqrt(2f * ACCEL * ARRIVE_SHARE * dist), dist * ARRIVE_GAIN));
        float dvx = tvx - s.vx;
        float dvy = tvy - s.vy;
        if (dist > 0.01f) {
            dvx += rx / dist * arrive;
            dvy += ry / dist * arrive;
        }
        float dv = (float) Math.sqrt(dvx * dvx + dvy * dvy);
        float step = ACCEL * dt;
        if (dv > step) {
            dvx *= step / dv;
            dvy *= step / dv;
        }
        s.vx += dvx;
        s.vy += dvy;
        float speed = (float) Math.sqrt(s.vx * s.vx + s.vy * s.vy);
        float top = slotSpeed + DASH;
        if (speed > top) {
            s.vx *= top / speed;
            s.vy *= top / speed;
        }
        s.x += s.vx * dt;
        s.y += s.vy * dt;

        float fromFleet = (float) Math.sqrt((s.x - loc.x) * (s.x - loc.x) + (s.y - loc.y) * (s.y - loc.y));
        if (s.state == WakeRider.State.OUT) {
            s.alpha = Math.min(1f, fromFleet / WakeRider.FADE_LEN);
            if (s.alpha >= 1f) s.state = WakeRider.State.SWIM;
        } else if (s.state == WakeRider.State.HOME) {
            s.alpha = Math.min(s.alpha, fromFleet / WakeRider.FADE_LEN);
            if (fromFleet < 4f || s.alpha <= 0.02f) s.state = WakeRider.State.GONE;
        } else s.alpha = 1f;

        speed = (float) Math.sqrt(s.vx * s.vx + s.vy * s.vy);
        if (speed > TURN_MIN_SPEED) {
            float want = (float) Math.toDegrees(Math.atan2(s.vy, s.vx));
            s.facing += clamp(MathUtils.getShortestRotation(s.facing, want), -TURN * dt, TURN * dt);
        }
        s.rel = (float) Math.sqrt((s.vx - tvx) * (s.vx - tvx) + (s.vy - tvy) * (s.vy - tvy));
    }

    // jet pulses: a quick surge along the facing, then a glide back, zero on average so the slot holds
    // the trail frame moves with the fleet, so the trail stays short at any burn
    private static void pulse(WakeRider s, float dt, Vector2f vel, float sizeMult) {
        float k = clamp(s.rel / DASH, 0f, 1f);
        s.phase = (s.phase + lerp(PULSE_IDLE, PULSE_DASH, k) * dt) % 1f;
        float amp = Math.min(SURGE_MAX, SURGE + SURGE_SPEED * s.rel);
        float f = (float) Math.toRadians(s.facing);
        float sg = surge(s.phase) * amp;
        s.drawX = s.x + (float) Math.cos(f) * sg;
        s.drawY = s.y + (float) Math.sin(f) * sg;

        s.trail.shift(vel.x * dt, vel.y * dt);
        s.trail.advance(dt);
        s.trail.pushTrailIfDue(s.rearX(sizeMult), s.rearY(sizeMult));
    }

    private static float surge(float ph) {
        float jet = WakeRider.JET;
        float fwd = ph < jet ? 1f - (1f - ph / jet) * (1f - ph / jet) : 1f - (ph - jet) / (1f - jet);
        return fwd - 0.55f;
    }

    private static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : Math.min(v, hi);
    }

    private static float smooth(float lo, float hi, float v) {
        float t = clamp((v - lo) / (hi - lo), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
