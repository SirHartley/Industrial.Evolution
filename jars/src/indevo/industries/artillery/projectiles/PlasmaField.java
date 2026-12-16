package indevo.industries.artillery.projectiles;

import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.exploration.fog.FogMode;
import indevo.industries.artillery.vfx.ArtyDraw;
import indevo.industries.artillery.vfx.ArtyFx;
import indevo.industries.artillery.vfx.ArtyShaders;
import indevo.utils.helper.ReducedTarget;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static indevo.industries.artillery.vfx.ArtyDraw.*;

// the plasma volley without its host: shells, pools, flung gobs, the burning cloud and its drawing; campaign entity and combat plugin wrap it
public class PlasmaField {

    public static final float MIN_FLIGHT = 2.5f;
    public static final float SPLIT_FRACTION = 0.6f;
    public static final float SUB_DELAY = 0.16f;
    public static final float SHELL_INTERVAL = 0.3f;
    public static final float CLUSTER_RING_WIDTH = 4f, CLUSTER_RETICULE_SIZE = 320f;
    public static final float COURSE_LEAD = 350f;
    public static final float CLUSTER_JITTER = 60f;
    public static final float CLUSTER_ROLL = 1.2f;
    public static final float GAP_KEEP = 360f;
    // shell glow, canister and trail size
    public static final float SHELL_SIZE = 0.4f;
    // seconds after the first landing; flames, smoke and fuel gobs are timed from HEAT_END
    public static final float HEAT_END = 14.2f, HEAT_FADE = 2.6f;
    public static final float END_SECONDS = HEAT_END + 4.3f;

    // along the course, across the course; TRIANGLE sits COURSE_LEAD ahead with the target in the gap, ON_TARGET burns on it and closes the way ahead
    private static final float[][] TRIANGLE = {{-350, -620}, {-350, 620}, {650, 0}};
    private static final float[][] ON_TARGET = {{0, 0}, {720, -525}, {720, 525}};
    // x, y, radius of the three pools of one cluster
    private static final float[][][] SUBS = {
            {{-43, -127, 230}, {177, 43, 200}, {-133, 83, 170}},
            {{3, -90, 240}, {213, 50, 190}, {-217, 40, 180}},
            {{-60, 110, 230}, {150, -70, 200}, {-150, -90, 175}}};
    // how far the smoke gets from the fire, 1 is about 300 su
    public static final float SMOKE_REACH = 1.1f;

    public static final float[] TRAIL = {255, 150, 60}, GOB_TRAIL = {255, 140, 50};
    private static final float[] SHELL = {255, 170, 80}, SPLIT = {255, 200, 120}, SPARK = {255, 190, 100}, IGNITE = {255, 190, 110}, FLASH = {255, 230, 190};
    private static final float[] SPARK_HOT = {255, 215, 130}, SPARK_END = {255, 70, 15}, EMBER = {255, 210, 120}, GOB = {255, 120, 30}, GOB_CORE = {255, 200, 110};
    private static final float[] FLARE = {255, 170, 80}, FLARE_SPARK = {255, 205, 110}, SMOKE = {70, 58, 52}, SPLAT_SMOKE = {60, 50, 46}, GOB_SPARK = {255, 190, 90}, GOB_SPARK_END = {220, 50, 10};

    public interface Host {
        void trail(float id, Vector2f at, float angle, float startWidth, float endWidth, float[] col, float alpha, float duration);

        void sound(String id, float pitch, float volume, Vector2f at);

        void ignited(Vector2f at, float radius);

        // a cluster shell leaves the muzzle
        default void launched(int shell) {
        }

        float newTrailId();
    }

    public static class Pool {
        public float x, y, r, land, t = -1f;
        public int cluster, sub;
        public float trailId;
    }

    public static class Gob {
        public float x0, y0, x1, y1, t, fly, h, r, life, seed, trailId;
        public int cluster;
        public boolean small;
    }

    public static class Splat {
        public float x, y, r, t, life, seed;
        public int cluster;
        public boolean small;

        public float env() {
            return Math.min(1f, t * 3f) * (1f - sstep(life - 1.6f, life, t));
        }
    }

    public float scale = 1f;
    public Vector2f origin = new Vector2f();
    public float[][] clusters = new float[3][2];
    public List<Pool> pools = new ArrayList<>();
    public List<Gob> gobs = new ArrayList<>();
    public List<Splat> splats = new ArrayList<>();
    public float elapsed = 0f, firstLand, launchSeconds, revealSeconds, flight, height, course, velocity;
    public long seed;
    // campaign aims ON_TARGET, combat keeps TRIANGLE
    public boolean onTarget;

    transient private ArtyFx fx;
    transient private Random rng;
    transient private float[] poolU, splatU;
    // world rectangles x0, y0, x1, y1 of the cloud quad and of everything the reduced draw covers
    transient private float[] lakeBox, burnBox;
    transient private boolean vis;
    // the host scales the smoke down in fog, where soot stands in for it
    transient public float plumeMult;

    public PlasmaField(long seed, float scale, float velocity) {
        this.seed = seed;
        this.scale = scale;
        this.velocity = velocity;
        readResolve();
    }

    Object readResolve() {
        fx = null;
        rng = new Random(seed ^ (long) (elapsed * 1000f));
        poolU = new float[ArtyShaders.LAKE_POOLS * 4];
        splatU = new float[ArtyShaders.LAKE_SPLATS * 4];
        lakeBox = new float[4];
        burnBox = new float[4];
        plumeMult = 1f;
        return this;
    }

    public float flightSeconds(float distance) {
        return Math.max(MIN_FLIGHT, distance / velocity);
    }

    // lays the triangle round the predicted point and the timeline; landing waits at least warningSeconds
    public void setup(Host host, Vector2f from, Vector2f predicted, float courseRad, float warningSeconds, float minLaunchDelay) {
        origin.set(from);
        course = courseRad;
        place(host, predicted);

        float distance = Misc.getDistance(origin, new Vector2f(clusters[2][0], clusters[2][1]));
        flight = flightSeconds(distance);
        height = MathUtils.clamp(distance * 0.17f, 300f, 900f) * Math.min(scale, 1.5f);
        firstLand = Math.max(warningSeconds, minLaunchDelay + flight);
        launchSeconds = firstLand - flight;
        revealSeconds = firstLand - warningSeconds;
        for (Pool q : pools) q.land = launchSeconds + q.cluster * SHELL_INTERVAL + flight + q.sub * SUB_DELAY;
    }

    public void place(Host host, Vector2f predicted) {
        float c = (float) Math.cos(course), s = (float) Math.sin(course);
        float lead = onTarget ? 0f : COURSE_LEAD, ax = predicted.x + c * lead * scale, ay = predicted.y + s * lead * scale;
        float[][] layout = onTarget ? ON_TARGET : TRIANGLE;
        int[] order = {0, 1, 2};
        for (int i = 2; i > 0; i--) {
            int j = rng.nextInt(i + 1), k = order[i];
            order[i] = order[j];
            order[j] = k;
        }

        boolean fresh = pools.isEmpty();
        for (int i = 0; i < 3; i++) {
            float an = rng.nextFloat() * TAU, d = (float) Math.sqrt(rng.nextFloat()) * CLUSTER_JITTER * scale;
            float tx = layout[i][0] * scale, ty = layout[i][1] * scale;
            float cx = ax + tx * c - ty * s + (float) Math.cos(an) * d;
            float cy = ay + tx * s + ty * c + (float) Math.sin(an) * d;
            clusters[i][0] = cx;
            clusters[i][1] = cy;

            float roll = course + (rng.nextFloat() * 2f - 1f) * CLUSTER_ROLL, rc = (float) Math.cos(roll), rs = (float) Math.sin(roll);
            for (int j = 0; j < 3; j++) {
                float[] sub = SUBS[order[i]][j];
                Pool q = fresh ? new Pool() : pools.get(i * 3 + j);
                q.cluster = i;
                q.sub = j;
                q.x = cx + (sub[0] * rc - sub[1] * rs) * scale;
                q.y = cy + (sub[0] * rs + sub[1] * rc) * scale;
                q.r = sub[2] * scale;
                if (fresh) {
                    q.trailId = host.newTrailId();
                    pools.add(q);
                }
            }
        }
    }

    public Vector2f cluster(int i) {
        return new Vector2f(clusters[i][0], clusters[i][1]);
    }

    public ArtyFx fx() {
        return fx;
    }

    private boolean at(float t0, float time) {
        return t0 < time && elapsed >= time;
    }

    public float tLand() {
        return elapsed - firstLand;
    }

    public float heat() {
        return 1f - sstep(HEAT_END - HEAT_FADE, HEAT_END, tLand());
    }

    private float smokeEnvelope() {
        return 1f - sstep(HEAT_END, HEAT_END + 3.6f, tLand());
    }

    // radius of the smoke field in pool radii: swells out of the fire, lets go of it when the fire dies
    private float spread() {
        float t = tLand(), grow = 1f - (float) Math.exp(-Math.max(0f, t - 0.4f) / 3.6f);
        return 1.2f + SMOKE_REACH * (0.95f * grow + 0.55f * sstep(HEAT_END - HEAT_FADE, HEAT_END + 4.1f, t));
    }

    public float plume() {
        float t = tLand();
        return sstep(0.6f, 3f, t) * (1f - sstep(HEAT_END + 0.8f, HEAT_END + 4.1f, t));
    }

    public static float poolWidth(Pool q) {
        return (0.22f + 0.78f * easeOut(q.t / 1.5f)) * (1f + 0.012f * q.t);
    }

    public boolean isDone() {
        return tLand() > END_SECONDS && gobs.isEmpty() && splats.isEmpty() && (fx == null || fx.isEmpty());
    }

    // fxLocation is the campaign location for screen distortion, null in combat
    public void advance(float amount, Host host, boolean visible, com.fs.starfarer.api.campaign.LocationAPI fxLocation) {
        float t0 = elapsed;
        elapsed += amount;
        vis = visible;
        if (vis && fx == null) fx = new ArtyFx(fxLocation, seed);
        if (vis) fx.advance(amount);

        for (int i = 0; i < 3; i++) {
            float launch = launchSeconds + i * SHELL_INTERVAL;
            if (at(t0, launch)) {
                host.sound("IndEvo_plasma_fire", MathUtils.getRandomNumberInRange(0.9f, 1.1f), 0.5f, origin);
                host.launched(i);
            }
            if (vis && at(t0, launch + flight * SPLIT_FRACTION)) split(host, i);
        }

        for (Pool q : pools) {
            if (vis && elapsed < q.land && elapsed >= launchSeconds + q.cluster * SHELL_INTERVAL) trail(host, q);
            if (at(t0, q.land)) ignite(host, q);
            if (q.t >= 0f) {
                q.t += amount;
                if (vis) poolFx(host, q, amount);
            }
        }

        advanceGobs(host, amount);
    }

    // ground x, ground y, height and split flag of a shell or sub munition
    private float[] shellState(Pool q, float time) {
        float tt = time - (launchSeconds + q.cluster * SHELL_INTERVAL), sp = flight * SPLIT_FRACTION, fly = flight + q.sub * SUB_DELAY;
        float kc = Math.min(tt, sp) / flight, u = clamp((tt - sp) / (fly - sp), 0f, 1f);
        float gx = lerp(origin.x, clusters[q.cluster][0], kc), gy = lerp(origin.y, clusters[q.cluster][1], kc);
        float h = (float) Math.sin(kc * Math.PI) * height * (1f - u * u);
        return new float[]{lerp(gx, q.x, u), lerp(gy, q.y, u), h, tt >= sp ? 1f : 0f};
    }

    private void trail(Host host, Pool q) {
        float[] s = shellState(q, elapsed);
        if (s[3] < 0.5f && q.sub > 0) return;
        float[] p = shellState(q, elapsed - 0.02f);
        float angle = Misc.getAngleInDegrees(new Vector2f(p[0], p[1] + p[2]), new Vector2f(s[0], s[1] + s[2]));
        host.trail(q.trailId, new Vector2f(s[0], s[1] + s[2]), angle, 36f * SHELL_SIZE, 10f * SHELL_SIZE, TRAIL, 0.65f, 0.43f);
    }

    private void split(Host host, int cluster) {
        Pool q = pools.get(cluster * 3);
        float[] s = shellState(q, elapsed);
        fx.glowPop(s[0], s[1] + s[2], 260f, SPLIT, 0.35f, 0.8f);
        fx.sparks(s[0], s[1] + s[2], 14, SPARK, 120f, 420f, 0.5f, 3f, null, 2.6f);
        host.sound("IndEvo_plasma_split", MathUtils.getRandomNumberInRange(0.9f, 1.1f), 0.6f, new Vector2f(s[0], s[1]));
    }

    private void ignite(Host host, Pool q) {
        q.t = 0f;
        float r = q.r * 0.8f;
        host.ignited(new Vector2f(q.x, q.y), q.r);

        int n = 5;
        float a0 = rng.nextFloat() * TAU;
        for (int i = 0; i < n; i++) {
            float dist = r * (1.2f + rng.nextFloat() * 1.1f), gr = (i < 2 ? 62f + rng.nextFloat() * 20f : 30f + rng.nextFloat() * 28f) * scale;
            addGob(host, q.x, q.y, a0 + i / (float) n * TAU + (rng.nextFloat() * 0.8f - 0.4f), dist, gr, (HEAT_END - 1.8f) * (0.7f + rng.nextFloat() * 0.3f), q.cluster, false);
        }

        if (!vis) return;
        host.sound("IndEvo_plasma_hit", 1f, q.sub == 0 ? 0.8f : 0.55f, new Vector2f(q.x, q.y));
        ArtyFx f = fx;
        f.blast(q.x, q.y, r * 1.05f, 1.5f, ArtyFx.FIRE, 0f, 0.35f, 1.25f, 1f, 1.35f, 3.2f);
        f.blast(q.x, q.y, r * 0.55f, 0.9f, ArtyFx.AMBER, 0f, 0f, 1.25f, 0f, 1.5f, 3.2f);
        f.shock(q.x, q.y, r * 1.9f, 0.4f, IGNITE, 1.2f, 1.3f, 0f);
        f.glowPop(q.x, q.y, r * 2.6f, IGNITE, 0.18f, 0.95f);
        f.starFlash(q.x, q.y, r * 2.2f, 0.2f, 0.9f, FLASH);
        f.rip(q.x, q.y, r * 2f, 0.4f, 40f, 22f);
        f.shakeAtLeast(0.7f);
        f.shakeX = q.x;
        f.shakeY = q.y;
        f.sparks(q.x, q.y, 26, SPARK_HOT, 320f * scale, 900f * scale, 0.55f, 7f, SPARK_END, 2.4f);
        for (int i = 0; i < 16; i++) {
            float a = f.rnd() * TAU, v = f.r(180, 620) * scale;
            ArtyFx.Part p = f.add(ArtyDraw.glow, q.x, q.y, f.r(14, 28), 6f, f.r(0.6f, 1.2f), EMBER, 0.95f);
            p.vx = (float) Math.cos(a) * v;
            p.vy = (float) Math.sin(a) * v;
            p.drag = 2.2f;
            p.col2 = SPARK_END;
            p.fin = 0f;
            p.fout = 0.4f;
        }
        f.haze(q.x, q.y, q.r * 1.4f, 4.5f, HEAT_END + 1.8f);
    }

    private boolean keepsOut(int cluster, float x, float y) {
        float own = (float) Math.hypot(x - clusters[cluster][0], y - clusters[cluster][1]);
        for (int i = 0; i < 3; i++) {
            if (i == cluster) continue;
            if ((float) Math.hypot(x - clusters[i][0], y - clusters[i][1]) - own <= GAP_KEEP * scale) return false;
        }
        return true;
    }

    // fuel stays out of the gaps between the clusters, the gaps are the way out
    private void addGob(Host host, float x, float y, float angle, float dist, float r, float life, int cluster, boolean small) {
        int i = 0;
        while (i++ < 8 && !keepsOut(cluster, x + (float) Math.cos(angle) * dist, y + (float) Math.sin(angle) * dist)) angle += 2.4f;
        if (i > 8) return;

        Gob g = new Gob();
        g.x0 = x;
        g.y0 = y;
        g.x1 = x + (float) Math.cos(angle) * dist;
        g.y1 = y + (float) Math.sin(angle) * dist;
        g.fly = 0.45f + dist / (620f * scale);
        g.h = 70f * scale + dist * 0.32f;
        g.r = r;
        g.life = life;
        g.seed = rng.nextFloat() * 30f;
        g.cluster = cluster;
        g.small = small;
        g.trailId = host.newTrailId();
        gobs.add(g);
    }

    private float[] gobPos(Gob g) {
        float k = Math.min(1f, g.t / g.fly);
        return new float[]{lerp(g.x0, g.x1, k), lerp(g.y0, g.y1, k) + (float) Math.sin(k * Math.PI) * g.h};
    }

    private void advanceGobs(Host host, float amount) {
        List<Gob> landed = new ArrayList<>();
        for (Gob g : gobs) {
            g.t += amount;
            float[] p = gobPos(g);
            if (vis) {
                host.trail(g.trailId, new Vector2f(p[0], p[1]), Misc.getAngleInDegrees(new Vector2f(g.x0, g.y0), new Vector2f(g.x1, g.y1)), g.r * 0.75f, g.r * 0.25f, GOB_TRAIL, 0.8f, 0.2f);
                if (fx.rnd() < amount * 22f) {
                    ArtyFx.Part d = fx.add(ArtyDraw.glow, p[0], p[1], fx.r(7, 13), 2f, fx.r(0.3f, 0.6f), GOB_SPARK, 0.9f);
                    d.vx = fx.r(-30, 30);
                    d.vy = -fx.r(10, 70);
                    d.drag = 1f;
                    d.col2 = GOB_SPARK_END;
                    d.fin = 0f;
                    d.fout = 0.5f;
                }
            }
            if (g.t >= g.fly) landed.add(g);
        }

        for (Gob g : landed) {
            gobs.remove(g);
            Splat s = new Splat();
            s.x = g.x1;
            s.y = g.y1;
            s.r = g.r;
            s.life = g.life;
            s.seed = g.seed;
            s.cluster = g.cluster;
            s.small = g.small;
            splats.add(s);
            if (!vis) continue;
            fx.blast(g.x1, g.y1, g.r * 1.5f, 0.8f, ArtyFx.AMBER, 0f, 0.2f, 1.25f, 0f, 1.2f, 3.2f);
            fx.sparks(g.x1, g.y1, 7, GOB_CORE, 140f, 380f, 0.45f, 5f, SPARK_END, 2.6f);
            fx.glowPop(g.x1, g.y1, g.r * 3.4f, FLARE, 0.14f, 0.6f);
            fx.rip(g.x1, g.y1, g.r * 2f, 0.25f, 14f, 5f);
        }

        splats.removeIf(s -> {
            s.t += amount;
            if (vis) {
                float e = s.env();
                fx.liveHaze(s.x, s.y, s.r * 2f, 3f * e);
                if (e > 0.2f && fx.rnd() < amount * 3.5f * e) fx.ember(s.x + fx.r(-s.r, s.r) * 0.6f, s.y + fx.r(-s.r, s.r) * 0.6f, 70f, 1.2f, null);
                if (e > 0.3f && fx.rnd() < amount * 0.7f) fx.smokePuff(s.x, s.y, s.r * fx.r(1.6f, 2.4f), 2.4f, 0.2f, 0f, 0f, SPLAT_SMOKE);
            }
            return s.t >= s.life;
        });
    }

    private void poolFx(Host host, Pool q, float amount) {
        float w = poolWidth(q), hE = heat();
        if (w <= 0.3f || hE <= 0.2f) return;
        ArtyFx f = fx;
        if (f.rnd() < amount * 5f * hE) {
            float a = f.rnd() * TAU, d = f.rnd() * q.r * 0.6f;
            f.ember(q.x + (float) Math.cos(a) * d, q.y + (float) Math.sin(a) * d, 90f, 1.7f, null);
        }
        if (f.rnd() < amount * 0.9f) {
            float a = f.rnd() * TAU, d = f.rnd() * q.r * 0.5f;
            f.smokePuff(q.x + (float) Math.cos(a) * d, q.y + (float) Math.sin(a) * d, f.r(120, 200) * scale, 3f, 0.22f, 0f, 0f, SMOKE);
        }
        if (q.t > 1.2f && f.rnd() < amount * 0.55f * hE) flare(host, q);
    }

    private void flare(Host host, Pool q) {
        ArtyFx f = fx;
        float a = f.rnd() * TAU, d = (float) Math.sqrt(f.rnd()) * q.r * 0.6f, px = q.x + (float) Math.cos(a) * d, py = q.y + (float) Math.sin(a) * d, z = f.r(60, 110) * scale;
        f.blast(px, py, z, 0.75f, ArtyFx.AMBER, 0f, 0.12f, 1.25f, 0f, 1.35f, 3.2f);
        f.glowPop(px, py, z * 2.4f, FLARE, 0.16f, 0.6f);
        f.sparks(px, py, 8, FLARE_SPARK, 220f, 560f, 0.5f, 6f, SPARK_END, 2.6f);
        f.rip(px, py, z * 1.6f, 0.3f, 18f, 7f);
        float life = Math.min(4.5f, HEAT_END - 0.8f - tLand());
        if (f.rnd() < 0.4f && life > 1.6f) addGob(host, px, py, a + f.r(-0.6f, 0.6f), q.r * f.r(0.7f, 1.4f), f.r(24, 44) * scale, life * f.r(0.6f, 1f), q.cluster, true);
    }

    public boolean isBurning(Vector2f loc, float radius) {
        if (heat() >= 0.4f) {
            float sum = 0f;
            for (Pool q : pools) {
                if (q.t < 0f) continue;
                float w = poolWidth(q);
                if (w <= 0.05f) continue;
                float d = Math.max(0f, (float) Math.hypot(loc.x - q.x, loc.y - q.y) - radius) / (q.r * w);
                sum += (float) Math.exp(-d * d * 1.6f);
            }
            if (sum > 0.5f) return true;
        }
        for (Splat s : splats) if (s.env() > 0.4f && Math.hypot(loc.x - s.x, loc.y - s.y) < s.r * 1.5f + radius) return true;
        return false;
    }

    // edge point of the burning pool or splat closest to loc, null when nothing burns
    public Vector2f nearestFirePoint(Vector2f loc) {
        float best = Float.MAX_VALUE, bx = 0f, by = 0f, br = 0f;
        if (heat() >= 0.4f) {
            for (Pool q : pools) {
                if (q.t < 0f) continue;
                float w = poolWidth(q);
                if (w <= 0.05f) continue;
                float r = q.r * w, d = (float) Math.hypot(loc.x - q.x, loc.y - q.y) - r;
                if (d < best) {
                    best = d;
                    bx = q.x;
                    by = q.y;
                    br = r;
                }
            }
        }
        for (Splat s : splats) {
            if (s.env() <= 0.4f) continue;
            float r = s.r * 1.5f, d = (float) Math.hypot(loc.x - s.x, loc.y - s.y) - r;
            if (d < best) {
                best = d;
                bx = s.x;
                by = s.y;
                br = r;
            }
        }
        if (best == Float.MAX_VALUE) return null;
        float dx = loc.x - bx, dy = loc.y - by, d = (float) Math.hypot(dx, dy);
        if (d <= br) return new Vector2f(loc);
        return new Vector2f(bx + dx / d * br, by + dy / d * br);
    }

    // the mortar reticule per pool: alpha .7, fade in over 10% with the size going 1.5 to 1, fade out from 80%
    public void renderWarning(float alpha) {
        if (elapsed < revealSeconds) return;
        for (Pool q : pools) {
            if (elapsed >= q.land) continue;
            float warn = q.land - revealSeconds, shown = elapsed - revealSeconds;
            float up = warn * MortarProjectileEntityPlugin.RETICULE_ALPHA_RAMPUP_FRACTION, out = warn * MortarProjectileEntityPlugin.RETICULE_ALPHA_FADEOUT_FRACTION;
            float a, m = 1f;
            if (shown < up) {
                float k = sstep(0f, up, shown);
                a = MortarProjectileEntityPlugin.MAX_RETICULE_ALPHA * k;
                m = MortarProjectileEntityPlugin.MAX_FADE_IN_SIZE_MULT - (MortarProjectileEntityPlugin.MAX_FADE_IN_SIZE_MULT - 1f) * k;
            } else if (shown < out) a = MortarProjectileEntityPlugin.MAX_RETICULE_ALPHA;
            else a = MortarProjectileEntityPlugin.MAX_RETICULE_ALPHA * (1f - sstep(out, warn, shown));
            float tr = 1f - Math.min(shown / warn, 1f), size = q.r * 2f * m;
            sprite(target, q.x, q.y, size, size, q.sub * 0.7f + q.cluster, new float[]{255, 200 * tr, 100 * tr}, a * alpha, true);
        }
    }

    // combat: a thin drawn ring per cluster and one reticule on its centre instead of one per pool, timed by the cluster's first pool; the sprite gets heavy at pool size
    public void renderClusterWarning(float alpha, float viewMult) {
        if (elapsed < revealSeconds) return;
        for (int i = 0; i < 3; i++) {
            float land = Float.MAX_VALUE, reach = 0f, cx = clusters[i][0], cy = clusters[i][1];
            for (Pool q : pools) {
                if (q.cluster != i) continue;
                land = Math.min(land, q.land);
                reach = Math.max(reach, (float) Math.hypot(q.x - cx, q.y - cy) + q.r);
            }
            if (elapsed >= land) continue;
            float warn = land - revealSeconds, shown = elapsed - revealSeconds, tr = 1f - Math.min(shown / warn, 1f), a = warnFade(shown, warn) * alpha, turn = elapsed * 0.05f + i;
            float[] col = {255, 200 * tr, 100 * tr};
            arc(cx, cy, reach, turn, turn + TAU, CLUSTER_RING_WIDTH, col, 0.35f * a, 3, 0f, viewMult);
            float size = CLUSTER_RETICULE_SIZE * (1.4f - 0.4f * Math.min(1f, shown / warn * 4f));
            sprite(target, cx, cy, size, size, -elapsed * 0.6f + i, col, 0.7f * a, true);
        }
    }

    public void render(float alpha, ViewportAPI viewport) {
        if (pools.isEmpty()) return;
        int buffer = beginBurn(viewport);
        renderSplats(alpha);
        renderCloud(alpha);
        if (buffer >= 0) ReducedTarget.end(buffer, viewport, burnBox[0], burnBox[1], burnBox[2], burnBox[3]);
        renderShells(alpha);
        renderGobs(alpha);
        if (fx != null) fx.render(alpha);
    }

    // splats and cloud, the per pixel noise of the fire, draw premultiplied into the reduced target at the default fog divisor, even at high fidelity
    private int beginBurn(ViewportAPI viewport) {
        if (!ArtyShaders.has(ArtyShaders.FIRE) || !ArtyShaders.has(ArtyShaders.LAKE) || !burnBounds()) return -1;
        if (burnBox[2] < viewport.getLLX() || burnBox[0] > viewport.getLLX() + viewport.getVisibleWidth()
                || burnBox[3] < viewport.getLLY() || burnBox[1] > viewport.getLLY() + viewport.getVisibleHeight()) return -1;
        return ReducedTarget.begin(FogMode.DEFAULT.divisor);
    }

    // false when no splat and no cloud draws
    private boolean burnBounds() {
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        boolean any = false;
        for (Splat s : splats) {
            if (s.env() <= 0f) continue;
            float h = splatRadius(s) * 1.15f;
            x0 = Math.min(x0, s.x - h);
            y0 = Math.min(y0, s.y - h);
            x1 = Math.max(x1, s.x + h);
            y1 = Math.max(y1, s.y + h);
            any = true;
        }
        if (cloudShown()) {
            lakeBounds(spread());
            x0 = Math.min(x0, lakeBox[0]);
            y0 = Math.min(y0, lakeBox[1]);
            x1 = Math.max(x1, lakeBox[2]);
            y1 = Math.max(y1, lakeBox[3]);
            any = true;
        }
        burnBox[0] = x0;
        burnBox[1] = y0;
        burnBox[2] = x1;
        burnBox[3] = y1;
        return any;
    }

    private static float splatRadius(Splat s) {
        return s.r * (1.5f + 0.5f * Math.min(1f, s.t * 2f));
    }

    private void renderSplats(float alpha) {
        for (Splat s : splats) {
            float e = s.env();
            float env = e * (0.75f + 0.25f * (float) Math.sin(elapsed * 9f + s.seed * 7f)), r = splatRadius(s);
            if (env <= 0f) continue;
            if (ArtyShaders.has(ArtyShaders.FIRE)) {
                float[] u = {0f, env, s.seed, 1f, r / 85f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
                ArtyShaders.draw(ArtyShaders.FIRE, s.x, s.y, r * 2.3f, r * 2.3f, 0f, elapsed, alpha, ArtyShaders.PREMULTIPLIED, u);
            } else sprite(burnGlow, s.x, s.y, r * 2f, r * 2f, s.seed, null, 0.8f * env * alpha, false);
        }
    }

    private boolean cloudShown() {
        return tLand() >= 0f && smokeEnvelope() > 0.01f;
    }

    // the cloud to 2.5 pool radii and the smoke to 1.5 widths of its field, the shader drops what is thinner
    private void lakeBounds(float spread) {
        float x0 = Float.MAX_VALUE, y0 = Float.MAX_VALUE, x1 = -Float.MAX_VALUE, y1 = -Float.MAX_VALUE;
        for (Pool q : pools) {
            float m = q.r * Math.max(2.5f, 1.8f * spread);
            x0 = Math.min(x0, q.x - m);
            y0 = Math.min(y0, q.y - m);
            x1 = Math.max(x1, q.x + m);
            y1 = Math.max(y1, q.y + m);
        }
        for (Splat s : splats) {
            if (s.small) continue;
            float m = s.r * Math.max(4.1f, 3.1f * spread);
            x0 = Math.min(x0, s.x - m);
            y0 = Math.min(y0, s.y - m);
            x1 = Math.max(x1, s.x + m);
            y1 = Math.max(y1, s.y + m);
        }
        lakeBox[0] = x0;
        lakeBox[1] = y0;
        lakeBox[2] = x1;
        lakeBox[3] = y1;
    }

    private void renderCloud(float alpha) {
        float hE = heat(), sE = smokeEnvelope();
        if (!cloudShown()) return;

        if (!ArtyShaders.has(ArtyShaders.LAKE)) {
            for (Pool q : pools) {
                if (q.t < 0f) continue;
                float w = poolWidth(q);
                sprite(smoke, q.x, q.y, q.r * 2.6f * w, q.r * 2.6f * w, q.r, new float[]{90, 70, 60}, 0.8f * sE * alpha, false);
                sprite(burnGlow, q.x, q.y, q.r * 1.7f * w, q.r * 1.7f * w, q.r, null, 0.8f * hE * alpha, false);
            }
            return;
        }

        float spread = spread();
        lakeBounds(spread);
        float x0 = lakeBox[0], y0 = lakeBox[1], x1 = lakeBox[2], y1 = lakeBox[3], ox = (x0 + x1) / 2f, oy = (y0 + y1) / 2f;

        for (int i = 0; i < pools.size(); i++) {
            Pool q = pools.get(i);
            poolU[i * 4] = q.x - ox;
            poolU[i * 4 + 1] = q.y - oy;
            poolU[i * 4 + 2] = q.r;
            poolU[i * 4 + 3] = q.t < 0f ? 0f : poolWidth(q);
        }

        java.util.Arrays.fill(splatU, 0f);
        int[] perCluster = new int[3];
        int n = 0;
        for (Splat s : splats) {
            if (s.small || perCluster[s.cluster] >= 2 || n >= ArtyShaders.LAKE_SPLATS) continue;
            perCluster[s.cluster]++;
            splatU[n * 4] = s.x - ox;
            splatU[n * 4 + 1] = s.y - oy;
            splatU[n * 4 + 2] = s.r * 1.7f;
            splatU[n * 4 + 3] = s.env();
            n++;
        }

        float[] u = new float[24];
        u[12] = hE;
        u[13] = sE;
        u[14] = (seed % 1000) / 100f;
        u[15] = spread;
        u[16] = plume() * plumeMult;
        ArtyShaders.drawLake(ox, oy, x1 - x0, y1 - y0, tLand(), alpha, poolU, splatU, u);
    }

    private void renderShells(float alpha) {
        for (Pool q : pools) {
            float launch = launchSeconds + q.cluster * SHELL_INTERVAL;
            if (elapsed < launch || elapsed >= q.land) continue;
            float[] s = shellState(q, elapsed);
            boolean split = s[3] > 0.5f;
            if (!split && q.sub > 0) continue;
            float[] p = shellState(q, elapsed - 0.03f);
            float sc = (1f + s[2] / height * 0.7f) * (split ? 0.8f : 1.45f) * SHELL_SIZE;
            float an = (float) Math.atan2(s[1] + s[2] - (p[1] + p[2]), s[0] - p[0]);
            shellGlow(s[0], s[1] + s[2], SHELL, 50f * sc, 0.9f * alpha);
            sprite(canister, s[0], s[1] + s[2], 24f * sc, 32f * sc, an - (float) Math.PI / 2f, null, alpha, false);
        }
    }

    private void renderGobs(float alpha) {
        for (Gob g : gobs) {
            float[] p = gobPos(g);
            sprite(glow, p[0], p[1], g.r * 1.5f, g.r * 1.5f, 0f, GOB, 0.8f * alpha, true);
            shellGlow(p[0], p[1], GOB_CORE, g.r * 0.9f, alpha);
        }
    }
}
