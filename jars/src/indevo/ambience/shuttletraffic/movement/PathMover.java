package indevo.ambience.shuttletraffic.movement;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.util.Misc;
import indevo.ambience.shuttletraffic.Shuttle;
import indevo.ambience.shuttletraffic.ShuttleAnchor;
import indevo.ambience.shuttletraffic.ShuttleFleetScan;
import indevo.ambience.shuttletraffic.ShuttleTraffic;
import indevo.ambience.shuttletraffic.ShuttleTrail;
import indevo.ambience.shuttletraffic.SpeedClass;
import org.lwjgl.util.vector.Vector2f;

import java.util.Random;

public class PathMover {

    private static final float SPREAD_EASE = 20f;
    // stage 4 avoidance: only fleets slower than SLOW_FLEET, eased sideways at AVOID_EASE, no braking
    private static final float AVOID_MARGIN = 40f;
    private static final float AVOID_EASE = 20f;
    private static final float SLOW_FLEET = 40f;
    private static final float NEAR_MISS_SPEED = 100f;
    private static final float DOCK_CHECK_DISTANCE = 40f;
    private static final float WEAVE_LENGTH = 400f;

    private final Shuttle shuttle;

    private ShuttlePath path;
    private Shuttle.End launchEnd;
    private Shuttle.End landEnd;
    private float jitter;
    private final ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
    private float traveled = 0f;
    private float rebuildTimer = 0f;
    // slewed path speed, negative until the first frame
    private float pathSpeed = -1f;
    // world speed above the path speed last frame (moving ends, sideways moves), taken off the path speed to keep inside the cap
    private float carry = 0f;
    private final Vector2f lastPos = new Vector2f();
    private boolean lastKnown = false;

    private float avoidOffset = 0f;
    private boolean avoiding = false;
    private boolean nearMiss = false;
    private float spread = 0f;
    private float lastLateral = 0f;
    private float sideBias = 0f;

    // entity the craft mostly moves with, join paths start relative to it
    private SectorEntityToken frame;
    private ShuttlePath.Segment frameSegment;
    private final Vector2f frameStartLoc = new Vector2f();
    private final Vector2f frameEndLoc = new Vector2f();

    private final Vector2f base = new Vector2f();
    private final Vector2f tangent = new Vector2f();
    private final Vector2f tmp = new Vector2f();

    public PathMover(Shuttle shuttle, ShuttlePath path, Shuttle.End launchEnd, Shuttle.End landEnd, float jitter) {
        this.shuttle = shuttle;
        this.path = path;
        this.launchEnd = launchEnd;
        this.landEnd = landEnd;
        this.jitter = jitter;
        if (path != null) {
            path.prepare(getProfile(launchEnd, landEnd));
            path.rebuild();
        }
    }

    public void setPath(ShuttlePath newPath, Shuttle.End newLaunch, Shuttle.End newLand) {
        path = newPath;
        path.prepare(getProfile(newLaunch, newLand));
        path.rebuild();
        rebuildTimer = 1f;
        cursor.reset();
        traveled = 0f;
        launchEnd = newLaunch;
        landEnd = newLand;
        jitter = 0f;
        avoidOffset = 0f;
        avoiding = false;
        spread = 0f;
        lastLateral = 0f;
        sideBias = 0f;
    }

    // a follower takes over the leader's path at its own slot and spreads out before dodging on its own
    public void join(PathMover lead, SectorEntityToken leadFrame, float slotBack, float slotSide, Random random) {
        path = lead.path;
        launchEnd = lead.launchEnd;
        landEnd = lead.landEnd;
        frame = leadFrame;
        frameSegment = null;
        path.place(cursor, Math.max(0f, path.getTraveled(lead.cursor) - slotBack));
        traveled = path.getTraveled(cursor);
        rebuildTimer = random.nextFloat();
        avoidOffset = 0f;
        avoiding = false;
        spread = slotSide;
        lastLateral = slotSide;
        sideBias = slotSide * 4f;
    }

    public void warmStart(float fraction) {
        if (path == null) return;

        ShuttleTrail trail = shuttle.getTrail();
        traveled = path.getLength() * fraction;
        path.place(cursor, traveled);
        if (path.warm(cursor)) {
            path.rebuild();
            traveled = path.getTraveled(cursor);
        }
        path.getPoint(cursor, base);
        path.getTangent(cursor, tangent);
        shuttle.pos.set(base);
        shuttle.setFacing(Misc.getAngleInDegrees(tangent));
        moveFrame();
        lastKnown = false;
        pathSpeed = -1f;

        for (int i = ShuttleTrail.HISTORY_POINTS; i >= 1; i--) {
            path.getPoint(Math.max(0f, traveled - i * ShuttleTrail.HISTORY_SPACING), tmp);
            trail.pushHistory(tmp.x, tmp.y);
        }

        float speed = shuttle.getSpeed(1f) * path.getSpeedMult(cursor);
        float seconds = trail.getSeconds();
        for (int i = ShuttleTrail.TRAIL_POINTS - 1; i >= 0; i--) {
            float age = seconds * i / (ShuttleTrail.TRAIL_POINTS - 1);
            path.getPoint(Math.max(0f, traveled - speed * age), tmp);
            trail.pushTrail(tmp.x, tmp.y, age);
        }
    }

    public void advance(float amount, ShuttleTraffic traffic) {
        path.advance(cursor, amount, traffic.getTime());

        // the current segment is rebuilt every frame, the rest only feeds the total for easing
        rebuildTimer -= amount;
        if (rebuildTimer <= 0f) {
            path.rebuild();
            rebuildTimer = 1f;
        } else {
            path.refresh(cursor);
        }

        advancePath(amount, traffic, true);
    }

    public SectorEntityToken getFrame() {
        return frame;
    }

    public Shuttle.End getLaunchEnd() {
        return launchEnd;
    }

    public Shuttle.End getLandEnd() {
        return landEnd;
    }

    public boolean isAvoiding() {
        return avoiding || avoidOffset != 0f;
    }

    public boolean sharesPath(PathMover other) {
        return path == other.path;
    }

    public void restartLap() {
        cursor.reset();
        traveled = 0f;
    }

    // retry runs the same frame on a path that just replaced the old one, so the craft never stalls a frame
    private void advancePath(float amount, ShuttleTraffic traffic, boolean retry) {
        float total = path.getLength();
        traveled = path.getTraveled(cursor);
        float launchLength = getEndLength(launchEnd, shuttle.getFrom(), total);
        float landLength = getEndLength(landEnd, shuttle.getTo(), total);
        float remaining = total - traveled;
        boolean docking = landEnd == Shuttle.End.STATION && shuttle.getTo() != null && remaining <= landLength + DOCK_CHECK_DISTANCE;

        if (docking && shuttle.holdForPad(traffic)) {
            if (retry) advancePath(amount, traffic, false);
            return;
        }

        float ease = 1f;
        float minEase = shuttle.getSpeedClass().minEase;
        if (launchLength > 0f && traveled < launchLength) ease = Math.min(ease, minEase + (1f - minEase) * smooth(traveled / launchLength));
        if (landLength > 0f && remaining < landLength) ease = Math.min(ease, minEase + (1f - minEase) * smooth(remaining / landLength));

        float wanted = shuttle.getSpeed(ease) * path.getSpeedMult(cursor);
        pathSpeed = nextPathSpeed(pathSpeed, wanted, carry, amount);
        float speed = pathSpeed;
        shuttle.setThrottle(speed);
        if (path.move(cursor, speed * amount)) {
            shuttle.onPathEnd(traffic);
            if (retry && !shuttle.isDone() && !shuttle.isDown()) advancePath(amount, traffic, false);
            return;
        }

        traveled = path.getTraveled(cursor);

        updatePosition(amount, traffic, total, launchLength, landLength, speed);
        measureCarry(amount, speed);
    }

    private void measureCarry(float amount, float speed) {
        if (lastKnown && amount > 0f) carry = Math.max(0f, Vector2f.sub(shuttle.pos, lastPos, tmp).length() / amount - speed);
        lastPos.set(shuttle.pos);
        lastKnown = true;
    }

    // slewed towards the wanted speed, then cut so path speed plus last frame's carry stays inside the world cap; negative current snaps
    public static float nextPathSpeed(float current, float wanted, float carry, float amount) {
        float speed = current < 0f ? wanted : SpeedClass.slew(current, wanted, amount);
        return Math.min(speed, Math.max(0f, SpeedClass.WORLD_CAP - carry));
    }

    private void updatePosition(float amount, ShuttleTraffic traffic, float total, float launchLength, float landLength, float speed) {
        path.getPoint(cursor, base);
        path.getTangent(cursor, tangent);

        float fraction = total > 0f ? traveled / total : 1f;
        float envelope = (float) Math.sin(Math.PI * fraction);
        float endEnvelope = 1f;
        if (launchLength > 0f) endEnvelope = Math.min(endEnvelope, traveled / launchLength);
        if (landLength > 0f) endEnvelope = Math.min(endEnvelope, (total - traveled) / landLength);
        endEnvelope = Math.max(0f, Math.min(1f, endEnvelope));

        float nx = -tangent.y;
        float ny = tangent.x;
        nearMiss = false;
        float avoid = shuttle.avoids() ? getAvoidanceTarget(traffic.getFleetScan(), nx, ny) : 0f;
        avoiding = avoid != 0f;
        if (nearMiss) shuttle.nearMiss(traffic.getRandom());

        float step = AVOID_EASE * amount;
        float avoidTarget = avoid * endEnvelope;
        if (avoidOffset < avoidTarget) avoidOffset = Math.min(avoidTarget, avoidOffset + step);
        else avoidOffset = Math.max(avoidTarget, avoidOffset - step);

        float spreadTarget = sideBias * endEnvelope;
        step = SPREAD_EASE * amount;
        if (spread < spreadTarget) spread = Math.min(spreadTarget, spread + step);
        else spread = Math.max(spreadTarget, spread - step);

        float lateral = jitter * envelope + spread + avoidOffset + shuttle.getWobble() + getWeave() * envelope;
        float lateralRate = amount > 0f ? (lateral - lastLateral) / amount : 0f;
        lastLateral = lateral;
        shuttle.pos.set(base.x + nx * lateral, base.y + ny * lateral);

        // face along the path and the sideways moves, not the world step, so orbiting anchors do not swing the sprite
        shuttle.updateFacing(amount, (float) Math.toDegrees(Math.atan2(tangent.y * speed + ny * lateralRate, tangent.x * speed + nx * lateralRate)));
        shuttle.updateLook(amount, path.getScaleMult(cursor), traveled, total - traveled, launchLength, landLength);
        moveFrame();
        shuttle.getTrail().pushHistoryIfMoved(shuttle.pos.x, shuttle.pos.y);
        shuttle.pushTrailAtRear();
    }

    // a slow fleet across the path pushes the craft sideways out of fleet radius + AVOID_MARGIN, the side kept by the current offset; a fast fleet only gives a near miss
    private float getAvoidanceTarget(ShuttleFleetScan scan, float nx, float ny) {
        float best = 0f;
        boolean fleeing = shuttle.isFleeing();

        for (int i = 0; i < scan.getCount(); i++) {
            ShuttleFleetScan.Entry entry = scan.get(i);
            if (entry.fleet == shuttle.getTiedFleet()) continue;
            if (!entry.obstacle && !(fleeing && entry.isHostileThreat(shuttle.faction))) continue;

            Vector2f loc = entry.fleet.getLocation();
            float fleetRadius = entry.fleet.getRadius();
            float dx = shuttle.pos.x - loc.x;
            float dy = shuttle.pos.y - loc.y;
            float fleetSpeed = entry.fleet.getVelocity().length();
            if (fleetSpeed >= NEAR_MISS_SPEED && dx * dx + dy * dy < fleetRadius * fleetRadius) nearMiss = true;
            if (fleetSpeed >= SLOW_FLEET) continue;

            dx = base.x - loc.x;
            dy = base.y - loc.y;
            float radius = fleetRadius + AVOID_MARGIN;
            float along = dx * tangent.x + dy * tangent.y;
            if (Math.abs(along) >= radius) continue;

            float across = dx * nx + dy * ny;
            float side = Math.signum(across + avoidOffset);
            if (side == 0f) side = 1f;

            float need = (float) Math.sqrt(radius * radius - along * along);
            float offset = side * need - across;
            if (side * offset <= 0f) continue;

            offset = Math.max(-radius * 1.5f, Math.min(radius * 1.5f, offset));
            if (Math.abs(offset) > Math.abs(best)) best = offset;
        }

        return best;
    }

    // the segment ends move with their anchors, pads also turn, so blend how far both ends moved since the last frame
    private void moveFrame() {
        ShuttlePath.Segment segment = path.getSegment(cursor);
        float weight = path.getEndWeight(cursor);
        frame = path.getFrame(cursor);

        if (segment != frameSegment) {
            // a segment that starts where the last one ended keeps moving from there
            segment.evaluate(0f, tmp);
            boolean joined = frameSegment != null && Math.abs(tmp.x - frameEndLoc.x) + Math.abs(tmp.y - frameEndLoc.y) < 10f;
            if (!joined) frameStartLoc.set(tmp);
            else frameStartLoc.set(frameEndLoc);
            segment.evaluate(1f, frameEndLoc);
            frameSegment = segment;
        }

        segment.evaluate(0f, tmp);
        float dx = (tmp.x - frameStartLoc.x) * (1f - weight);
        float dy = (tmp.y - frameStartLoc.y) * (1f - weight);
        frameStartLoc.set(tmp);
        segment.evaluate(1f, tmp);
        dx += (tmp.x - frameEndLoc.x) * weight;
        dy += (tmp.y - frameEndLoc.y) * weight;
        frameEndLoc.set(tmp);
        shuttle.getTrail().shift(dx, dy);
    }

    // what a course needs to know of the craft to find its meeting point
    private ShuttleCourse.Profile getProfile(Shuttle.End launch, Shuttle.End land) {
        float launchLength = launch == Shuttle.End.NONE || shuttle.getFrom() == null ? 0f : shuttle.getFrom().getLandingLength();
        float landLength = land == Shuttle.End.NONE || shuttle.getTo() == null ? 0f : shuttle.getTo().getLandingLength();
        return new ShuttleCourse.Profile(shuttle.getSpeed(1f), shuttle.getSpeedClass().minEase, launchLength, landLength);
    }

    private static float getEndLength(Shuttle.End end, ShuttleAnchor anchor, float total) {
        if (end == Shuttle.End.NONE || anchor == null) return 0f;
        return Math.min(anchor.getLandingLength(), total * 0.4f);
    }

    private static float smooth(float x) {
        float t = Math.max(0f, Math.min(1f, x));
        return t * t * (3f - 2f * t);
    }

    // a slow s curve along the path, one wave per 400 su, its phase per craft
    private float getWeave() {
        float weave = shuttle.getProfile().weave();
        if (weave <= 0f) return 0f;
        return weave * (float) Math.sin(traveled / WEAVE_LENGTH * 6.2832f + shuttle.getPhase() * 6.2832f);
    }
}
