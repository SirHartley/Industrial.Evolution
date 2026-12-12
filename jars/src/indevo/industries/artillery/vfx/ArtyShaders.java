package indevo.industries.artillery.vfx;

import com.fs.starfarer.api.Global;
import indevo.exploration.fog.FogMode;
import org.dark.shaders.util.ShaderLib;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;

import java.io.IOException;
import java.nio.FloatBuffer;

public final class ArtyShaders {

    public static final int BLADE = 0, SHOCK = 1, BLAST = 2, FIRE = 3, CONEDUST = 4, HOLE = 5, LAKE = 6, ETHER = 7, MUZZLE = 8;
    public static final int NORMAL = 0, ADDITIVE = 1, PREMULTIPLIED = 2;
    public static final int LAKE_POOLS = 9, LAKE_SPLATS = 6;

    private static final String DIR = "data/shaders/artillery/";
    private static final String[] NAMES = {"blade", "shock", "blast", "fire", "conedust", "hole", "lake", "ether", "muzzle"};
    private static final String[] UNIFORMS = {"uO", "uT", "uAlpha", "uA", "uB", "uC", "uD", "uE", "uF"};

    private static boolean loaded = false;
    private static final int[] programs = new int[NAMES.length];
    private static final int[][] locations = new int[NAMES.length][UNIFORMS.length];
    private static int uPools, uSplats;
    private static final FloatBuffer POOLS = BufferUtils.createFloatBuffer(LAKE_POOLS * 4);
    private static final FloatBuffer SPLATS = BufferUtils.createFloatBuffer(LAKE_SPLATS * 4);

    private ArtyShaders() {
    }

    // low fidelity draws the sprite fallbacks, the same switch the fog uses
    public static boolean on() {
        return FogMode.current() != FogMode.LOW;
    }

    public static boolean has(int fx) {
        if (!on()) return false;
        load();
        return programs[fx] != 0;
    }

    public static String text(String name) {
        try {
            return Global.getSettings().loadText(DIR + name + ".shader");
        } catch (IOException e) {
            throw new IllegalStateException("IndEvo artillery shader missing: " + name, e);
        }
    }

    private static void load() {
        if (loaded) return;
        loaded = true;

        String vert = text("indevo_arty_vertex");
        String head = text("indevo_arty_head");
        String tail = text("indevo_arty_tail");

        for (int i = 0; i < NAMES.length; i++) {
            programs[i] = ShaderLib.loadShader(vert, head + text("indevo_arty_" + NAMES[i]) + tail);
            if (programs[i] == 0) {
                Global.getLogger(ArtyShaders.class).warn("IndEvo artillery shader " + NAMES[i] + " did not compile, drawing sprites");
                continue;
            }

            for (int j = 0; j < UNIFORMS.length; j++) locations[i][j] = GL20.glGetUniformLocation(programs[i], UNIFORMS[j]);
        }

        if (programs[LAKE] != 0) {
            uPools = GL20.glGetUniformLocation(programs[LAKE], "uP");
            uSplats = GL20.glGetUniformLocation(programs[LAKE], "uS");
        }
    }

    // u holds uA to uF, 24 floats; the quad's texcoords run 0 to 1 from its lower left corner
    public static void draw(int fx, float x, float y, float w, float h, float angleDeg, float time, float alpha, int blend, float[] u) {
        if (!has(fx)) return;

        begin(fx, x, y, time, alpha, u);
        quad(x, y, w, h, angleDeg, blend);
        GL20.glUseProgram(0);
    }

    // pools: x, y, radius, width per pool relative to x, y; splats the same with radius * 1.7 and the fire envelope
    public static void drawLake(float x, float y, float w, float h, float time, float alpha, float[] pools, float[] splats, float[] u) {
        if (!has(LAKE)) return;

        begin(LAKE, x, y, time, alpha, u);
        POOLS.clear();
        POOLS.put(pools, 0, LAKE_POOLS * 4).flip();
        SPLATS.clear();
        SPLATS.put(splats, 0, LAKE_SPLATS * 4).flip();
        GL20.glUniform4(uPools, POOLS);
        GL20.glUniform4(uSplats, SPLATS);
        quad(x, y, w, h, 0f, PREMULTIPLIED);
        GL20.glUseProgram(0);
    }

    private static void begin(int fx, float x, float y, float time, float alpha, float[] u) {
        int[] loc = locations[fx];
        GL20.glUseProgram(programs[fx]);
        GL20.glUniform2f(loc[0], x, y);
        GL20.glUniform1f(loc[1], time);
        GL20.glUniform1f(loc[2], alpha);
        for (int k = 0; k < 6; k++) {
            if (u == null || u.length < k * 4 + 4) GL20.glUniform4f(loc[3 + k], 0f, 0f, 0f, 0f);
            else GL20.glUniform4f(loc[3 + k], u[k * 4], u[k * 4 + 1], u[k * 4 + 2], u[k * 4 + 3]);
        }
    }

    private static void quad(float x, float y, float w, float h, float angleDeg, int blend) {
        float a = (float) Math.toRadians(angleDeg), c = (float) Math.cos(a), s = (float) Math.sin(a), hw = w / 2f, hh = h / 2f;

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        if (blend == ADDITIVE) GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        else if (blend == PREMULTIPLIED) GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        else GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0f, 0f);
        GL11.glVertex2f(x - hw * c + hh * s, y - hw * s - hh * c);
        GL11.glTexCoord2f(1f, 0f);
        GL11.glVertex2f(x + hw * c + hh * s, y + hw * s - hh * c);
        GL11.glTexCoord2f(1f, 1f);
        GL11.glVertex2f(x + hw * c - hh * s, y + hw * s + hh * c);
        GL11.glTexCoord2f(0f, 1f);
        GL11.glVertex2f(x - hw * c - hh * s, y - hw * s + hh * c);
        GL11.glEnd();
        GL11.glPopAttrib();
    }
}
