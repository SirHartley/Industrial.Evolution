package indevo.industries.artillery.projectiles;

import indevo.industries.artillery.vfx.ArtyDraw;
import indevo.industries.artillery.vfx.ArtyFx;
import indevo.industries.artillery.vfx.ArtyShaders;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

import static indevo.industries.artillery.vfx.ArtyDraw.*;

// timeline and look of one singularity without its host: lock, projector link, hole, dust, flashes, collapse; never saved
public class SingularityField {

    public interface Host {
        void sound(String id, float pitch, float volume, Vector2f at);

        void loop(String id, float pitch, float volume, Vector2f at);
    }

    public static final float LOCK_1 = 0.51f, LOCK_2 = 1.36f, BEAM = 2.55f, OPEN = 3.57f, UNSTABLE = OPEN + 7.5f, COLLAPSE = OPEN + 10.8f, END = COLLAPSE + 3.5f;
    public static final float GROW = 4.5f;
    // hosts collapse COLLAPSE_DELAY after COLLAPSE, once the core has shrunk; the implosion starts IMPLODE_LEAD before COLLAPSE
    public static final float COLLAPSE_DELAY = 0.12f, IMPLODE_LEAD = 0.16f, IMPLODE_LEAD_WIDE = 0.44f;
    public static final float AIM_LEAD = OPEN + 4.5f;
    public static final float PULL_RANGE = 1300f, PULL_FADE = 1100f, PULL_SPEED = 200f, PULL_REF = 500f, PULL_EXP = 1.6f, PULL_RAMP = 2.25f, TANGENT = 0.35f;
    public static final float CORE_RADIUS = 70f;
    public static final float ETHER_LIFE = 3.4f, ETHER_RADIUS = 430f, ETHER_QUAD = 620f, ETHER_SPIN = 0.5f, ETHER_FLASH_UNTIL = 0.62f;
    public static final float BEAM_RUN_SPEED = 1400f, BEAM_PIECE_RAMP = 14f, BEAM_REPEAT = 320f, BEAM_MIN_PIXELS = 1.5f;
    public static final int MAX_MOTES = 800;

    private static final float[] VIOLET = {220, 150, 255}, TARGET = {230, 150, 255}, BEAM_COL = {200, 120, 255}, BEAM_GLOW = {235, 190, 255}, OPEN_GLOW = {240, 190, 255}, OPEN_SHOCK = {210, 150, 255};
    private static final float[] FLASH_SHOCK = {225, 170, 255}, ARC_OUT = {190, 130, 255}, ARC_IN = {255, 150, 230}, WHIRL_A = {200, 150, 255}, WHIRL_B = {150, 120, 255};
    private static final float[] FLASH_SPRITE = {245, 215, 255}, FLASH_GLOW = {240, 200, 255}, BOLT = {225, 170, 255}, BOLT_CORE = {235, 245, 255}, COLLAPSE_BACK = {150, 110, 255}, COLLAPSE_FLASH = {255, 235, 255};
    private static final float[] BLAST_RING = {255, 230, 255}, THROW_RING = {170, 130, 255}, BLACK = {0, 0, 0};
    private static final float[] SPARK = {240, 200, 255}, SPARK_END = {130, 60, 255}, WARM = {215, 200, 180}, COOL = {165, 185, 215}, MOTE_HOT = {240, 195, 255}, FLOW_A = {150, 110, 255}, FLOW_B = {255, 220, 255}, ETHER_PUFF = {26, 8, 56};

    private static class Mote {
        float x, y, vx, vy, sz, a, t, ph, life = -1f;
        boolean warm;
        int out;
    }

    private static class Flow {
        float a, r, w, v;
    }

    public final Vector2f center;
    public final Vector2f origin = new Vector2f();
    public final long seed;
    public float elapsed = 0f;
    // campaign draws the link as thin pieces running to the target, combat as one solid line
    public boolean runningBeam;
    // inner warning ring, the combat hole shows its horizon there
    public float innerRing = PULL_REF;
    // the collapse's bright ring stops at the host's damage range, the faint one at its throw range
    public float blastRadius = 600f, throwRadius = 1500f;
    // the campaign is watched zoomed out at 2x speed: the implosion starts earlier there, with more and wider streaks
    public boolean wideImplode;

    private final ArtyFx fx;
    private final List<Mote> motes = new ArrayList<>();
    private final List<Flow> flows = new ArrayList<>();
    private float flash, nextFlash = -1f;
    private int flashes;
    // seconds since the collapse cloud started, below 0 while there is none
    private float ether = -1f, etherSeed, etherFlash, etherNextFlash;
    private int etherFlashes;
    private float[] beamCells;
    private final float[] bx = new float[4], by = new float[4], bw = new float[4], ba = {0f, 1f, 1f, 0f};

    // fxLocation is the campaign location for screen distortion, null in combat
    public SingularityField(Vector2f center, long seed, com.fs.starfarer.api.campaign.LocationAPI fxLocation) {
        this.center = new Vector2f(center);
        this.seed = seed;
        fx = new ArtyFx(fxLocation, seed);
        for (int i = 0; i < 150; i++) {
            float a = fx.rnd() * TAU, d = fx.r(0f, 1500f);
            motes.add(newMote(center.x + (float) Math.cos(a) * d, center.y + (float) Math.sin(a) * d * 0.6f, true));
        }
    }

    public ArtyFx fx() {
        return fx;
    }

    private Mote newMote(float x, float y, boolean born) {
        Random r = fx.rng;
        Mote m = new Mote();
        m.x = x;
        m.y = y;
        m.vx = r.nextFloat() * 18f - 9f;
        m.vy = r.nextFloat() * 18f - 9f;
        m.sz = 6f + r.nextFloat() * 7f;
        m.a = 0.4f + r.nextFloat() * 0.45f;
        m.t = born ? 1f : 0f;
        m.ph = r.nextFloat() * TAU;
        m.warm = r.nextFloat() < 0.25f;
        return m;
    }

    public float pull() {
        return pullAt(elapsed);
    }

    public static float pullAt(float elapsed) {
        return elapsed < OPEN || elapsed >= COLLAPSE ? 0f : Math.min(1f, (elapsed - OPEN) / PULL_RAMP);
    }

    public float coreRadius() {
        if (elapsed < OPEN) return 0f;
        if (elapsed < COLLAPSE) return CORE_RADIUS * easeOut((elapsed - OPEN) / GROW);
        return Math.max(0f, CORE_RADIUS * (1f - (elapsed - COLLAPSE) / COLLAPSE_DELAY));
    }

    private float unstable() {
        return elapsed > UNSTABLE && elapsed < COLLAPSE ? (elapsed - UNSTABLE) / (COLLAPSE - UNSTABLE) : 0f;
    }

    private float implodeLead() {
        return wideImplode ? IMPLODE_LEAD_WIDE : IMPLODE_LEAD;
    }

    public float pullSpeed(float d, float pull) {
        return PULL_SPEED * (float) Math.pow(PULL_REF / Math.max(d, 40f), PULL_EXP) * pull;
    }

    private boolean at(float t0, float time) {
        return t0 < time && elapsed >= time;
    }

    public boolean isDone() {
        return elapsed > END && fx.isEmpty() && motes.isEmpty() && ether < 0f;
    }

    // advances the clock; host side gameplay reads pull() and elapsed, the look only runs while visible
    public void advance(float amount, Host host, boolean visible) {
        float t0 = elapsed;
        elapsed += amount;
        if (!visible) return;
        fx.advance(amount);
        visuals(host, t0, amount, pull());
    }

    public void collapseFx(Host host) {
        host.sound("IndEvo_singularity_collapse", 1f, 1f, center);
        ArtyFx f = fx;
        startEther();
        f.shock(center.x, center.y, blastRadius, 0.34f, BLAST_RING, 2.8f, 0.25f, 0f);
        f.shock(center.x, center.y, throwRadius, 0.9f, THROW_RING, 0.6f, 1.2f, 0.08f);
        f.ringPart(center.x, center.y, 120f, blastRadius * 2.06f, 0.34f, BLAST_RING, 1f, 0.03f, 0.5f, true);
        f.starFlash(center.x, center.y, 800f, 0.22f, 1f, COLLAPSE_FLASH);
        f.glowPop(center.x, center.y, 700f, FLASH_SPRITE, 0.22f, 1f);
        f.rip(center.x, center.y, 1500f, 0.8f, 90f, 70f);
        f.shakeAtLeast(3.2f);
        f.sparks(center.x, center.y, 46, SPARK, 500f, 2000f, 0.9f, 10f, SPARK_END, 1.4f);
        for (int i = 0; i < 150; i++) {
            float a = f.rnd() * TAU, v = f.r(250, 1500);
            Mote m = newMote(center.x + (float) Math.cos(a) * 30f, center.y + (float) Math.sin(a) * 30f, true);
            m.vx = (float) Math.cos(a) * v;
            m.vy = (float) Math.sin(a) * v;
            m.out = 1;
            m.life = f.r(1.2f, 2.6f);
            m.a *= 1.5f;
            motes.add(m);
        }
        for (Mote m : motes) {
            if (m.out != 0) continue;
            float dx = m.x - center.x, dy = m.y - center.y, rd = Math.max(1f, (float) Math.hypot(dx, dy)), v = 520f * (600f / (rd + 300f));
            m.vx = dx / rd * v;
            m.vy = dy / rd * v;
            m.out = 2;
            m.life = f.r(1.5f, 3f);
        }
    }

    // dark blink, streaks and a ripple running into the point before the blast goes out
    private void implode() {
        ArtyFx f = fx;
        boolean wide = wideImplode;
        float in = implodeLead() + COLLAPSE_DELAY;
        ArtyFx.Part dark = f.add(glow, center.x, center.y, 300f, 1700f, 1.5f * in, BLACK, 0.95f);
        dark.add = false;
        dark.fin = 0.05f;
        dark.fout = 0.3f;
        dark.ease = true;

        for (int i = 0, n = wide ? 90 : 46; i < n; i++) {
            float a = f.rnd() * TAU, r = wide ? f.r(450f, 1500f) : f.r(350f, 1000f), v = r / in;
            ArtyFx.Part p = f.add(streak, center.x + (float) Math.cos(a) * r, center.y + (float) Math.sin(a) * r, wide ? f.r(14f, 24f) : f.r(8f, 14f), wide ? 6f : 4f, in * 0.95f, OPEN_GLOW, wide ? 1f : 0.9f);
            p.vx = -(float) Math.cos(a) * v;
            p.vy = -(float) Math.sin(a) * v;
            p.stretch = wide ? 16f : 14f;
            p.fin = 0.1f;
            p.fout = 0.6f;
        }
        f.ripIn(center.x, center.y, 700f, 60f, in, 70f, -40f);
    }

    // the cloud the collapse leaves: a shader ink blot with lightning, dark puffs without shaders
    private void startEther() {
        ArtyFx f = fx;
        if (ArtyShaders.has(ArtyShaders.ETHER)) {
            ether = 0f;
            etherSeed = f.rnd() * 20f;
            etherNextFlash = 0.25f;
            return;
        }
        for (int i = 0; i < 6; i++) {
            float a = f.rnd() * TAU, d = f.r(0f, ETHER_RADIUS * 0.4f);
            f.smokePuff(center.x + (float) Math.cos(a) * d, center.y + (float) Math.sin(a) * d, ETHER_RADIUS * f.r(0.9f, 1.4f), ETHER_LIFE * f.r(0.7f, 1f), 0.8f, 0f, 0f, ETHER_PUFF);
        }
    }

    private void etherStep(float amount) {
        etherFlash = Math.max(0f, etherFlash - amount * 6f);
        if (ether < 0f) return;
        ether += amount;
        if (ether >= ETHER_LIFE) {
            ether = -1f;
            return;
        }
        if (ether >= etherNextFlash && ether < ETHER_LIFE * ETHER_FLASH_UNTIL) {
            etherNextFlash = ether + fx.r(0.16f, 0.55f);
            etherFlash = 1f;
            etherFlashes++;
        }
    }

    private void visuals(Host host, float t0, float amount, float pull) {
        ArtyFx f = fx;
        f.shakeX = center.x;
        f.shakeY = center.y;
        etherStep(amount);

        if (at(t0, LOCK_1)) host.sound("IndEvo_singularity_lock", 1f, 0.8f, center);
        if (at(t0, LOCK_1) || at(t0, LOCK_2)) f.ringPart(center.x, center.y, 60f, 460f, 0.5f, VIOLET, 0.8f, 0.05f, 0.2f, true);
        if (at(t0, OPEN)) {
            host.sound("IndEvo_singularity_open", 1f, 1f, center);
            f.glowPop(center.x, center.y, 300f, OPEN_GLOW, 0.2f, 1f);
            f.shock(center.x, center.y, 420f, 0.5f, OPEN_SHOCK, 1f, 1f, 0f);
            f.rip(center.x, center.y, 400f, 0.5f, 40f, -18f);
        }
        if (pull > 0f) host.loop("IndEvo_singularity_loop", 1f, 0.6f + 0.4f * pull, center);
        if (at(t0, COLLAPSE - implodeLead())) implode();

        float un = unstable();
        flash = Math.max(0f, flash - amount * 9f);
        if (un > 0f) {
            if (nextFlash < 0f) nextFlash = UNSTABLE + 0.05f;
            if (elapsed >= nextFlash) {
                nextFlash = elapsed + lerp(0.5f, 0.07f, un);
                flash = 1f;
                flashes++;
                f.shock(center.x, center.y, f.r(190, 300) + 200f * un, 0.22f, FLASH_SHOCK, 0.5f + 0.6f * un, 0f, 0f);
                f.shakeAtLeast(0.5f + 0.7f * un);
            }
        }
        if (pull > 0f) f.shakeAtLeast(0.12f + 0.42f * pull * Math.min(1f, (elapsed - OPEN) / (UNSTABLE - OPEN)) + 0.45f * un);

        float rc = coreRadius();
        if (rc > 0.5f && ArtyShaders.on()) {
            f.lensX = center.x;
            f.lensY = center.y;
            f.lensR = 520f + 600f * pull;
            f.lensS = rc * 0.75f;
        } else f.lensS = 0f;

        motesStep(amount, pull, rc);

        if (pull > 0f && f.rnd() < amount * 14f * pull) {
            Flow fl = new Flow();
            fl.a = f.rnd() * TAU;
            fl.r = f.r(500, 1100);
            fl.w = f.r(0.7f, 1.3f);
            flows.add(fl);
        }
        Iterator<Flow> it = flows.iterator();
        while (it.hasNext()) {
            Flow fl = it.next();
            float pv = pullSpeed(fl.r, pull) * 1.6f + 60f;
            fl.r -= pv * amount;
            fl.a += pv * 0.9f / Math.max(fl.r, 1f) * amount;
            fl.v = pv;
            if (fl.r <= rc + 10f || elapsed >= COLLAPSE) it.remove();
        }
    }

    private void motesStep(float amount, float pull, float rc) {
        if (pull > 0f && elapsed < COLLAPSE) {
            int n = (int) Math.floor(amount * 330f * pull + fx.rnd());
            while (n-- > 0 && motes.size() < MAX_MOTES) {
                float a = fx.rnd() * TAU, d = 250f + (float) Math.sqrt(fx.rnd()) * 1150f;
                motes.add(newMote(center.x + (float) Math.cos(a) * d, center.y + (float) Math.sin(a) * d, false));
            }
        }

        Iterator<Mote> it = motes.iterator();
        while (it.hasNext()) {
            Mote m = it.next();
            m.t += amount;
            float dx = m.x - center.x, dy = m.y - center.y, rd = Math.max(1f, (float) Math.hypot(dx, dy));
            if (m.out != 0) {
                float k = (float) Math.exp(-amount * (m.out == 1 ? 0.9f : 0.8f));
                m.vx *= k;
                m.vy *= k;
                if (m.life >= 0f && (m.life -= amount) <= 0f) {
                    it.remove();
                    continue;
                }
            } else if (pull > 0f && rd < 1450f) {
                float pv = pullSpeed(rd, pull) * 1.25f * (1f - sstep(1250f, 1450f, rd)), k = Math.min(1f, amount * 3f);
                m.vx = lerp(m.vx, -dx / rd * pv - dy / rd * pv * 0.6f, k);
                m.vy = lerp(m.vy, -dy / rd * pv + dx / rd * pv * 0.6f, k);
                if (rd < rc + 12f && elapsed < COLLAPSE) {
                    it.remove();
                    continue;
                }
            }
            m.x += m.vx * amount;
            m.y += m.vy * amount;
        }
    }

    public void renderWarning(float alpha, float viewMult) {
        renderLock(alpha, viewMult);
    }

    public void render(float alpha) {
        float pull = pull(), rc = coreRadius();
        renderMotes(alpha, pull, rc);
        if (rc > 0.5f) renderHole(alpha, pull, rc);
        if (ether >= 0f) renderEther(alpha);
        for (Flow fl : flows) {
            float x = center.x + (float) Math.cos(fl.a) * fl.r, y = center.y + (float) Math.sin(fl.a) * fl.r, k = clamp(1f - (fl.r - rc) / 1000f, 0f, 1f);
            sprite(streak, x, y, clamp(fl.v * 0.16f, 12f, 170f), 7f * fl.w, fl.a - (float) Math.PI + 0.75f, mix(FLOW_A, FLOW_B, k), (0.2f + 0.7f * k) * alpha, true);
        }
        fx.render(alpha);
    }

    // flicker of the projector beam, shared with the station's draw in look
    public static float flicker(float t) {
        return 0.55f + 0.45f * (float) (Math.sin(t * 47f) * Math.sin(t * 31f));
    }

    private void renderLock(float alpha, float viewMult) {
        // lock reticule and pull reach, gone by the time the hole opens
        if (elapsed > LOCK_1 && elapsed < OPEN) {
            float k = (elapsed - LOCK_1) / (OPEN - LOCK_1), s = 320f * (1.4f - 0.4f * Math.min(1f, k * 4f)), fade = warnFade(elapsed - LOCK_1, OPEN - LOCK_1) * alpha;
            sprite(target, center.x, center.y, s, s, -elapsed * 0.6f, TARGET, 0.7f * fade, true);
            arc(center.x, center.y, PULL_RANGE, elapsed * 0.05f, elapsed * 0.05f + TAU, 4f, ARC_OUT, 0.22f * fade, 3, 0f, viewMult);
            arc(center.x, center.y, innerRing, 0f, TAU, 4f, ARC_IN, 0.3f * fade, 0, 0f, viewMult);
        }

        // the projector link: a thin flickering line from the station that opens the hole
        if (elapsed > BEAM && elapsed < OPEN) {
            float k = (elapsed - BEAM) / (OPEN - BEAM), fl = flicker(elapsed);
            Vector2f o = origin;
            float a = 0.5f * fl * Math.min(1f, k * 4f) * alpha;
            if (runningBeam) renderRunningBeam(k, a, viewMult);
            else ribbon(foggy, o.x, o.y, center.x, center.y, 5f + 9f * k, BEAM_COL, a, BEAM_REPEAT, -elapsed * 6f);
            shellGlow(center.x, center.y, BEAM_GLOW, 30f + 90f * k, (0.5f + 0.5f * fl) * alpha);
            arc(center.x, center.y, 420f * (1f - k) + 30f, -elapsed * 2f, -elapsed * 2f + TAU, 3f, TARGET, 0.5f * k * (1f - sstep(0.8f, 1f, k)) * alpha, 0, 0f, 1f);
        }
    }

    // pieces sit at fixed offsets along the link and slide toward the target, clipped at both ends
    private void renderRunningBeam(float k, float a, float viewMult) {
        float dx = center.x - origin.x, dy = center.y - origin.y, len = (float) Math.hypot(dx, dy);
        if (len < 1f) return;
        dx /= len;
        dy /= len;
        if (beamCells == null) beamCells = beamCells(len);
        float shift = BEAM_RUN_SPEED * (elapsed - BEAM), w = Math.max(2f + 3f * k, BEAM_MIN_PIXELS * viewMult);
        for (int i = 0; i + 1 < beamCells.length; i += 2) {
            float d0 = Math.max(0f, beamCells[i] + shift), d1 = Math.min(len, beamCells[i + 1] + shift);
            if (d1 <= d0) continue;
            float ramp = Math.min(BEAM_PIECE_RAMP, (d1 - d0) / 3f);
            float[] ds = {d0, d0 + ramp, d1 - ramp, d1};
            for (int j = 0; j < 4; j++) {
                bx[j] = origin.x + dx * ds[j];
                by[j] = origin.y + dy * ds[j];
                bw[j] = w;
            }
            strip(foggy, bx, by, bw, ba, 4, BEAM_COL, a, BEAM_REPEAT, -elapsed * 6f + d0 / BEAM_REPEAT);
        }
    }

    // q0, q1 pairs from far enough behind the muzzle to keep the link filled until the hole opens
    private float[] beamCells(float len) {
        Random r = new Random(seed * 31L + 7L);
        List<Float> out = new ArrayList<>();
        float q = -BEAM_RUN_SPEED * (OPEN - BEAM) - 300f, end = len + 600f;
        while (q < end) {
            float piece = 50f + r.nextFloat() * 210f, gap = 25f + r.nextFloat() * 85f;
            out.add(q);
            out.add(q + piece);
            q += piece + gap;
        }
        float[] cells = new float[out.size()];
        for (int i = 0; i < cells.length; i++) cells[i] = out.get(i);
        return cells;
    }

    private void renderMotes(float alpha, float pull, float rc) {
        for (Mote m : motes) {
            float sp = (float) Math.hypot(m.vx, m.vy), rd = (float) Math.hypot(m.x - center.x, m.y - center.y);
            float k = m.out == 1 ? 0.7f : clamp(1f - (rd - rc) / 700f, 0f, 1f) * (pull > 0f ? 1f : 0f);
            float fade = Math.min(1f, m.t * 2.5f) * (m.life >= 0f ? Math.min(1f, m.life) : 1f), tw = 0.75f + 0.25f * (float) Math.sin(elapsed * 1.7f + m.ph);
            float a = Math.min(1f, m.a * (0.6f + 1.3f * k)) * fade * tw * alpha;
            float[] col = mix(m.warm ? WARM : COOL, MOTE_HOT, k);
            if (sp < 45f) sprite(glow, m.x, m.y, m.sz, m.sz, 0f, col, a, true);
            else sprite(streak, m.x, m.y, clamp(sp * 0.11f, m.sz, 150f), m.sz * 0.8f, (float) Math.atan2(m.vy, m.vx), col, a, true);
        }
    }

    private void renderHole(float alpha, float pull, float rc) {
        float a = Math.min(1f, pull * 2f + 0.3f), heat = elapsed > UNSTABLE && elapsed < COLLAPSE ? (elapsed - UNSTABLE) / (COLLAPSE - UNSTABLE) : 0f;
        sprite(whirl2, center.x, center.y, rc * 13f, rc * 13f, elapsed * 0.5f, WHIRL_A, 0.5f * a * alpha, true);
        sprite(whirl, center.x, center.y, rc * 17f, rc * 17f, -elapsed * 0.22f, WHIRL_B, 0.32f * a * alpha, true);

        float dim = heat > 0f ? 0.6f + 0.4f * flash : 1f;
        if (flash > 0.1f) {
            Random r = new Random(1000 + flashes * 7L);
            for (int i = 0; i < 4; i++) {
                float an = r.nextFloat() * TAU, l1 = rc * (2.4f + r.nextFloat() * 2.8f), a2 = an + r.nextFloat() - 0.5f;
                bolt(r, center.x + (float) Math.cos(an) * rc * 1.08f, center.y + (float) Math.sin(an) * rc * 1.08f, center.x + (float) Math.cos(a2) * l1, center.y + (float) Math.sin(a2) * l1, 26f, flash * alpha, 1.3f);
            }
            sprite(ArtyDraw.flash, center.x, center.y, rc * 9f, rc * 9f, flashes * 1.3f, FLASH_SPRITE, flash * 0.55f * alpha, true);
            sprite(glow, center.x, center.y, rc * 8f, rc * 8f, 0f, FLASH_GLOW, flash * 0.5f * alpha, true);
        }

        if (ArtyShaders.has(ArtyShaders.HOLE)) {
            float s = rc * 11f, sd = (seed % 1000) / 50f;
            float[] u = {1f / 5.5f, sd, 0f, 0f, a, 1.5f, 0f, 0f, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0};
            ArtyShaders.draw(ArtyShaders.HOLE, center.x, center.y, s, s, 0f, elapsed, alpha, ArtyShaders.NORMAL, u);
            u[2] = Math.min(1f, heat * 0.45f + flash);
            u[3] = 1f;
            u[4] = a * dim * (1f + flash * 0.9f);
            u[5] = 1.5f + heat * 2f;
            u[6] = elapsed * 0.3f;
            ArtyShaders.draw(ArtyShaders.HOLE, center.x, center.y, s, s, 0f, elapsed, alpha, ArtyShaders.ADDITIVE, u);
        } else {
            sprite(hole, center.x, center.y, rc * 7f, rc * 7f, elapsed * 1.2f, null, a * alpha, true);
            sprite(glow, center.x, center.y, rc * 2.6f, rc * 2.6f, 0f, new float[]{0, 0, 0}, alpha, false);
        }
    }

    private void renderEther(float alpha) {
        if (!ArtyShaders.has(ArtyShaders.ETHER)) return;
        float k = ether / ETHER_LIFE, s = ETHER_QUAD * 2f;
        float[] u = {k, etherSeed, 0f, etherFlash, ETHER_QUAD, ETHER_RADIUS, ETHER_LIFE, ETHER_SPIN};
        ArtyShaders.draw(ArtyShaders.ETHER, center.x, center.y, s, s, 0f, elapsed, alpha, ArtyShaders.NORMAL, u);

        if (etherFlash > 0.15f) {
            Random r = new Random(4000 + etherFlashes * 13L);
            for (int i = 0; i < 2; i++) {
                float a0 = r.nextFloat() * TAU, a1 = a0 + 1.2f + r.nextFloat() * 1.4f, r0 = 20f + r.nextFloat() * 130f, r1 = (120f + r.nextFloat() * 180f) * (1f + 0.2f * k);
                bolt(r, center.x + (float) Math.cos(a0) * r0, center.y + (float) Math.sin(a0) * r0, center.x + (float) Math.cos(a1) * r1, center.y + (float) Math.sin(a1) * r1, 30f, etherFlash * 0.9f * alpha, 1.1f);
            }
        }

        u[2] = 1f;
        ArtyShaders.draw(ArtyShaders.ETHER, center.x, center.y, s, s, 0f, elapsed, alpha, ArtyShaders.ADDITIVE, u);
    }

    // midpoint displaced lightning, a wide faint pass under a thin bright one
    private void bolt(Random r, float x0, float y0, float x1, float y1, float jag, float a, float w) {
        List<float[]> pts = new ArrayList<>();
        pts.add(new float[]{x0, y0});
        pts.add(new float[]{x1, y1});
        float j = jag;
        for (int d = 0; d < 5; d++) {
            List<float[]> n = new ArrayList<>();
            n.add(pts.get(0));
            for (int i = 1; i < pts.size(); i++) {
                float[] p = pts.get(i - 1), q = pts.get(i);
                float dx = q[0] - p[0], dy = q[1] - p[1], l = Math.max(0.001f, (float) Math.hypot(dx, dy)), o = (r.nextFloat() * 2f - 1f) * j;
                n.add(new float[]{(p[0] + q[0]) / 2f - dy / l * o, (p[1] + q[1]) / 2f + dx / l * o});
                n.add(q);
            }
            pts = n;
            j *= 0.52f;
        }
        for (int i = 1; i < pts.size(); i++) line(pts.get(i - 1)[0], pts.get(i - 1)[1], pts.get(i)[0], pts.get(i)[1], w * 5f, BOLT, a * 0.28f);
        for (int i = 1; i < pts.size(); i++) line(pts.get(i - 1)[0], pts.get(i - 1)[1], pts.get(i)[0], pts.get(i)[1], w * 1.6f, BOLT_CORE, a);
    }
}
