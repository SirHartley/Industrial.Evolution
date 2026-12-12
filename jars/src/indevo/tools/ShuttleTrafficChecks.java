package indevo.tools;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.SettingsAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.util.Misc;
import indevo.ambience.shuttletraffic.ShuttleAnchor;
import indevo.ambience.shuttletraffic.ShuttleHull;
import indevo.ambience.shuttletraffic.ShuttleBudget;
import indevo.ambience.shuttletraffic.ShuttleDepartures;
import indevo.ambience.shuttletraffic.ShuttleLook;
import indevo.ambience.shuttletraffic.ShuttleRoute;
import indevo.ambience.shuttletraffic.ShuttleState;
import indevo.ambience.shuttletraffic.ShuttleNetwork;
import indevo.ambience.shuttletraffic.ShuttleTrafficTag;
import indevo.ambience.shuttletraffic.ShuttleView;
import indevo.ambience.shuttletraffic.flights.LaneFlights;
import indevo.ambience.shuttletraffic.movement.PathMover;
import indevo.ambience.shuttletraffic.movement.ShuttleCourse;
import indevo.ambience.shuttletraffic.movement.ShuttleOrbits;
import indevo.ambience.shuttletraffic.SpeedClass;
import indevo.ambience.shuttletraffic.ShuttleTrail;
import indevo.ambience.shuttletraffic.dogfights.DogfightFleet;
import indevo.ambience.shuttletraffic.dogfights.DogfightGroup;
import indevo.ambience.shuttletraffic.dogfights.DogfightHost;
import indevo.ambience.shuttletraffic.dogfights.Dogfighter;
import indevo.ambience.shuttletraffic.dogfights.ShuttleDogfight;
import indevo.ambience.shuttletraffic.dogfights.ShuttleDogfights;
import indevo.ambience.shuttletraffic.dogfights.ShuttleProjectiles;
import indevo.ambience.shuttletraffic.dogfights.WingType;
import indevo.ambience.shuttletraffic.flights.ShuttlePaths;
import indevo.ambience.shuttletraffic.movement.ShuttlePath;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.UnaryOperator;

import static indevo.ambience.shuttletraffic.ShuttleState.CRUISE;
import static indevo.ambience.shuttletraffic.ShuttleState.DISABLED;
import static indevo.ambience.shuttletraffic.ShuttleState.DOWN;
import static indevo.ambience.shuttletraffic.ShuttleState.ESCAPING;
import static indevo.ambience.shuttletraffic.ShuttleState.FLEEING;
import static indevo.ambience.shuttletraffic.ShuttleState.FLEEING_HOLDING;
import static indevo.ambience.shuttletraffic.ShuttleState.HOLDING;
import static indevo.ambience.shuttletraffic.ShuttleState.SCREENING;
import static indevo.ambience.shuttletraffic.ShuttleState.STRANDED;

public final class ShuttleTrafficChecks {

    private static final float[] RATES = {30f, 60f, 144f};
    private static final float SPEED = 24f;
    private static final Map<String, UnaryOperator<ShuttleState>> CHANGES = Map.of(
            "hold", ShuttleState::hold,
            "redirect", ShuttleState::redirect,
            "flee", state -> state.flee(true),
            "escape", state -> state.flee(false),
            "screen", ShuttleState::screen,
            "land", ShuttleState::land,
            "strand", ShuttleState::strand,
            "calm", ShuttleState::calm,
            "disable", ShuttleState::disable,
            "restart", ShuttleState::restart);
    // every change the old flags (holding, fleeing, screening, stranded, down) allowed; any other change throws
    private static final Object[][] TRANSITIONS = {
            {CRUISE, "hold", HOLDING}, {FLEEING, "hold", FLEEING_HOLDING},
            {CRUISE, "redirect", CRUISE}, {HOLDING, "redirect", CRUISE}, {FLEEING, "redirect", FLEEING}, {FLEEING_HOLDING, "redirect", FLEEING},
            {CRUISE, "flee", FLEEING}, {HOLDING, "flee", FLEEING}, {FLEEING, "flee", FLEEING}, {FLEEING_HOLDING, "flee", FLEEING},
            {SCREENING, "flee", FLEEING},
            {CRUISE, "escape", ESCAPING}, {HOLDING, "escape", ESCAPING}, {FLEEING, "escape", ESCAPING}, {FLEEING_HOLDING, "escape", ESCAPING},
            {SCREENING, "escape", ESCAPING},
            {CRUISE, "screen", SCREENING}, {HOLDING, "screen", SCREENING}, {SCREENING, "screen", SCREENING},
            {CRUISE, "land", DOWN}, {FLEEING, "land", DOWN},
            {ESCAPING, "strand", STRANDED}, {STRANDED, "strand", STRANDED},
            {SCREENING, "calm", CRUISE}, {STRANDED, "calm", CRUISE}, {DOWN, "calm", CRUISE},
            {CRUISE, "disable", DISABLED}, {HOLDING, "disable", DISABLED}, {FLEEING, "disable", DISABLED}, {FLEEING_HOLDING, "disable", DISABLED},
            {ESCAPING, "disable", DISABLED}, {STRANDED, "disable", DISABLED}, {SCREENING, "disable", DISABLED}, {DISABLED, "restart", CRUISE}};
    // pace, turn rate mult, fleeing, holding, stranded as the old flags set them
    private static final Object[][] LOOKS = {
            {CRUISE, 1f, 1f, false, false, false}, {HOLDING, 1f, 1f, false, true, false}, {FLEEING, 1.4f, 2f, true, false, false},
            {FLEEING_HOLDING, 1.4f, 2f, true, true, false}, {ESCAPING, 1.4f, 2f, true, false, true}, {STRANDED, 0.6f, 1f, false, false, true},
            {SCREENING, 0.6f, 1f, false, false, false}, {DOWN, 1f, 1f, false, false, false},
            {DISABLED, 1f, 1f, false, false, false}};

    private final List<String> problems = new ArrayList<>();
    private final List<String> notes = new ArrayList<>();
    private int checks;

    private ShuttleTrafficChecks() {
    }

    public static void main(String[] args) {
        if (Global.getSector() != null || Global.getSettings() != null) {
            throw new IllegalStateException("Run in a separate JVM, not inside Starsector.");
        }

        ShuttleTrafficChecks run = new ShuttleTrafficChecks();
        try {
            // Misc reads settings in its static initialiser
            Global.setSettings(proxy(SettingsAPI.class));
            run.checkConstantSpeed();
            run.checkRefresh();
            run.checkMoveAcross();
            run.checkStarPass();
            run.checkStates();
            run.checkCruise();
            run.checkOrbits();
            run.checkCourses();
            run.checkCourseCruise();
            run.checkSurfaceHop();
            run.checkBudget();
            run.checkDepartures();
            run.checkTrail();
            run.checkFleetHop();
            run.checkRoundRate();
            run.checkRushHour();
            run.checkLiveliness();
            run.checkTrafficTags();
            run.checkView();
            run.checkSpeedCap();
            run.checkSwarmRange();
            run.checkDogfight();
            run.checkDogfightBase();
            run.checkLook();
        } finally {
            Global.setSettings(null);
        }

        if (!run.problems.isEmpty()) {
            for (String problem : run.problems) System.out.println("FAIL " + problem);
            System.out.println("Shuttle traffic: " + run.problems.size() + " of " + run.checks + " checks failed");
            System.exit(1);
        }

        for (String note : run.notes) System.out.println("NOTE " + note);
        System.out.println("Shuttle traffic: " + run.checks + " checks passed");
    }


    // trail length is speed * trailSeconds within one sample, follows a speed change within trailSeconds, and is 0 after a stop or a stall
    private void checkTrail() {
        float military = 75f;
        for (float seconds : new float[]{ShuttleLook.CRAFT_TRAIL_SECONDS, ShuttleLook.POD_TRAIL_SECONDS}) {
            float interval = seconds / (ShuttleTrail.TRAIL_POINTS - 1);
            for (float rate : RATES) {
                float dt = 1f / rate;
                float[] x = {0f};
                ShuttleTrail trail = new ShuttleTrail(seconds);
                String at = rate + " Hz, " + seconds + " s: ";

                float grown = runTrail(trail, x, SPEED, seconds * 0.4f, dt);
                check(grown <= SPEED * seconds * 0.4f + 0.01f && grown >= SPEED * (seconds * 0.4f - interval - dt),
                        at + "trail after launch is " + grown + ", expected about " + SPEED * seconds * 0.4f);

                float full = runTrail(trail, x, SPEED, seconds * 2f, dt);
                check(Math.abs(full - SPEED * seconds) <= SPEED * interval, at + "trail at constant speed is " + full + ", expected " + SPEED * seconds);

                float fast = runTrail(trail, x, military, seconds + interval + dt, dt);
                check(Math.abs(fast - military * seconds) <= military * interval, at + "military trail is " + fast + ", expected " + military * seconds);

                float half = runTrail(trail, x, military * 0.5f, seconds + interval + dt, dt);
                check(Math.abs(half - military * 0.5f * seconds) <= military * interval,
                        at + "trail after halving speed is " + half + ", expected " + military * 0.5f * seconds);

                float stopped = runTrail(trail, x, 0f, seconds + interval + dt, dt);
                check(stopped < 0.01f, at + "trail after a stop is " + stopped + ", expected 0");

                ShuttleTrail stalled = new ShuttleTrail(seconds);
                float[] sx = {0f};
                runTrail(stalled, sx, SPEED, seconds * 2f, dt);
                for (float t = 0f; t < seconds + dt; t += dt) {
                    stalled.advance(dt);
                    sx[0] += SPEED * 0.5f * dt;
                }
                float left = stalled.getLength(sx[0], 0f, false);
                check(left < 0.01f, at + "trail of a craft stalled for " + seconds + " s is " + left + ", expected 0");
            }
        }
    }

    // a service hop from a pad on an orbiting planet to a fleet circling it arrives on the fleet; a fleet that leaves mid flight sends the craft back to the pad
    private void checkFleetHop() {
        float speed = 30f * 1.8f;
        float fleetSpeed = 100f;
        for (float rate : RATES) {
            float dt = 1f / rate;
            for (boolean leave : new boolean[]{false, true}) {
                Body planet = new Body(0f, 0f, 150f);
                Body fleet = new Body(0f, 0f, 60f);
                orbit(planet, 2000f, 30f, 0f);
                fleetOrbit(fleet, planet, 0f);
                ShuttleAnchor pad = anchor(planet);
                ShuttlePaths paths = new ShuttlePaths(new ShuttleNetwork(), new Random(7));
                ShuttlePath path = paths.servicePath(pad, fleet.token, true, false);
                path.rebuild();

                float launch = Math.min(pad.getLandingLength(), path.getLength() * 0.4f);
                float land = Math.min(ShuttleAnchor.FLEET_END_LENGTH, path.getLength() * 0.4f);
                ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
                Vector2f point = new Vector2f();
                Vector2f leftAt = null;
                float time = 0f;
                float clear = 0f;
                boolean done = false;
                boolean redirected = false;
                while (!done && time < 200f) {
                    time += dt;
                    orbit(planet, 2000f, 30f, time);
                    if (leftAt == null) fleetOrbit(fleet, planet, time);
                    else fleet.loc.x += fleetSpeed * dt;

                    path.refresh(cursor);
                    done = path.move(cursor, speed * dt);
                    path.getPoint(cursor, point);
                    float traveled = path.getTraveled(cursor);
                    if (!redirected && traveled > launch && path.getLength() - traveled > land) clear += dt;

                    if (leave && leftAt == null && traveled > path.getLength() * 0.5f) {
                        leftAt = new Vector2f(fleet.loc);
                        ShuttlePath back = paths.redirectPath(null, point, Misc.getAngleInDegrees(new Vector2f(fleet.loc.x - point.x, fleet.loc.y - point.y)), pad);
                        back.rebuild();
                        path = back;
                        cursor = new ShuttlePath.Cursor();
                        redirected = true;
                    }
                }

                String name = rate + " Hz" + (leave ? ", fleet leaves" : "");
                check(done, name + ": service hop never ended");
                if (!leave) {
                    float off = Vector2f.sub(point, fleet.loc, null).length();
                    check(off <= fleet.radius * 0.5f + 1f, name + ": hop ended " + off + " from the fleet");
                    check(clear >= 1f, name + ": only " + clear + " s in clear view");
                    if (rate == 60f) notes.add("service hop to a fleet 120 su off a 150 su planet: " + String.format("%.1f", time) + " s, "
                            + String.format("%.1f", clear) + " s in clear view at " + speed + " su/s");
                } else {
                    float off = Vector2f.sub(point, planet.loc, null).length();
                    check(off <= planet.radius, name + ": turned back craft ended " + off + " from the planet");
                }
            }
        }
    }

    // a fleet in orbit 120 su off the surface, a slow lap
    private static void fleetOrbit(Body fleet, Body planet, float time) {
        double angle = Math.toRadians(200f + time * 4f);
        float radius = planet.radius + 120f + fleet.radius;
        fleet.loc.set(planet.loc.x + (float) Math.cos(angle) * radius, planet.loc.y + (float) Math.sin(angle) * radius);
    }

    private static float runTrail(ShuttleTrail trail, float[] x, float speed, float time, float dt) {
        for (float t = 0f; t < time; t += dt) {
            trail.advance(dt);
            x[0] += speed * dt;
            trail.pushTrailIfDue(x[0], 0f);
        }
        return trail.getLength(x[0], 0f);
    }
    // Battle.advance: max / (2 x min) fleet points clamped 1 to 5, x0.25 with a station; fighters launch at 1 round a day or slower
    private void checkRoundRate() {
        float[][] cases = {{100f, 100f, 0f, 1f}, {200f, 100f, 0f, 1f}, {300f, 100f, 0f, 1.5f}, {1000f, 10f, 0f, 5f},
                {800f, 100f, 1f, 1f}, {900f, 100f, 1f, 1.125f}, {0f, 100f, 0f, 1f}, {100f, 100f, 1f, 0.25f}};
        for (float[] c : cases) {
            float rate = ShuttleDogfights.getRoundRate(c[0], c[1], c[2] > 0f);
            check(Math.abs(rate - c[3]) < 0.001f, "round rate " + c[0] + " vs " + c[1] + (c[2] > 0f ? " with station" : "") + ": " + rate + ", expected " + c[3]);
        }
    }

    // a fleeing military craft on a path whose end moves along with it at just under the fleet tied limit: no more than the cap in any second, slewed speed
    private void checkSpeedCap() {
        for (float rate : RATES) {
            float dt = 1f / rate;
            String at = rate + " Hz: ";
            float wanted = SpeedClass.MILITARY.getCruiseSpeed(null) * ShuttleState.FLEEING.pace;
            float frame = SpeedClass.FLEET_TIED_MAX_SPEED - 1f;
            float speed = -1f;
            float carry = 0f;
            int window = Math.round(rate);
            float[] moved = new float[window];
            float sum = 0f;
            float worst = 0f;
            float worstStep = 0f;
            for (int i = 0; i < rate * 20; i++) {
                float wantedNow = i < rate * 10 ? wanted : SpeedClass.CIVIL.getMeanSpeed() * 0.35f;
                float before = Math.max(0f, speed);
                speed = PathMover.nextPathSpeed(speed, wantedNow, carry, dt);
                if (i > 0) worstStep = Math.max(worstStep, (speed - before) / dt - SpeedClass.SLEW_UP);
                if (i > 0 && wantedNow < before) worstStep = Math.max(worstStep, (before - speed) / dt - SpeedClass.SLEW_DOWN);
                float world = speed + frame;
                if (i > 0) carry = Math.max(0f, world - speed);
                sum += world * dt - moved[i % window];
                moved[i % window] = world * dt;
                if (i >= window) worst = Math.max(worst, sum);
            }
            check(worst <= SpeedClass.WORLD_CAP + 2f, at + "craft moved " + worst + " su in one second, cap " + SpeedClass.WORLD_CAP);
            check(worstStep <= 0.01f, at + "path speed changed faster than the slew by " + worstStep + " su/s per second");
        }
        check(SpeedClass.MILITARY.getMeanSpeed() <= SpeedClass.WORLD_CAP && SpeedClass.SERVICE.getMeanSpeed() <= SpeedClass.WORLD_CAP, "speed class above the world cap");
    }

    // every market stays within the swing, peaks near both ends, and repeats within the period range
    private void checkRushHour() {
        String[] ids = {"jangala", "chicomoztoc", "IndEvo_test_market", "a", ""};
        float swing = ShuttleNetwork.RUSH_SWING;
        for (String id : ids) {
            float min = Float.MAX_VALUE;
            float max = -Float.MAX_VALUE;
            for (float day = 1000f; day < 1000f + ShuttleNetwork.RUSH_PERIOD_MAX * 2f; day += 0.05f) {
                float value = ShuttleNetwork.getRushHour(id, day);
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            check(min >= 1f - swing - 0.001f && max <= 1f + swing + 0.001f, "rush hour '" + id + "' leaves the swing: " + min + " to " + max);
            check(min <= 1f - swing * 0.95f && max >= 1f + swing * 0.95f, "rush hour '" + id + "' does not reach both ends: " + min + " to " + max);
        }

        check(ShuttleNetwork.getRushHour("jangala", 1000f) != ShuttleNetwork.getRushHour("chicomoztoc", 1000f), "rush hour: two markets share one phase");
    }

    // segment distance for the meteor swarm closure, both ends and the middle
    private void checkSwarmRange() {
        Vector2f a = new Vector2f(0f, 0f);
        Vector2f b = new Vector2f(1000f, 0f);
        float[][] cases = {{500f, 300f, 300f}, {-400f, 300f, 500f}, {1300f, -400f, 500f}, {0f, 0f, 0f}};
        for (float[] c : cases) {
            float dist = ShuttleNetwork.getSegmentDistance(new Vector2f(c[0], c[1]), a, b);
            check(Math.abs(dist - c[2]) < 0.01f, "swarm range at " + c[0] + ", " + c[1] + ": " + dist + ", expected " + c[2]);
        }
        check(Math.abs(ShuttleNetwork.getSegmentDistance(new Vector2f(30f, 40f), a, a) - 50f) < 0.01f, "swarm range to a point");
    }

    // 12 against 12 for two minutes over three seeds: hit rates, kills, strafing passes, leash, cap, cost; then both ends
    private void checkDogfight() {
        for (float rate : new float[]{30f, 60f}) {
            String at = rate + " Hz: ";
            int[] totals = new int[6];
            int strikeGroups = 0;
            int maxSide = 0;
            int leash = 0;
            long nanos = 0L;
            int frames = 0;
            float seconds = 120f;
            ShuttleDogfight fight = null;
            List<DogfightFleet> fleets = null;

            for (int seed : new int[]{7, 11, 23}) {
                fleets = new ArrayList<>();
                fight = newFight(new Random(seed), fleets);
                Set<DogfightGroup> strike = Collections.newSetFromMap(new IdentityHashMap<>());
                for (int frame = 0; frame < (int) (seconds * rate); frame++) {
                    long start = System.nanoTime();
                    fight.advance(1f / rate);
                    nanos += System.nanoTime() - start;
                    frames++;

                    int[] count = new int[2];
                    for (Dogfighter fighter : fight.getFighters()) {
                        if (fighter.isDone()) continue;
                        count[fighter.side]++;
                        if (fighter.group.role == WingType.Role.STRIKE) strike.add(fighter.group);
                    }
                    maxSide = Math.max(maxSide, Math.max(count[0], count[1]));
                }

                ShuttleProjectiles shots = fight.getProjectiles();
                for (int side = 0; side < 2; side++) {
                    totals[0] += shots.getFired(side, false);
                    totals[1] += shots.getHits(side, false);
                    totals[2] += shots.getFired(side, true);
                    totals[3] += shots.getHits(side, true);
                    totals[4] += fight.getKills(side);
                    totals[5] += fight.getPasses(side);
                }
                strikeGroups += strike.size();
                leash = Math.max(leash, fight.getMaxLeashOvershoot());
            }

            float fighterRate = totals[0] > 0 ? totals[1] / (float) totals[0] : 0f;
            float fleetRate = totals[2] > 0 ? totals[3] / (float) totals[2] : 0f;
            float killsPerMinute = totals[4] / (seconds * 3f / 60f);
            float passesPerGroup = strikeGroups > 0 ? totals[5] / (float) strikeGroups : 0f;
            float frameMicros = nanos / 1000f / frames;

            check(maxSide <= ShuttleDogfight.MAX_PER_SIDE, at + "a side flew " + maxSide + " fighters, cap " + ShuttleDogfight.MAX_PER_SIDE);
            check(totals[0] > 300, at + "only " + totals[0] + " shots at fighters in three fights");
            check(fighterRate >= 0.15f && fighterRate <= 0.85f, at + "fighter hit rate " + fighterRate + ", expected 0.15 to 0.85");
            check(totals[2] > 60 && fleetRate >= 0.5f, at + "fleet hit rate " + fleetRate + " of " + totals[2] + " shots, expected at least 0.5");
            check(killsPerMinute >= 2f && killsPerMinute <= 60f, at + killsPerMinute + " kills per minute, expected 2 to 60");
            check(passesPerGroup >= 0.5f, at + passesPerGroup + " strafing passes per strike group, expected at least 0.5");
            check(leash <= 120, at + "a fighter got " + leash + " su past the leash");
            check(frameMicros < 2000f, at + frameMicros + " us per frame");
            notes.add(String.format("dogfight at %s Hz: fighter hit rate %.2f, fleet hit rate %.2f, %.1f kills per minute, %.1f passes per strike group, leash overshoot %d su, %.0f us per frame",
                    rate, fighterRate, fleetRate, killsPerMinute, passesPerGroup, leash, frameMicros));

            // side 0 won and lives: back to its fleets; side 1's fleets are gone and no port: they explode
            for (DogfightFleet fleet : fleets) fleet.alive = fleet.side == 0;
            fight.end(0);
            float end = 0f;
            boolean exploded = true;
            while (!fight.isOver() && end < 40f) {
                fight.advance(1f / rate);
                end += 1f / rate;
                for (Dogfighter fighter : fight.getFighters()) {
                    if (fighter.side == 1 && end > 2.2f && fighter.getState() != Dogfighter.State.DYING) exploded = false;
                }
            }
            check(fight.isOver(), at + "battle end not over after 40 s, " + fight.getFighters().size() + " fighters left");
            check(exploded, at + "a fighter of the lost side outlived its 1.5 s");
        }
    }

    // a planet 900 su from the fight sends its pickets to side 0: they launch on the side facing the fight, reach it, are never attacked at home and fly back when it ends
    private void checkDogfightBase() {
        check(ShuttleDogfights.pickSide(true, false, false, true) == 0 && ShuttleDogfights.pickSide(false, true, true, false) == 1, "a base did not join its own side");
        check(ShuttleDogfights.pickSide(false, false, true, false) == 1 && ShuttleDogfights.pickSide(false, false, false, true) == 0, "a base did not join against the side it is hostile to");
        check(ShuttleDogfights.pickSide(false, false, false, false) == -1 && ShuttleDogfights.pickSide(false, false, true, true) == -1
                && ShuttleDogfights.pickSide(true, true, false, false) == -1, "a base with no part in the battle picked a side");

        for (float rate : new float[]{30f, 60f}) {
            String at = rate + " Hz, base: ";
            float dt = 1f / rate;
            for (int seed : new int[]{7, 11, 23}) {
                List<DogfightFleet> fleets = new ArrayList<>();
                ShuttleDogfight fight = newFight(new Random(seed), fleets);
                DogfightFleet base = new DogfightFleet(0, List.of(wing(WingType.Role.ESCORT, true, false, false), wing(WingType.Role.SUPPORT, true, false, false)),
                        ShuttleDogfights.MAX_BASE_GROUPS);
                base.loc.set(-900f, 300f);
                base.radius = 150f;
                fight.addFleet(base);

                Set<DogfightGroup> launched = Collections.newSetFromMap(new IdentityHashMap<>());
                Set<Dogfighter> seen = Collections.newSetFromMap(new IdentityHashMap<>());
                int maxOut = 0;
                int maxSide = 0;
                float worstPad = 0f;
                float arrived = -1f;
                boolean attacked = false;
                boolean support = false;
                for (float time = 0f; time < 90f; time += dt) {
                    fight.advance(dt);

                    Set<DogfightGroup> out = Collections.newSetFromMap(new IdentityHashMap<>());
                    int side = 0;
                    for (Dogfighter fighter : fight.getFighters()) {
                        if (fighter.isDone()) continue;
                        if (fighter.side == 0) side++;
                        if (fighter.getStrafeTarget() == base) attacked = true;
                        if (fighter.home != base) continue;

                        if (fighter.isFighting()) out.add(fighter.group);
                        launched.add(fighter.group);
                        if (fighter.group.role == WingType.Role.SUPPORT) support = true;
                        if (seen.add(fighter) && fighter.group.members.get(0) == fighter) {
                            float off = Vector2f.sub(fighter.pos, base.loc, null).length();
                            float toFight = (-fighter.pos.x + base.loc.x) * base.loc.x + (-fighter.pos.y + base.loc.y) * base.loc.y;
                            worstPad = Math.max(worstPad, Math.abs(off - base.radius * 0.6f));
                            if (toFight <= 0f) worstPad = Float.MAX_VALUE;
                        }
                        if (arrived < 0f && fighter.pos.length() < 190f + ShuttleDogfight.LEASH) arrived = time;
                    }
                    maxOut = Math.max(maxOut, out.size());
                    maxSide = Math.max(maxSide, side);
                }

                check(!launched.isEmpty(), at + "the base launched nothing in 90 s");
                check(maxOut <= ShuttleDogfights.MAX_BASE_GROUPS, at + maxOut + " base groups out at once, cap " + ShuttleDogfights.MAX_BASE_GROUPS);
                check(maxSide <= ShuttleDogfight.MAX_PER_SIDE, at + "the base's side flew " + maxSide + " fighters, cap " + ShuttleDogfight.MAX_PER_SIDE);
                check(worstPad < 15f, at + "a base group launched " + worstPad + " su off the side of the base that faces the fight");
                check(arrived >= 0f && arrived < 30f, at + "no base fighter reached the fight in 30 s (" + arrived + ")");
                check(!attacked, at + "a fighter strafed the base");
                check(!support, at + "a base group flew support at its planet");

                fight.end(0);
                float end = 0f;
                boolean home = true;
                Map<Dogfighter, Vector2f> last = new IdentityHashMap<>();
                while (!fight.isOver() && end < 60f) {
                    for (Dogfighter fighter : fight.getFighters()) if (fighter.home == base) last.put(fighter, new Vector2f(fighter.pos));
                    fight.advance(dt);
                    end += dt;
                }
                for (Map.Entry<Dogfighter, Vector2f> entry : last.entrySet()) {
                    if (entry.getKey().getState() == Dogfighter.State.RETURN && Vector2f.sub(entry.getValue(), base.loc, null).length() > base.radius) home = false;
                }
                check(fight.isOver(), at + "battle end not over after 60 s, " + fight.getFighters().size() + " fighters left");
                check(home, at + "a base fighter ended its flight home outside the base");
                if (seed == 7) notes.add(String.format("base pickets at %s Hz: %d groups launched in 90 s, first reach the fight after %.1f s, all home %.1f s after the end", rate, launched.size(), arrived, end));
            }
        }
    }

    // a craft's own trail stays inside the roll's range, keeps the rest of the look, and the rolls differ
    private void checkLook() {
        Random random = new Random(7);
        float minSeconds = Float.MAX_VALUE;
        float maxSeconds = 0f;
        float minWidth = Float.MAX_VALUE;
        float maxWidth = 0f;
        for (ShuttleLook base : new ShuttleLook[]{ShuttleLook.CRAFT, ShuttleLook.SERVICE, ShuttleLook.SMUGGLER, ShuttleLook.HUNT}) {
            for (int i = 0; i < 200; i++) {
                ShuttleLook look = base.varied(random);
                float seconds = look.trailSeconds() / base.trailSeconds();
                float width = look.trailWidth() / base.trailWidth();
                minSeconds = Math.min(minSeconds, seconds);
                maxSeconds = Math.max(maxSeconds, seconds);
                minWidth = Math.min(minWidth, width);
                maxWidth = Math.max(maxWidth, width);
                check(look.glow() == base.glow() && look.trailAlpha() == base.trailAlpha() && look.flicker() == base.flicker() && look.tumbleRate() == base.tumbleRate(),
                        "a craft's own trail changed more of the look than time and width");
            }
        }
        check(minSeconds >= ShuttleLook.TRAIL_SECONDS_MIN - 0.001f && maxSeconds <= ShuttleLook.TRAIL_SECONDS_MAX + 0.001f,
                "trail time rolled " + minSeconds + " to " + maxSeconds + " of the look's");
        check(minWidth >= ShuttleLook.TRAIL_WIDTH_MIN - 0.001f && maxWidth <= ShuttleLook.TRAIL_WIDTH_MAX + 0.001f, "trail width rolled " + minWidth + " to " + maxWidth + " of the look's");
        check(maxSeconds - minSeconds > 0.5f && maxWidth - minWidth > 0.3f, "trail rolls barely differ: time " + minSeconds + " to " + maxSeconds + ", width " + minWidth + " to " + maxWidth);
    }

    // side 0: gun escorts and torpedo bombers, side 1: laser escorts and gun support, two fleets each 220 su apart
    private static ShuttleDogfight newFight(Random random, List<DogfightFleet> fleets) {
        DogfightHost host = new DogfightHost() {
            @Override
            public void particle(Vector2f loc, Vector2f vel, float size, float brightness, float duration, Color color) {
            }

            @Override
            public Refuge findRefuge(Dogfighter fighter) {
                return null;
            }
        };

        ShuttleDogfight fight = new ShuttleDogfight(host, random);
        WingType[][] wings = {
                {wing(WingType.Role.ESCORT, true, false, false), wing(WingType.Role.STRIKE, false, false, true)},
                {wing(WingType.Role.ESCORT, false, true, false), wing(WingType.Role.SUPPORT, true, false, false)}};
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < 2; i++) {
                DogfightFleet fleet = new DogfightFleet(side, List.of(wings[side]));
                fleet.loc.set(side == 0 ? -110f : 110f, i == 0 ? -60f : 60f);
                fleet.radius = 40f;
                fleets.add(fleet);
                fight.addFleet(fleet);
            }
            fight.setWantedGroups(side, 4);
        }
        fight.setCenter(0f, 0f, 190f);
        return fight;
    }

    private static WingType wing(WingType.Role role, boolean guns, boolean lasers, boolean torpedoes) {
        ShuttleHull.Look look = new ShuttleHull.Look("check_" + role, null, Color.ORANGE, Color.ORANGE, true);
        return new WingType(new ShuttleHull(look, true, false, true, false, false, 2, 4f, 6f), role, guns, lasers, torpedoes, Color.RED);
    }

    private void check(boolean passed, String problem) {
        checks++;
        if (!passed) problems.add(problem);
    }

    // a cursor moves at the same speed on beziers and circles, and arrives at the same time at any frame rate
    // 16 sample tables, linear inside a sample: in the first sample after a short bezier handle a step strays by about 20%
    private void checkConstantSpeed() {
        for (float rate : RATES) {
            Body center = new Body(0f, 0f, 100f);
            ShuttlePath path = testPath(center);
            path.rebuild();
            float length = path.getLength();
            float dt = 1f / rate;
            float step = SPEED * dt;

            ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
            Vector2f last = new Vector2f();
            Vector2f point = new Vector2f();
            path.getPoint(cursor, last);
            float worst = 0f;
            float worstAt = 0f;
            int frames = 0;
            boolean done = false;
            while (!done && frames < 100000) {
                path.refresh(cursor);
                done = path.move(cursor, step);
                path.getPoint(cursor, point);
                frames++;
                float error = Math.abs(Vector2f.sub(point, last, null).length() - step) / step;
                if (!done && error > worst) {
                    worst = error;
                    worstAt = path.getTraveled(cursor);
                }
                last.set(point);
            }

            float time = frames * dt;
            check(done, rate + " Hz: cursor never reached the end");
            check(Math.abs(time - length / SPEED) <= dt + length / SPEED * 0.0001f, rate + " Hz: arrived after " + time + " s, expected " + length / SPEED);
            check(worst < 0.25f, rate + " Hz: step length off by " + worst * 100f + "% at " + worstAt + " of " + length);
        }
    }

    // a rebuilt table never moves the craft; a lane that moves as a whole carries the craft with it
    private void checkRefresh() {
        Body a = new Body(-1500f, 200f, 120f);
        Body b = new Body(1800f, -400f, 90f);
        ShuttlePath path = lane(a, b);
        path.rebuild();

        Vector2f before = new Vector2f();
        Vector2f after = new Vector2f();
        ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
        for (int i = 1; i < 10; i++) {
            path.place(cursor, path.getLength() * i / 10f);
            path.getPoint(cursor, before);
            path.refresh(cursor);
            path.rebuild();
            path.getPoint(cursor, after);
            check(before.equals(after), "refresh moved a still craft at " + i + "/10 from " + before + " to " + after);
        }

        for (int i = 1; i < 10; i++) {
            path.place(cursor, path.getLength() * i / 10f);
            path.getPoint(cursor, before);
            a.loc.translate(37f, -21f);
            b.loc.translate(37f, -21f);
            path.refresh(cursor);
            path.getPoint(cursor, after);
            float dx = after.x - before.x - 37f;
            float dy = after.y - before.y + 21f;
            check(Math.abs(dx) + Math.abs(dy) < 0.05f, "refresh did not carry the craft with its lane at " + i + "/10, off by " + dx + ", " + dy);
        }
    }

    // moving over segment ends keeps the whole distance
    private void checkMoveAcross() {
        Body center = new Body(0f, 0f, 100f);
        ShuttlePath path = testPath(center);
        path.rebuild();
        float length = path.getLength();
        ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();

        for (float start = 5f; start < length - 400f; start += length / 23f) {
            for (float distance : new float[]{1f, 50f, 333f}) {
                path.place(cursor, start);
                float before = path.getTraveled(cursor);
                boolean done = path.move(cursor, distance);
                float after = path.getTraveled(cursor);
                check(!done && Math.abs(after - before - distance) < 0.01f, "move " + distance + " from " + before + " went " + (after - before));
            }
        }

        path.place(cursor, length - 10f);
        check(path.move(cursor, 20f), "move past the end did not report the end");
        check(Math.abs(path.getTraveled(cursor) - length) < 0.01f, "move past the end stopped at " + path.getTraveled(cursor) + " of " + length);
    }

    // a lane across a star stays clear of it while both anchors orbit during the flight
    private void checkStarPass() {
        Body star = new Body(0f, 0f, 400f);
        float clearance = star.radius * 1.1f;

        for (float rate : RATES) {
            for (float offset : new float[]{-30f, 30f}) {
                for (float bend : new float[]{-300f, 0f, 300f}) {
                    Body a = new Body(0f, 0f, 150f);
                    Body b = new Body(0f, 0f, 100f);
                    orbit(a, 2200f, 10f, 0f);
                    orbit(b, 2900f, 185f, 0f);

                    ShuttlePath.Waypoint start = new ShuttlePath.PadWaypoint(anchor(a), new ShuttlePath.EntityWaypoint(b.token), 8f, 0f, false);
                    ShuttlePath.Waypoint end = new ShuttlePath.PadWaypoint(anchor(b), new ShuttlePath.EntityWaypoint(a.token), -8f, 0f, true);
                    ShuttlePath.Waypoint pass = new ShuttlePath.StarPassWaypoint(a.token, b.token, star.token, clearance, bend, offset, false);
                    ShuttlePath path = new ShuttlePath()
                            .add(new ShuttlePath.BezierSegment(start, pass, 230f, 700f, 0f))
                            .add(new ShuttlePath.BezierSegment(pass, end, 700f, 180f, 0f));
                    path.rebuild();

                    float dt = 1f / rate;
                    float time = 0f;
                    float closest = Float.MAX_VALUE;
                    ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
                    Vector2f point = new Vector2f();
                    boolean done = false;
                    while (!done && time < 1000f) {
                        time += dt;
                        orbit(a, 2200f, 10f, time);
                        orbit(b, 2900f, 185f, time);
                        path.refresh(cursor);
                        done = path.move(cursor, SPEED * 4f * dt);
                        path.getPoint(cursor, point);
                        closest = Math.min(closest, point.length());
                    }

                    String name = rate + " Hz, offset " + offset + ", bend " + bend;
                    check(done, name + ": star pass flight never ended");
                    check(closest >= star.radius, name + ": star pass came within " + closest + " of a " + star.radius + " su star");
                }
            }
        }
    }

    private void checkStates() {
        for (ShuttleState from : ShuttleState.values()) {
            for (Map.Entry<String, UnaryOperator<ShuttleState>> change : CHANGES.entrySet()) {
                ShuttleState expected = null;
                for (Object[] row : TRANSITIONS) if (row[0] == from && row[1].equals(change.getKey())) expected = (ShuttleState) row[2];

                ShuttleState result;
                try {
                    result = change.getValue().apply(from);
                } catch (IllegalStateException e) {
                    result = null;
                }

                check(result == expected, change.getKey() + " from " + from + " gave " + result + ", expected " + (expected != null ? expected : "a throw"));
            }
        }

        check(LOOKS.length == ShuttleState.values().length, "state look table misses a state");
        for (Object[] row : LOOKS) {
            ShuttleState state = (ShuttleState) row[0];
            check(state.pace == (float) row[1] && state.turnMult == (float) row[2], state + " pace " + state.pace + " turn " + state.turnMult);
            check(state.isFleeing() == (boolean) row[3] && state.isHolding() == (boolean) row[4] && state.isStranded() == (boolean) row[5],
                    state + " flags differ from the old flags");
        }
    }

    // a cruise reaches the sight, laps it outside its radius at 0.9 speed and lands back at home
    private void checkCruise() {
        for (int seed = 0; seed < 20; seed++) {
            Body home = new Body(0f, 0f, 120f);
            Body sight = new Body(0f, 0f, 200f);
            orbit(home, 1800f, 20f, 0f);
            orbit(sight, 3400f, 60f, 0f);
            ShuttlePaths paths = new ShuttlePaths(new ShuttleNetwork(), new Random(seed));
            ShuttlePath path = paths.cruisePath(anchor(home), sight.token, paths.rollCruise((seed % 5 - 2) * 0.1f));
            path.rebuild();

            float time = 0f;
            float closestSight = Float.MAX_VALUE;
            float lapSpeed = 0f;
            ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
            Vector2f point = new Vector2f();
            boolean done = false;
            while (!done && time < 2000f) {
                time += 1f / 60f;
                orbit(home, 1800f, 20f, time);
                orbit(sight, 3400f, 60f, time);
                path.refresh(cursor);
                done = path.move(cursor, SPEED / 60f);
                path.getPoint(cursor, point);
                closestSight = Math.min(closestSight, Vector2f.sub(point, sight.loc, null).length());
                if (path.getSegment(cursor) instanceof ShuttlePath.CircleSegment) lapSpeed = path.getSpeedMult(cursor);
            }

            String name = "cruise seed " + seed;
            check(done, name + ": never ended");
            check(closestSight >= sight.radius * 1.2f, name + ": came within " + closestSight + " of the sight");
            check(closestSight <= sight.radius * 1.5f + 60f + 1f, name + ": never reached the lap, closest " + closestSight);
            check(lapSpeed == 0.9f, name + ": lap speed " + lapSpeed);
            check(Vector2f.sub(point, home.loc, null).length() <= home.radius, name + ": ended " + Vector2f.sub(point, home.loc, null).length() + " from home");
        }
    }

    // predict matches a stepped vanilla orbit, for a planet and a moon, ahead and back in time
    private void checkOrbits() {
        Body star = new Body(0f, 0f, 500f);
        Body planet = new Body(star, 230f, 7500f, 250f, 350f);
        Body moon = new Body(planet, 110f, 1400f, 45f, 120f);
        Body wild = new Body(0f, 0f, 100f);
        orbit(wild, 2000f, 0f, 0f);
        Body[] system = {star, planet, moon};

        check(ShuttleOrbits.isPredictable(star.token) && ShuttleOrbits.isPredictable(planet.token) && ShuttleOrbits.isPredictable(moon.token),
                "a body on vanilla circular orbits is not predictable");
        check(!ShuttleOrbits.isPredictable(wild.token), "a body on an unknown orbit counts as predictable");
        check(ShuttleOrbits.getCommonFrame(moon.token, planet.token) == planet.token, "a moon and its planet do not share the planet as frame");
        check(ShuttleOrbits.getCommonFrame(moon.token, star.token) == star.token, "a moon and the star do not share the star as frame");
        check(ShuttleOrbits.getCommonFrame(moon.token, wild.token) == null, "bodies without a shared focus share a frame");

        Vector2f predicted = new Vector2f();
        for (float now : new float[]{0f, 317f}) {
            for (float ahead : new float[]{-80f, 12f, 240f, 900f}) {
                for (Body body : system) body.step(now);
                ShuttleOrbits.predict(moon.token, ahead, predicted);
                Vector2f relative = new Vector2f();
                ShuttleOrbits.predict(moon.token, planet.token, ahead, relative);
                for (Body body : system) body.step(now + ahead);
                float miss = Vector2f.sub(predicted, moon.loc, null).length();
                float relativeMiss = Vector2f.sub(Vector2f.add(relative, planet.loc, null), moon.loc, null).length();
                check(miss < 0.5f, "moon predicted " + ahead + " s ahead at " + now + " s is " + miss + " su off");
                check(relativeMiss < 0.5f, "moon against its planet predicted " + ahead + " s ahead is " + relativeMiss + " su off");
            }
        }
    }

    // a fixed course: the nose follows the real movement, the craft meets the pad, also when slow, held back or placed mid flight
    private void checkCourses() {
        Body star = new Body(0f, 0f, 500f);
        Body sindria = new Body(star, 0f, 2900f, 100f, 150f);
        Body salus = new Body(star, 230f, 7500f, 250f, 350f);
        Body cruor = new Body(salus, 45f, 700f, 25f, 80f);
        Body volturn = new Body(salus, 110f, 1400f, 45f, 120f);
        Body umbra = new Body(star, 280f, 11000f, 600f, 150f);
        Body opposite = new Body(star, 185f, 3600f, 140f, 130f);
        Body[] system = {star, sindria, salus, cruor, volturn, umbra, opposite};
        ShuttleNetwork network = new ShuttleNetwork();
        float clearance = star.radius * 1.5f;
        network.bodies.add(new ShuttleNetwork.Body(star.token, clearance));
        for (Body body : system) if (body != star) network.bodies.add(new ShuttleNetwork.Body(body.token, body.radius * 1.3f + 30f));

        Body[][] pairs = {{sindria, volturn}, {volturn, sindria}, {sindria, umbra}, {umbra, sindria}, {cruor, volturn}, {volturn, cruor},
                {sindria, opposite}, {opposite, sindria}, {salus, volturn}, {volturn, salus}, {sindria, salus}};
        int seed = 0;
        long planNanos = 0L;
        int plans = 0;
        for (Body[] pair : pairs) {
            for (float launch : new float[]{0f, 400f, 800f}) {
                for (float speed : new float[]{20f, 27f, 34f, 60f}) {
                    for (Body body : system) body.step(launch);
                    ShuttlePaths paths = new ShuttlePaths(network, new Random(seed++));
                    ShuttlePath path = paths.lanePath(anchor(pair[0]), anchor(pair[1]), (seed % 5 - 2) * 0.1f, false);
                    String name = "course " + names(system, pair) + " at " + launch + " s, " + speed + " su/s";
                    if (!(path.getSegment(new ShuttlePath.Cursor()) instanceof ShuttleCourse)) {
                        check(false, name + ": no fixed course was planned");
                        continue;
                    }

                    flyCourse(path, pair, system, star, salus, clearance, launch, speed, speed, 0f, -1f, name);
                    planNanos += planTime;
                    plans++;
                    if (launch == 400f && speed == 27f) {
                        path = new ShuttlePaths(network, new Random(seed)).lanePath(anchor(pair[0]), anchor(pair[1]), 0.1f, false);
                        flyCourse(path, pair, system, star, salus, clearance, launch, speed, speed * 0.95f, 0f, -1f, name + ", 5% slow");
                        path = new ShuttlePaths(network, new Random(seed)).lanePath(anchor(pair[0]), anchor(pair[1]), 0.1f, false);
                        flyCourse(path, pair, system, star, salus, clearance, launch, speed, speed, 6f, -1f, name + ", held 6 s");
                        path = new ShuttlePaths(network, new Random(seed)).lanePath(anchor(pair[0]), anchor(pair[1]), 0.1f, false);
                        flyCourse(path, pair, system, star, salus, clearance, launch, speed, speed, 0f, 0.45f, name + ", placed mid flight");
                    }
                }
            }
        }

        notes.add("fixed courses, worst of " + plans + " flights and their slow, held and placed runs: " + worst[0] + " su off the pad, nose over a second "
                + worst[1] + " degrees off in transit (" + worst[5] + " off plan), " + worst[2] + " sideways in a hand over, speed over a second "
                + worst[3] * 100f + "% off, largest jump " + worst[4] + " su");
        // timed once the JIT has seen the code
        for (Body body : system) body.step(0f);
        ShuttlePaths timed = new ShuttlePaths(network, new Random(11));
        long planStart = System.nanoTime();
        for (int i = 0; i < 400; i++) {
            Body[] pair = pairs[i % pairs.length];
            ShuttleAnchor from = anchor(pair[0]);
            ShuttleAnchor to = anchor(pair[1]);
            timed.lanePath(from, to, 0.1f, false).prepare(new ShuttleCourse.Profile(27f, 0.35f, from.getLandingLength(), to.getLandingLength()));
        }
        notes.add("fixed course plan: " + (System.nanoTime() - planStart) / 400L / 1000L + " us each over 400 plans, " + planNanos / Math.max(1, plans) / 1000L
                + " us in the first " + plans);

        // short hops and bodies on unknown orbits keep the live lane
        for (Body body : system) body.step(0f);
        Body near = new Body(sindria, 10f, 420f, 30f, 40f);
        Body wild = new Body(0f, 0f, 100f);
        orbit(wild, 5000f, 40f, 0f);
        ShuttlePaths paths = new ShuttlePaths(network, new Random(3));
        check(!(paths.lanePath(anchor(sindria), anchor(near), 0f, false).getSegment(new ShuttlePath.Cursor()) instanceof ShuttleCourse),
                "a hop with under " + ShuttlePaths.COURSE_MIN_GAP + " su of open space got a fixed course");
        check(!(paths.lanePath(anchor(sindria), anchor(wild), 0f, false).getSegment(new ShuttlePath.Cursor()) instanceof ShuttleCourse),
                "a lane to a body on an unknown orbit got a fixed course");
    }

    private long planTime;
    private final float[] worst = new float[6];

    private void flyCourse(ShuttlePath path, Body[] pair, Body[] system, Body star, Body salus, float clearance, float launch, float planSpeed, float speed,
                           float held, float placed, String name) {
        ShuttleAnchor from = anchor(pair[0]);
        ShuttleAnchor to = anchor(pair[1]);
        float minEase = 0.35f;
        for (Body body : system) body.step(launch);
        long before = System.nanoTime();
        path.prepare(new ShuttleCourse.Profile(planSpeed, minEase, from.getLandingLength(), to.getLandingLength()));
        planTime = System.nanoTime() - before;
        path.rebuild();

        ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
        ShuttleCourse course = (ShuttleCourse) path.getSegment(cursor);
        boolean moons = (pair[0].focus == salus || pair[0] == salus) && (pair[1].focus == salus || pair[1] == salus);
        check(course.getTransitFrame() == (moons ? salus.token : star.token), name + ": wrong transit frame");

        float dt = 1f / 60f;
        float time = launch;
        for (; time < launch + held; time += dt) for (Body body : system) body.step(time);
        if (placed > 0f) {
            path.place(cursor, path.getLength() * placed);
            if (path.warm(cursor)) path.rebuild();
        }

        Vector2f point = new Vector2f();
        Vector2f last = new Vector2f();
        Vector2f tangent = new Vector2f();
        Vector2f frameLast = new Vector2f();
        Vector2f fromLast = new Vector2f(pair[0].loc);
        Vector2f toLast = new Vector2f(pair[1].loc);
        Body frame = moons ? salus : star;
        frameLast.set(frame.loc);
        path.getPoint(cursor, last);

        float worstHandover = 0f;
        float worstJump = 0f;
        float worstSecond = 0f;
        float worstCrab = 0f;
        float side = 0f;
        float flown = 0f;
        float planned = 0f;
        int window = 0;
        float closestStar = Float.MAX_VALUE;
        float pathSpeed = 0f;
        boolean done = false;
        boolean first = true;
        int steps = 0;
        while (!done && steps++ < 600000) {
            time += dt;
            for (Body body : system) body.step(time);
            path.advance(cursor, dt, time);
            path.refresh(cursor);

            float total = path.getLength();
            float traveled = path.getTraveled(cursor);
            float launchLength = Math.min(from.getLandingLength(), total * 0.4f);
            float landLength = Math.min(to.getLandingLength(), total * 0.4f);
            float ease = 1f;
            if (traveled < launchLength) ease = Math.min(ease, minEase + (1f - minEase) * smooth(traveled / launchLength));
            if (total - traveled < landLength) ease = Math.min(ease, minEase + (1f - minEase) * smooth((total - traveled) / landLength));
            pathSpeed = speed * ease;
            done = path.move(cursor, pathSpeed * dt);
            path.getPoint(cursor, point);
            path.getTangent(cursor, tangent);

            if (first && placed <= 0f) {
                float startMiss = Math.abs(Vector2f.sub(point, pair[0].loc, null).length() - pair[0].radius * from.getPadDepth());
                check(startMiss < 2f, name + ": starts " + startMiss + " su off its pad");
            }

            float distance = path.getTraveled(cursor);
            float shareA = course.getShareA(distance);
            float shareB = course.getShareB(distance);
            // the step against the nearer reference: the body above half its share, the transit frame below
            Vector2f reference = shareA >= 0.5f ? Vector2f.sub(pair[0].loc, fromLast, null)
                    : shareB >= 0.5f ? Vector2f.sub(pair[1].loc, toLast, null) : Vector2f.sub(frame.loc, frameLast, null);
            float stepX = point.x - last.x - reference.x;
            float stepY = point.y - last.y - reference.y;
            float stepLength = (float) Math.sqrt(stepX * stepX + stepY * stepY);
            if (!first && !done && stepLength > 0.01f) {
                boolean transit = shareA <= 0f && shareB <= 0f;
                boolean handover = (shareA > 0f && shareA < 1f) || (shareB > 0f && shareB < 1f);
                if (transit) {
                    worstJump = Math.max(worstJump, Math.abs(stepLength - pathSpeed * dt));
                    flown += stepLength;
                    planned += pathSpeed * dt;
                    side += stepX * -tangent.y + stepY * tangent.x;
                    if (++window == 60) {
                        worstSecond = Math.max(worstSecond, Math.abs(flown - planned) / planned);
                        worstCrab = Math.max(worstCrab, (float) Math.toDegrees(Math.atan2(Math.abs(side), flown)));
                        window = 0;
                        flown = 0f;
                        planned = 0f;
                        side = 0f;
                    }
                } else if (handover) {
                    // sideways speed against the path speed: the craft can stand still against the far reference there, which leaves no direction to compare
                    float sideways = Math.abs(stepX * -tangent.y + stepY * tangent.x) / dt;
                    worstHandover = Math.max(worstHandover, (float) Math.toDegrees(Math.atan2(sideways, pathSpeed)));
                }
            }

            first = false;
            last.set(point);
            frameLast.set(frame.loc);
            fromLast.set(pair[0].loc);
            toLast.set(pair[1].loc);
            if (frame == star) closestStar = Math.min(closestStar, point.length());
        }

        float miss = Math.abs(Vector2f.sub(point, pair[1].loc, null).length() - pair[1].radius * to.getPadDepth());
        boolean offPlan = speed != planSpeed || held > 0f || placed > 0f;
        worst[0] = Math.max(worst[0], miss);
        if (!offPlan) worst[1] = Math.max(worst[1], worstCrab);
        else worst[5] = Math.max(worst[5], worstCrab);
        worst[2] = Math.max(worst[2], worstHandover);
        worst[3] = Math.max(worst[3], worstSecond);
        worst[4] = Math.max(worst[4], worstJump);
        check(done, name + ": never ended");
        check(miss < 5f, name + ": ended " + miss + " su off the pad");
        // over a second, one frame can hold the whole of a small course change; a craft off its plan drifts with the course at up to REAIM_SPEED
        check(worstCrab < (offPlan ? 6f : 2f), name + ": nose " + worstCrab + " degrees off the real movement over a second of transit");
        // a craft off its plan is also carried by the course as that moves to the new meeting point
        float speedSlack = offPlan ? 0.2f : 0.03f;
        check(worstSecond < speedSlack, name + ": real speed " + worstSecond * 100f + "% off the path speed over a second of transit");
        check(worstJump < 0.3f, name + ": jumped " + worstJump + " su in one frame");
        check(worstHandover < 8f, name + ": nose " + worstHandover + " degrees off in a hand over");
        if (frame == star) check(closestStar >= clearance * 0.9f, name + ": came within " + closestStar + " su of the star, clearance " + clearance);
    }

    // a cruise on fixed courses: out to the sight, one lap, home again
    private void checkCourseCruise() {
        Body star = new Body(0f, 0f, 500f);
        Body home = new Body(star, 20f, 2900f, 100f, 150f);
        Body sight = new Body(star, 60f, 5200f, 190f, 200f);
        Body[] system = {star, home, sight};
        for (int seed = 0; seed < 10; seed++) {
            for (Body body : system) body.step(0f);
            ShuttlePaths paths = new ShuttlePaths(new ShuttleNetwork(), new Random(seed));
            ShuttleAnchor anchor = anchor(home);
            ShuttlePath path = paths.cruisePath(anchor, sight.token, paths.rollCruise((seed % 5 - 2) * 0.1f));
            path.prepare(new ShuttleCourse.Profile(27f, 0.35f, anchor.getLandingLength(), anchor.getLandingLength()));
            path.rebuild();

            float time = 0f;
            float dt = 1f / 60f;
            float closestSight = Float.MAX_VALUE;
            boolean lapped = false;
            float worstJump = 0f;
            ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
            Vector2f point = new Vector2f();
            Vector2f last = new Vector2f();
            path.getPoint(cursor, last);
            boolean done = false;
            while (!done && time < 3000f) {
                time += dt;
                for (Body body : system) body.step(time);
                path.advance(cursor, dt, time);
                path.refresh(cursor);
                done = path.move(cursor, 27f * path.getSpeedMult(cursor) * dt);
                path.getPoint(cursor, point);
                closestSight = Math.min(closestSight, Vector2f.sub(point, sight.loc, null).length());
                if (path.getSegment(cursor) instanceof ShuttlePath.CircleSegment) lapped = true;
                worstJump = Math.max(worstJump, Vector2f.sub(point, last, null).length());
                last.set(point);
            }

            String name = "course cruise seed " + seed;
            float end = Math.abs(Vector2f.sub(point, home.loc, null).length() - home.radius * anchor.getPadDepth());
            check(path.getSegment(new ShuttlePath.Cursor()) instanceof ShuttleCourse, name + ": no fixed course was planned");
            check(done && lapped, name + ": never flew the lap and home");
            check(closestSight >= sight.radius * 1.2f, name + ": came within " + closestSight + " of the sight");
            check(end < 5f, name + ": ended " + end + " su off the home pad");
            // 27 su/s and the fastest body at 19 su/s make under 0.8 su a frame
            check(worstJump < 1.5f, name + ": jumped " + worstJump + " su in one frame");
        }
    }

    private static String names(Body[] system, Body[] pair) {
        String[] names = {"star", "sindria", "salus", "cruor", "volturn", "umbra", "opposite"};
        String result = "";
        for (Body body : pair) for (int i = 0; i < system.length; i++) if (system[i] == body) result += (result.isEmpty() ? "" : " to ") + names[i];
        return result;
    }

    private static float smooth(float x) {
        float t = Math.max(0f, Math.min(1f, x));
        return t * t * (3f - 2f * t);
    }

    // a surface hop starts and ends on its planet, clears the limb in between and stays close
    private void checkSurfaceHop() {
        for (int seed = 0; seed < 40; seed++) {
            Body home = new Body(0f, 0f, 60f + seed * 6f);
            orbit(home, 2500f, 30f, 0f);
            ShuttlePath path = new ShuttlePaths(new ShuttleNetwork(), new Random(seed)).surfacePath(anchor(home));
            path.rebuild();

            float time = 0f;
            float farthest = 0f;
            float atHalf = 0f;
            float total = path.getLength();
            ShuttlePath.Cursor cursor = new ShuttlePath.Cursor();
            Vector2f point = new Vector2f();
            path.getPoint(cursor, point);
            float start = Vector2f.sub(point, home.loc, null).length();
            boolean done = false;
            while (!done && time < 300f) {
                time += 1f / 60f;
                orbit(home, 2500f, 30f, time);
                path.refresh(cursor);
                done = path.move(cursor, SPEED / 60f);
                path.getPoint(cursor, point);
                float dist = Vector2f.sub(point, home.loc, null).length();
                farthest = Math.max(farthest, dist);
                if (Math.abs(path.getTraveled(cursor) - total * 0.5f) < SPEED / 60f) atHalf = dist;
            }

            String name = "surface hop seed " + seed;
            check(done, name + ": never ended");
            check(start <= home.radius && Vector2f.sub(point, home.loc, null).length() <= home.radius, name + ": does not start and end on the planet");
            check(atHalf >= home.radius * 1.05f, name + ": half way only " + atHalf / home.radius + " radii out");
            check(farthest <= home.radius * 2.2f, name + ": flies " + farthest / home.radius + " radii out");
        }
    }

    // a busy system keeps room for local flights, lanes scale down but keep one flight each, rare flights fit while there is room
    // at most 3 craft leave one pad within the window, other pads are not affected
    private void checkDepartures() {
        ShuttleAnchor pad = anchor(new Body(0f, 0f, 100f));
        ShuttleAnchor other = anchor(new Body(2000f, 0f, 100f));
        ShuttleDepartures departures = new ShuttleDepartures();
        check(departures.getRoom(pad, 0f) == 3, "empty pad has room " + departures.getRoom(pad, 0f));
        check(departures.getRoom(null, 0f) == 3, "no anchor has room " + departures.getRoom(null, 0f));

        departures.add(pad, 2, 0f);
        check(departures.getRoom(pad, 1f) == 1, "pad with 2 out has room " + departures.getRoom(pad, 1f));
        departures.add(pad, 1, 5f);
        check(departures.getRoom(pad, 6f) == 0, "full pad has room " + departures.getRoom(pad, 6f));
        check(departures.getRoom(other, 6f) == 3, "other pad has room " + departures.getRoom(other, 6f));
        check(departures.getRoom(pad, ShuttleDepartures.WINDOW + 0.1f) == 2, "pad after the first pair left has room " + departures.getRoom(pad, ShuttleDepartures.WINDOW + 0.1f));

        departures.prune(30f);
        check(departures.getRoom(pad, 30f) == 3, "pruned pad has room " + departures.getRoom(pad, 30f));
    }

    private void checkBudget() {
        List<ShuttleRoute> routes = new ArrayList<>();
        for (int i = 0; i < 6; i++) routes.add(route(ShuttleRoute.Kind.MARKET, 8));
        routes.add(route(ShuttleRoute.Kind.PICKET, 2));
        routes.add(route(ShuttleRoute.Kind.PICKET, 2));
        for (int i = 0; i < 4; i++) routes.add(route(ShuttleRoute.Kind.CRUISE, 1));
        routes.add(route(ShuttleRoute.Kind.MINING, 3));
        routes.add(route(ShuttleRoute.Kind.HUNT, 1));

        ShuttleBudget budget = new ShuttleBudget();
        budget.update(routes, 60);
        int lanes = 0;
        for (ShuttleRoute route : routes) {
            if (route.kind.group != ShuttleBudget.Group.LANES) check(route.max == route.demand, route.kind + " max " + route.max + " differs from demand");
            else lanes += route.max;
        }

        check(lanes <= 41, "lanes take " + lanes + " of 60 with 19 reserved for local flights");
        check(lanes >= 36, "lanes scaled down to " + lanes + ", more than needed");
        budget.add(ShuttleBudget.Group.LANES, lanes);
        check(budget.getRoom(ShuttleBudget.Group.LOCAL) == 60 - lanes, "local room " + budget.getRoom(ShuttleBudget.Group.LOCAL) + " with lanes full");
        check(budget.getRoom(ShuttleBudget.Group.LANES) == 41 - lanes, "lanes have room " + budget.getRoom(ShuttleBudget.Group.LANES) + " inside the local reserve");
        budget.add(ShuttleBudget.Group.LOCAL, 10);
        check(budget.getRoom(ShuttleBudget.Group.RARE) == 50 - lanes, "rare room " + budget.getRoom(ShuttleBudget.Group.RARE));

        budget.update(routes, 6);
        for (ShuttleRoute route : routes) check(route.max >= 1, route.kind + " lost its last flight at cap 6");

        List<ShuttleRoute> quiet = List.of(route(ShuttleRoute.Kind.MARKET, 3), route(ShuttleRoute.Kind.PICKET, 1));
        budget.update(quiet, 60);
        check(quiet.get(0).max == 3, "a quiet system scaled its lane to " + quiet.get(0).max);
        budget.count(List.of());
        check(budget.getRoom(ShuttleBudget.Group.LANES) == 58 && budget.getRoom(ShuttleBudget.Group.LOCAL) == 57,
                "quiet system rooms " + budget.getRoom(ShuttleBudget.Group.LANES) + " and " + budget.getRoom(ShuttleBudget.Group.LOCAL));

        // local flights of a market out of the player's sight launch nothing but keep their reserve, lanes keep flying
        ShuttleAnchor far = new ShuttleAnchor(null, ShuttleAnchor.Type.PLANET, ShuttleAnchor.Role.MARKET, null, null);
        ShuttleAnchor near = new ShuttleAnchor(null, ShuttleAnchor.Type.PLANET, ShuttleAnchor.Role.MARKET, null, null);
        near.near = true;
        List<ShuttleRoute> sight = List.of(route(ShuttleRoute.Kind.MARKET, 10, far), route(ShuttleRoute.Kind.SUPPLY, 4, far), route(ShuttleRoute.Kind.PICKET, 2, far),
                route(ShuttleRoute.Kind.SUPPLY, 4, near), route(ShuttleRoute.Kind.CRUISE, 1, near));
        budget.update(sight, 60);
        check(sight.get(0).max == 10, "a lane from a far market scaled to " + sight.get(0).max);
        check(sight.get(1).max == 0 && sight.get(2).max == 0, "local flights of a far market keep " + sight.get(1).max + " and " + sight.get(2).max);
        check(sight.get(3).max == 4 && sight.get(4).max == 1, "local flights of a near market got " + sight.get(3).max + " and " + sight.get(4).max);
        budget.count(List.of());
        check(budget.getRoom(ShuttleBudget.Group.LANES) == 46, "lanes took the reserve of far local flights: lanes get " + budget.getRoom(ShuttleBudget.Group.LANES));
        far.near = true;
        budget.update(sight, 60);
        check(sight.get(1).max == 4 && sight.get(2).max == 2, "local flights did not come back once the player was near");

        // a hub the player flies to after the lanes filled up launches its local flights at once, scaled into the reserve
        ShuttleAnchor hub = new ShuttleAnchor(null, ShuttleAnchor.Type.PLANET, ShuttleAnchor.Role.MARKET, null, null);
        List<ShuttleRoute> busy = List.of(route(ShuttleRoute.Kind.MARKET, 100, hub), route(ShuttleRoute.Kind.SUPPLY, 20, hub), route(ShuttleRoute.Kind.SURFACE, 16, hub),
                route(ShuttleRoute.Kind.PICKET, 2, hub));
        budget.update(busy, 60);
        int lanesOut = busy.get(0).max;
        check(lanesOut == 36, "lanes fly " + lanesOut + " of 60 with a far hub, want 36");
        budget.count(List.of());
        budget.add(ShuttleBudget.Group.LANES, lanesOut);
        hub.near = true;
        budget.update(busy, 60);
        check(budget.getRoom(ShuttleBudget.Group.LOCAL) == 24, "a hub gets " + budget.getRoom(ShuttleBudget.Group.LOCAL) + " local craft on arrival with the lanes full, want 24");
        int localMax = busy.get(1).max + busy.get(2).max + busy.get(3).max * ShuttleRoute.Kind.PICKET.craftPerFlight;
        check(localMax <= 24 && localMax >= 20 && busy.get(3).max >= 1, "local flights over the reserve scaled to " + localMax + " craft, want 20 to 24");
    }

    // a big hub is many times livelier than a small military station, a size 5 market at density 1 is 1
    private void checkLiveliness() {
        float hub = ShuttleNetwork.getLiveliness(8, 1.5f, false, false);
        float fringe = ShuttleNetwork.getLiveliness(4, 1f, true, true);
        float plain = ShuttleNetwork.getLiveliness(5, 1f, false, false);
        check(Math.abs(plain - 1f) < 0.001f, "size 5 liveliness " + plain);
        check(hub > 5f, "Chicomoztoc liveliness " + hub);
        check(fringe < 0.35f, "Citadel Arcadia liveliness " + fringe);
        check(ShuttleNetwork.getLiveliness(6, 1f, false, false) > plain && ShuttleNetwork.getLiveliness(4, 1f, false, false) < plain, "liveliness does not grow with size");
    }

    // tags are a public contract: exact ids, the highest tier wins, only high counts as a convoy market
    private void checkTrafficTags() {
        check(ShuttleTrafficTag.HIGH.tag.equals("IndEvo_traffic_high") && ShuttleTrafficTag.MED.tag.equals("IndEvo_traffic_med")
                && ShuttleTrafficTag.LOW.tag.equals("IndEvo_traffic_low"), "traffic tag ids changed");
        check(ShuttleTrafficTag.get(tagged(Set.of("IndEvo_traffic_low", "IndEvo_traffic_high"))) == ShuttleTrafficTag.HIGH, "highest traffic tag does not win");
        check(ShuttleTrafficTag.get(tagged(Set.of("IndEvo_traffic_med"))) == ShuttleTrafficTag.MED, "med traffic tag not read");
        check(ShuttleTrafficTag.get(tagged(Set.of())) == null, "untagged entity has a traffic tag");
        check(ShuttleTrafficTag.HIGH.getLiveliness() > 1f && ShuttleTrafficTag.MED.getLiveliness() < 1f
                && ShuttleTrafficTag.LOW.getLiveliness() < ShuttleTrafficTag.MED.getLiveliness(), "traffic tag liveliness out of order");
        check(ShuttleTrafficTag.HIGH.size >= LaneFlights.CONVOY_MARKET_SIZE && ShuttleTrafficTag.MED.size < LaneFlights.CONVOY_MARKET_SIZE, "convoys do not match the traffic tags");

        ShuttleAnchor anchor = new ShuttleAnchor(tagged(Set.of("IndEvo_traffic_high")), ShuttleAnchor.Type.STATION, ShuttleAnchor.Role.TARGET, null, null);
        anchor.trafficTag = ShuttleTrafficTag.HIGH;
        check(anchor.getSize() == ShuttleTrafficTag.HIGH.size, "tagged anchor size " + anchor.getSize());
    }

    // near anchors and warm start clearance measure from the visible rect, not the player
    private void checkView() {
        ShuttleView view = new ShuttleView(100f, 50f, 2880f, 1620f);
        check(view.gap(new Vector2f(-2000f, 1000f)) == 0f, "point on screen has a gap");
        check(Math.abs(view.gap(new Vector2f(3480f, 50f)) - 500f) < 0.01f, "side gap " + view.gap(new Vector2f(3480f, 50f)));
        check(Math.abs(view.gap(new Vector2f(3280f, 2070f)) - 500f) < 0.01f, "corner gap " + view.gap(new Vector2f(3280f, 2070f)));
        check(view.gap(new Vector2f(100f, 50f + 1620f + ShuttleNetwork.NEAR_MARGIN)) <= ShuttleNetwork.NEAR_MARGIN, "near margin above the view");
    }

    private static SectorEntityToken tagged(Set<String> tags) {
        return (SectorEntityToken) Proxy.newProxyInstance(SectorEntityToken.class.getClassLoader(), new Class<?>[]{SectorEntityToken.class},
                (self, method, args) -> "hasTag".equals(method.getName()) ? tags.contains((String) args[0]) : defaultValue(method.getReturnType()));
    }

    private static ShuttleRoute route(ShuttleRoute.Kind kind, int demand) {
        return route(kind, demand, null);
    }

    private static ShuttleRoute route(ShuttleRoute.Kind kind, int demand, ShuttleAnchor from) {
        ShuttleRoute route = new ShuttleRoute(kind.name(), kind, from, null, 0f);
        route.demand = demand;
        return route;
    }

    // one lap per 400 s, far less than real orbits, so the lane turns a lot during one flight
    private static void orbit(Body body, float radius, float startAngle, float time) {
        body.wild = true;
        double angle = Math.toRadians(startAngle + time * 0.9f);
        body.loc.set((float) Math.cos(angle) * radius, (float) Math.sin(angle) * radius);
    }

    private static ShuttlePath testPath(Body center) {
        ShuttlePath.Waypoint start = new ShuttlePath.FixedWaypoint(new Vector2f(-900f, -300f), new Vector2f(1f, 0.2f));
        ShuttlePath.CircleSegment circle = new ShuttlePath.CircleSegment(center.token, 0f, 0f, 260f, 190f, 25f, 200f, 400f, 0f);
        ShuttlePath.Waypoint end = new ShuttlePath.FixedWaypoint(new Vector2f(800f, 700f), new Vector2f(0.3f, 1f));
        return new ShuttlePath()
                .add(new ShuttlePath.BezierSegment(start, new ShuttlePath.SegmentWaypoint(circle, 0f), 150f, 150f, 0f))
                .add(circle)
                .add(new ShuttlePath.BezierSegment(new ShuttlePath.SegmentWaypoint(circle, 1f), end, 150f, 200f, 0f))
                .add(new ShuttlePath.BezierSegment(end, new ShuttlePath.FixedWaypoint(new Vector2f(3800f, -200f), new Vector2f(1f, -0.4f)), 400f, 300f, 700f));
    }

    private static ShuttlePath lane(Body a, Body b) {
        ShuttlePath.Waypoint start = new ShuttlePath.PadWaypoint(anchor(a), new ShuttlePath.EntityWaypoint(b.token), -8f, 0f, false);
        ShuttlePath.Waypoint end = new ShuttlePath.PadWaypoint(anchor(b), new ShuttlePath.EntityWaypoint(a.token), 8f, 0f, true);
        return new ShuttlePath().add(new ShuttlePath.BezierSegment(start, end, 200f, 170f, 250f));
    }

    private static ShuttleAnchor anchor(Body body) {
        return new ShuttleAnchor(body.token, ShuttleAnchor.Type.PLANET, ShuttleAnchor.Role.MARKET, null, null);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> defaultValue(method.getReturnType()));
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        return null;
    }

    private static final class Body {
        private final Vector2f loc;
        private final float radius;
        private final SectorEntityToken token;
        private Body focus;
        private float orbitRadius;
        private float period;
        private float startAngle;
        private float angle;
        // moved by hand in a way no orbit getter tells, so no course is planned to it
        private boolean wild;

        private Body(float x, float y, float radius) {
            this.loc = new Vector2f(x, y);
            this.radius = radius;
            Object orbit = proxy(com.fs.starfarer.api.campaign.OrbitAPI.class);
            this.token = (SectorEntityToken) Proxy.newProxyInstance(SectorEntityToken.class.getClassLoader(), new Class<?>[]{SectorEntityToken.class},
                    (self, method, args) -> switch (method.getName()) {
                        case "getLocation" -> loc;
                        case "getRadius" -> this.radius;
                        case "isAlive" -> true;
                        case "getOrbit" -> focus != null || wild ? orbit : null;
                        case "getOrbitFocus" -> focus != null ? focus.token : null;
                        case "getCircularOrbitAngle" -> angle;
                        case "getCircularOrbitRadius" -> orbitRadius;
                        case "getCircularOrbitPeriod" -> wild ? 0f : period;
                        case "hashCode" -> System.identityHashCode(self);
                        case "equals" -> self == args[0];
                        default -> defaultValue(method.getReturnType());
                    });
        }

        // a vanilla circular orbit, period in days
        private Body(Body focus, float startAngle, float orbitRadius, float period, float radius) {
            this(0f, 0f, radius);
            this.focus = focus;
            this.startAngle = startAngle;
            this.orbitRadius = orbitRadius;
            this.period = period;
            step(0f);
        }

        // CircularOrbit.advance, the focus is stepped first
        private void step(float time) {
            if (focus == null) return;

            angle = startAngle - 360f * (time / 10f) / period;
            double rad = Math.toRadians(angle);
            loc.set(focus.loc.x + (float) Math.cos(rad) * orbitRadius, focus.loc.y + (float) Math.sin(rad) * orbitRadius);
        }
    }
}
