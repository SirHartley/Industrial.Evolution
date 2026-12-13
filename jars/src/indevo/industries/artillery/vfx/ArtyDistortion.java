package indevo.industries.artillery.vfx;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.combat.ViewportAPI;
import lunalib.lunaUtil.campaign.LunaCampaignRenderer;
import lunalib.lunaUtil.campaign.LunaCampaignRenderingPlugin;
import org.dark.shaders.util.ShaderLib;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;

import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

// screen pass over the campaign view: ripples, heat haze, lensing and shake of artillery effects
public class ArtyDistortion implements LunaCampaignRenderingPlugin {

    private static final EnumSet<CampaignEngineLayers> LAYERS = EnumSet.of(CampaignEngineLayers.ABOVE);
    private static final int RIPPLES = 12, HAZES = 8, LENSES = 2;
    private static final float SHAKE_UNITS = 9f, SHAKE_RANGE = 3000f;

    public static class Batch {
        final FloatBuffer rip = BufferUtils.createFloatBuffer(RIPPLES * 4);
        final FloatBuffer ripB = BufferUtils.createFloatBuffer(RIPPLES * 4);
        final FloatBuffer haze = BufferUtils.createFloatBuffer(HAZES * 4);
        final FloatBuffer lens = BufferUtils.createFloatBuffer(LENSES * 4);
        int nr, nh, nl;
        float shake, cx, cy;

        void reset(float cx, float cy) {
            nr = nh = nl = 0;
            shake = 0f;
            this.cx = cx;
            this.cy = cy;
            for (FloatBuffer b : new FloatBuffer[]{rip, ripB, haze, lens}) {
                b.clear();
                while (b.hasRemaining()) b.put(0f);
                b.clear();
            }
        }

        public void ripple(float x, float y, float radius, float width, float strength, float dir, float half) {
            if (nr >= RIPPLES || Math.abs(strength) < 0.05f) return;
            rip.put(nr * 4, x).put(nr * 4 + 1, y).put(nr * 4 + 2, radius).put(nr * 4 + 3, width);
            ripB.put(nr * 4, strength).put(nr * 4 + 1, dir).put(nr * 4 + 2, half);
            nr++;
        }

        public void haze(float x, float y, float radius, float strength) {
            if (nh >= HAZES || strength < 0.05f) return;
            haze.put(nh * 4, x).put(nh * 4 + 1, y).put(nh * 4 + 2, radius).put(nh * 4 + 3, strength);
            nh++;
        }

        public void lens(float x, float y, float radius, float strength) {
            if (nl >= LENSES || strength < 0.05f) return;
            lens.put(nl * 4, x).put(nl * 4 + 1, y).put(nl * 4 + 2, radius).put(nl * 4 + 3, strength);
            nl++;
        }

        public void shake(float x, float y, float amount) {
            float d = (float) Math.hypot(x - cx, y - cy);
            shake = Math.max(shake, amount * ArtyDraw.clamp(1f - d / SHAKE_RANGE, 0f, 1f));
        }

        boolean isEmpty() {
            return nr == 0 && nh == 0 && nl == 0 && shake <= 0.01f;
        }
    }

    private final List<ArtyFx> sources = new ArrayList<>();
    private final Batch batch = new Batch();
    private int program = 0;
    private boolean loaded = false;
    private int uS, uView, uVis, uT, uShake, uRip, uRipB, uHaze, uLens;
    private float time = 0f;

    public static void track(ArtyFx fx) {
        ArtyDistortion d = getInstanceOrRegister();
        if (!d.sources.contains(fx)) d.sources.add(fx);
    }

    // transient, effects register again after a load
    private static ArtyDistortion getInstanceOrRegister() {
        LunaCampaignRenderingPlugin existing = LunaCampaignRenderer.getRendererOfClass(ArtyDistortion.class);
        if (existing instanceof ArtyDistortion d) return d;

        ArtyDistortion d = new ArtyDistortion();
        LunaCampaignRenderer.addTransientRenderer(d);
        return d;
    }

    @Override
    public boolean isExpired() {
        return false;
    }

    @Override
    public EnumSet<CampaignEngineLayers> getActiveLayers() {
        return LAYERS;
    }

    @Override
    public void advance(float amount) {
        time += amount;
        LocationAPI current = Global.getSector().getCurrentLocation();
        sources.removeIf(fx -> fx.location != current || !fx.hasDistortion());
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        if (layer != CampaignEngineLayers.ABOVE || sources.isEmpty() || !ArtyShaders.on()) return;
        if (ShaderLib.getScreenTexture() == 0) return;

        float vw = viewport.getVisibleWidth(), vh = viewport.getVisibleHeight();
        batch.reset(viewport.getLLX() + vw / 2f, viewport.getLLY() + vh / 2f);
        for (ArtyFx fx : sources) fx.collectDistortion(batch);
        if (batch.isEmpty()) return;

        load();
        if (program == 0) return;

        float sx = (float) Math.sin(time * 71f) * batch.shake * SHAKE_UNITS, sy = (float) Math.cos(time * 83f) * batch.shake * SHAKE_UNITS;

        ShaderLib.beginDraw(program);
        GL20.glUniform1i(uS, 0);
        GL20.glUniform4f(uView, viewport.getLLX(), viewport.getLLY(), vw, vh);
        GL20.glUniform2f(uVis, ShaderLib.getVisibleU(), ShaderLib.getVisibleV());
        GL20.glUniform1f(uT, time);
        GL20.glUniform2f(uShake, sx, sy);
        GL20.glUniform4(uRip, batch.rip);
        GL20.glUniform4(uRipB, batch.ripB);
        GL20.glUniform4(uHaze, batch.haze);
        GL20.glUniform4(uLens, batch.lens);

        GL20.glValidateProgram(program);
        if (GL20.glGetProgrami(program, GL20.GL_VALIDATE_STATUS) == GL11.GL_FALSE) {
            ShaderLib.exitDraw();
            return;
        }

        GL11.glDisable(GL11.GL_BLEND);
        ShaderLib.screenDraw(ShaderLib.getScreenTexture(), GL13.GL_TEXTURE0);
        ShaderLib.exitDraw();
    }

    private void load() {
        if (loaded) return;
        loaded = true;
        program = ShaderLib.loadShader(ArtyShaders.text("indevo_arty_screenVertex"), ArtyShaders.text("indevo_arty_screen"));
        if (program == 0) {
            Global.getLogger(ArtyDistortion.class).warn("IndEvo artillery screen shader did not compile, no distortion");
            return;
        }

        uS = GL20.glGetUniformLocation(program, "uS");
        uView = GL20.glGetUniformLocation(program, "uView");
        uVis = GL20.glGetUniformLocation(program, "uVis");
        uT = GL20.glGetUniformLocation(program, "uT");
        uShake = GL20.glGetUniformLocation(program, "uShake");
        uRip = GL20.glGetUniformLocation(program, "uRip");
        uRipB = GL20.glGetUniformLocation(program, "uRipB");
        uHaze = GL20.glGetUniformLocation(program, "uHaze");
        uLens = GL20.glGetUniformLocation(program, "uLens");
    }
}
