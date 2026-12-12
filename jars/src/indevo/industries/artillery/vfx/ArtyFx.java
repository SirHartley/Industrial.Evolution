package indevo.industries.artillery.vfx;

import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import static indevo.industries.artillery.vfx.ArtyDraw.*;

// particles, blasts, shock fronts and screen distortion of one artillery effect, never saved; null location in combat, no screen pass there
public class ArtyFx {

    public static final float[] WHITE = {255, 255, 255};
    public static final float[][] FIRE = {{255, 150, 40}, {205, 38, 10}};
    public static final float[][] COLD = {{190, 215, 255}, {70, 95, 150}};
    public static final float[][] AMBER = {{255, 190, 70}, {190, 80, 10}};

    public static class Part {
        public SpriteAPI tex;
        public float x, y, vx, vy, drag, s0, s1, rot, spin, life, age, delay, a = 1f, fin = 0.1f, fout = 0.3f, stretch, asp = 1f;
        // col reaches col2 at 1 / colSpeed of the life
        public float colSpeed = 1f;
        public float[] col = WHITE, col2;
        public boolean add = true, ease;
        public int frame = -1;
    }

    private static class Blast {
        float x, y, r, life, t, seed, scale, cool, smoke, shell, gain, rot;
        float[][] pal;
    }

    private static class Shock {
        float x, y, r, life, t, seed, gain, streak, dir, half;
        float[] col;
        boolean blade;
    }

    private static class Rip {
        float x, y, r0, r1, dur, w, str, dir, half, t;
    }

    private static class Haze {
        float x, y, r, str, life, t;
    }

    public final LocationAPI location;
    public final Random rng;
    public float time = 0f;
    public float shake = 0f;
    public float shakeX, shakeY;
    public float lensX, lensY, lensR, lensS;

    private final List<Part> parts = new ArrayList<>();
    private final List<Blast> blasts = new ArrayList<>();
    private final List<Shock> shocks = new ArrayList<>();
    private final List<Rip> rips = new ArrayList<>();
    private final List<Haze> hazes = new ArrayList<>();

    public ArtyFx(LocationAPI location, long seed) {
        this.location = location;
        this.rng = new Random(seed);
        ArtyDraw.load();
    }

    public float r(float a, float b) {
        return a + rng.nextFloat() * (b - a);
    }

    public float rnd() {
        return rng.nextFloat();
    }

    public void advance(float dt) {
        time += dt;
        if (shake > 0f) shake = Math.max(0f, shake - dt * 3f);

        Iterator<Part> it = parts.iterator();
        while (it.hasNext()) {
            Part p = it.next();
            p.age += dt;
            if (p.age >= p.life) {
                it.remove();
                continue;
            }
            if (p.delay > 0f && p.age < p.delay) continue;
            if (p.drag > 0f) {
                float k = (float) Math.exp(-p.drag * dt);
                p.vx *= k;
                p.vy *= k;
            }
            p.x += p.vx * dt;
            p.y += p.vy * dt;
            p.rot += p.spin * dt;
        }

        blasts.removeIf(b -> (b.t += dt) >= b.life);
        shocks.removeIf(s -> (s.t += dt) >= s.life);
        rips.removeIf(r -> (r.t += dt) >= r.dur);
        hazes.removeIf(h -> h.life < 0f || (h.t += dt) >= h.life);

        if (location != null && hasDistortion()) ArtyDistortion.track(this);
    }

    public boolean isEmpty() {
        return parts.isEmpty() && blasts.isEmpty() && shocks.isEmpty() && rips.isEmpty() && hazes.isEmpty() && shake <= 0f;
    }

    public boolean hasDistortion() {
        return !rips.isEmpty() || !hazes.isEmpty() || lensS > 0f || shake > 0f;
    }

    public Part add(SpriteAPI tex, float x, float y, float s0, float s1, float life, float[] col, float a) {
        Part p = new Part();
        p.tex = tex;
        p.x = x;
        p.y = y;
        p.s0 = s0;
        p.s1 = s1;
        p.life = life;
        p.col = col;
        p.a = a;
        parts.add(p);
        return p;
    }

    public void shakeAtLeast(float v) {
        shake = Math.max(shake, v);
    }

    public void rip(float x, float y, float r1, float dur, float w, float str) {
        rip(x, y, r1, dur, w, str, 0f, 4f);
    }

    public void rip(float x, float y, float r1, float dur, float w, float str, float dir, float half) {
        Rip r = new Rip();
        r.x = x;
        r.y = y;
        r.r1 = r1;
        r.dur = dur;
        r.w = w;
        r.str = str;
        r.dir = dir;
        r.half = half;
        rips.add(r);
    }

    // ripple that runs inward from r0 to r1
    public void ripIn(float x, float y, float r0, float r1, float dur, float w, float str) {
        rip(x, y, r1, dur, w, str);
        rips.get(rips.size() - 1).r0 = r0;
    }

    public void haze(float x, float y, float r, float str, float life) {
        Haze h = new Haze();
        h.x = x;
        h.y = y;
        h.r = r;
        h.str = str;
        h.life = life;
        hazes.add(h);
    }

    // lasts until the next advance, for haze that follows a live fire
    public void liveHaze(float x, float y, float r, float str) {
        haze(x, y, r, str, -1f);
    }

    public void blast(float x, float y, float r, float life, float[][] pal, float delay, float smoke, float cool, float shell, float gain, float scale) {
        Blast b = new Blast();
        b.x = x;
        b.y = y;
        b.r = r;
        b.life = life;
        b.pal = pal;
        b.t = -delay;
        b.seed = rnd() * 40f;
        b.scale = scale;
        b.cool = cool;
        b.smoke = smoke;
        b.shell = shell;
        b.gain = gain;
        b.rot = rnd() * TAU;
        blasts.add(b);
    }

    public void shock(float x, float y, float r, float life, float[] col, float gain, float streak, float delay) {
        shock(x, y, r, life, col, gain, streak, delay, 0f, 4f, false);
    }

    public void shock(float x, float y, float r, float life, float[] col, float gain, float streak, float delay, float dir, float half, boolean blade) {
        Shock s = new Shock();
        s.x = x;
        s.y = y;
        s.r = r;
        s.life = life;
        s.col = col;
        s.t = -delay;
        s.seed = rnd() * 30f;
        s.gain = gain;
        s.streak = streak;
        s.dir = dir;
        s.half = half;
        s.blade = blade;
        shocks.add(s);
    }

    public Part glowPop(float x, float y, float size, float[] col, float life, float a) {
        Part p = add(glow, x, y, size, size * 1.3f, life, col, a);
        p.fin = 0.04f;
        p.fout = 0.1f;
        return p;
    }

    public void starFlash(float x, float y, float size, float life, float a, float[] col) {
        Part p = add(flash, x, y, size * 0.4f, size, life, col == null ? WHITE : col, a);
        p.fin = 0.05f;
        p.fout = 0.15f;
        p.ease = true;
    }

    public void ringPart(float x, float y, float s0, float s1, float life, float[] col, float a, float fin, float fout, boolean ease) {
        Part p = add(ring, x, y, s0, s1, life, col, a);
        p.fin = fin;
        p.fout = fout;
        p.ease = ease;
    }

    public void sparks(float x, float y, int n, float[] col, float v0, float v1, float life, float size, float[] col2, float drag) {
        for (int i = 0; i < n; i++) {
            float a = rnd() * TAU, v = r(v0, v1);
            Part p = add(streak, x, y, size, size * 0.4f, life * r(0.6f, 1.2f), col, 0.9f);
            p.vx = (float) Math.cos(a) * v;
            p.vy = (float) Math.sin(a) * v;
            p.drag = drag;
            p.stretch = 5f;
            p.col2 = col2;
            p.fin = 0f;
            p.fout = 0.3f;
        }
    }

    public void ember(float x, float y, float v, float life, float[] col) {
        float a = rnd() * TAU, sp = r(v * 0.3f, v);
        Part p = add(glow, x, y, r(5, 9), 2f, life * r(0.6f, 1.3f), col == null ? new float[]{255, 170, 70} : col, 0.9f);
        p.vx = (float) Math.cos(a) * sp;
        p.vy = (float) Math.sin(a) * sp;
        p.drag = 0.8f;
        p.col2 = new float[]{200, 40, 10};
        p.fin = 0.05f;
        p.fout = 0.4f;
    }

    public Part smokePuff(float x, float y, float size, float life, float a, float wx, float wy, float[] col) {
        Part p = add(puffs, x, y, size * 0.5f, size, life, col == null ? new float[]{58, 50, 47} : col, a);
        p.vx = r(-14, 14) + wx;
        p.vy = r(-14, 14) + wy;
        p.fin = 0.25f;
        p.fout = 0.45f;
        p.rot = rnd() * TAU;
        p.spin = r(-0.25f, 0.25f);
        p.add = false;
        p.ease = true;
        p.frame = rng.nextInt(16);
        return p;
    }

    public void render(float alphaMult) {
        boolean shaders = ArtyShaders.on();
        for (Blast b : blasts) renderBlast(b, alphaMult, shaders);
        for (Shock s : shocks) renderShock(s, alphaMult, shaders);
        for (Part p : parts) renderPart(p, alphaMult);
    }

    private void renderPart(Part p, float alphaMult) {
        if (p.age < p.delay) return;
        float k = (p.age - p.delay) / Math.max(0.0001f, p.life - p.delay);
        float al = p.a * (p.fin > 0f ? Math.min(1f, k / p.fin) : 1f) * (k > p.fout ? 1f - (k - p.fout) / (1f - p.fout) : 1f);
        if (al <= 0.002f) return;
        float kk = p.ease ? easeOut(k) : k;
        float s = lerp(p.s0, p.s1, kk);
        float[] col = p.col2 != null ? mix(p.col, p.col2, Math.min(1f, k * p.colSpeed)) : p.col;
        float w = s * p.asp, h = s, rot = p.rot;
        if (p.stretch > 0f) {
            h = s * p.stretch;
            rot = (float) Math.atan2(p.vy, p.vx) + (float) Math.PI / 2f;
        }
        SpriteAPI tex = p.tex;
        if (p.frame >= 0) {
            tex.setTexWidth(0.25f);
            tex.setTexHeight(0.25f);
            tex.setTexX((p.frame & 3) * 0.25f);
            tex.setTexY(((p.frame >> 2) & 3) * 0.25f);
        }
        sprite(tex, p.x, p.y, w, h, rot, col, al * alphaMult, p.add);
    }

    private void renderBlast(Blast b, float alphaMult, boolean shaders) {
        if (b.t < 0f) return;
        float k = Math.min(1f, b.t / b.life);
        if (!shaders || !ArtyShaders.has(ArtyShaders.BLAST)) {
            float z = b.r * 2f * (0.3f + 0.7f * easeOut(k));
            sprite(burn, b.x, b.y, z, z, b.rot, WHITE, 0.7f * (1f - k) * alphaMult, false);
            sprite(burnGlow, b.x, b.y, z * 0.9f, z * 0.9f, b.rot, b.pal[0], Math.max(0f, 1f - k * 2.2f) * alphaMult, true);
            return;
        }
        float[] c = b.pal[0], d = b.pal[1];
        float z = b.r * 2f / 0.64f;
        float[] u = {k, b.seed, 0f, b.gain, b.scale, b.cool, b.smoke, b.shell, c[0] / 255f, c[1] / 255f, c[2] / 255f, 1f, d[0] / 255f, d[1] / 255f, d[2] / 255f, 1f, 0, 0, 0, 0, 0, 0, 0, 0};
        float deg = (float) Math.toDegrees(b.rot);
        ArtyShaders.draw(ArtyShaders.BLAST, b.x, b.y, z, z, deg, time, alphaMult, ArtyShaders.NORMAL, u);
        u[2] = 1f;
        ArtyShaders.draw(ArtyShaders.BLAST, b.x, b.y, z, z, deg, time, alphaMult, ArtyShaders.ADDITIVE, u);
    }

    private void renderShock(Shock s, float alphaMult, boolean shaders) {
        if (s.t < 0f) return;
        float k = Math.min(1f, s.t / s.life);
        int fx = s.blade ? ArtyShaders.BLADE : ArtyShaders.SHOCK;
        if (!shaders || !ArtyShaders.has(fx)) {
            if (s.half < 3.2f) return;
            float z = s.r * 2f * easeOut(k);
            sprite(conc, s.x, s.y, z, z, 0f, s.col, (1f - k) * 0.8f * alphaMult, true);
            return;
        }
        float[] u = {k, s.seed, s.dir, s.half, 0f, s.gain, s.streak, 0f, s.col[0] / 255f, s.col[1] / 255f, s.col[2] / 255f, 1f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
        ArtyShaders.draw(fx, s.x, s.y, s.r * 2f, s.r * 2f, 0f, time, alphaMult, ArtyShaders.ADDITIVE, u);
    }

    // ripple: x, y, radius, width, strength, dir, half; haze: x, y, radius, strength
    public void collectDistortion(ArtyDistortion.Batch batch) {
        if (!ArtyShaders.on()) return;
        for (Rip r : rips) {
            float k = r.t / r.dur;
            batch.ripple(r.x, r.y, lerp(r.r0, r.r1, easeOut(k)), r.w * (1f + k), r.str * (1f - k) * (1f - k), r.dir, r.half);
        }
        for (Haze h : hazes) {
            if (h.life < 0f) {
                batch.haze(h.x, h.y, h.r, h.str);
                continue;
            }
            float k = h.t / h.life;
            batch.haze(h.x, h.y, h.r, h.str * Math.min(1f, k * 8f) * (1f - k * k));
        }
        if (lensS > 0f) batch.lens(lensX, lensY, lensR, lensS);
        if (shake > 0f) batch.shake(shakeX, shakeY, shake);
    }
}
