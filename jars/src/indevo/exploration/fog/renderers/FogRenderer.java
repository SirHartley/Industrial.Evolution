package indevo.exploration.fog.renderers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignTerrainAPI;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.impl.campaign.ids.Terrain;
import com.fs.starfarer.api.impl.campaign.terrain.BaseTiledTerrain;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.config.PlayerSettings;
import indevo.config.Setting;
import indevo.exploration.fog.sim.FogGrid;
import indevo.exploration.fog.sim.FogNoise;
import org.dark.shaders.util.ShaderLib;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.EXTFramebufferObject;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;
import org.lwjgl.util.vector.Vector2f;

import java.awt.Color;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

public final class FogRenderer {

    // dark, body and light shade of fog in a system without a nebula
    public static final float[][] GREY = {{0.08f, 0.085f, 0.095f}, {0.27f, 0.28f, 0.30f}, {0.64f, 0.65f, 0.68f}};
    public static final float NEBULA_BODY = 0.44f;
    public static final float NEBULA_DARK = 0.28f;
    public static final float NEBULA_LIGHT = 0.9f;
    public static final float NEBULA_LIGHT_WHITE = 0.3f;
    // border cells are held at the rest mask, the quad stops this many cells inside the window
    public static final int EDGE_CELLS = 2;
    public static final int MAX_HOLES = 48;
    public static final int MAX_SUNS = 3;
    public static final int MAX_RINGS = 32;
    // railgun lanes drawn per pixel: x0, y0, x1, y1, age in seconds
    public static final int MAX_LANES = 8;
    public static final int LANE_STRIDE = 5;
    // singularity warps: x, y, radius, wind, pull in bank local coordinates
    public static final int MAX_WARPS = 4;
    public static final int WARP_STRIDE = 5;
    // star icon colours are fully saturated, the light is that hue pulled this far to white
    public static final float SUN_WHITE = 0.35f;
    public static final float SUN_MIN_BRIGHTNESS = 0.5f;
    // lattice texture of the stable noise path, the shader divides by the same size
    public static final int NOISE_SIZE = 256;
    private static final int NOISE_SEED = 7331;
    private static final String STABLE_NOISE_DEFINE = "#define IE_STABLE_NOISE\n";
    private static final String NOISE_PROBE_DEFINE = "#define IE_NOISE_PROBE\n";
    private static final int PROBE_W = 64, PROBE_H = 16;
    // a clean edge reads exactly 0, a corner hashed two ways jumps by about a third on average
    private static final int PROBE_JUMP = 12;
    // a reordering driver jumps on about a quarter of the 2048 edges, a clean one on none
    private static final int PROBE_MIN_JUMPS = 32;
    // in saves/common, holds the probe result; the probe runs once per machine, so a player who turns stable noise off again keeps it off
    private static final String PROBE_FILE = "IndEvo_fogNoiseProbe.txt";
    private static final String AUTO_ENABLE_MESSAGE = "Your graphics driver is incompatible with the default Industrial Evolution fog algorithm. "
            + "The fog Driver Compatibility setting is now on (Industrial Evolution settings, Fog & Meteors) and can be manually toggled off. "
            + "This should make no difference in normal play and only affects the fog visuals.";

    private static final String VERTEX_PATH = "data/shaders/indevo_fogVertex.shader";
    private static final String FRAGMENT_PATH = "data/shaders/indevo_fogFragment.shader";

    // gl objects live for the whole application, shared by every fog
    private static boolean loaded = false;
    private static boolean stableNoise = false;
    private static boolean probed = false;
    private static int program = 0;
    private static int texture = 0;
    private static int fxTexture = 0;
    private static int sootTexture = 0;
    private static int latticeTexture = 0;
    private static ByteBuffer pixels;
    private static ByteBuffer fxPixels;
    private static ByteBuffer sootPixels;
    private static final FloatBuffer HOLES = BufferUtils.createFloatBuffer(MAX_HOLES * 3);
    private static final FloatBuffer SUNS = BufferUtils.createFloatBuffer(MAX_SUNS * 4);
    private static final FloatBuffer SUN_COLOURS = BufferUtils.createFloatBuffer(MAX_SUNS * 9);
    private static final FloatBuffer RINGS = BufferUtils.createFloatBuffer(MAX_RINGS * 4);
    private static final FloatBuffer RING_HAZE = BufferUtils.createFloatBuffer(MAX_RINGS * 3);
    private static final int[] RING_PICK = new int[MAX_RINGS];
    private static final FloatBuffer LANES = BufferUtils.createFloatBuffer(MAX_LANES * 4);
    private static final FloatBuffer LANE_PARAMS = BufferUtils.createFloatBuffer(MAX_LANES * 4);
    private static final FloatBuffer WARPS = BufferUtils.createFloatBuffer(MAX_WARPS * 4);
    private static final FloatBuffer WARP_PULLS = BufferUtils.createFloatBuffer(MAX_WARPS);
    private static final IntBuffer ATTACHED = BufferUtils.createIntBuffer(2);
    private static int uAnchor, uGO, uGS, uTime, uCell, uAlpha, uTex, uHoles, uHN, uC0, uC1, uC2, uSun, uSunC, uSunN, uRing, uRingH, uRN;
    private static int uFx, uFxOn, uLane, uLaneP, uLN, uSoot, uSootOn, uWarp, uWarpP, uWN, uNoise;
    private static FogGrid packedGrid;
    private static int packedVersion;
    private static FogGrid fxPackedGrid;
    private static int fxPackedVersion;
    private static FogGrid sootPackedGrid;
    private static int sootPackedVersion;

    // offscreen target for a reduced resolution draw, made on first use
    private static final int TARGET_UNCHECKED = -1, TARGET_NONE = 0, TARGET_CORE = 1, TARGET_EXT = 2;
    private static int targetApi = TARGET_UNCHECKED;
    private static int targetBuffer = 0;
    private static int targetTexture = 0;
    private static int targetWidth, targetHeight;
    private static final IntBuffer VIEWPORT = BufferUtils.createIntBuffer(16);

    private FogRenderer() {
    }

    // fog takes the average colour of the system's nebula texture, grey without one
    public static float[][] coloursFor(LocationAPI loc) {
        for (CampaignTerrainAPI terrain : loc.getTerrainCopy()) {
            if (!Terrain.NEBULA.equals(terrain.getType()) || !(terrain.getPlugin() instanceof BaseTiledTerrain nebula)) continue;
            BaseTiledTerrain.TileParams params = nebula.getParams();
            if (params == null || params.cat == null || params.key == null) continue;
            Color avg = Global.getSettings().getSprite(params.cat, params.key).getAverageColor();
            if (avg == null) continue;
            float[][] shades = shadesOf(avg.getRed() / 255f, avg.getGreen() / 255f, avg.getBlue() / 255f);
            if (shades != null) return shades;
        }
        return GREY;
    }

    // dark, body and light shade of a hue; null for black
    public static float[][] shadesOf(float r, float g, float b) {
        float max = Math.max(r, Math.max(g, b));
        if (max <= 0.01f) return null;
        float[] hue = {r / max, g / max, b / max};
        float[] dark = new float[3], body = new float[3], light = new float[3];
        for (int i = 0; i < 3; i++) {
            body[i] = hue[i] * NEBULA_BODY;
            dark[i] = body[i] * NEBULA_DARK;
            light[i] = hue[i] * NEBULA_LIGHT * (1f - NEBULA_LIGHT_WHITE) + NEBULA_LIGHT_WHITE;
        }
        return new float[][]{dark, body, light};
    }

    // shades of the light a star throws into fog, null for a star that gives none
    public static float[][] sunShades(PlanetAPI star) {
        if (star.getSpec().isNebulaCenter() || star.getSpec().isBlackHole()) return null;
        Color icon = star.getSpec().getIconColor();
        if (icon == null) return null;
        float r = icon.getRed() / 255f, g = icon.getGreen() / 255f, b = icon.getBlue() / 255f;
        if (Math.max(r, Math.max(g, b)) < SUN_MIN_BRIGHTNESS) return null;
        return shadesOf(r + (1f - r) * SUN_WHITE, g + (1f - g) * SUN_WHITE, b + (1f - b) * SUN_WHITE);
    }

    // true once the shader failed and the plain mesh draws, which shows no tint and no per pixel lane
    public static boolean isPlain() {
        return loaded && program == 0;
    }

    // suns: x, y, radius, light reach per star in bank local coordinates; sunColours: 9 floats per star
    // lanes: LANE_STRIDE floats per railgun lane, warps: WARP_STRIDE floats per singularity, both in bank local coordinates
    // divisor 1 draws at screen resolution, above 1 draws smaller when the gpu has framebuffers
    public static void render(FogGrid grid, Vector2f anchor, ViewportAPI viewport, float[] holes, int holeCount, float time, float[][] colours,
                              float[] suns, int sunCount, float[] sunColours, float[] lanes, int laneCount, float[] warps, int warpCount, int divisor) {
        float inset = grid.cell * EDGE_CELLS;
        float x0 = Math.max(anchor.x + grid.ox + inset, viewport.getLLX());
        float y0 = Math.max(anchor.y + grid.oy + inset, viewport.getLLY());
        float x1 = Math.min(anchor.x + grid.ox + grid.size - inset, viewport.getLLX() + viewport.getVisibleWidth());
        float y1 = Math.min(anchor.y + grid.oy + grid.size - inset, viewport.getLLY() + viewport.getVisibleHeight());
        if (x0 >= x1 || y0 >= y1) return;

        load();
        if (program == 0) renderPlain(grid, anchor, viewport.getAlphaMult(), holes, holeCount, colours, x0, y0, x1, y1);
        else renderShader(grid, anchor, viewport, holes, holeCount, time, colours, suns, sunCount, sunColours, lanes, laneCount, warps, warpCount,
                x0, y0, x1, y1, divisor);
    }

    // IndEvo_fog_stableNoise is live: a change drops the program and builds the other variant
    private static void load() {
        boolean stable = Setting.FOG_STABLE_NOISE.enabled();
        if (loaded && stable == stableNoise) return;
        if (program != 0) deleteProgram(program);
        program = 0;
        loaded = true;
        String vert, frag;
        try {
            vert = Global.getSettings().loadText(VERTEX_PATH);
            frag = Global.getSettings().loadText(FRAGMENT_PATH);
        } catch (IOException e) {
            throw new IllegalStateException("IndEvo fog shader files missing", e);
        }

        if (!stable && !probed) {
            probed = true;
            stable = probeStableNoise(vert, frag);
        }
        stableNoise = stable;

        program = ShaderLib.loadShader(vert, stable ? STABLE_NOISE_DEFINE + frag : frag);
        if (program == 0) {
            Global.getLogger(FogRenderer.class).warn("IndEvo fog shader did not compile, drawing plain fog");
            return;
        }

        uAnchor = GL20.glGetUniformLocation(program, "uAnchor");
        uGO = GL20.glGetUniformLocation(program, "uGO");
        uGS = GL20.glGetUniformLocation(program, "uGS");
        uTime = GL20.glGetUniformLocation(program, "uTime");
        uCell = GL20.glGetUniformLocation(program, "uCell");
        uAlpha = GL20.glGetUniformLocation(program, "uAlpha");
        uTex = GL20.glGetUniformLocation(program, "uTex");
        uHoles = GL20.glGetUniformLocation(program, "uHoles");
        uHN = GL20.glGetUniformLocation(program, "uHN");
        uC0 = GL20.glGetUniformLocation(program, "uC0");
        uC1 = GL20.glGetUniformLocation(program, "uC1");
        uC2 = GL20.glGetUniformLocation(program, "uC2");
        uSun = GL20.glGetUniformLocation(program, "uSun");
        uSunC = GL20.glGetUniformLocation(program, "uSunC");
        uSunN = GL20.glGetUniformLocation(program, "uSunN");
        uRing = GL20.glGetUniformLocation(program, "uRing");
        uRingH = GL20.glGetUniformLocation(program, "uRingH");
        uRN = GL20.glGetUniformLocation(program, "uRN");
        uFx = GL20.glGetUniformLocation(program, "uFx");
        uFxOn = GL20.glGetUniformLocation(program, "uFxOn");
        uLane = GL20.glGetUniformLocation(program, "uLane");
        uLaneP = GL20.glGetUniformLocation(program, "uLaneP");
        uLN = GL20.glGetUniformLocation(program, "uLN");
        uSoot = GL20.glGetUniformLocation(program, "uSoot");
        uSootOn = GL20.glGetUniformLocation(program, "uSootOn");
        uWarp = GL20.glGetUniformLocation(program, "uWarp");
        uWarpP = GL20.glGetUniformLocation(program, "uWarpP");
        uWN = GL20.glGetUniformLocation(program, "uWN");
        uNoise = GL20.glGetUniformLocation(program, "uNoise");
    }

    // draws the hash noise across lattice edges into the small target and counts the edges that jump; -1 when it cannot run or a pixel was not drawn
    private static int noiseJumps(String vert, String frag) {
        int probe = ShaderLib.loadShader(NOISE_PROBE_DEFINE + vert, NOISE_PROBE_DEFINE + frag);
        if (probe == 0) return -1;
        int jumps = -1;
        if (ensureTarget(PROBE_W, PROBE_H)) {
            int screenBuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
            GL11.glPushAttrib(GL11.GL_VIEWPORT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_SCISSOR_BIT);
            GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
            bindBuffer(targetBuffer);
            for (int cap : new int[]{GL11.GL_SCISSOR_TEST, GL11.GL_BLEND, GL11.GL_ALPHA_TEST, GL11.GL_DEPTH_TEST, GL11.GL_STENCIL_TEST, GL11.GL_CULL_FACE, GL11.GL_DITHER}) {
                GL11.glDisable(cap);
            }
            GL11.glColorMask(true, true, true, true);
            GL11.glViewport(0, 0, PROBE_W, PROBE_H);
            GL11.glClearColor(0f, 0f, 0f, 0f);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
            GL20.glUseProgram(probe);
            quad(-1f, -1f, 1f, 1f);
            GL20.glUseProgram(0);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            ByteBuffer edges = BufferUtils.createByteBuffer(PROBE_W * PROBE_H * 4);
            GL11.glReadPixels(0, 0, PROBE_W, PROBE_H, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, edges);
            bindBuffer(screenBuffer);
            GL11.glPopClientAttrib();
            GL11.glPopAttrib();
            jumps = 0;
            for (int k = 0; k < PROBE_W * PROBE_H; k++) {
                // a pixel the probe did not draw reads as cleared, the result is then no evidence either way
                if ((edges.get(k * 4 + 2) & 0xff) != 255 || (edges.get(k * 4 + 3) & 0xff) != 255) {
                    jumps = -1;
                    break;
                }
                if ((edges.get(k * 4) & 0xff) > PROBE_JUMP) jumps++;
                if ((edges.get(k * 4 + 1) & 0xff) > PROBE_JUMP) jumps++;
            }
        }
        deleteProgram(probe);
        Global.getLogger(FogRenderer.class).info("IndEvo fog noise probe: " + jumps + " of " + PROBE_W * PROBE_H * 2 + " lattice edges jump");
        return jumps;
    }

    private static boolean probeStableNoise(String vert, String frag) {
        if (Global.getSettings().fileExistsInCommon(PROBE_FILE)) return false;
        int jumps = noiseJumps(vert, frag);
        if (jumps < 0) return false;
        try {
            Global.getSettings().writeTextFileToCommon(PROBE_FILE, jumps + " of " + PROBE_W * PROBE_H * 2 + " lattice edges jump");
        } catch (IOException e) {
            Global.getLogger(FogRenderer.class).warn("IndEvo fog: could not write " + PROBE_FILE, e);
        }
        if (jumps < PROBE_MIN_JUMPS) return false;

        PlayerSettings.set(Setting.FOG_STABLE_NOISE, true);
        Global.getSector().getCampaignUI().addMessage(AUTO_ENABLE_MESSAGE, Misc.getTextColor(), "Driver Compatibility", "Fog & Meteors",
                Misc.getHighlightColor(), Misc.getHighlightColor());
        return true;
    }

    // ShaderLib.loadShader keeps no handle to the shaders it attached
    private static void deleteProgram(int id) {
        ATTACHED.put(0, 0).put(1, 0);
        GL20.glGetAttachedShaders(id, null, ATTACHED);
        GL20.glDeleteProgram(id);
        for (int i = 0; i < ATTACHED.capacity(); i++) GL20.glDeleteShader(ATTACHED.get(i));
    }

    private static int gridTexture() {
        int id = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        return id;
    }

    private static int latticeTexture() {
        int id = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        ByteBuffer texels = BufferUtils.createByteBuffer(NOISE_SIZE * NOISE_SIZE * 4);
        FogNoise.packLattice(texels, NOISE_SIZE, NOISE_SEED);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, NOISE_SIZE, NOISE_SIZE, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, texels);
        return id;
    }

    private static void renderShader(FogGrid grid, Vector2f anchor, ViewportAPI viewport, float[] holes, int holeCount, float time,
                                     float[][] colours, float[] suns, int sunCount, float[] sunColours, float[] lanes, int laneCount,
                                     float[] warps, int warpCount, float x0, float y0, float x1, float y1, int divisor) {
        int n = grid.n;
        float alphaMult = viewport.getAlphaMult();
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        if (texture == 0) texture = gridTexture();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        if (grid != packedGrid || grid.version != packedVersion) {
            if (pixels == null || pixels.capacity() != n * n * 4) pixels = BufferUtils.createByteBuffer(n * n * 4);
            grid.pack(pixels);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, n, n, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            packedGrid = grid;
            packedVersion = grid.version;
        }

        // the effect texture is read only while the grid holds heat, charge or flashes, so quiet fog costs no extra taps
        boolean fx = grid.hasEffects();
        if (fx) {
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            if (fxTexture == 0) fxTexture = gridTexture();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, fxTexture);
            if (grid != fxPackedGrid || grid.version != fxPackedVersion) {
                if (fxPixels == null || fxPixels.capacity() != n * n * 4) fxPixels = BufferUtils.createByteBuffer(n * n * 4);
                grid.packEffects(fxPixels);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, n, n, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, fxPixels);
                fxPackedGrid = grid;
                fxPackedVersion = grid.version;
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }

        // plasma soot, one byte per cell on unit 2, read only while there is any
        boolean soot = grid.hasSoot();
        if (soot) {
            GL13.glActiveTexture(GL13.GL_TEXTURE2);
            if (sootTexture == 0) sootTexture = gridTexture();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, sootTexture);
            if (grid != sootPackedGrid || grid.version != sootPackedVersion) {
                if (sootPixels == null || sootPixels.capacity() != n * n) sootPixels = BufferUtils.createByteBuffer(n * n);
                grid.packSoot(sootPixels);
                GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_LUMINANCE8, n, n, 0, GL11.GL_LUMINANCE, GL11.GL_UNSIGNED_BYTE, sootPixels);
                GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
                sootPackedGrid = grid;
                sootPackedVersion = grid.version;
            }
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }

        // noise lattice for the stable noise path on unit 3, made once
        if (stableNoise) {
            GL13.glActiveTexture(GL13.GL_TEXTURE3);
            if (latticeTexture == 0) latticeTexture = latticeTexture();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, latticeTexture);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }

        GL20.glUseProgram(program);
        GL20.glUniform2f(uAnchor, anchor.x, anchor.y);
        GL20.glUniform2f(uGO, grid.ox, grid.oy);
        GL20.glUniform1f(uGS, grid.size);
        GL20.glUniform1f(uTime, time);
        GL20.glUniform1f(uCell, grid.cell);
        GL20.glUniform1f(uAlpha, alphaMult);
        GL20.glUniform1i(uTex, 0);
        HOLES.clear();
        for (int i = 0; i < MAX_HOLES * 3; i++) HOLES.put(i < holeCount * 3 ? holes[i] : 0f);
        HOLES.flip();
        GL20.glUniform3(uHoles, HOLES);
        GL20.glUniform1f(uHN, holeCount);
        GL20.glUniform3f(uC0, colours[0][0], colours[0][1], colours[0][2]);
        GL20.glUniform3f(uC1, colours[1][0], colours[1][1], colours[1][2]);
        GL20.glUniform3f(uC2, colours[2][0], colours[2][1], colours[2][2]);
        SUNS.clear();
        for (int i = 0; i < MAX_SUNS * 4; i++) SUNS.put(i < sunCount * 4 ? suns[i] : 0f);
        SUNS.flip();
        GL20.glUniform4(uSun, SUNS);
        SUN_COLOURS.clear();
        for (int i = 0; i < MAX_SUNS * 9; i++) SUN_COLOURS.put(i < sunCount * 9 ? sunColours[i] : 0f);
        SUN_COLOURS.flip();
        GL20.glUniform3(uSunC, SUN_COLOURS);
        GL20.glUniform1f(uSunN, sunCount);
        putRings(grid.shape.keep, x0 - anchor.x, y0 - anchor.y, x1 - anchor.x, y1 - anchor.y, grid.cell);
        GL20.glUniform1i(uFx, 1);
        GL20.glUniform1f(uFxOn, fx ? 1f : 0f);
        putLanes(lanes, laneCount);
        GL20.glUniform1i(uSoot, 2);
        GL20.glUniform1f(uSootOn, soot ? 1f : 0f);
        GL20.glUniform1i(uNoise, 3);
        putWarps(warps, warpCount);

        // shader writes premultiplied colour
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA);
        int screenBuffer = divisor > 1 ? beginTarget(divisor) : -1;
        quad(x0, y0, x1, y1);
        GL20.glUseProgram(0);
        if (fx) {
            GL13.glActiveTexture(GL13.GL_TEXTURE1);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        if (soot) {
            GL13.glActiveTexture(GL13.GL_TEXTURE2);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        if (stableNoise) {
            GL13.glActiveTexture(GL13.GL_TEXTURE3);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
        }
        if (screenBuffer >= 0) endTarget(screenBuffer, viewport, x0, y0, x1, y1);

        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
    }

    private static void quad(float x0, float y0, float x1, float y1) {
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glVertex2f(x0, y0);
        GL11.glVertex2f(x1, y0);
        GL11.glVertex2f(x1, y1);
        GL11.glVertex2f(x0, y1);
        GL11.glEnd();
    }

    // binds the small target with the same projection and a smaller gl viewport; returns the buffer to restore, -1 to draw full size
    private static int beginTarget(int divisor) {
        GL11.glGetInteger(GL11.GL_VIEWPORT, VIEWPORT);
        int w = Math.max(1, VIEWPORT.get(2) / divisor), h = Math.max(1, VIEWPORT.get(3) / divisor);
        if (!ensureTarget(w, h)) return -1;

        // the game or graphicslib may be drawing into a framebuffer of its own
        int screenBuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        GL11.glPushAttrib(GL11.GL_VIEWPORT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_ENABLE_BIT | GL11.GL_SCISSOR_BIT);
        bindBuffer(targetBuffer);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glViewport(0, 0, w, h);
        GL11.glClearColor(0f, 0f, 0f, 0f);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        return screenBuffer;
    }

    // stretches the small target over the drawn area, texture coordinates from the viewport since the target holds the whole view
    private static void endTarget(int screenBuffer, ViewportAPI viewport, float x0, float y0, float x1, float y1) {
        bindBuffer(screenBuffer);
        GL11.glPopAttrib();

        float llx = viewport.getLLX(), lly = viewport.getLLY(), vw = viewport.getVisibleWidth(), vh = viewport.getVisibleHeight();
        boolean textured = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, targetTexture);
        GL11.glColor4f(1f, 1f, 1f, 1f);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f((x0 - llx) / vw, (y0 - lly) / vh);
        GL11.glVertex2f(x0, y0);
        GL11.glTexCoord2f((x1 - llx) / vw, (y0 - lly) / vh);
        GL11.glVertex2f(x1, y0);
        GL11.glTexCoord2f((x1 - llx) / vw, (y1 - lly) / vh);
        GL11.glVertex2f(x1, y1);
        GL11.glTexCoord2f((x0 - llx) / vw, (y1 - lly) / vh);
        GL11.glVertex2f(x0, y1);
        GL11.glEnd();
        if (!textured) GL11.glDisable(GL11.GL_TEXTURE_2D);
    }

    // false when the gpu has no framebuffers or the buffer is incomplete, the caller then draws full size
    private static boolean ensureTarget(int w, int h) {
        if (targetApi == TARGET_UNCHECKED) {
            if (GLContext.getCapabilities().OpenGL30) targetApi = TARGET_CORE;
            else if (GLContext.getCapabilities().GL_EXT_framebuffer_object) targetApi = TARGET_EXT;
            else {
                targetApi = TARGET_NONE;
                Global.getLogger(FogRenderer.class).warn("IndEvo fog: no framebuffer support, drawing fog at full resolution");
            }
        }
        if (targetApi == TARGET_NONE) return false;
        if (targetBuffer != 0 && targetWidth == w && targetHeight == h) return true;

        if (targetTexture == 0) targetTexture = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, targetTexture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, w, h, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);

        int screenBuffer = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        boolean complete;
        if (targetApi == TARGET_CORE) {
            if (targetBuffer == 0) targetBuffer = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, targetBuffer);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, targetTexture, 0);
            complete = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
        } else {
            if (targetBuffer == 0) targetBuffer = EXTFramebufferObject.glGenFramebuffersEXT();
            EXTFramebufferObject.glBindFramebufferEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, targetBuffer);
            EXTFramebufferObject.glFramebufferTexture2DEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, EXTFramebufferObject.GL_COLOR_ATTACHMENT0_EXT,
                    GL11.GL_TEXTURE_2D, targetTexture, 0);
            complete = EXTFramebufferObject.glCheckFramebufferStatusEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT) == EXTFramebufferObject.GL_FRAMEBUFFER_COMPLETE_EXT;
        }
        bindBuffer(screenBuffer);
        targetWidth = w;
        targetHeight = h;
        if (!complete) {
            targetApi = TARGET_NONE;
            Global.getLogger(FogRenderer.class).warn("IndEvo fog: framebuffer incomplete, drawing fog at full resolution");
        }
        return complete;
    }

    private static void bindBuffer(int buffer) {
        if (targetApi == TARGET_CORE) GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, buffer);
        else EXTFramebufferObject.glBindFramebufferEXT(EXTFramebufferObject.GL_FRAMEBUFFER_EXT, buffer);
    }

    // the clear rings that touch the drawn area; over the limit the widest win
    private static void putRings(float[] keep, float x0, float y0, float x1, float y1, float margin) {
        int stride = FogGrid.Shape.KEEP_STRIDE, count = 0;
        for (int i = 0; i + stride <= keep.length; i += stride) {
            float reach = keep[i + 3] + margin;
            if (keep[i] + reach < x0 || keep[i] - reach > x1 || keep[i + 1] + reach < y0 || keep[i + 1] - reach > y1) continue;
            int slot = count;
            if (count < MAX_RINGS) count++;
            else {
                slot = 0;
                for (int c = 1; c < MAX_RINGS; c++) if (keep[RING_PICK[c] + 3] < keep[RING_PICK[slot] + 3]) slot = c;
                if (keep[RING_PICK[slot] + 3] >= keep[i + 3]) continue;
            }
            RING_PICK[slot] = i;
        }
        RINGS.clear();
        RING_HAZE.clear();
        for (int c = 0; c < MAX_RINGS; c++) {
            int i = RING_PICK[c];
            boolean used = c < count, haze = used && keep[i + 5] > 0f;
            for (int f = 0; f < 4; f++) RINGS.put(used ? keep[i + f] : 0f);
            RING_HAZE.put(haze ? keep[i + 4] : 0f).put(haze ? keep[i + 5] : 0f).put(haze ? (float) FogGrid.Shape.HAZE : 0f);
        }
        RINGS.flip();
        RING_HAZE.flip();
        GL20.glUniform4(uRing, RINGS);
        GL20.glUniform3(uRingH, RING_HAZE);
        GL20.glUniform1f(uRN, count);
    }

    private static void putLanes(float[] lanes, int laneCount) {
        int count = Math.min(laneCount, MAX_LANES);
        LANES.clear();
        LANE_PARAMS.clear();
        for (int i = 0; i < MAX_LANES; i++) {
            for (int f = 0; f < 4; f++) LANES.put(i < count ? lanes[i * LANE_STRIDE + f] : 0f);
            LANE_PARAMS.put(i < count ? lanes[i * LANE_STRIDE + 4] : 0f).put(0f).put(0f).put(0f);
        }
        LANES.flip();
        LANE_PARAMS.flip();
        GL20.glUniform4(uLane, LANES);
        GL20.glUniform4(uLaneP, LANE_PARAMS);
        GL20.glUniform1f(uLN, count);
    }

    private static void putWarps(float[] warps, int warpCount) {
        int count = Math.min(warpCount, MAX_WARPS);
        WARPS.clear();
        WARP_PULLS.clear();
        for (int i = 0; i < MAX_WARPS; i++) {
            for (int f = 0; f < 4; f++) WARPS.put(i < count ? warps[i * WARP_STRIDE + f] : 0f);
            WARP_PULLS.put(i < count ? warps[i * WARP_STRIDE + 4] : 0f);
        }
        WARPS.flip();
        WARP_PULLS.flip();
        GL20.glUniform4(uWarp, WARPS);
        GL20.glUniform1(uWarpP, WARP_PULLS);
        GL20.glUniform1f(uWN, count);
    }

    private static void renderPlain(FogGrid grid, Vector2f anchor, float alphaMult, float[] holes, int holeCount,
                                    float[][] colours, float x0, float y0, float x1, float y1) {
        int n = grid.n;
        float cell = grid.cell;
        int i0 = Math.max(1, (int) Math.floor((x0 - anchor.x - grid.ox) / cell - 0.5f));
        int i1 = Math.min(n - 2, (int) Math.ceil((x1 - anchor.x - grid.ox) / cell - 0.5f));
        int j0 = Math.max(1, (int) Math.floor((y0 - anchor.y - grid.oy) / cell - 0.5f));
        int j1 = Math.min(n - 2, (int) Math.ceil((y1 - anchor.y - grid.oy) / cell - 0.5f));
        float[] body = colours[1], light = colours[2];
        float r = body[0] + (light[0] - body[0]) * 0.3f, g = body[1] + (light[1] - body[1]) * 0.3f, b = body[2] + (light[2] - body[2]) * 0.3f;

        boolean textured = GL11.glIsEnabled(GL11.GL_TEXTURE_2D);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glBegin(GL11.GL_QUADS);
        for (int j = j0; j < j1; j++) {
            for (int i = i0; i < i1; i++) {
                plainVertex(grid, anchor, i, j, alphaMult, holes, holeCount, r, g, b);
                plainVertex(grid, anchor, i + 1, j, alphaMult, holes, holeCount, r, g, b);
                plainVertex(grid, anchor, i + 1, j + 1, alphaMult, holes, holeCount, r, g, b);
                plainVertex(grid, anchor, i, j + 1, alphaMult, holes, holeCount, r, g, b);
            }
        }
        GL11.glEnd();
        if (textured) GL11.glEnable(GL11.GL_TEXTURE_2D);
    }

    private static void plainVertex(FogGrid grid, Vector2f anchor, int i, int j, float alphaMult, float[] holes, int holeCount,
                                    float r, float g, float b) {
        float x = grid.ox + (i + 0.5f) * grid.cell, y = grid.oy + (j + 0.5f) * grid.cell;
        float d = Math.min(1f, grid.d[j * grid.n + i] * grid.shape.keepAt(x, y));
        float c = Math.min(1f, d / 0.85f);
        float a = (float) Math.pow(c * c * (3 - 2 * c), 1.1) * 0.85f * alphaMult;
        for (int h = 0; h < holeCount; h++) {
            float hr = holes[h * 3 + 2];
            a *= (float) FogNoise.smooth(hr * 0.45, hr * 1.5, Math.hypot(x - holes[h * 3], y - holes[h * 3 + 1]));
        }
        GL11.glColor4f(r, g, b, a);
        GL11.glVertex2f(anchor.x + x, anchor.y + y);
    }
}
