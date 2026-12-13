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
    public static final float LENGTH_VARIANCE = 0.15f;
    public static final float WIDTH_MULT = 1.05f;
    public static final float WIDTH_ADD = 6f;
    public static final float HEAD_WIDTH = 0.7f;
    public static final float ALPHA = 0.2f;
    public static final float SCROLL_PER_SECOND = 0.22f;
    public static final float MIN_SPEED = 1f;
    public static final int SEGMENTS = 16;
    public static final float SCAN_INTERVAL = 0.5f;

    private static final float[] WIDTH = new float[SEGMENTS + 1];
    private static final float[] FADE = new float[SEGMENTS + 1];

    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            float u = i / (float) SEGMENTS;
            WIDTH[i] = RogueRockDustRenderer.lerp(HEAD_WIDTH, 1f, (float) Math.pow(u, 0.7));
            FADE[i] = Math.min(1f, u / 0.05f) * (float) Math.pow(1f - u, 1.15);
        }
    }

    public static class Trail {
        public final SectorEntityToken rock;
        public final MeteorEntity meteor;
        public final Color color;
        public final float lengthMult;
        public final float phase;

        public Trail(SectorEntityToken rock, MeteorEntity meteor) {
            Random random = new Random(rock.getId().hashCode());
            this.rock = rock;
            this.meteor = meteor;
            this.color = RogueRockDustRenderer.getKind(meteor).trail;
            this.lengthMult = 1f + (random.nextFloat() * 2f - 1f) * LENGTH_VARIANCE;
            this.phase = random.nextFloat();
        }
    }

    private final Map<SectorEntityToken, Trail> trails = new LinkedHashMap<>();
    private LocationAPI location;
    private float scroll = 0f;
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

        scroll = (scroll + amount * SCROLL_PER_SECOND) % 1f;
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

        float alpha = RogueRockDustRenderer.getAlpha(rock, viewport) * ALPHA;
        float length = speed * LENGTH_SECONDS * trail.lengthMult;
        Vector2f loc = rock.getLocation();
        if (alpha <= 0f || !viewport.isNearViewport(loc, length + trail.meteor.size)) return;

        double cx = arc.center.x;
        double cy = arc.center.y;
        double radius = Math.hypot(loc.x - cx, loc.y - cy);
        if (radius < 1.0) return;

        double startAngle = Math.atan2(loc.y - cy, loc.x - cx);
        double sweep = arc.getAngleTravelDir() * length / radius;
        float halfWidth = (trail.meteor.size * WIDTH_MULT + WIDTH_ADD) / 2f;
        float phase = trail.phase + scroll;
        float r = trail.color.getRed() / 255f;
        float g = trail.color.getGreen() / 255f;
        float b = trail.color.getBlue() / 255f;

        GL11.glBegin(GL11.GL_QUAD_STRIP);
        for (int i = 0; i <= SEGMENTS; i++) {
            float u = i / (float) SEGMENTS;
            double angle = startAngle - sweep * u;
            double cos = Math.cos(angle);
            double sin = Math.sin(angle);
            float w = halfWidth * WIDTH[i];

            GL11.glColor4f(r, g, b, alpha * FADE[i]);
            GL11.glTexCoord2f(u - phase, 0f);
            GL11.glVertex2f((float) (cx + cos * (radius + w)), (float) (cy + sin * (radius + w)));
            GL11.glTexCoord2f(u - phase, 1f);
            GL11.glVertex2f((float) (cx + cos * (radius - w)), (float) (cy + sin * (radius - w)));
        }
        GL11.glEnd();
    }
}
