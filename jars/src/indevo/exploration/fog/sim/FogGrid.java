package indevo.exploration.fog.sim;

import java.nio.ByteBuffer;
import java.util.Random;

import static indevo.exploration.fog.sim.FogNoise.fbm;
import static indevo.exploration.fog.sim.FogNoise.smooth;

public class FogGrid {

    public static final float REFILL = 0.3f;
    public static final float RELAX_TAU = 14f;
    public static final float DRAG = 0.45f;
    public static final float CONFINE = 0.55f;
    public static final float AMBIENT = 300f;
    public static final float AMBIENT_RATE = 0.5f;
    public static final int ITER = 10;
    public static final float EB_RADIUS = 420f;
    public static final float DISP_TAU = 6f;
    public static final float MAX_DT = 0.1f;
    // body wake: samples along the path, spacing and least width in wake radii and cells, cut per second
    public static final int WAKE_SAMPLES = 12;
    public static final float WAKE_STEP = 0.5f, WAKE_RATE = 3f;
    public static final int RECENTRE_CELLS = 8;
    // roll in front: band width, and the fast fill behind it since there is no fog around yet that could flow in
    public static final float FRONT_WIDTH = 1500f;
    public static final float FRONT_TAU = 1.5f;
    public static final float NO_FRONT = Float.MAX_VALUE;
    // seconds until heat, charge, a flash and railgun wake heat fall to about a third
    public static final float HEAT_TAU = 3.4f, ION_TAU = 2.6f, FLASH_TAU = 0.11f, WAKE_TAU = 2.25f;
    // below this the effect fields count as empty: not advected, not uploaded, not drawn
    public static final float EFFECT_FLOOR = 0.5f / 255f;
    // plasma soot: fade, meandering wind speed along SOOT_WIND and across it, noise scales of the two static wind fields
    public static final float SOOT_TAU = 11f;
    public static final float SOOT_WIND = 125f, SOOT_ALONG = 0.35f, SOOT_ALONG_VAR = 1.3f, SOOT_ACROSS = 1.5f;
    public static final float SOOT_WIND_A = 820f, SOOT_WIND_B = 640f;
    // share each neighbour takes per 30 hz step
    public static final float SOOT_BLUR = 0.03f;

    public final int n;
    public final float cell;
    public final float size;
    public final Shape shape;

    public float ox;
    public float oy;
    // bumped by every step, the renderer uploads the texture only when it changed
    public int version;
    private float strength;
    private float time;
    private int row = 0;
    private float effectPeak;
    private float sootPeak;
    // direction soot is blown, unit vector
    public float sootWindX = 1f, sootWindY = 0f;

    public final float[] m, d, u, v, gx, gy;
    // blast heat, charge after missiles, lightning flashes, heat round railgun trails; 0..1, ride the flow and fade
    public final float[] heat, ion, flash, wake;
    // plasma soot, 0..1, blown by the flow plus a meandering wind; own texture since the effect texture is full
    public final float[] soot;
    private final float[] t1, t2, t3, t4, t5, t6, t7, t8, p, div, src, w, psi;
    // static noise per cell that bends the soot wind, made on the first soot
    private float[] windA, windB;

    public static class Shape {

        // a bank's lobes reach about this many lobe scales from its centre, radius is that reach
        public static final float LOBE_REACH = 2.4f;
        // in lobe radii: solid inside EDGE_IN, gone at EDGE_OUT, arms end at ARM_REACH
        private static final double EDGE_IN = 0.62, EDGE_OUT = 1.3, ARM_REACH = 2.6;
        // nebula cover at which fog starts to thin and at which it is gone
        private static final double GATE_IN = 0.03, GATE_OUT = 0.4;

        public final int seed;
        public final float radius;
        // x, y, inner, outer, hazeIn, hazeOut per clear ring in bank local coordinates: no fog inside inner, full fog from outer
        // with hazeOut above 0 a thin haze of HAZE density starts at hazeIn, is full at hazeOut and fills the ring
        public static final int KEEP_STRIDE = 6;
        public static final double HAZE = 0.5;
        public float[] keep = new float[0];
        // tile fields no fog may lie on, in system coordinates; anchor is the fog centre there
        public FogCover[] covers = new FogCover[0];
        public float anchorX, anchorY;
        // roll in: fog only inside this distance of the centre, ragged; NO_FRONT once it is everywhere
        public float front = NO_FRONT;
        // x, y, radius, angle, stretch per lobe
        private final float[] lobes;

        public Shape(int seed, float radius) {
            this.seed = seed;
            this.radius = radius;
            this.lobes = buildLobes(seed, radius / LOBE_REACH);
        }

        private static float[] buildLobes(int seed, float scale) {
            Random random = new Random(seed);
            int count = 5 + random.nextInt(3);
            float[] out = new float[count * 5];
            for (int i = 0; i < count; i++) {
                double angle = random.nextDouble() * Math.PI * 2;
                float dist = i == 0 ? 0f : scale * (0.4f + 0.6f * random.nextFloat());
                out[i * 5] = (float) Math.cos(angle) * dist;
                out[i * 5 + 1] = (float) Math.sin(angle) * dist;
                out[i * 5 + 2] = scale * (0.24f + 0.2f * random.nextFloat());
                out[i * 5 + 3] = (float) (random.nextDouble() * Math.PI);
                out[i * 5 + 4] = 1.6f + 1.6f * random.nextFloat();
            }
            return out;
        }

        // the rest fog every effect reads
        public float mask(double x, double y, double t) {
            float body = gridMask(x, y, t);
            return body <= 0f ? 0f : body * keepAt(x, y);
        }

        // the rest fog without the clear rings: the grid holds this, the rings are drawn exact per pixel
        public float gridMask(double x, double y, double t) {
            double body = bankBody(x, y, t);
            if (body <= 0) return 0f;
            if (front < NO_FRONT) {
                double edge = front * (0.78 + 0.44 * fbm(x / 2100 + 5, y / 2100 + 9, seed + 61, 3));
                body *= 1 - smooth(edge - FRONT_WIDTH, edge, Math.hypot(x, y));
                if (body <= 0) return 0f;
            }
            double inner = 0.5 + 0.7 * fbm(x / 1100 + 3 - t * 0.014, y / 1100 + 5 + t * 0.011, seed + 3, 4);
            double gate = 1;
            for (FogCover cover : covers) gate *= 1 - smooth(GATE_IN, GATE_OUT, cover.at((float) x + anchorX, (float) y + anchorY));
            return (float) Math.min(1, Math.max(0, body * inner * gate));
        }

        // same math as keep() in the fragment shader without its edge wobble: star rings smooth, plain rings linear
        public float keepAt(double x, double y) {
            double mult = 1;
            float[] k = keep;
            for (int i = 0; i + KEEP_STRIDE <= k.length; i += KEEP_STRIDE) {
                double dist = Math.hypot(x - k[i], y - k[i + 1]);
                if (k[i + 5] > 0) mult *= HAZE * smooth(k[i + 4], k[i + 5], dist) + (1 - HAZE) * smooth(k[i + 2], k[i + 3], dist);
                else mult *= Math.min(1, Math.max(0, (dist - k[i + 2]) / (k[i + 3] - k[i + 2])));
            }
            return (float) mult;
        }

        // stretched lobes in a slowly drifting warped space: solid middles, a noisy soft outline, ridged arms reaching out
        private double bankBody(double x, double y, double t) {
            double scale = radius / LOBE_REACH;
            double wx = x + (fbm(x / 3400 + 41 + t * 0.006, y / 3400 + 3, seed + 21, 3) - 0.5) * scale * 0.9;
            double wy = y + (fbm(x / 3400 + 9, y / 3400 + 57 - t * 0.005, seed + 22, 3) - 0.5) * scale * 0.9;
            double q = Double.MAX_VALUE;
            float[] l = lobes;
            for (int i = 0; i + 4 < l.length; i += 5) {
                double dx = wx - l[i], dy = wy - l[i + 1], c = Math.cos(l[i + 3]), s = Math.sin(l[i + 3]);
                double lx = (dx * c + dy * s) / l[i + 4], ly = -dx * s + dy * c;
                q = Math.min(q, Math.sqrt(lx * lx + ly * ly) / l[i + 2]);
            }
            if (q >= ARM_REACH) return 0;
            double outline = fbm(wx / 2000 + 71 - t * 0.004, wy / 2000 + 13, seed + 41, 3);
            double body = 1 - smooth(EDGE_IN, EDGE_OUT, q * (0.45 + 1.3 * (1 - outline)));
            double rn = fbm(wx / 1100 + t * 0.012, wy / 1100 - t * 0.009, seed + 33, 4);
            double ridge = Math.pow(1 - Math.abs(2 * rn - 1), 4);
            return Math.max(body, ridge * (1 - smooth(0.7, ARM_REACH, q)) * 0.8);
        }

        public float curl(double x, double y, double t) {
            return (float) (fbm(x / 1300 + 31 + t * 0.02, y / 1300 + 17 - t * 0.017, seed + 9, 2) * 1300);
        }
    }

    public static class Mover {

        public static final float PAD = 60f;

        public float x, y, vx, vy, r;
        public float cut = 1f;
        public float pad = PAD;
        public float shed = 0f;
        public float side = 1f;
        // planets, moons and stations: full cut at any speed and a wake along the path behind
        public boolean body = false;
        private final float[] trail = new float[WAKE_SAMPLES * 2];
        private int trailCount = 0;

        public void clearTrail() {
            trailCount = 0;
        }
    }

    public FogGrid(int n, float cell, Shape shape, float cx, float cy, float strength, float time) {
        this.n = n;
        this.cell = cell;
        this.size = n * cell;
        this.shape = shape;
        this.strength = strength;
        this.time = time;
        this.ox = snap(cx - size / 2f);
        this.oy = snap(cy - size / 2f);

        int nn = n * n;
        m = new float[nn]; d = new float[nn]; u = new float[nn]; v = new float[nn];
        gx = new float[nn]; gy = new float[nn];
        heat = new float[nn]; ion = new float[nn]; flash = new float[nn]; wake = new float[nn]; soot = new float[nn];
        t1 = new float[nn]; t2 = new float[nn]; t3 = new float[nn]; t4 = new float[nn]; t5 = new float[nn]; t6 = new float[nn]; t7 = new float[nn]; t8 = new float[nn];
        p = new float[nn]; div = new float[nn]; src = new float[nn]; w = new float[nn]; psi = new float[nn];

        refresh(n);
        fill();
    }

    public void setStrength(float strength) {
        this.strength = strength;
    }

    public void fill() {
        for (int k = 0; k < d.length; k++) d[k] = m[k] * strength;
    }

    public boolean inWindow(float x, float y) {
        float margin = cell * 2f;
        return x > ox + margin && y > oy + margin && x < ox + size - margin && y < oy + size - margin;
    }

    public void recentre(float cx, float cy) {
        float half = size / 2f, limit = RECENTRE_CELLS * cell;
        if (Math.abs(cx - (ox + half)) < limit && Math.abs(cy - (oy + half)) < limit) return;

        float nox = snap(cx - half), noy = snap(cy - half);
        int si = Math.round((nox - ox) / cell), sj = Math.round((noy - oy) / cell);
        ox = nox;
        oy = noy;
        // renderer repacks only on a version change, low fidelity can recentre without a step
        version++;

        if (Math.abs(si) >= n || Math.abs(sj) >= n) {
            for (float[] a : new float[][]{u, v, gx, gy, p, src, heat, ion, flash, wake, soot}) java.util.Arrays.fill(a, 0f);
            effectPeak = 0f;
            sootPeak = 0f;
            refresh(n);
            fill();
            if (windA != null) buildWind();
            return;
        }

        for (float[] a : new float[][]{m, d, u, v, gx, gy, p, src, psi, heat, ion, flash, wake, soot}) shift(a, si, sj);
        if (windA != null) {
            shift(windA, si, sj);
            shift(windB, si, sj);
        }

        for (int j = 0; j < n; j++) {
            boolean newRow = j + sj < 0 || j + sj >= n;
            for (int i = 0; i < n; i++) {
                if (!newRow && i + si >= 0 && i + si < n) continue;
                int k = j * n + i;
                double x = ox + (i + 0.5) * cell, y = oy + (j + 0.5) * cell;
                m[k] = shape.gridMask(x, y, time);
                psi[k] = shape.curl(x, y, time);
                d[k] = m[k] * strength;
                if (windA != null) windAt(k, x, y);
            }
        }
    }

    // a moving thing drags fog along, shoves it aside and sheds eddies off its tail
    public void mover(Mover b, float dt) {
        float sp = (float) Math.hypot(b.vx, b.vy);
        if (sp < 2f) return;
        float rad = b.r * 1.5f + b.pad, ux = b.vx / sp, uy = b.vy / sp, fill = 1f;
        // a hole narrower than a cell cannot be held by the grid: it only stirs the nearest cells, by its share of their area,
        // and the caller draws its clear space per pixel
        if (rad < cell) {
            fill = rad * rad / (cell * cell);
            rad = cell;
        }
        float speedCut = Math.min(1.5f, sp / 170f);
        float grab = Math.min(1f, dt * 9f) * fill, cut = (b.body ? Math.max(1f, speedCut) : speedCut) * b.cut * fill;
        float outer = rad * 1.5f;

        int i0 = Math.max(1, (int) Math.floor((b.x - outer - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((b.x + outer - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((b.y - outer - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((b.y + outer - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dx = ox + (i + 0.5f) * cell - b.x, dy = oy + (j + 0.5f) * cell - b.y;
            float dist = (float) Math.hypot(dx, dy);
            if (dist >= outer) continue;
            int k = j * n + i;
            float f = Math.max(0f, 1f - dist / outer), ff = f * f;
            u[k] += (b.vx * 0.85f - u[k]) * grab * ff;
            v[k] += (b.vy * 0.85f - v[k]) * grab * ff;
            if (dist < rad) {
                src[k] += sp / rad * 0.55f * (1f - dist / rad) * dt * 6f * fill;
                d[k] *= 1f - Math.min(1f, dt * 10f * cut * (1f - dist / rad));
            }
        }

        if (b.body) wake(b, rad, fill, dt);

        b.shed += sp * dt / (rad * 2.6f);
        if (b.shed >= 1f) {
            b.shed -= 1f;
            b.side = -b.side;
            float px = -uy * b.side, py = ux * b.side;
            swirl(b.x - ux * rad * 0.8f + px * rad * 0.55f, b.y - uy * rad * 0.8f + py * rad * 0.55f, rad * 1.7f, -b.side * sp * 1.25f * fill);
        }
    }

    // an orbiting body is too slow to outrun the refill, so it holds a tapering wake open along the path it came
    private void wake(Mover b, float base, float fill, float dt) {
        float step = base * WAKE_STEP;
        float[] t = b.trail;
        if (b.trailCount == 0 || Math.hypot(b.x - t[0], b.y - t[1]) >= step) {
            b.trailCount = Math.min(WAKE_SAMPLES, b.trailCount + 1);
            System.arraycopy(t, 0, t, 2, (b.trailCount - 1) * 2);
            t[0] = b.x;
            t[1] = b.y;
        }
        float frac = (float) Math.hypot(b.x - t[0], b.y - t[1]) / step;
        for (int s = 0; s < b.trailCount; s++) {
            float f = 1f - (s + frac) / WAKE_SAMPLES;
            if (f <= 0f) continue;
            float x = t[s * 2], y = t[s * 2 + 1], r = base * (0.55f + 0.45f * f);
            int i0 = Math.max(1, (int) Math.floor((x - r - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + r - ox) / cell));
            int j0 = Math.max(1, (int) Math.floor((y - r - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + r - oy) / cell));
            for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
                float dist = (float) Math.hypot(ox + (i + 0.5f) * cell - x, oy + (j + 0.5f) * cell - y);
                if (dist < r) d[j * n + i] *= 1f - Math.min(1f, dt * WAKE_RATE * f * fill * (1f - dist / r));
            }
        }
    }

    public void blast(float x, float y, float rad, float spin) {
        float outer = rad * 1.3f;
        int i0 = Math.max(1, (int) Math.floor((x - outer - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + outer - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - outer - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + outer - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dist = (float) Math.hypot(ox + (i + 0.5f) * cell - x, oy + (j + 0.5f) * cell - y);
            if (dist >= outer) continue;
            int k = j * n + i;
            src[k] += 5.5f * Math.max(0f, 1f - dist / outer);
            d[k] *= (float) smooth(rad * 0.5, rad * 1.05, dist);
        }
        swirl(x, y, rad * 1.8f, spin);
        for (int a = 0; a < 6; a++) {
            double an = a / 6.0 * Math.PI * 2 + 0.4;
            swirl(x + (float) Math.cos(an) * rad * 1.05f, y + (float) Math.sin(an) * rad * 1.05f, rad * 0.75f, (a % 2 == 1 ? 1 : -1) * 330f);
        }
    }

    // instant cut along a segment, full inside inner and gone at outer, pushed out to both sides; without cut it only pushes
    public void lance(float x0, float y0, float x1, float y1, float inner, float outer, float push, boolean cut) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        if (len < 1f) return;
        float ux = (x1 - x0) / len, uy = (y1 - y0) / len;
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            float dx = ox + (i + 0.5f) * cell - x0, dy = oy + (j + 0.5f) * cell - y0;
            float along = dx * ux + dy * uy;
            if (along < 0f || along > len) continue;
            float side = dx * uy - dy * ux, dist = Math.abs(side);
            if (dist >= outer) continue;
            int k = j * n + i;
            float f = 1f - dist / outer, s = Math.signum(side) * push * f;
            if (cut) {
                d[k] *= (float) smooth(inner, outer, dist);
                src[k] += 3f * f;
            }
            u[k] += uy * s;
            v[k] -= ux * s;
        }
    }

    // outward flow in the band behind a roll in front of radius r, so the fog streams away from the centre
    public void emanate(float r, float push, float dt) {
        float grab = Math.min(1f, dt * 2f);
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            float dx = ox + (i + 0.5f) * cell, dy = oy + (j + 0.5f) * cell;
            float dist = (float) Math.hypot(dx, dy);
            float f = 1f - Math.abs(dist - (r - FRONT_WIDTH)) / FRONT_WIDTH;
            if (f <= 0f || dist < 1f) continue;
            int k = j * n + i;
            u[k] += (dx / dist * push - u[k]) * grab * f;
            v[k] += (dy / dist * push - v[k]) * grab * f;
        }
    }

    public void ring(float x, float y, float r0, float r1, float dt) {
        float outer = r1 + 160f;
        int i0 = Math.max(1, (int) Math.floor((x - outer - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + outer - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - outer - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + outer - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dx = ox + (i + 0.5f) * cell - x, dy = oy + (j + 0.5f) * cell - y;
            float dist = (float) Math.hypot(dx, dy);
            if (dist >= outer) continue;
            int k = j * n + i;
            if (dist < r1) d[k] *= (float) (0.75 * smooth(r0 * 0.8, r1, dist) + 0.25 * smooth(r1 * 0.5, r1 + 40, dist));
            float band = Math.max(0f, 1f - Math.abs(dist - r1) / 160f);
            src[k] += 22f * band * dt;
            if (dist > 1f) {
                float tw = 260f * band * dt * ((((int) (Math.atan2(dy, dx) * 5)) % 2 != 0) ? 1f : -1f);
                u[k] -= dy / dist * tw;
                v[k] += dx / dist * tw;
            }
        }
    }

    // pushes fog outward without a hole, thinned in the middle
    public void shove(float x, float y, float rad, float push) {
        int i0 = Math.max(1, (int) Math.floor((x - rad - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + rad - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - rad - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + rad - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dx = ox + (i + 0.5f) * cell - x, dy = oy + (j + 0.5f) * cell - y;
            float dist = (float) Math.hypot(dx, dy);
            if (dist >= rad || dist < 1f) continue;
            int k = j * n + i;
            float f = (float) Math.sin(Math.PI * dist / rad);
            u[k] += dx / dist * push * f;
            v[k] += dy / dist * push * f;
            src[k] += 2.2f * (1f - dist / rad);
            d[k] *= 0.55f + 0.45f * (float) smooth(rad * 0.15, rad * 0.7, dist);
        }
    }

    // burns fog off: gone in the middle, thinner out to rad, the normal refill brings it back
    public void evaporate(float x, float y, float rad, float rate, float dt) {
        int i0 = Math.max(1, (int) Math.floor((x - rad - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + rad - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - rad - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + rad - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dist = (float) Math.hypot(ox + (i + 0.5f) * cell - x, oy + (j + 0.5f) * cell - y);
            if (dist >= rad) continue;
            d[j * n + i] *= (float) Math.exp(-dt * rate * (1 - smooth(rad * 0.55, rad, dist)));
        }
    }

    // holds a steady outflow (above 0) or inflow (below 0) in a disc, falling off linearly to rad
    public void feed(float x, float y, float rad, float strength) {
        int i0 = Math.max(1, (int) Math.floor((x - rad - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + rad - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - rad - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + rad - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dist = (float) Math.hypot(ox + (i + 0.5f) * cell - x, oy + (j + 0.5f) * cell - y);
            if (dist >= rad) continue;
            int k = j * n + i;
            float f = strength * (1f - dist / rad);
            if (strength < 0f ? f < src[k] : f > src[k]) src[k] = f;
        }
    }

    // adds soot, falling off squared to rad, held at 1
    public void smoke(float x, float y, float rad, float amount) {
        if (windA == null) {
            windA = new float[n * n];
            windB = new float[n * n];
            buildWind();
        }
        int i0 = Math.max(1, (int) Math.floor((x - rad - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + rad - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - rad - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + rad - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dist = (float) Math.hypot(ox + (i + 0.5f) * cell - x, oy + (j + 0.5f) * cell - y);
            if (dist >= rad) continue;
            int k = j * n + i;
            float f = 1f - dist / rad;
            soot[k] = Math.min(1f, soot[k] + amount * f * f);
            if (soot[k] > sootPeak) sootPeak = soot[k];
        }
    }

    // raises an effect field to val inside half the radius, soft out to 1.3 radii
    public void disc(float[] a, float x, float y, float rad, float val) {
        float outer = rad * 1.3f;
        int i0 = Math.max(1, (int) Math.floor((x - outer - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + outer - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - outer - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + outer - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dist = (float) Math.hypot(ox + (i + 0.5f) * cell - x, oy + (j + 0.5f) * cell - y);
            if (dist >= outer) continue;
            int k = j * n + i;
            float f = val * (1f - (float) smooth(rad * 0.5, outer, dist));
            if (f > a[k]) a[k] = f;
        }
        if (val > effectPeak) effectPeak = val;
    }

    // raises an effect field to val along a segment, falling off linearly to rad on both sides
    public void line(float[] a, float x0, float y0, float x1, float y1, float rad, float val) {
        float len = (float) Math.hypot(x1 - x0, y1 - y0);
        if (len < 1f) return;
        float ux = (x1 - x0) / len, uy = (y1 - y0) / len;
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            float dx = ox + (i + 0.5f) * cell - x0, dy = oy + (j + 0.5f) * cell - y0;
            float along = dx * ux + dy * uy;
            if (along < 0f || along > len) continue;
            float dist = Math.abs(dx * uy - dy * ux);
            if (dist >= rad) continue;
            int k = j * n + i;
            float f = val * (1f - dist / rad);
            if (f > a[k]) a[k] = f;
        }
        if (val > effectPeak) effectPeak = val;
    }

    // raises an effect field to val at the centre, falling off squared to the radius
    public void splat(float[] a, float x, float y, float rad, float val) {
        int i0 = Math.max(1, (int) Math.floor((x - rad - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + rad - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - rad - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + rad - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dist = (float) Math.hypot(ox + (i + 0.5f) * cell - x, oy + (j + 0.5f) * cell - y);
            if (dist >= rad) continue;
            int k = j * n + i;
            float f = 1f - dist / rad, g = val * f * f;
            if (g > a[k]) a[k] = g;
        }
        if (val > effectPeak) effectPeak = val;
    }

    public boolean hasEffects() {
        return effectPeak > EFFECT_FLOOR;
    }

    public boolean hasSoot() {
        return sootPeak > EFFECT_FLOOR;
    }

    public void step(float dt, float maskTime) {
        dt = Math.min(dt, MAX_DT);
        if (dt <= 0f) return;
        time = maskTime;
        version++;
        refresh(Math.max(1, Math.round(n * dt * 2)));

        float h = cell, st = strength;
        int nn = n * n;
        float i2h = 1f / (2f * h), amb = Math.min(1f, AMBIENT_RATE * dt);
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            int k = j * n + i;
            w[k] = (v[k + 1] - v[k - 1] - u[k + n] + u[k - n]) * i2h;
            float tu = (psi[k + n] - psi[k - n]) * i2h * AMBIENT, tv = -(psi[k + 1] - psi[k - 1]) * i2h * AMBIENT;
            float wt = amb * Math.min(1f, d[k] * 1.5f + 0.15f);
            u[k] += (tu - u[k]) * wt * 0.25f + tu * wt * 0.08f;
            v[k] += (tv - v[k]) * wt * 0.25f + tv * wt * 0.08f;
        }

        float ce = CONFINE * h * dt;
        for (int j = 2; j < n - 2; j++) for (int i = 2; i < n - 2; i++) {
            int k = j * n + i;
            float nx = Math.abs(w[k + 1]) - Math.abs(w[k - 1]), ny = Math.abs(w[k + n]) - Math.abs(w[k - n]);
            // sqrt, not Math.hypot: hypot is strict math and too slow per cell
            float l = (float) Math.sqrt(nx * nx + ny * ny) + 1e-6f;
            nx /= l;
            ny /= l;
            u[k] += ny * w[k] * ce;
            v[k] -= nx * w[k] * ce;
        }

        advect(u, t1, dt);
        advect(v, t2, dt);
        float drag = (float) Math.exp(-DRAG * dt);
        for (int k = 0; k < nn; k++) {
            u[k] = t1[k] * drag;
            v[k] = t2[k] * drag;
        }

        // projection to a target divergence: holes pull fog in, blasts push it out
        float sd = (float) Math.exp(-dt * 7);
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            int k = j * n + i;
            float s = src[k] - REFILL * (m[k] * st - d[k]);
            if (s > 6f) s = 6f;
            else if (s < -1.5f) s = -1.5f;
            div[k] = ((u[k + 1] - u[k - 1] + v[k + n] - v[k - n]) * i2h - s) * h * h;
            src[k] *= sd;
        }
        for (int it = 0; it < ITER; it++) for (int c = 0; c < 2; c++) {
            for (int j = 1; j < n - 1; j++) for (int i = 1 + ((j + c) & 1); i < n - 1; i += 2) {
                int k = j * n + i;
                p[k] = (p[k - 1] + p[k + 1] + p[k - n] + p[k + n] - div[k]) * 0.25f;
            }
        }
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            int k = j * n + i;
            u[k] -= (p[k + 1] - p[k - 1]) * i2h;
            v[k] -= (p[k + n] - p[k - n]) * i2h;
        }

        advect(d, t1, dt);
        advect(gx, t3, dt);
        advect(gy, t4, dt);
        float rl = 1f - (float) Math.exp(-dt / (shape.front < NO_FRONT ? FRONT_TAU : RELAX_TAU)), dd = (float) Math.exp(-dt / DISP_TAU);
        for (int k = 0; k < nn; k++) {
            float x = t1[k] + (m[k] * st - t1[k]) * rl;
            d[k] = x < 0f ? 0f : Math.min(x, 1.3f);
            gx[k] = (t3[k] + u[k] * dt) * dd;
            gy[k] = (t4[k] + v[k] * dt) * dd;
        }
        if (hasEffects()) stepEffects(dt);
        if (hasSoot()) stepSoot(dt);

        // border cells stand for the fog outside the window, which sits at the rest mask
        for (int i = 0; i < n; i++) {
            setBorder(i);
            setBorder((n - 1) * n + i);
            setBorder(i * n);
            setBorder(i * n + n - 1);
        }
    }

    // heat, charge and wake ride the same flow as the fog, flashes stay put
    private void stepEffects(float dt) {
        advect(heat, t5, dt);
        advect(ion, t6, dt);
        advect(wake, t7, dt);
        float hk = (float) Math.exp(-dt / HEAT_TAU), ik = (float) Math.exp(-dt / ION_TAU), fk = (float) Math.exp(-dt / FLASH_TAU);
        float wk = (float) Math.exp(-dt / WAKE_TAU);
        float peak = 0f;
        for (int k = 0; k < n * n; k++) {
            float h = t5[k] * hk, c = t6[k] * ik, f = flash[k] * fk, r = t7[k] * wk;
            heat[k] = h;
            ion[k] = c;
            flash[k] = f;
            wake[k] = r;
            peak = Math.max(Math.max(peak, r), Math.max(h, Math.max(c, f)));
        }
        effectPeak = peak;
    }

    // soot rides the flow plus a wind that meanders by two static noise fields, then blurs a little
    private void stepSoot(float dt) {
        float inv = dt / cell, T = time, wx = sootWindX, wy = sootWindY;
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            int k = j * n + i;
            float a = windA[k] + 0.3f * (float) Math.sin(T * 0.55f + windB[k] * 9f), b = windB[k] + 0.3f * (float) Math.cos(T * 0.45f + windA[k] * 9f);
            float along = SOOT_WIND * (SOOT_ALONG + SOOT_ALONG_VAR * a), across = SOOT_WIND * SOOT_ACROSS * (b - 0.5f);
            float x = i - (u[k] + wx * along - wy * across) * inv, y = j - (v[k] + wy * along + wx * across) * inv;
            if (x < 0.5f) x = 0.5f;
            if (y < 0.5f) y = 0.5f;
            if (x > n - 1.5f) x = n - 1.5f;
            if (y > n - 1.5f) y = n - 1.5f;
            int ia = (int) x, ib = (int) y, q = ib * n + ia;
            float fx = x - ia, fy = y - ib;
            t8[k] = (soot[q] * (1 - fx) + soot[q + 1] * fx) * (1 - fy) + (soot[q + n] * (1 - fx) + soot[q + n + 1] * fx) * fy;
        }
        float side = SOOT_BLUR * Math.min(1f, dt * 30f), centre = 1f - 4f * side, sk = (float) Math.exp(-dt / SOOT_TAU), peak = 0f;
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            int k = j * n + i;
            float s = (t8[k] * centre + (t8[k - 1] + t8[k + 1] + t8[k - n] + t8[k + n]) * side) * sk;
            soot[k] = s;
            if (s > peak) peak = s;
        }
        sootPeak = peak;
    }

    private void buildWind() {
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) windAt(j * n + i, ox + (i + 0.5) * cell, oy + (j + 0.5) * cell);
    }

    private void windAt(int k, double x, double y) {
        windA[k] = (float) fbm(x / SOOT_WIND_A + 5, y / SOOT_WIND_A + 11, shape.seed + 61, 3);
        windB[k] = (float) fbm(x / SOOT_WIND_B + 23, y / SOOT_WIND_B + 2, shape.seed + 62, 3);
    }

    private void setBorder(int k) {
        d[k] = m[k] * strength;
        u[k] = 0f;
        v[k] = 0f;
    }

    // rgba per cell: density / 1.3, detail offset x and y around 128, flow speed
    public void pack(ByteBuffer out) {
        out.clear();
        for (int k = 0; k < n * n; k++) {
            out.put(toByte(d[k] / 1.3f * 255f));
            out.put(toByte(128f + gx[k] / 700f * 127f));
            out.put(toByte(128f + gy[k] / 700f * 127f));
            out.put(toByte((float) Math.sqrt(u[k] * u[k] + v[k] * v[k]) / 400f * 255f));
        }
        out.flip();
    }

    // rgba per cell: heat, charge, flash, wake
    public void packEffects(ByteBuffer out) {
        out.clear();
        for (int k = 0; k < n * n; k++) {
            out.put(toByte(heat[k] * 255f));
            out.put(toByte(ion[k] * 255f));
            out.put(toByte(flash[k] * 255f));
            out.put(toByte(wake[k] * 255f));
        }
        out.flip();
    }

    // one byte per cell
    public void packSoot(ByteBuffer out) {
        out.clear();
        for (int k = 0; k < n * n; k++) out.put(toByte(soot[k] * 255f));
        out.flip();
    }

    private static byte toByte(float x) {
        return (byte) (x < 0f ? 0 : x > 255f ? 255 : (int) x);
    }

    private float snap(float x) {
        return (float) Math.floor(x / cell) * cell;
    }

    private void refresh(int rows) {
        for (int c = 0; c < rows; c++) {
            int j = row;
            row = (row + 1) % n;
            double y = oy + (j + 0.5) * cell;
            for (int i = 0; i < n; i++) {
                double x = ox + (i + 0.5) * cell;
                m[j * n + i] = shape.gridMask(x, y, time);
                psi[j * n + i] = shape.curl(x, y, time);
            }
        }
    }

    private void shift(float[] a, int si, int sj) {
        for (int j = 0; j < n; j++) {
            int sy = j + sj;
            for (int i = 0; i < n; i++) {
                int sx = i + si;
                div[j * n + i] = sx >= 0 && sx < n && sy >= 0 && sy < n ? a[sy * n + sx] : 0f;
            }
        }
        System.arraycopy(div, 0, a, 0, a.length);
    }

    private void swirl(float x, float y, float rad, float gamma) {
        int i0 = Math.max(1, (int) Math.floor((x - rad - ox) / cell)), i1 = Math.min(n - 2, (int) Math.ceil((x + rad - ox) / cell));
        int j0 = Math.max(1, (int) Math.floor((y - rad - oy) / cell)), j1 = Math.min(n - 2, (int) Math.ceil((y + rad - oy) / cell));
        for (int j = j0; j <= j1; j++) for (int i = i0; i <= i1; i++) {
            float dx = ox + (i + 0.5f) * cell - x, dy = oy + (j + 0.5f) * cell - y;
            float dist = (float) Math.hypot(dx, dy);
            if (dist >= rad) continue;
            int k = j * n + i;
            float f = 1f - dist / rad, g = gamma * f * f / rad;
            u[k] -= dy * g * 2f;
            v[k] += dx * g * 2f;
        }
    }

    private void advect(float[] from, float[] to, float dt) {
        float inv = dt / cell;
        for (int j = 1; j < n - 1; j++) for (int i = 1; i < n - 1; i++) {
            int k = j * n + i;
            float x = i - u[k] * inv, y = j - v[k] * inv;
            if (x < 0.5f) x = 0.5f;
            if (y < 0.5f) y = 0.5f;
            if (x > n - 1.5f) x = n - 1.5f;
            if (y > n - 1.5f) y = n - 1.5f;
            int a = (int) x, b = (int) y, q = b * n + a;
            float fx = x - a, fy = y - b;
            to[k] = (from[q] * (1 - fx) + from[q + 1] * fx) * (1 - fy) + (from[q + n] * (1 - fx) + from[q + n + 1] * fx) * fy;
        }
    }
}
