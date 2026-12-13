package indevo.exploration.meteor.renderers;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignEngineLayers;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.combat.ViewportAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import indevo.exploration.meteor.entities.MeteorEntity;
import indevo.exploration.meteor.movement.MeteorMovementModuleAPI;
import indevo.exploration.meteor.rogue.RogueAsteroidSpawner;
import indevo.utils.helper.CircularArc;
import lunalib.lunaUtil.campaign.LunaCampaignRenderer;
import lunalib.lunaUtil.campaign.LunaCampaignRenderingPlugin;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import java.awt.*;
import java.util.*;

public class MeteorTrailRenderer implements LunaCampaignRenderingPlugin {

    // below the rocks (ASTEROIDS), registered before RogueRockDustRenderer so the rogue dust draws on top
    private static final EnumSet<CampaignEngineLayers> LAYERS = EnumSet.of(CampaignEngineLayers.TERRAIN_4);

    public static final float LENGTH_SECONDS = 1.56f;
    public static final float WIDTH_MULT = 1.05f;
    public static final float WIDTH_ADD = 6f;
    public static final float ALPHA = 0.2f;
    public static final float SCROLL_PER_SECOND = 0.22f;
    public static final float MIN_SPEED = 1f;
    public static final int SEGMENTS = 24;
    public static final float SCAN_INTERVAL = 0.5f;

    // per rock rolls, spreads are powers of two around the base value
    public static final float LENGTH_SPREAD = 0.8f;
    public static final float ALPHA_SPREAD = 0.7f;
    public static final float ALPHA_SHIFT = 0.1f;
    public static final float WIDTH_SPREAD = 0.45f;
    public static final float TAIL_SPREAD = 1.1f;
    public static final float SWAY = 1.1f;
    public static final float LEAN = 1.4f;
    public static final float BREATHE = 0.12f;
    public static final float GAP_START = 0.5f;
    public static final float GAP_FULL = 0.72f;
    // share of a trail the gaps take on average, alpha is raised by it so the dust total stays
    public static final float GAP_SHARE = 0.3f;

    private static final float[] U = new float[SEGMENTS + 1];
    private static final float[] SWAY_RAMP = new float[SEGMENTS + 1];

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            U[i] = i / (float) SEGMENTS;
            SWAY_RAMP[i] = (float) Math.pow(U[i], 1.3);
        }
    }

    public static class Trail {
        public final SectorEntityToken rock;
        public final MeteorEntity meteor;
        public final Color color;
        public final float texStart;

        public final float lengthMult;
        public final float alphaMult;
        public final float widthMult;
        public final float breatheSpeed;
        public final float breathePhase;

        public final float[] width = new float[SEGMENTS + 1];
        public final float[] fade = new float[SEGMENTS + 1];
        public final float sway;
        public final float swayWaves;
        public final float swaySpeed;
        public final float lean;

        public final float gapWaves;
        public final float gapDrift;
        public final float gapDepth;
        public final float phase;

        public Trail(SectorEntityToken rock, MeteorEntity meteor) {
            // ids are a hex counter, so the hash codes of one formation sit side by side; the multiply spreads them over the seed
            Random random = new Random(rock.getId().hashCode() * 0x9E3779B97F4A7C15L);
            this.rock = rock;
            this.meteor = meteor;
            this.color = RogueRockDustRenderer.getKind(meteor).trail;
            this.texStart = random.nextFloat();

            this.lengthMult = spread(random, LENGTH_SPREAD, 0f);
            this.widthMult = spread(random, WIDTH_SPREAD, 0f);
            this.breatheSpeed = RogueRockDustRenderer.lerp(0.4f, 1.1f, random.nextFloat());
            this.breathePhase = random.nextFloat() * (float) (Math.PI * 2);

            float head = RogueRockDustRenderer.lerp(0.5f, 0.9f, random.nextFloat());
            float tail = Math.max(0.28f, Math.min(2f, 0.85f * spread(random, TAIL_SPREAD, 0f)));
            float widthPower = RogueRockDustRenderer.lerp(0.5f, 1.6f, random.nextFloat());
            float fadePower = RogueRockDustRenderer.lerp(0.7f, 1.7f, random.nextFloat());
            for (int i = 0; i <= SEGMENTS; i++) {
                width[i] = RogueRockDustRenderer.lerp(head, tail, (float) Math.pow(U[i], widthPower));
                fade[i] = Math.min(1f, U[i] / 0.05f) * (float) Math.pow(1f - U[i], fadePower);
            }
            this.sway = random.nextFloat() * SWAY;
            this.swayWaves = RogueRockDustRenderer.lerp(0.7f, 1.6f, random.nextFloat()) * (float) (Math.PI * 2);
            this.swaySpeed = RogueRockDustRenderer.lerp(0.5f, 1.4f, random.nextFloat());
            this.lean = (random.nextFloat() * 2f - 1f) * LEAN;

            this.gapWaves = RogueRockDustRenderer.lerp(1.3f, 3f, random.nextFloat());
            this.gapDrift = RogueRockDustRenderer.lerp(0.12f, 0.4f, random.nextFloat());
            this.gapDepth = RogueRockDustRenderer.lerp(0.45f, 0.85f, random.nextFloat());
            this.alphaMult = spread(random, ALPHA_SPREAD, ALPHA_SHIFT) / (1f - gapDepth * GAP_SHARE);
            this.phase = random.nextFloat() * 100f;
        }

        private static float spread(Random random, float spread, float shift) {
            return (float) Math.pow(2.0, (random.nextFloat() * 2f - 1f) * spread + shift);
        }
    }

    private final Map<SectorEntityToken, Trail> trails = new LinkedHashMap<>();
    private LocationAPI location;
    private double time = 0.0;
    private float scanTimer = SCAN_INTERVAL;
    private SpriteAPI grainSprite;

    public static void register() {
        if (LunaCampaignRenderer.hasRendererOfClass(MeteorTrailRenderer.class)) return;
        LunaCampaignRenderer.addTransientRenderer(new MeteorTrailRenderer());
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
        if (Global.getSector().isPaused()) return;

        time += amount;
        scanTimer += amount;

        LocationAPI current = Global.getSector().getCurrentLocation();
        // no callback when an entity enters a location, and rocks of a loaded save or another system need a trail too
        if (current != location || scanTimer >= SCAN_INTERVAL) {
            scanTimer = 0f;
            scan(current);
        }
    }

    @Override
    public void render(CampaignEngineLayers layer, ViewportAPI viewport) {
        if (trails.isEmpty() || location != Global.getSector().getCurrentLocation()) return;
        if (grainSprite == null) grainSprite = Global.getSettings().getSprite("fx", "IndEvo_dust_grain");

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        grainSprite.bindTexture();
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);

        for (Trail trail : trails.values()) renderTrail(trail, viewport);

        GL11.glPopAttrib();
    }

    private void scan(LocationAPI current) {
        if (current != location) trails.clear();
        location = current;
        if (current == null) return;

        Set<SectorEntityToken> seen = new HashSet<>();
        for (SectorEntityToken rock : current.getEntitiesWithTag(RogueAsteroidSpawner.TAG_ROGUE_ROCK)) {
            if (!(rock.getCustomPlugin() instanceof MeteorEntity meteor)) continue;
            seen.add(rock);
            if (!trails.containsKey(rock)) trails.put(rock, new Trail(rock, meteor));
        }

        trails.keySet().retainAll(seen);
    }

    // follows the rock's own arc backwards, the strip's cross axis is the arc radius
    private void renderTrail(Trail trail, ViewportAPI viewport) {
        SectorEntityToken rock = trail.rock;
        MeteorMovementModuleAPI movement = trail.meteor.movement;
        if (rock.getOrbit() != null || movement == null) return;

        CircularArc arc = movement.getArc();
        float speed = movement.getVelocity();
        if (arc == null || speed < MIN_SPEED) return;

        float alpha = RogueRockDustRenderer.getAlpha(rock, viewport) * ALPHA * trail.alphaMult;
        float breathe = 1f + BREATHE * (float) Math.sin(time * trail.breatheSpeed + trail.breathePhase);
        float length = speed * LENGTH_SECONDS * trail.lengthMult * breathe;
        float halfWidth = (trail.meteor.size * WIDTH_MULT + WIDTH_ADD) / 2f * trail.widthMult;
        Vector2f loc = rock.getLocation();
        if (alpha <= 0f || !viewport.isNearViewport(loc, length + trail.meteor.size + halfWidth * 4f)) return;

        double cx = arc.center.x;
        double cy = arc.center.y;
        double radius = Math.hypot(loc.x - cx, loc.y - cy);
        if (radius < 1.0) return;

        double startAngle = Math.atan2(loc.y - cy, loc.x - cx);
        double sweep = arc.getAngleTravelDir() * length / radius;
        // texture, sway and gaps all run from the rock to the tail, so nothing seems to flow forward
        float texStart = trail.texStart - (float) (time * SCROLL_PER_SECOND % 1.0);
        float swayStart = trail.phase - (float) (time * trail.swaySpeed % (Math.PI * 2));
        double gapStart = trail.phase - time * trail.gapDrift * trail.gapWaves;
        float r = trail.color.getRed() / 255f;
        float g = trail.color.getGreen() / 255f;
        float b = trail.color.getBlue() / 255f;

        GL11.glBegin(GL11.GL_QUAD_STRIP);
        for (int i = 0; i <= SEGMENTS; i++) {
            float u = U[i];
            double angle = startAngle - sweep * u;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            float w = halfWidth * trail.width[i];
            float side = halfWidth * (trail.sway * SWAY_RAMP[i] * (float) Math.sin(trail.swayWaves * u + swayStart) + trail.lean * u * u);
            float gap = smoothstep(GAP_START, GAP_FULL, noise(u * trail.gapWaves + gapStart));
            double mid = radius + side;

            GL11.glColor4f(r, g, b, alpha * trail.fade[i] * (1f - trail.gapDepth * gap));
            GL11.glTexCoord2f(u + texStart, 0f);
            GL11.glVertex2f((float) (cx + cos * (mid + w)), (float) (cy + sin * (mid + w)));
            GL11.glTexCoord2f(u + texStart, 1f);
            GL11.glVertex2f((float) (cx + cos * (mid - w)), (float) (cy + sin * (mid - w)));
        }
        GL11.glEnd();
    }

    private static float smoothstep(float from, float to, float value) {
        float t = Math.max(0f, Math.min(1f, (value - from) / (to - from)));
        return t * t * (3f - 2f * t);
    }

    // value noise in 0..1, one value per whole number
    private static float noise(double x) {
        double floor = Math.floor(x);
        int cell = (int) floor;
        float t = (float) (x - floor);
        float from = hash(cell);
        return from + (hash(cell + 1) - from) * t * t * (3f - 2f * t);
    }

    private static float hash(int n) {
        n = (n << 13) ^ n;
        return ((n * (n * n * 15731 + 789221) + 1376312589) & 0x7fffffff) / 2147483648f;
    }
}
