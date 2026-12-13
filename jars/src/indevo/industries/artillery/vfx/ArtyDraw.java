package indevo.industries.artillery.vfx;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.graphics.SpriteAPI;
import indevo.industries.artillery.projectiles.MortarProjectileEntityPlugin;
import org.lwjgl.opengl.GL11;

import java.awt.Color;

public final class ArtyDraw {

    public static final float TAU = (float) (Math.PI * 2);
    // world length of one dash step of arc, the segment length of a solid arc at zoom 1
    public static final float DASH_UNIT = 9f;

    public static SpriteAPI foggy, glow, ring, line, streak, flash, puffs, smoke, burn, burnGlow, conc, whirl, whirl2, hole, target, danger, missileTarget, missile, canister, spatter;

    private ArtyDraw() {
    }

    public static void load() {
        if (glow != null) return;
        glow = Global.getSettings().getSprite("fx", "IndEvo_arty_glow");
        foggy = Global.getSettings().getSprite("fx", "IndEvo_trail_foggy");
        ring = Global.getSettings().getSprite("fx", "IndEvo_arty_ring");
        line = Global.getSettings().getSprite("fx", "IndEvo_arty_line");
        streak = Global.getSettings().getSprite("fx", "IndEvo_arty_streak");
        flash = Global.getSettings().getSprite("IndEvo", "rift_flare");
        puffs = Global.getSettings().getSprite("misc", "nebula_particles");
        smoke = Global.getSettings().getSprite("fx", "IndEvo_mortar_smoke");
        burn = Global.getSettings().getSprite("fx", "IndEvo_mortar_burn");
        burnGlow = Global.getSettings().getSprite("fx", "IndEvo_mortar_glow");
        conc = Global.getSettings().getSprite("fx", "IndEvo_concussionExplosionFX");
        whirl = Global.getSettings().getSprite("IndEvo", "whirl_round");
        whirl2 = Global.getSettings().getSprite("fx", "IndEvo_whirl_glow_2");
        hole = Global.getSettings().getSprite("IndEvo", "rift_hole");
        target = Global.getSettings().getSprite("fx", "IndEvo_target");
        danger = Global.getSettings().getSprite("fx", "IndEvo_danger_notif");
        missileTarget = Global.getSettings().getSprite("fx", "IndEvo_missile_target");
        missile = Global.getSettings().getSprite("fx", "IndEvo_arty_missile");
        canister = Global.getSettings().getSprite("fx", "IndEvo_plasma_canister");
        spatter = Global.getSettings().getSprite("fx", "IndEvo_trail_spatter");
    }

    public static Color color(float[] c, float alpha) {
        return new Color(clamp255(c[0]), clamp255(c[1]), clamp255(c[2]), clamp255(alpha * 255f));
    }

    private static int clamp255(float v) {
        return Math.max(0, Math.min(255, Math.round(v)));
    }

    public static float[] mix(float[] a, float[] b, float k) {
        return new float[]{a[0] + (b[0] - a[0]) * k, a[1] + (b[1] - a[1]) * k, a[2] + (b[2] - a[2]) * k};
    }

    // angle in radians like the draft, sprite up is +y so 90 degrees go on top
    public static void sprite(SpriteAPI s, float x, float y, float w, float h, float angle, float[] col, float alpha, boolean additive) {
        if (alpha <= 0.002f || s == null) return;
        if (additive) s.setAdditiveBlend();
        else s.setNormalBlend();
        s.setColor(col == null ? Color.WHITE : color(col, 1f));
        s.setAlphaMult(Math.min(1f, alpha));
        s.setSize(w, h);
        s.setAngle((float) Math.toDegrees(angle));
        s.renderAtCenter(x, y);
    }

    public static void line(float x0, float y0, float x1, float y1, float w, float[] col, float alpha) {
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.hypot(dx, dy);
        if (len < 0.01f) return;
        sprite(line, (x0 + x1) / 2f, (y0 + y1) / 2f, len, w, (float) Math.atan2(dy, dx), col, alpha, true);
    }

    // dash: dash and gap length in DASH_UNIT steps, 0 for a solid arc; dash count depends on r only, so zoom never changes it
    public static void arc(float x, float y, float r, float a0, float a1, float w, float[] col, float alpha, int dash, float dashOffset, float viewMult) {
        if (alpha <= 0.002f || r <= 0f) return;
        float step = 9f * Math.max(viewMult, 0.1f), span = a1 - a0;
        if (dash <= 0) {
            arcPiece(x, y, r, a0, a1, w, col, alpha, step, 8);
            return;
        }
        int periods = Math.max(1, Math.round(Math.abs(span) * r / (2f * dash * DASH_UNIT)));
        float da = span / (2f * periods), shift = dashOffset / dash * da, lo = Math.min(a0, a1), hi = Math.max(a0, a1);
        boolean closed = Math.abs(span) >= TAU - 0.0001f;
        for (int k = -1; k < periods; k++) {
            float p = a0 + 2f * k * da + shift, q = p + da;
            if (!closed) {
                p = Math.max(lo, Math.min(hi, p));
                q = Math.max(lo, Math.min(hi, q));
            } else if (k < 0) continue;
            if (Math.abs(q - p) > 0.0001f) arcPiece(x, y, r, p, q, w, col, alpha, step, 1);
        }
    }

    private static void arcPiece(float x, float y, float r, float a0, float a1, float w, float[] col, float alpha, float step, int minSegments) {
        int n = (int) Math.max(minSegments, Math.min(256, Math.ceil(Math.abs(a1 - a0) * r / step)));
        float da = (a1 - a0) / n;
        for (int i = 0; i < n; i++) {
            float p = a0 + i * da, q = p + da;
            line(x + (float) Math.cos(p) * r, y + (float) Math.sin(p) * r, x + (float) Math.cos(q) * r, y + (float) Math.sin(q) * r, w, col, alpha);
        }
    }

    // straight additive ribbon, texture v runs along it, repeats every repeatLen units and scrolls toward the end
    public static void ribbon(SpriteAPI tex, float x0, float y0, float x1, float y1, float w, float[] col, float alpha, float repeatLen, float scroll) {
        float dx = x1 - x0, dy = y1 - y0, len = (float) Math.hypot(dx, dy);
        if (alpha <= 0.002f || len < 0.01f) return;
        float nx = -dy / len * w / 2f, ny = dx / len * w / 2f, v0 = scroll, v1 = scroll + len / repeatLen;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_TEXTURE_BIT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        tex.bindTexture();
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GL11.glColor4f(col[0] / 255f, col[1] / 255f, col[2] / 255f, Math.min(1f, alpha));
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0f, v0);
        GL11.glVertex2f(x0 + nx, y0 + ny);
        GL11.glTexCoord2f(1f, v0);
        GL11.glVertex2f(x0 - nx, y0 - ny);
        GL11.glTexCoord2f(1f, v1);
        GL11.glVertex2f(x1 - nx, y1 - ny);
        GL11.glTexCoord2f(0f, v1);
        GL11.glVertex2f(x1 + nx, y1 + ny);
        GL11.glEnd();
        GL11.glPopAttrib();
    }

    // curved additive ribbon through n points with a width and alpha per point, texture like ribbon
    public static void strip(SpriteAPI tex, float[] xs, float[] ys, float[] ws, float[] as, int n, float[] col, float alpha, float repeatLen, float scroll) {
        if (alpha <= 0.002f || n < 2) return;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_TEXTURE_BIT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        tex.bindTexture();
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        GL11.glBegin(GL11.GL_QUAD_STRIP);
        float v = scroll;
        for (int i = 0; i < n; i++) {
            int a = Math.max(0, i - 1), b = Math.min(n - 1, i + 1);
            float dx = xs[b] - xs[a], dy = ys[b] - ys[a], len = (float) Math.hypot(dx, dy);
            if (len < 0.001f) len = 1f;
            float nx = -dy / len * ws[i] / 2f, ny = dx / len * ws[i] / 2f;
            if (i > 0) v += (float) Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) / repeatLen;
            GL11.glColor4f(col[0] / 255f, col[1] / 255f, col[2] / 255f, Math.min(1f, alpha * as[i]));
            GL11.glTexCoord2f(0f, v);
            GL11.glVertex2f(xs[i] + nx, ys[i] + ny);
            GL11.glTexCoord2f(1f, v);
            GL11.glVertex2f(xs[i] - nx, ys[i] - ny);
        }
        GL11.glEnd();
        GL11.glPopAttrib();
    }

    public static void shellGlow(float x, float y, float[] col, float size, float alpha) {
        float w = size;
        sprite(glow, x, y, w, w, 0f, col, 0.5f * alpha, true);
        for (int i = 0; i < 3; i++) {
            w *= 0.3f;
            sprite(glow, x, y, w, w, 0f, col, 0.67f * alpha, true);
        }
    }

    public static float sstep(float a, float b, float x) {
        float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    // the mortar reticule's fade: in over the first 10%, out from 80%, zero when the effect starts
    public static float warnFade(float shown, float warn) {
        if (shown <= 0f || warn <= 0f) return 0f;
        return sstep(0f, warn * MortarProjectileEntityPlugin.RETICULE_ALPHA_RAMPUP_FRACTION, shown)
                * (1f - sstep(warn * MortarProjectileEntityPlugin.RETICULE_ALPHA_FADEOUT_FRACTION, warn, shown));
    }

    public static float easeOut(float k) {
        float u = 1f - Math.max(0f, Math.min(1f, k));
        return 1f - u * u * u;
    }

    public static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static float lerp(float a, float b, float k) {
        return a + (b - a) * k;
    }
}
