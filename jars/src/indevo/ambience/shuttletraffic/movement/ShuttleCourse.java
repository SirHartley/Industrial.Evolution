package indevo.ambience.shuttletraffic.movement;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import indevo.ambience.shuttletraffic.ShuttleAnchor;
import org.lwjgl.util.vector.Vector2f;

// a fixed course to where the destination will be: static geometry in a flight frame that only moves with a body near that body
public class ShuttleCourse extends ShuttlePath.Segment {

    public interface Space {
        // how far a course stays from the body's centre, 0 when unknown
        float getClearance(SectorEntityToken body);

        // moves a world point out of the clearance of every other body, each where it is in that many seconds
        void pushClear(Vector2f point, float seconds, SectorEntityToken skipA, SectorEntityToken skipB, SectorEntityToken skipC);
    }

    // cruise speed in su/s, the share of it at a pad and the eased path length at each end, 0 for none
    public record Profile(float speed, float minEase, float launchLength, float landLength) {
    }

    public static class End {
        private final SectorEntityToken body;
        private final ShuttleAnchor anchor;
        private final float padAngle;
        private final float offsetX;
        private final float offsetY;
        private final float dirX;
        private final float dirY;

        private End(SectorEntityToken body, ShuttleAnchor anchor, float padAngle, float offsetX, float offsetY, float heading) {
            this.body = body;
            this.anchor = anchor;
            this.padAngle = padAngle;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.dirX = (float) Math.cos(Math.toRadians(heading));
            this.dirY = (float) Math.sin(Math.toRadians(heading));
        }

        // a pad on the anchor, padAngle degrees off the side the course leaves or arrives on
        public static End pad(ShuttleAnchor anchor, float padAngle) {
            return new End(anchor.entity, anchor, padAngle, 0f, 0f, 0f);
        }

        // a point that moves with body, or a fixed one for a null body, passed at heading degrees
        public static End point(SectorEntityToken body, Vector2f pos, float heading) {
            Vector2f loc = body != null ? body.getLocation() : null;
            return new End(body, null, 0f, pos.x - (loc != null ? loc.x : 0f), pos.y - (loc != null ? loc.y : 0f), heading);
        }

        private boolean isPad() {
            return anchor != null;
        }
    }

    public static final float HANDOVER = 250f;
    private static final float MIN_HANDOVER = 40f;
    private static final float GATE_RADIUS_MULT = 1.2f;
    private static final float GATE_EXTRA = 30f;
    private static final float PAD_HANDLE_EXTRA = 80f;
    // a craft only leaves ahead of a body or catches it from astern when it is this much faster
    private static final float AHEAD_RATIO = 1.15f;
    // and only when that side is within 60 degrees of the way to the other end
    private static final float AHEAD_COS = 0.5f;
    private static final float MIN_BODY_SPEED = 0.5f;
    private static final float BASE_ARC = 0.3f;
    private static final float WAYPOINT_SWEEP = 30f;
    private static final float WAYPOINT_DISTANCE = 2000f;
    private static final int MAX_WAYPOINTS = 6;
    private static final int MAX_TURN_POINTS = 3;
    private static final int MAX_POINTS = MAX_WAYPOINTS + 6 + MAX_TURN_POINTS * 2;
    private static final float TURN_MIN_RADIUS = 60f;
    private static final float TURN_MAX_RADIUS = 200f;
    // no turn points for a heading within 30 degrees of the way on
    private static final float TURN_SKIP_COS = 0.866f;
    private static final double TURN_MIN_SWEEP = Math.toRadians(25.0);
    private static final double TURN_MAX_SWEEP = Math.toRadians(300.0);
    private static final int MAX_CURVES = MAX_POINTS - 1;
    // every curve gets its own share of the table, or a short curve beside a long one would change the craft's speed inside one sample
    private static final int CURVE_SAMPLES = 16;
    private static final int SAMPLES = MAX_CURVES * CURVE_SAMPLES;
    private static final int EASE_STEPS = 16;
    private static final int ZONE_STEPS = 8;
    private static final int WARM_PLANS = 4;
    private static final float REAIM_INTERVAL = 1f;
    private static final float REAIM_TOLERANCE = 0.5f;
    // su per second the far end of a course moves at most when the meeting point changes
    public static final float REAIM_SPEED = 4f;

    private final End start;
    private final End end;
    private final Space space;
    private final float bendFrac;
    private final float gateSideA;
    private final float gateSideB;

    private Profile profile;
    private boolean planned = false;
    private boolean entered = false;
    private boolean launched = false;
    private boolean dirty = false;
    // the solve only needs lengths
    private boolean solving = false;
    private SectorEntityToken frame;
    private float launchAgo = 0f;
    private float flightTime = 0f;

    // points relative to the transit frame at launch, heading and handle lengths per point
    private int count = 0;
    private final float[] px = new float[MAX_POINTS];
    private final float[] py = new float[MAX_POINTS];
    private final float[] dx = new float[MAX_POINTS];
    private final float[] dy = new float[MAX_POINTS];
    private final float[] hIn = new float[MAX_POINTS];
    private final float[] hOut = new float[MAX_POINTS];
    // handle lengths a turn fixed, 0 for none; free points take their heading from their neighbours
    private final float[] setIn = new float[MAX_POINTS];
    private final float[] setOut = new float[MAX_POINTS];
    private final boolean[] free = new boolean[MAX_POINTS];
    private final float[] arcX = new float[MAX_TURN_POINTS];
    private final float[] arcY = new float[MAX_TURN_POINTS];
    private final float[] arcDx = new float[MAX_TURN_POINTS];
    private final float[] arcDy = new float[MAX_TURN_POINTS];
    private float arcHandle = 0f;
    private final float[] wayX = new float[MAX_WAYPOINTS];
    private final float[] wayY = new float[MAX_WAYPOINTS];
    // what is left of the move to the new meeting point and each point's share of it
    private float aimX = 0f;
    private float aimY = 0f;
    private final float[] aimWeight = new float[MAX_POINTS];
    private boolean aimed = false;
    private boolean aimRigid = false;
    private float aimRate = 0f;
    private int transitStart = 0;
    private int transitEnd = 0;

    private boolean zoneA = false;
    private boolean zoneB = false;
    private float handoverA = 0f;
    private float handoverB = 0f;
    // path length from the start pad to its gate, and from the destination's gate to its pad
    private float firstLength = 0f;
    private float lastLength = 0f;
    private float uAx = 1f;
    private float uAy = 0f;
    private float signB = -1f;
    // where the destination body sits in course coordinates
    private float centerBx = 0f;
    private float centerBy = 0f;
    private float driftAx = 0f;
    private float driftAy = 0f;

    // how far the flight frame moved against the transit frame since launch
    private final Vector2f drift = new Vector2f();
    private final Vector2f lastA = new Vector2f();
    private final Vector2f lastB = new Vector2f();
    private boolean lastKnown = false;
    private float lastStamp = Float.NaN;
    private float rescale = 1f;
    private float reaimTimer = REAIM_INTERVAL;

    private final float[] slopeStart = new float[SAMPLES];
    private final float[] slopeEnd = new float[SAMPLES];
    private final float[] ease = new float[EASE_STEPS + 1];
    // the origin at launch and the destination when the plan was made, against the transit frame
    private final Vector2f a0 = new Vector2f();
    private final Vector2f b0 = new Vector2f();
    private final Vector2f tmp = new Vector2f();
    private final Vector2f tmp2 = new Vector2f();
    private final Vector2f tmp3 = new Vector2f();

    // bendFrac bows the transit sideways by that share of its length, the gate sides are -1 to 1
    public ShuttleCourse(End start, End end, Space space, float bendFrac, float gateSideA, float gateSideB) {
        super(SAMPLES);
        this.start = start;
        this.end = end;
        this.space = space;
        this.bendFrac = bendFrac;
        this.gateSideA = gateSideA;
        this.gateSideB = gateSideB;
    }

    @Override
    public void prepare(Profile profile, boolean first, boolean last) {
        plan(new Profile(profile.speed(), profile.minEase(), first ? profile.launchLength() : 0f, last ? profile.landLength() : 0f), 0f);
        entered = first;
    }

    // a course after a lap is planned again from where the bodies are when the craft gets to it
    @Override
    public void enter() {
        if (entered || profile == null) return;

        entered = true;
        launched = true;
        plan(profile, 0f);
    }

    // a craft placed mid flight gets the course of a launch as long ago as it takes to fly that far on it
    @Override
    public float warm(float fraction) {
        if (!planned) return -1f;

        // the course of an earlier launch is another course, so the time is closed in on over a few plans
        float ago = getTimeAt(fraction * getLength());
        for (int i = 0; i < WARM_PLANS; i++) {
            plan(profile, ago);
            if (i < WARM_PLANS - 1) ago = (ago + getTimeAt(fraction * getLength())) * 0.5f;
        }

        float lo = 0f;
        float hi = getLength();
        for (int i = 0; i < 16; i++) {
            float mid = (lo + hi) * 0.5f;
            if (getTimeAt(mid) < ago) lo = mid;
            else hi = mid;
        }

        getPlannedDrift(lo, drift);
        entered = true;
        launched = true;
        return getLength() > 0f ? lo / getLength() : 0f;
    }

    @Override
    public float advance(float fraction, float amount, float stamp) {
        if (!planned) return fraction;
        if (stamp == lastStamp) return Math.min(1f, fraction * rescale);
        lastStamp = stamp;
        rescale = 1f;

        // a craft held on its pad after the plan was made launches on a new one
        if (!launched) {
            launched = true;
            if (fraction <= 0f && (hasMoved(start, a0) || hasMoved(end, b0))) plan(profile, 0f);
        }

        float distance = fraction * getLength();
        float shareA = getShareA(distance);
        float shareB = getShareB(distance);
        if (zoneA) getRelative(start.body, tmp);
        if (zoneB) getRelative(end.body, tmp2);
        if (lastKnown) {
            if (zoneA) drift.set(drift.x + (tmp.x - lastA.x) * shareA, drift.y + (tmp.y - lastA.y) * shareA);
            if (zoneB) drift.set(drift.x + (tmp2.x - lastB.x) * shareB, drift.y + (tmp2.y - lastB.y) * shareB);
        }
        if (zoneA) lastA.set(tmp);
        if (zoneB) lastB.set(tmp2);
        lastKnown = true;

        // the points ahead creep toward the new meeting point every frame, the table follows once per re-aim
        float left = length(aimX, aimY);
        if (left > 0f) {
            float step = Math.min(1f, aimRate * amount / left);
            float moveX = aimX * step;
            float moveY = aimY * step;
            aimX -= moveX;
            aimY -= moveY;
            if (aimRigid) {
                drift.set(drift.x + moveX, drift.y + moveY);
            } else {
                centerBx += moveX;
                centerBy += moveY;
                for (int i = 1; i < count; i++) {
                    px[i] += moveX * aimWeight[i];
                    py[i] += moveY * aimWeight[i];
                }
                setHandles();
                aimed = true;
            }
        }

        reaimTimer -= amount;
        if (reaimTimer > 0f) return fraction;

        reaimTimer = REAIM_INTERVAL;
        if (aimed) {
            // the craft stays where it is on the curve when the table catches up with the moved points
            aimed = false;
            float t = getT(distance);
            rebuildNow();
            float moved = getDistanceAt(t);
            if (distance > 0f && getLength() > 0f) rescale = moved / getLength() / fraction;
            distance = moved;
        }

        reaim(distance);
        return Math.min(1f, fraction * rescale);
    }

    @Override
    public void evaluate(float t, Vector2f out) {
        if (count < 2) {
            out.set(0f, 0f);
            return;
        }

        float scaled = Math.max(0f, Math.min(1f, t)) * MAX_CURVES;
        int i = (int) scaled;
        float local = scaled - i;
        if (i >= count - 1) {
            i = count - 2;
            local = 1f;
        }
        float u = 1f - local;
        float a = u * u * u;
        float b = 3f * u * u * local;
        float c = 3f * u * local * local;
        float d = local * local * local;
        float x = a * px[i] + b * (px[i] + dx[i] * hOut[i]) + c * (px[i + 1] - dx[i + 1] * hIn[i + 1]) + d * px[i + 1];
        float y = a * py[i] + b * (py[i] + dy[i] * hOut[i]) + c * (py[i + 1] - dy[i + 1] * hIn[i + 1]) + d * py[i + 1];

        if (frame != null) {
            Vector2f loc = frame.getLocation();
            x += loc.x;
            y += loc.y;
        }

        out.set(x + drift.x, y + drift.y);
    }

    @Override
    public SectorEntityToken getStartFrame() {
        return zoneA ? start.body : frame;
    }

    @Override
    public SectorEntityToken getEndFrame() {
        return zoneB ? end.body : frame;
    }

    @Override
    public SectorEntityToken getFrame(float t) {
        float distance = getDistance(t);
        if (getShareA(distance) >= 0.5f) return start.body;
        if (getShareB(distance) >= 0.5f) return end.body;
        return frame;
    }

    private boolean hasMoved(End end, Vector2f planned) {
        if (end.body == null || end.body == frame) return false;

        getRelative(end.body, tmp);
        return Math.abs(tmp.x - planned.x) + Math.abs(tmp.y - planned.y) > 1f;
    }

    public boolean isPlanned() {
        return planned;
    }

    public float getFlightTime() {
        return flightTime;
    }

    public SectorEntityToken getTransitFrame() {
        return frame;
    }

    // share of the origin body's movement the craft takes at that path distance
    public float getShareA(float distance) {
        if (!zoneA) return 0f;
        if (distance <= firstLength) return 1f;
        if (distance >= firstLength + handoverA) return 0f;
        return 1f - smooth((distance - firstLength) / handoverA);
    }

    public float getShareB(float distance) {
        if (!zoneB) return 0f;

        float toGo = getLength() - distance;
        if (toGo <= lastLength) return 1f;
        if (toGo >= lastLength + handoverB) return 0f;
        return 1f - smooth((toGo - lastLength) / handoverB);
    }

    // the table only changes with the geometry, the flight frame moves the course as a whole
    @Override
    void rebuild(Vector2f prev, Vector2f next) {
        if (!dirty) return;

        dirty = false;
        super.rebuild(prev, next);
        for (int i = 0; i < SAMPLES && !solving; i++) {
            int curve = i / CURVE_SAMPLES;
            float span = cumulative[i + 1] - cumulative[i];
            if (curve >= count - 1 || span <= 0f) {
                slopeStart[i] = 1f;
                slopeEnd[i] = 1f;
                continue;
            }

            int at = i - curve * CURVE_SAMPLES;
            slopeStart[i] = getSlope(curve, at / (float) CURVE_SAMPLES, span);
            slopeEnd[i] = getSlope(curve, (at + 1) / (float) CURVE_SAMPLES, span);
        }
    }

    // a curve is not flown at an even rate of t, so t inside a sample follows the curve's own rate at both ends of it
    @Override
    float getT(float distance) {
        float total = getLength();
        if (total <= 0f || distance <= 0f) return 0f;
        if (distance >= total) return 1f;

        int lo = 0;
        int hi = SAMPLES;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (cumulative[mid] <= distance) lo = mid;
            else hi = mid;
        }

        float span = cumulative[hi] - cumulative[lo];
        if (span <= 0f) return lo / (float) SAMPLES;

        float x = (distance - cumulative[lo]) / span;
        float x2 = x * x;
        float x3 = x2 * x;
        float frac = (x3 - 2f * x2 + x) * slopeStart[lo] + (3f * x2 - 2f * x3) + (x3 - x2) * slopeEnd[lo];
        return (lo + Math.max(0f, Math.min(1f, frac))) / SAMPLES;
    }

    // the distance getT answers t for
    private float getDistanceAt(float t) {
        int sample = Math.max(0, Math.min(SAMPLES - 1, (int) (t * SAMPLES)));
        float lo = cumulative[sample];
        float hi = cumulative[sample + 1];
        for (int i = 0; i < 14 && hi - lo > 0.001f; i++) {
            float mid = (lo + hi) * 0.5f;
            if (getT(mid) < t) lo = mid;
            else hi = mid;
        }

        return (lo + hi) * 0.5f;
    }

    // how fast the share of a sample grows with the share of its length flown, at local on its curve
    private float getSlope(int i, float local, float span) {
        getDerivative(i, local, tmp);
        float rate = tmp.length() / CURVE_SAMPLES;
        return rate > 0f ? Math.max(0.2f, Math.min(3f, span / rate)) : 1f;
    }

    private void getDerivative(int i, float local, Vector2f out) {
        float u = 1f - local;
        float ax = dx[i] * hOut[i];
        float ay = dy[i] * hOut[i];
        float bx = px[i + 1] - dx[i + 1] * hIn[i + 1] - px[i] - ax;
        float by = py[i + 1] - dy[i + 1] * hIn[i + 1] - py[i] - ay;
        float cx = dx[i + 1] * hIn[i + 1];
        float cy = dy[i + 1] * hIn[i + 1];
        out.set(3f * (u * u * ax + 2f * u * local * bx + local * local * cx), 3f * (u * u * ay + 2f * u * local * by + local * local * cy));
    }

    @Override
    public boolean getTangent(float t, Vector2f out) {
        if (count < 2) return false;

        float scaled = Math.max(0f, Math.min(1f, t)) * MAX_CURVES;
        int i = (int) scaled;
        float local = scaled - i;
        if (i >= count - 1) {
            i = count - 2;
            local = 1f;
        }

        getDerivative(i, local, out);
        float len = out.length();
        if (len < 0.0001f) return false;

        out.scale(1f / len);
        return true;
    }

    private void plan(Profile profile, float launchAgo) {
        this.profile = profile;
        this.launchAgo = launchAgo;
        frame = ShuttleOrbits.getCommonFrame(start.body, end.body);
        zoneA = start.body != null && start.body != frame;
        zoneB = end.body != null && end.body != frame;
        buildEase(profile.minEase());

        float t0 = -launchAgo;
        float speed = Math.max(1f, profile.speed());
        getBody(end, 0f, b0);
        getBody(start, t0, a0);
        getBody(end, t0, tmp);
        float direct = Math.max(1f, length(tmp.x + end.offsetX - a0.x - start.offsetX, tmp.y + end.offsetY - a0.y - start.offsetY) / speed);

        getBody(end, t0 + direct, tmp);
        float chord = Math.max(1f, length(tmp.x + end.offsetX - a0.x - start.offsetX, tmp.y + end.offsetY - a0.y - start.offsetY));

        handoverA = 0f;
        handoverB = 0f;
        float room = (chord - getGateDistance(start) - getGateDistance(end)) / 3f;
        float handover = Math.max(MIN_HANDOVER, Math.min(HANDOVER, room));
        if (zoneA) handoverA = handover;
        if (zoneB) handoverB = handover;

        // the direct time is a poor guess for a fast moon, so the sides are picked again at the solved time
        float time = direct;
        for (int pass = 0; pass < 2; pass++) {
            if (!pickSides(t0, time, speed) && pass > 0) break;

            // the points before the transit do not depend on the flight time once a hand over fixes their side
            firstLength = 0f;
            driftAx = 0f;
            driftAy = 0f;
            build(t0, time);
            if (zoneA) {
                firstLength = start.isPad() ? getCurveLength(0) : 0f;
                getDriftA(t0, firstLength + handoverA, tmp);
                driftAx = tmp.x;
                driftAy = tmp.y;
            }

            solving = true;
            time = solve(t0, time);
            solving = false;
        }

        build(t0, time);
        rebuildNow();
        flightTime = getTotalTime(getLength());

        drift.set(0f, 0f);
        lastKnown = false;
        reaimTimer = REAIM_INTERVAL;
        aimX = 0f;
        aimY = 0f;
        aimed = false;
        planned = true;
    }

    // the flight time at which the course is as long as the craft flies in that time: bracketed from the direct time, then closed in by false position
    private float solve(float t0, float direct) {
        float step = Math.max(4f, direct * 0.15f);
        float lo = direct;
        float errorLo = getTimeError(t0, lo);
        float hi = lo;
        float errorHi = errorLo;
        if (errorLo > 0f) {
            for (int i = 0; i < 60 && errorHi > 0f; i++) {
                lo = hi;
                errorLo = errorHi;
                hi += step;
                errorHi = getTimeError(t0, hi);
            }
            if (errorHi > 0f) return hi;
        } else {
            for (int i = 0; i < 6 && errorLo <= 0f && lo > 1f; i++) {
                hi = lo;
                errorHi = errorLo;
                lo = Math.max(1f, lo - step);
                errorLo = getTimeError(t0, lo);
            }
            if (errorLo <= 0f) return lo;
        }

        float time = hi;
        for (int i = 0; i < 6 && hi - lo > 0.02f; i++) {
            time = lo + (hi - lo) * errorLo / (errorLo - errorHi);
            float error = getTimeError(t0, time);
            if (Math.abs(error) < 0.02f) break;

            // halving the kept end's error stops false position from stalling on one side
            if (error > 0f) {
                lo = time;
                errorLo = error;
                errorHi *= 0.5f;
            } else {
                hi = time;
                errorHi = error;
                errorLo *= 0.5f;
            }
        }

        return time;
    }

    private float getTimeError(float t0, float time) {
        build(t0, time);
        rebuildNow();
        return getTotalTime(getLength()) - time;
    }

    private void rebuildNow() {
        dirty = true;
        rebuild(tmp2, tmp3);
    }

    private boolean pickSides(float t0, float time, float speed) {
        getBody(end, t0 + time, tmp);
        float cx = tmp.x + end.offsetX - a0.x - start.offsetX;
        float cy = tmp.y + end.offsetY - a0.y - start.offsetY;
        float chord = Math.max(1f, length(cx, cy));
        cx /= chord;
        cy /= chord;

        float oldAx = uAx;
        float oldAy = uAy;
        float oldB = signB;
        if (zoneA) pickDeparture(t0, speed, cx, cy);
        if (zoneB) pickArrival(t0 + time, speed, cx, cy);
        return uAx * oldAx + uAy * oldAy < 0.99f || signB != oldB;
    }

    // astern of the body, ahead only for a craft fast enough to pull away on that side
    private void pickDeparture(float t0, float speed, float cx, float cy) {
        if (!start.isPad()) {
            uAx = start.dirX;
            uAy = start.dirY;
            return;
        }

        getVelocity(start.body, t0 + getTimeFromStart(getGateDistance(start) + handoverA * 0.5f), tmp);
        float bodySpeed = tmp.length();
        if (bodySpeed <= MIN_BODY_SPEED) {
            uAx = cx;
            uAy = cy;
            return;
        }

        float vx = tmp.x / bodySpeed;
        float vy = tmp.y / bodySpeed;
        float sign = speed > bodySpeed * AHEAD_RATIO && vx * cx + vy * cy > AHEAD_COS ? 1f : -1f;
        uAx = vx * sign;
        uAy = vy * sign;
    }

    // head on, from astern only for a craft fast enough to catch the body
    private void pickArrival(float arrival, float speed, float cx, float cy) {
        if (!end.isPad()) return;

        getVelocity(end.body, arrival, tmp);
        float bodySpeed = tmp.length();
        signB = bodySpeed > MIN_BODY_SPEED && speed > bodySpeed * AHEAD_RATIO && tmp.x * cx + tmp.y * cy > AHEAD_COS * bodySpeed ? 1f : -1f;
    }

    private void build(float t0, float time) {
        float arrival = t0 + time;
        getBody(end, arrival, tmp);
        float bx = tmp.x;
        float by = tmp.y;
        float cx = bx + end.offsetX - a0.x - start.offsetX;
        float cy = by + end.offsetY - a0.y - start.offsetY;
        float chord = Math.max(1f, length(cx, cy));
        cx /= chord;
        cy /= chord;

        count = 0;
        if (start.isPad()) {
            float ux = zoneA ? uAx : cx;
            float uy = zoneA ? uAy : cy;
            float radius = start.anchor.getRadius();
            double angle = Math.toRadians(start.padAngle);
            float padX = ux * (float) Math.cos(angle) - uy * (float) Math.sin(angle);
            float padY = ux * (float) Math.sin(angle) + uy * (float) Math.cos(angle);
            float depth = radius * start.anchor.getPadDepth();
            add(a0.x + padX * depth, a0.y + padY * depth, padX, padY);

            if (zoneA) {
                float gate = radius * GATE_RADIUS_MULT + GATE_EXTRA;
                float side = gateSideA * (radius * 0.4f + 20f);
                float gx = a0.x + ux * gate - uy * side;
                float gy = a0.y + uy * gate + ux * side;
                add(gx, gy, ux, uy);
                add(gx + ux * handoverA, gy + uy * handoverA, ux, uy);
            }
        } else {
            float sx = a0.x + start.offsetX;
            float sy = a0.y + start.offsetY;
            add(sx, sy, start.dirX, start.dirY);
            if (zoneA) add(sx + start.dirX * handoverA, sy + start.dirY * handoverA, start.dirX, start.dirY);
        }

        // the arrival points around the body's centre, then that centre from the body at arrival less what the frame drifts
        float ux = cx;
        float uy = cy;
        if (zoneB && end.isPad()) {
            getVelocity(end.body, arrival - getTimeToGo(getGateDistance(end) + handoverB * 0.5f), tmp);
            float bodySpeed = tmp.length();
            if (bodySpeed > MIN_BODY_SPEED) {
                ux = tmp.x / bodySpeed * signB;
                uy = tmp.y / bodySpeed * signB;
            }
        } else if (!end.isPad()) {
            ux = end.dirX;
            uy = end.dirY;
        }

        float endX;
        float endY;
        float endDirX;
        float endDirY;
        float gateX = 0f;
        float gateY = 0f;
        float endRadius = 0f;
        if (end.isPad()) {
            endRadius = end.anchor.getRadius();
            double angle = Math.toRadians(end.padAngle);
            float padX = -ux * (float) Math.cos(angle) + uy * (float) Math.sin(angle);
            float padY = -ux * (float) Math.sin(angle) - uy * (float) Math.cos(angle);
            float depth = endRadius * end.anchor.getPadDepth();
            endX = padX * depth;
            endY = padY * depth;
            endDirX = -padX;
            endDirY = -padY;

            float gate = endRadius * GATE_RADIUS_MULT + GATE_EXTRA;
            float side = gateSideB * (endRadius * 0.4f + 20f);
            gateX = -ux * gate - uy * side;
            gateY = -uy * gate + ux * side;
        } else {
            endX = end.offsetX;
            endY = end.offsetY;
            endDirX = end.dirX;
            endDirY = end.dirY;
        }

        boolean gated = zoneB && end.isPad();
        lastLength = 0f;
        if (gated) {
            float span = length(endX - gateX, endY - gateY);
            lastLength = getCurveLength(gateX, gateY, ux, uy, span * 0.35f, endX, endY, endDirX, endDirY, Math.min(endRadius + PAD_HANDLE_EXTRA, span * 0.45f));
        }

        centerBx = bx - driftAx;
        centerBy = by - driftAy;
        if (zoneB) {
            getDriftB(arrival, lastLength + handoverB, 0f, tmp);
            centerBx -= tmp.x;
            centerBy -= tmp.y;
        }

        float firstX = centerBx + endX;
        float firstY = centerBy + endY;
        if (gated) {
            firstX = centerBx + gateX - ux * handoverB;
            firstY = centerBy + gateY - uy * handoverB;
        } else if (zoneB) {
            firstX -= ux * handoverB;
            firstY -= uy * handoverB;
        }

        // the waypoints first: the turns at both ends aim at the nearest one, so the craft leaves a turn already on its way
        int last = count - 1;
        int ways = getTransit(px[last], py[last], firstX, firstY, t0, time);

        // a wide turn off the departure line, pads on the transit frame's own body need none
        if (zoneA || !start.isPad()) {
            int turn = getTurn(px[last], py[last], dx[last], dy[last], ways > 0 ? wayX[0] : firstX, ways > 0 ? wayY[0] : firstY);
            for (int i = 0; i < turn; i++) {
                setOut[count - 1] = arcHandle;
                add(arcX[i], arcY[i], arcDx[i], arcDy[i]);
                setIn[count - 1] = arcHandle;
            }
        }
        transitStart = count - 1;
        for (int i = 0; i < ways; i++) add(wayX[i], wayY[i], 0f, 0f);

        // and one onto the arrival line, found backward from it
        int turn = 0;
        if (zoneB || !end.isPad()) turn = getTurn(firstX, firstY, zoneB ? -ux : -endDirX, zoneB ? -uy : -endDirY, px[count - 1], py[count - 1]);

        transitEnd = count;
        for (int i = turn - 1; i >= 0; i--) {
            add(arcX[i], arcY[i], -arcDx[i], -arcDy[i]);
            setOut[count - 1] = arcHandle;
            if (i < turn - 1) setIn[count - 1] = arcHandle;
        }

        // the point the last turn ends on: the start of the hand over, or the end itself
        if (zoneB) add(firstX, firstY, ux, uy);
        if (gated) add(centerBx + gateX, centerBy + gateY, ux, uy);
        if (zoneB || end.isPad()) add(centerBx + endX, centerBy + endY, endDirX, endDirY);
        else add(firstX, firstY, endDirX, endDirY);
        if (turn > 0) setIn[transitEnd + turn] = arcHandle;

        setHandles();
    }

    // the points of a turn of one radius from (x, y) heading (hx, hy) until the craft heads for (qx, qy), into the arc arrays; returns how many
    private int getTurn(float x, float y, float hx, float hy, float qx, float qy) {
        float tx = qx - x;
        float ty = qy - y;
        float dist = length(tx, ty);
        if (dist < 1f || (hx * tx + hy * ty) / dist > TURN_SKIP_COS) return 0;

        float radius = Math.max(TURN_MIN_RADIUS, Math.min(TURN_MAX_RADIUS, dist * 0.2f));
        float side = hx * ty - hy * tx >= 0f ? 1f : -1f;
        float centerX = x - hy * side * radius;
        float centerY = y + hx * side * radius;
        float wx = qx - centerX;
        float wy = qy - centerY;
        float reach = length(wx, wy);
        if (reach <= radius * 1.05f) return 0;

        double from = Math.atan2(y - centerY, x - centerX);
        double sweep = side * (Math.atan2(wy, wx) - side * Math.acos(radius / reach) - from);
        while (sweep < 0.0) sweep += Math.PI * 2.0;
        while (sweep >= Math.PI * 2.0) sweep -= Math.PI * 2.0;
        if (sweep < TURN_MIN_SWEEP || sweep > TURN_MAX_SWEEP) return 0;

        int steps = Math.min(MAX_TURN_POINTS, (int) Math.ceil(sweep / (Math.PI * 0.5)));
        double step = sweep / steps;
        // handle length of a cubic that follows a circular arc
        arcHandle = (float) (4.0 / 3.0 * Math.tan(step / 4.0) * radius);
        for (int i = 0; i < steps; i++) {
            double angle = from + side * step * (i + 1);
            arcX[i] = centerX + (float) Math.cos(angle) * radius;
            arcY[i] = centerY + (float) Math.sin(angle) * radius;
            arcDx[i] = -(float) Math.sin(angle) * side;
            arcDy[i] = (float) Math.cos(angle) * side;
        }

        return steps;
    }

    // the waypoints between two points, into the way arrays: the chord pulled toward a spiral around the transit frame's body; returns how many
    private int getTransit(float fromX, float fromY, float toX, float toY, float t0, float time) {
        // the transit is flown after the origin's hand over, so it sits that drift further in the transit frame
        fromX += driftAx;
        fromY += driftAy;
        toX += driftAx;
        toY += driftAy;
        float span = length(toX - fromX, toY - fromY);

        boolean centered = frame != null && start.body != frame && end.body != frame;
        float clearance = centered ? space.getClearance(frame) : 0f;
        float ra = length(fromX, fromY);
        float rb = length(toX, toY);
        boolean polar = frame != null && ra > 1f && rb > 1f;
        float angleA = (float) Math.atan2(fromY, fromX);
        float sweep = polar ? wrap((float) Math.atan2(toY, toX) - angleA) : 0f;

        int waypoints = Math.round(Math.max((float) Math.toDegrees(Math.abs(sweep)) / WAYPOINT_SWEEP, span / WAYPOINT_DISTANCE));
        if (span > 600f) waypoints = Math.max(1, waypoints);
        waypoints = Math.min(MAX_WAYPOINTS, waypoints);
        if (waypoints <= 0 || span < 1f) return 0;

        float nx = -(toY - fromY) / span;
        float ny = (toX - fromX) / span;
        float bend = bendFrac * span * 0.5f;

        float arc = polar ? BASE_ARC : 0f;
        if (polar && clearance > 0f) {
            for (; arc < 1f; arc += 0.1f) {
                boolean clear = true;
                for (int i = 1; i < 12 && clear; i++) {
                    getTransitPoint(i / 12f, fromX, fromY, toX, toY, nx, ny, bend, ra, rb, angleA, sweep, arc, tmp);
                    clear = tmp.length() >= clearance;
                }
                if (clear) break;
            }
            arc = Math.min(1f, arc);
        }

        for (int i = 1; i <= waypoints; i++) {
            float u = i / (waypoints + 1f);
            float seconds = t0 + time * (0.1f + 0.8f * u);
            getTransitPoint(u, fromX, fromY, toX, toY, nx, ny, bend, ra, rb, angleA, sweep, arc, tmp);
            ShuttleOrbits.predict(frame, seconds, tmp2);
            tmp.set(tmp.x + tmp2.x, tmp.y + tmp2.y);
            space.pushClear(tmp, seconds, start.body, end.body, centered ? null : frame);
            wayX[i - 1] = tmp.x - tmp2.x - driftAx;
            wayY[i - 1] = tmp.y - tmp2.y - driftAy;
        }

        return waypoints;
    }

    private static void getTransitPoint(float u, float fromX, float fromY, float toX, float toY, float nx, float ny, float bend, float ra, float rb,
                                        float angleA, float sweep, float arc, Vector2f out) {
        float bow = bend * (float) Math.sin(Math.PI * u);
        float x = fromX + (toX - fromX) * u + nx * bow;
        float y = fromY + (toY - fromY) * u + ny * bow;
        if (arc > 0f) {
            float radius = ra + (rb - ra) * u;
            double angle = angleA + sweep * u;
            x += ((float) Math.cos(angle) * radius - x) * arc;
            y += ((float) Math.sin(angle) * radius - y) * arc;
        }

        out.set(x, y);
    }

    // waypoints head along the line between their neighbours, handles are a third of the way to the next point unless a turn or a pad set them
    private void setHandles() {
        for (int i = 1; i < count - 1; i++) {
            if (!free[i]) continue;

            float tx = px[i + 1] - px[i - 1];
            float ty = py[i + 1] - py[i - 1];
            float len = Math.max(0.001f, length(tx, ty));
            dx[i] = tx / len;
            dy[i] = ty / len;
        }

        for (int i = 0; i < count - 1; i++) {
            float span = length(px[i + 1] - px[i], py[i + 1] - py[i]);
            float lx = (px[i + 1] - px[i]) / Math.max(1f, span);
            float ly = (py[i + 1] - py[i]) / Math.max(1f, span);
            // a fixed heading that points away from the next point needs a longer handle for a wide turn
            hOut[i] = setOut[i] > 0f ? setOut[i] : span * (free[i] ? 1f / 3f : getTurnHandle(dx[i] * lx + dy[i] * ly));
            hIn[i + 1] = setIn[i + 1] > 0f ? setIn[i + 1] : span * (free[i + 1] ? 1f / 3f : getTurnHandle(dx[i + 1] * lx + dy[i + 1] * ly));
        }

        if (start.isPad() && count > 1) {
            float span = length(px[1] - px[0], py[1] - py[0]);
            hOut[0] = Math.min(start.anchor.getRadius() + PAD_HANDLE_EXTRA, span * 0.45f);
            if (zoneA) hIn[1] = span * 0.35f;
        }

        if (end.isPad() && count > 1) {
            int last = count - 1;
            float span = length(px[last] - px[last - 1], py[last] - py[last - 1]);
            hIn[last] = Math.min(end.anchor.getRadius() + PAD_HANDLE_EXTRA, span * 0.45f);
            if (zoneB) hOut[last - 1] = span * 0.35f;
        }
    }

    private static float getTurnHandle(float dot) {
        return dot >= 0.3f ? 1f / 3f : 1f / 3f + 0.25f * (0.3f - dot) / 1.3f;
    }

    private void add(float x, float y, float dirX, float dirY) {
        px[count] = x;
        py[count] = y;
        dx[count] = dirX;
        dy[count] = dirY;
        free[count] = dirX == 0f && dirY == 0f;
        setOut[count] = 0f;
        setIn[count] = 0f;
        count++;
    }

    // where the destination will be when the craft gets there: the far end moves there in full, the points ahead by their share of the way
    private void reaim(float distance) {
        aimX = 0f;
        aimY = 0f;
        float total = getLength();
        float toGo = total - distance;
        // the plan is new while the craft is still handed over by its origin
        if (toGo <= 1f || (zoneA && distance < firstLength + handoverA)) return;

        float arrival = getTimeToGo(toGo);
        getBody(end, arrival, tmp);
        float wantX = tmp.x - drift.x;
        float wantY = tmp.y - drift.y;

        if (zoneB) {
            getDriftB(arrival, Math.min(toGo, lastLength + handoverB), 0f, tmp);
            wantX -= tmp.x;
            wantY -= tmp.y;
        }

        float missX = wantX - centerBx;
        float missY = wantY - centerBy;
        if (length(missX, missY) < REAIM_TOLERANCE) return;

        // on the arrival points the course moves as a whole, its turn and hand over line keep their shape
        float scaled = getT(distance) * MAX_CURVES;
        int curve = Math.min(count - 2, (int) scaled);
        aimRigid = curve >= transitEnd;
        aimX = missX;
        aimY = missY;
        aimRate = Math.min(REAIM_SPEED, length(aimX, aimY) / REAIM_INTERVAL);
        if (aimRigid) return;

        for (int i = 1; i < count; i++) {
            float at = getDistance(i / (float) MAX_CURVES);
            aimWeight[i] = at <= distance ? 0f : i >= transitEnd ? 1f : (at - distance) / toGo;
        }
        if (end.body == null) return;

        // a far end moved along the course changes the arrival time and with it where the body is, so the move allows for that;
        // the craft's own curve carries it along by part of the move, only the rest changes the way to go
        evaluate(getT(distance), tmp);
        float alongX = centerBx + drift.x - tmp.x;
        float alongY = centerBy + drift.y - tmp.y;
        if (frame != null) {
            alongX += frame.getLocation().x;
            alongY += frame.getLocation().y;
        }
        float along = Math.max(1f, length(alongX, alongY));
        alongX /= along;
        alongY /= along;
        float ahead = 1f - aimWeight[curve + 1] * smooth(scaled - curve);
        float speed = Math.max(1f, profile.speed());
        getVelocity(end.body, arrival, tmp);
        float gain = ahead * (alongX * missX + alongY * missY) / Math.max(speed * 0.25f, speed - ahead * (alongX * tmp.x + alongY * tmp.y));
        aimX += tmp.x * gain;
        aimY += tmp.y * gain;
        aimRate = Math.min(REAIM_SPEED, length(aimX, aimY) / REAIM_INTERVAL);
    }

    // what the frame picks up from the origin body between launch and path distance to
    private void getDriftA(float t0, float to, Vector2f out) {
        float x = 0f;
        float y = 0f;
        float glued = Math.min(to, firstLength);
        if (glued > 0f) {
            getRelative(start.body, t0, tmp2);
            getRelative(start.body, t0 + getTimeFromStart(glued), tmp3);
            x += tmp3.x - tmp2.x;
            y += tmp3.y - tmp2.y;
        }

        for (int i = 0; i < ZONE_STEPS; i++) {
            float from = firstLength + handoverA * i / ZONE_STEPS;
            float next = Math.min(to, firstLength + handoverA * (i + 1) / ZONE_STEPS);
            if (next <= from) break;

            float share = 1f - smooth(((from + next) * 0.5f - firstLength) / handoverA);
            getRelative(start.body, t0 + getTimeFromStart(from), tmp2);
            getRelative(start.body, t0 + getTimeFromStart(next), tmp3);
            x += (tmp3.x - tmp2.x) * share;
            y += (tmp3.y - tmp2.y) * share;
        }

        out.set(x, y);
    }

    // what the frame picks up from the destination body between the distances to go from and to, arrival in seconds from now
    private void getDriftB(float arrival, float from, float to, Vector2f out) {
        float x = 0f;
        float y = 0f;
        float zoneFar = lastLength + handoverB;

        // the stretch where the craft moves with the body in full
        float fullFrom = Math.min(from, lastLength);
        if (fullFrom > to) {
            getRelative(end.body, arrival - getTimeToGo(fullFrom), tmp2);
            getRelative(end.body, arrival - getTimeToGo(to), tmp3);
            x += tmp3.x - tmp2.x;
            y += tmp3.y - tmp2.y;
        }

        float zoneFrom = Math.min(from, zoneFar);
        float zoneTo = Math.max(to, lastLength);
        for (int i = 0; i < ZONE_STEPS && handoverB > 0f; i++) {
            float a = Math.min(zoneFar - handoverB * i / ZONE_STEPS, zoneFrom);
            float b = Math.max(zoneFar - handoverB * (i + 1) / ZONE_STEPS, zoneTo);
            if (b >= a) continue;

            float share = 1f - smooth(((a + b) * 0.5f - lastLength) / handoverB);
            getRelative(end.body, arrival - getTimeToGo(a), tmp2);
            getRelative(end.body, arrival - getTimeToGo(b), tmp3);
            x += (tmp3.x - tmp2.x) * share;
            y += (tmp3.y - tmp2.y) * share;
        }

        out.set(x, y);
    }

    private void getPlannedDrift(float distance, Vector2f out) {
        float x = 0f;
        float y = 0f;
        float t0 = -launchAgo;
        if (zoneA) {
            getDriftA(t0, Math.min(distance, firstLength + handoverA), tmp);
            x += tmp.x;
            y += tmp.y;
        }

        float toGo = getLength() - distance;
        if (zoneB && toGo < lastLength + handoverB) {
            getDriftB(t0 + flightTime, lastLength + handoverB, toGo, tmp);
            x += tmp.x;
            y += tmp.y;
        }

        out.set(x, y);
    }

    private float getTimeAt(float distance) {
        float total = getLength();
        if (distance <= total - profile.landLength()) return getTimeFromStart(distance);
        return getTotalTime(total) - getTimeToGo(total - distance);
    }

    // seconds from launch to a path distance before the landing part
    private float getTimeFromStart(float distance) {
        float speed = Math.max(1f, profile.speed());
        float eased = profile.launchLength();
        if (eased <= 0f) return distance / speed;
        if (distance >= eased) return (eased * ease[EASE_STEPS] + distance - eased) / speed;
        return eased * getEase(distance / eased) / speed;
    }

    // seconds to the end from a distance to go after the launch part
    private float getTimeToGo(float toGo) {
        float speed = Math.max(1f, profile.speed());
        float eased = profile.landLength();
        if (eased <= 0f) return toGo / speed;
        if (toGo >= eased) return (eased * ease[EASE_STEPS] + toGo - eased) / speed;
        return eased * getEase(toGo / eased) / speed;
    }

    private float getTotalTime(float total) {
        float speed = Math.max(1f, profile.speed());
        float launch = Math.min(profile.launchLength(), total * 0.4f);
        float land = Math.min(profile.landLength(), total * 0.4f);
        return ((launch + land) * ease[EASE_STEPS] + total - launch - land) / speed;
    }

    // time over the eased part of a launch or landing in units of its length over cruise speed, as PathMover eases it
    private void buildEase(float minEase) {
        ease[0] = 0f;
        for (int i = 0; i < EASE_STEPS; i++) {
            float u = (i + 0.5f) / EASE_STEPS;
            ease[i + 1] = ease[i] + 1f / EASE_STEPS / (minEase + (1f - minEase) * smooth(u));
        }
    }

    private float getEase(float u) {
        float scaled = Math.max(0f, Math.min(1f, u)) * EASE_STEPS;
        int i = Math.min(EASE_STEPS - 1, (int) scaled);
        return ease[i] + (ease[i + 1] - ease[i]) * (scaled - i);
    }

    private float getGateDistance(End end) {
        if (!end.isPad()) return 0f;
        return end.anchor.getRadius() * GATE_RADIUS_MULT + GATE_EXTRA;
    }

    private float getCurveLength(int i) {
        return getCurveLength(px[i], py[i], dx[i], dy[i], hOut[i], px[i + 1], py[i + 1], dx[i + 1], dy[i + 1], hIn[i + 1]);
    }

    private static float getCurveLength(float x0, float y0, float dx0, float dy0, float h0, float x1, float y1, float dx1, float dy1, float h1) {
        float sum = 0f;
        float lastX = x0;
        float lastY = y0;
        for (int i = 1; i <= 8; i++) {
            float t = i / 8f;
            float u = 1f - t;
            float a = u * u * u;
            float b = 3f * u * u * t;
            float c = 3f * u * t * t;
            float d = t * t * t;
            float x = a * x0 + b * (x0 + dx0 * h0) + c * (x1 - dx1 * h1) + d * x1;
            float y = a * y0 + b * (y0 + dy0 * h0) + c * (y1 - dy1 * h1) + d * y1;
            sum += length(x - lastX, y - lastY);
            lastX = x;
            lastY = y;
        }

        return sum;
    }

    // the end's body against the transit frame at a time from now; the origin for a fixed point
    private void getBody(End end, float seconds, Vector2f out) {
        if (end.body == null) out.set(0f, 0f);
        else getRelative(end.body, seconds, out);
    }

    private void getRelative(SectorEntityToken body, float seconds, Vector2f out) {
        ShuttleOrbits.predict(body, frame, seconds, out);
    }

    private void getRelative(SectorEntityToken body, Vector2f out) {
        Vector2f loc = body.getLocation();
        if (frame == null) out.set(loc);
        else out.set(loc.x - frame.getLocation().x, loc.y - frame.getLocation().y);
    }

    private void getVelocity(SectorEntityToken body, float seconds, Vector2f out) {
        getRelative(body, seconds - 0.5f, tmp2);
        getRelative(body, seconds + 0.5f, out);
        out.set(out.x - tmp2.x, out.y - tmp2.y);
    }

    private static float wrap(float radians) {
        float pi = (float) Math.PI;
        while (radians > pi) radians -= 2f * pi;
        while (radians < -pi) radians += 2f * pi;
        return radians;
    }

    private static float length(float x, float y) {
        return (float) Math.sqrt(x * x + y * y);
    }

    private static float smooth(float x) {
        float t = Math.max(0f, Math.min(1f, x));
        return t * t * (3f - 2f * t);
    }
}
