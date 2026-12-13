package indevo.industries.petshop.renderers;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.graphics.SpriteAPI;
import indevo.ambience.shuttletraffic.ShuttleTrail;
import indevo.industries.petshop.memory.Pet;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.util.Random;

// one Astral Squid beside its fleet, position in su, facing in degrees, phase of the jet pulse 0 to 1
public class WakeRider {

    public enum State {OUT, SWIM, HOME, GONE}

    // su from mantle tip to arm tips while the view mult is at most WakeRiderRenderer.HOLD_SIZE_ZOOM
    static final float SIZE = 4.6f;
    // body units, mantle tip to arm tips
    private static final float BODY_UNITS = 5.1f;
    // su from the fleet centre over which it fades in and out
    static final float FADE_LEN = 30f;
    private static final float OUT_SPEED = 40f;
    static final float DART_MIN = 8f;
    static final float DART_MAX = 14f;
    static final float DART_OUT_MIN = 18f;
    static final float DART_OUT_MAX = 34f;
    static final float DART_TIME = 2.2f;
    // share of a pulse the mantle contracts
    static final float JET = 0.28f;
    // trail from the arm tips, body units behind the centre
    private static final float REAR = 2.7f;
    private static final float TRAIL_SECONDS = 0.45f;
    // su at the squid, never under MIN_TRAIL_PX screen pixels
    private static final float TRAIL_WIDTH = 0.9f;
    private static final float MIN_TRAIL_PX = 1.2f;
    private static final float HALO = 3.4f;
    private static final float HALO_ALPHA = 0.3f;
    private static final float ARM_ALPHA = 0.7f;

    private static final Color TRAIL = new Color(150, 80, 255, 230);
    private static final Color HALO_COLOR = new Color(150, 90, 255);
    private static final float[] TIP = {214, 170, 255};
    private static final float[] HEAD = {150, 96, 245};
    private static final float[] FIN = {236, 206, 255};
    private static final float[] ARM = {170, 116, 255};
    private static final float[] PEARL = {250, 214, 236};

    // arm base y, length, 2 is the long pair
    private static final float[][] ARM_BASES = {{0.3f, 1.7f, 0f}, {0.12f, 1.9f, 1f}, {0.04f, 2.5f, 2f}};
    private static final int ARM_POINTS = 6;
    private static final int HEAD_SEGMENTS = 12;

    // body scratch in local units, x forward with the mantle tip leading, y left; only the render thread draws
    private static final float[][] MANTLE = new float[6][2];
    private static final float[][] FINS = new float[3][2];
    private static final float[][][] ARMS = new float[6][ARM_POINTS][2];
    private static final float[] TIP_NOW = new float[3];

    final Pet pet;
    final int index;
    final Random random;
    final ShuttleTrail trail = new ShuttleTrail(TRAIL_SECONDS);

    State state;
    float x;
    float y;
    float vx;
    float vy;
    float facing;
    float phase;
    float alpha;
    // speed against its slot, su/s
    float rel;
    // drawn position, the jet surge added along the facing
    float drawX;
    float drawY;
    // -1 right flank, 1 left flank, 0 in the wake
    int side;
    float dartWait;
    float dart;
    float dartOut;

    WakeRider(Pet pet, int index, CampaignFleetAPI fleet, Random random) {
        this.pet = pet;
        this.index = index;
        this.random = random;
        emerge(fleet);
    }

    // out of the fleet centre on a random bearing, invisible until FADE_LEN out
    void emerge(CampaignFleetAPI fleet) {
        float a = random.nextFloat() * (float) Math.PI * 2f;
        x = fleet.getLocation().x;
        y = fleet.getLocation().y;
        vx = fleet.getVelocity().x + (float) Math.cos(a) * OUT_SPEED;
        vy = fleet.getVelocity().y + (float) Math.sin(a) * OUT_SPEED;
        facing = (float) Math.toDegrees(a);
        phase = random.nextFloat();
        state = State.OUT;
        side = 0;
        dartWait = DART_MIN + random.nextFloat() * (DART_MAX - DART_MIN);
        dart = 0f;
        dartOut = 0f;
        alpha = 0f;
        rel = 0f;
        drawX = x;
        drawY = y;
        trail.clear();
    }

    void goHome() {
        if (state != State.GONE) state = State.HOME;
    }

    void comeBack() {
        if (state == State.HOME) state = State.OUT;
    }

    boolean isSwimming() {
        return state == State.OUT || state == State.SWIM;
    }

    static float unit(float sizeMult) {
        return SIZE * sizeMult / BODY_UNITS;
    }

    float rearX(float sizeMult) {
        return drawX - (float) Math.cos(Math.toRadians(facing)) * REAR * unit(sizeMult);
    }

    float rearY(float sizeMult) {
        return drawY - (float) Math.sin(Math.toRadians(facing)) * REAR * unit(sizeMult);
    }

    // a wide faint pass under a narrow bright one, like the mockup strokes
    void renderTrail(float alphaMult, float sizeMult, float zoom) {
        float a = alpha * alphaMult;
        if (a <= 0.01f) return;

        float width = Math.max(TRAIL_WIDTH * sizeMult, MIN_TRAIL_PX * zoom);
        float rx = rearX(sizeMult);
        float ry = rearY(sizeMult);
        trail.render(rx, ry, width * 2f, TRAIL, true, a * 0.45f, true);
        trail.render(rx, ry, width * 0.9f, TRAIL, true, a, true);
    }

    // look B: additive violet body, a halo that flares on every jet
    void render(float alphaMult, float sizeMult, float zoom, SpriteAPI glow) {
        float a = alpha * alphaMult;
        if (a <= 0.01f) return;

        float c = shape(phase);
        float scale = (state == State.SWIM ? 1f : 0.7f + 0.3f * alpha) * unit(sizeMult);
        float rad = (float) Math.toRadians(facing);
        float ca = (float) Math.cos(rad);
        float sa = (float) Math.sin(rad);

        float halo = HALO * scale * (1f + 0.25f * c);
        glow.setSize(halo * 2f, halo * 2f);
        glow.setAngle(0f);
        glow.setColor(HALO_COLOR);
        glow.setAdditiveBlend();
        glow.setAlphaMult((HALO_ALPHA + 0.2f * c) * a);
        glow.renderAtCenter(drawX, drawY);

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_LINE_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);

        // arms thinner than a pixel draw as one pixel with the alpha cut to match
        for (int i = 0; i < ARMS.length; i++) {
            boolean longArm = i >= 4;
            float px = (longArm ? 0.16f : 0.24f) * scale / zoom;
            color(ARM, (longArm ? 0.6f : 0.85f) * ARM_ALPHA * a * Math.min(1f, px));
            GL11.glLineWidth(Math.max(1f, px));
            GL11.glBegin(GL11.GL_LINE_STRIP);
            for (float[] p : ARMS[i]) vertex(p[0], p[1], scale, ca, sa);
            GL11.glEnd();
        }

        color(FIN, 0.9f * a);
        GL11.glBegin(GL11.GL_TRIANGLES);
        for (int side = -1; side <= 1; side += 2) {
            for (float[] p : FINS) vertex(p[0], p[1] * side, scale, ca, sa);
        }
        GL11.glEnd();

        // mantle as a fan, tip colour to head colour along its length, the tip pales on the jet
        for (int i = 0; i < 3; i++) TIP_NOW[i] = TIP[i] + (PEARL[i] - TIP[i]) * c * 0.3f;
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);
        mantleVertex(0.8f, 0f, a, scale, ca, sa);
        for (float[] p : MANTLE) mantleVertex(p[0], p[1], a, scale, ca, sa);
        for (int i = MANTLE.length - 1; i >= 0; i--) mantleVertex(MANTLE[i][0], -MANTLE[i][1], a, scale, ca, sa);
        GL11.glEnd();

        color(HEAD, a);
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);
        vertex(-0.8f, 0f, scale, ca, sa);
        for (int i = 0; i <= HEAD_SEGMENTS; i++) {
            double t = Math.PI * 2 * i / HEAD_SEGMENTS;
            vertex(-0.8f + 0.36f * (float) Math.cos(t), 0.4f * (float) Math.sin(t), scale, ca, sa);
        }
        GL11.glEnd();

        GL11.glPopAttrib();
    }

    // fills MANTLE, FINS and ARMS for the phase, returns the contraction 0 to 1
    private static float shape(float ph) {
        float c = ph < JET ? (float) Math.sin(Math.PI * ph / JET) : 0f;
        float w = 1f - 0.22f * c;
        float l = 1f + 0.08f * c;
        float v = ph < JET ? 0f : (ph - JET) / (1f - JET);
        float spread = ph < JET ? 0.3f : 0.3f + 0.7f * (float) Math.pow(Math.sin(Math.PI * v), 0.8);
        float fin = 0.55f + 0.45f * (float) Math.sin(4 * Math.PI * ph) * (1f - c);

        set(MANTLE[0], 2.25f * l, 0f);
        set(MANTLE[1], 1.7f * l, 0.5f * w);
        set(MANTLE[2], 0.95f * l, 0.74f * w);
        set(MANTLE[3], 0.2f * l, 0.7f * w);
        set(MANTLE[4], -0.45f, 0.48f * w);
        set(MANTLE[5], -0.62f, 0.36f * w);
        set(FINS[0], 1.95f * l, 0.16f * w);
        set(FINS[1], 1.3f * l, 0.62f * w + 0.55f * fin);
        set(FINS[2], 0.98f * l, 0.56f * w);

        int arm = 0;
        for (float[] base : ARM_BASES) {
            for (int sg = 1; sg >= -1; sg -= 2) {
                for (int q = 0; q < ARM_POINTS; q++) {
                    float t = q / (float) (ARM_POINTS - 1);
                    float wave = (float) Math.sin(2 * Math.PI * (ph - t * 0.8f) + base[2] + (sg > 0 ? 0f : 1.3f));
                    set(ARMS[arm][q], -0.95f - base[1] * t, sg * (base[0] + spread * 0.42f * t * (base[1] / 1.8f)) + 0.16f * wave * t);
                }
                arm++;
            }
        }
        return c;
    }

    private void mantleVertex(float lx, float ly, float a, float scale, float ca, float sa) {
        float t = Math.max(0f, Math.min(1f, (2.25f - lx) / 3.15f));
        GL11.glColor4f((TIP_NOW[0] + (HEAD[0] - TIP_NOW[0]) * t) / 255f, (TIP_NOW[1] + (HEAD[1] - TIP_NOW[1]) * t) / 255f,
                (TIP_NOW[2] + (HEAD[2] - TIP_NOW[2]) * t) / 255f, a);
        vertex(lx, ly, scale, ca, sa);
    }

    private void vertex(float lx, float ly, float scale, float ca, float sa) {
        GL11.glVertex2f(drawX + (lx * ca - ly * sa) * scale, drawY + (lx * sa + ly * ca) * scale);
    }

    private static void color(float[] rgb, float a) {
        GL11.glColor4f(rgb[0] / 255f, rgb[1] / 255f, rgb[2] / 255f, a);
    }

    private static void set(float[] p, float x, float y) {
        p[0] = x;
        p[1] = y;
    }
}
