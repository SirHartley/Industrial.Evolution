package indevo.industries.artillery.renderers;

import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.graphics.SpriteAPI;
import indevo.config.Setting;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.projectiles.SingularityField;
import indevo.industries.artillery.vfx.ArtyDraw;
import org.lwjgl.opengl.GL11;
import org.lwjgl.util.vector.Vector2f;

import java.awt.*;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

public class StationFireEffect {

    private enum Profile {
        MORTAR(new Color(255, 150, 70), new Color(122, 110, 100), 1f, 0.5f, Setting.ARTILLERY_MORTAR_PROJECTILES_PER_SHOT, null, 0f),
        RAILGUN(new Color(150, 215, 255), new Color(170, 200, 222), 1f, 0.8f, Setting.ARTILLERY_RAILGUN_PROJECTILES_PER_SHOT, null, 0f),
        MISSILE(new Color(255, 200, 95), new Color(158, 158, 164), 0.6f, 0.3f, Setting.ARTILLERY_MISSILE_PROJECTILES_PER_SHOT, null, 0f),
        // concussive and napalm borrow a look, one report per volley
        CONCUSSIVE(new Color(190, 215, 255), new Color(158, 158, 164), 0.6f, 0.3f, null, MISSILE, 0f),
        NAPALM(new Color(255, 140, 50), new Color(110, 96, 88), 1f, 0.5f, null, MORTAR, 0f),
        // wind-up from the first lock, the shot is the projector beam, the vent waits for the hole to open
        SINGULARITY(new Color(200, 120, 255), new Color(170, 150, 210), 1f, SingularityField.BEAM - SingularityField.LOCK_1, null, null, SingularityField.OPEN - SingularityField.BEAM);

        final Color hot;
        final Color smoke;
        final float maxHeat;
        final float windup;
        final Setting shots;
        final Profile look;
        final float beam;

        Profile(Color hot, Color smoke, float maxHeat, float windup, Setting shots, Profile look, float beam) {
            this.hot = hot;
            this.smoke = smoke;
            this.maxHeat = maxHeat;
            this.windup = windup;
            this.shots = shots;
            this.look = look;
            this.beam = beam;
        }

        Profile style() {
            return look == null ? this : look;
        }

        int shots() {
            return shots == null ? 1 : Math.max(1, shots.intValue());
        }

        static Profile of(String type) {
            if (ArtilleryStationEntityPlugin.TYPE_RAILGUN.equals(type)) return RAILGUN;
            if (ArtilleryStationEntityPlugin.TYPE_MISSILE.equals(type)) return MISSILE;
            if (ArtilleryStationEntityPlugin.TYPE_CONCUSSIVE.equals(type)) return CONCUSSIVE;
            if (ArtilleryStationEntityPlugin.TYPE_NAPALM.equals(type)) return NAPALM;
            if (ArtilleryStationEntityPlugin.TYPE_SINGULARITY.equals(type)) return SINGULARITY;
            return MORTAR;
        }
    }

    public static final float MUZZLE_DIST = 23f;
    public static final float TUBE_DIST = 16f;
    public static final float REAR_PORT_DIST = 21f;
    public static final float SIDE_PORT_DIST = 20f;
    public static final float SIDE_PORT_ANGLE = 116f;
    public static final float NOZZLE_DIST = 22f;
    public static final float NOZZLE_OFFSET = 6f;
    public static final float NOZZLE_SPLAY = 6f;
    public static final float RIM_RADIUS = 25f;
    public static final float HEAT_GLOW_SIZE = 110f;
    public static final float MAX_HEAT_ALPHA = 0.6f;
    public static final float MAX_RIM_ALPHA = 0.5f;
    public static final float GLOW_CORE_FRACTION = 0.45f;

    public static final float FLASH_SECONDS = 0.13f;
    public static final float STAR_LENGTH = 98f;
    public static final float STAR_WIDTH = 5.5f;
    public static final float STAR_CORE_LENGTH = 58f;
    public static final float STAR_CORE_WIDTH = 2.2f;
    public static final float STAR_SIDE_ANGLE = 54f;
    public static final float STAR_SIDE_LENGTH = 38f;
    public static final float STAR_SIDE_WIDTH = 3.2f;
    public static final float STAR_CROSS_LENGTH = 17f;
    public static final float STAR_CROSS_WIDTH = 1.1f;
    public static final float STAR_LIGHT_SIZE = 144f;
    public static final float LANCE_LENGTH = 55f;
    public static final float LANCE_WIDTH = 1.6f;
    public static final float LANCE_ALPHA = 0.5f;
    public static final int SPARK_COUNT = 16;
    public static final float SPARK_SPREAD = 46f;
    public static final float SPARK_MIN_SPEED = 140f;
    public static final float SPARK_MAX_SPEED = 380f;
    public static final float SPARK_MIN_LIFE = 0.2f;
    public static final float SPARK_MAX_LIFE = 0.45f;
    public static final float SPARK_LENGTH_SECONDS = 0.036f;
    public static final float SPARK_WIDTH = 1.7f;
    public static final float SPARK_CORE_ALPHA = 0.6f;
    public static final float HOT_FRACTION = 0.18f;
    public static final float CHARGE_FADE_PER_SECOND = 6f;
    public static final float PENDING_SECONDS = 0.3f;

    public static final float VENT_DELAY = 0.45f;
    public static final float COOL_FRACTION_OF_RELOAD = 0.6f;
    public static final float MIN_COOL_SECONDS = 4f;
    public static final int PULSES = 5;
    public static final float PULSE_SPAN = 0.85f;
    public static final float PULSE_DROP_SECONDS = 0.3f;
    public static final float PULSE_GLOW_SECONDS = 0.25f;
    public static final float SLOW_COOL_SHARE = 0.35f;
    public static final float JET_SECONDS = 2f;
    public static final float JET_COOL_SHARE = 0.75f;
    public static final float JETS_PER_SECOND = 150f;
    public static final float RING_PER_SECOND = 46f;
    public static final float RING_TAIL_SECONDS = 0.4f;
    public static final float RING_SWIRL = 46f;
    public static final float MAX_EMITS_PER_FRAME = 20f;

    public static final int HOLE_STRANDS = 6;
    public static final int HOLE_STRAND_POINTS = 31;
    public static final int HOLE_VENT_POINTS = 27;
    public static final float HOLE_STRAND_REPEAT = 140f;
    public static final float HOLE_HEAT_ALPHA = 0.5f;
    public static final float HOLE_RIM_ALPHA = 0.14f;
    public static final float HOLE_RIM_WIDTH = 3f;

    private static final Color STEAM = new Color(215, 226, 236);
    private static final Color JET = new Color(190, 220, 240);
    private static final Color HEAT = new Color(255, 120, 40);
    private static final Color RIM = new Color(255, 150, 60);
    private static final Color PORT_GLOW = new Color(255, 190, 120);
    private static final Color FLASH_CORE = new Color(255, 245, 225);
    private static final Color LANCE = new Color(235, 248, 255);
    private static final int RIM_SEGMENTS = 40;
    private static final float[] HOLE_BEAM = {200, 120, 255}, HOLE_VENT = {150, 110, 255};
    private static final Color HOLE_HOT = new Color(245, 215, 255);
    private static final Color HOLE_GLOW = new Color(235, 190, 255);
    private static final Color HOLE_RING = new Color(230, 150, 255);

    private final SectorEntityToken station;
    private final Profile profile;
    private final Random random = new Random();
    private final List<Particle> particles = new ArrayList<>();
    private final List<Flash> flashes = new ArrayList<>();

    private float direction;
    private float charge;
    private float chargeAngle;
    private float pending;

    private float heat;
    private float sinceShot;
    private boolean venting;
    private float ventTime;
    private int pulses;
    private float sincePulse = 10f;
    private float flow;
    private float emit;

    private float time;
    private boolean beaming;
    private Strand[] drawIn;
    private Strand[] ventStrands = new Strand[0];
    private final float[] xs = new float[HOLE_STRAND_POINTS], ys = new float[HOLE_STRAND_POINTS], ws = new float[HOLE_STRAND_POINTS], as = new float[HOLE_STRAND_POINTS];

    private static class Particle {
        float x, y, vx, vy;
        float age, life;
        float startSize, endSize;
        float alpha, drag, hot;
        float angle, spin;
        int cellX, cellY;
        boolean spark;
        Color color;
    }

    private static class Flash {
        float x, y, angle, age;
    }

    private static class Strand {
        float angle, reach, curl, phase, lag;
        int port, side;
    }

    public StationFireEffect(SectorEntityToken station, String type) {
        this.station = station;
        this.profile = Profile.of(type);
        this.drawIn = strands(false);
    }

    public SectorEntityToken getStation() {
        return station;
    }

    public boolean isIdle() {
        return particles.isEmpty() && flashes.isEmpty() && heat <= 0f && charge <= 0f && pending <= 0f;
    }

    public void incoming(float angle, float secondsToShot) {
        pending = PENDING_SECONDS;
        if (secondsToShot > profile.windup) return;

        float level = 1f - Math.max(0f, secondsToShot) / profile.windup;
        if (level < charge) return;

        charge = level;
        chargeAngle = angle;
    }

    public void shot(float angle) {
        heat = Math.min(profile.maxHeat, getHeat() + profile.maxHeat / profile.shots());
        venting = false;
        sinceShot = 0f;
        flow = 0f;
        charge = 0f;
        direction = angle;
        beaming = profile.beam > 0f;
        if (beaming) return;

        Flash flash = new Flash();
        Vector2f at = port(angle, profile.style() == Profile.MISSILE ? TUBE_DIST : MUZZLE_DIST);
        flash.x = at.x;
        flash.y = at.y;
        flash.angle = angle;
        flashes.add(flash);

        Vector2f rear = port(angle + 180f, REAR_PORT_DIST);

        switch (profile.style()) {
            case MORTAR:
                burst(7, rear, angle + 180f, 29f, 50f, 175f, 1.6f, 3f, 5f, 20f, profile.smoke, 0.5f, 2.2f, 0.9f);
                for (int side = -1; side <= 1; side += 2) {
                    float out = angle + side * SIDE_PORT_ANGLE;
                    burst(2, port(angle + side * 90f, SIDE_PORT_DIST), out, 17f, 30f, 95f, 1f, 2f, 3f, 12f, profile.smoke, 0.4f, 2.4f, 0.5f);
                }
                break;
            case RAILGUN:
                burst(7, rear, angle + 180f, 17f, 90f, 230f, 1f, 2.1f, 3f, 15f, profile.smoke, 0.38f, 2.6f, 0.6f);
                for (int side = -1; side <= 1; side += 2) {
                    float out = angle + side * (SIDE_PORT_ANGLE - 9f);
                    burst(4, port(angle + side * 90f, SIDE_PORT_DIST), out, 11f, 80f, 170f, 0.5f, 1f, 2f, 10f, profile.smoke, 0.3f, 3f, 0.5f);
                }
                sparks(SPARK_COUNT, at, angle, SPARK_SPREAD);
                break;
            case MISSILE:
                burst(8, port(angle, TUBE_DIST - 6f), angle + 180f, 26f, 40f, 125f, 1.2f, 2.4f, 4f, 16f, profile.smoke, 0.45f, 2.4f, 0.8f);
                burst(6, at, angle, 7f, 60f, 210f, 1.3f, 2.3f, 3f, 11f, profile.smoke, 0.38f, 4f, 0.7f);
                break;
        }
    }

    public void advance(float amount) {
        time += amount;
        charge = Math.max(0f, charge - amount * CHARGE_FADE_PER_SECOND);
        pending = Math.max(0f, pending - amount);
        sincePulse += amount;

        advanceVent(amount);

        Iterator<Flash> flashIterator = flashes.iterator();
        while (flashIterator.hasNext()) {
            Flash flash = flashIterator.next();
            flash.age += amount;
            if (flash.age >= FLASH_SECONDS) flashIterator.remove();
        }

        Iterator<Particle> iterator = particles.iterator();
        while (iterator.hasNext()) {
            Particle p = iterator.next();
            p.age += amount;
            if (p.age < 0f) continue;
            if (p.age >= p.life) {
                iterator.remove();
                continue;
            }

            float keep = (float) Math.exp(-p.drag * amount);
            p.vx *= keep;
            p.vy *= keep;
            p.x += p.vx * amount;
            p.y += p.vy * amount;
            p.angle += p.spin * amount;
        }
    }

    // the vent starts once the last shot of the volley is out, a new shot stops it
    private void advanceVent(float amount) {
        if (heat <= 0f) return;

        sinceShot += amount;
        if (beaming && sinceShot >= profile.beam) beaming = false;

        if (!venting) {
            if (sinceShot < profile.beam + VENT_DELAY || pending > 0f) return;
            venting = true;
            ventTime = 0f;
            pulses = 0;
            emit = 0f;
            if (profile.style() == Profile.SINGULARITY) {
                ventStrands = strands(true);
                drawIn = strands(false);
            }
        } else ventTime += amount;

        float cool = getCoolSeconds();
        if (ventTime >= cool) {
            heat = 0f;
            venting = false;
            flow = 0f;
            return;
        }

        float rate = 0f;
        switch (profile.style()) {
            case MORTAR:
                while (pulses < PULSES && ventTime >= pulses * getPulseGap(cool)) {
                    pulse();
                    pulses++;
                }
                break;
            case RAILGUN:
                float jet = ventTime / JET_SECONDS;
                flow = jet < 1f ? 1f - jet * jet : 0f;
                rate = JETS_PER_SECOND;
                break;
            case MISSILE:
                float ring = ventTime / (cool - RING_TAIL_SECONDS);
                flow = ring < 1f ? 1f - 0.6f * ring : 0f;
                rate = RING_PER_SECOND;
                break;
        }

        if (flow <= 0f) return;

        emit = Math.min(MAX_EMITS_PER_FRAME, emit + rate * flow * amount);
        while (emit >= 1f) {
            emit--;
            if (profile.style() == Profile.RAILGUN) jets();
            else ring();
        }
    }

    private void pulse() {
        sincePulse = 0f;
        burst(6, port(direction + 180f, REAR_PORT_DIST), direction + 180f, 14f, 50f, 115f, 0.5f, 0.9f, 2f, 10f, STEAM, 0.4f, 3f, 0f);
        for (int side = -1; side <= 1; side += 2) {
            burst(6, port(direction + side * 90f, SIDE_PORT_DIST), direction + side * SIDE_PORT_ANGLE, 14f, 50f, 115f, 0.5f, 0.9f, 2f, 10f, STEAM, 0.4f, 3f, 0f);
        }
    }

    private void jets() {
        for (int side = -1; side <= 1; side += 2) {
            burst(1, nozzle(side), direction + 180f - side * NOZZLE_SPLAY, 2f, 190f, 250f, 0.32f, 0.5f, 2.4f, 6.5f, JET, 0.42f, 1f, 0.6f);
        }
    }

    private void ring() {
        float angle = random.nextFloat() * 360f;
        burst(1, port(angle, MUZZLE_DIST), angle + RING_SWIRL, 9f, 7f, 17f, 1.8f, 2.8f, 3.5f, 11f, STEAM, 0.34f, 0.5f, 0f);
    }

    private float getHeat() {
        if (!venting) return beaming ? heat * Math.min(1f, sinceShot / profile.beam) : heat;

        float cool = getCoolSeconds();
        float share = ventTime / cool;
        float left = 1f - share;

        if (profile.style() == Profile.MORTAR) {
            left = 1f - SLOW_COOL_SHARE * share;
            float drop = (1f - SLOW_COOL_SHARE) / PULSES;
            for (int i = 0; i < PULSES; i++) {
                float since = ventTime - i * getPulseGap(cool);
                if (since > 0f) left -= drop * Math.min(1f, since / PULSE_DROP_SECONDS);
            }
        } else if (profile.style() == Profile.RAILGUN) {
            left = 1f - (1f - JET_COOL_SHARE) * share - JET_COOL_SHARE * Math.min(1f, ventTime / JET_SECONDS);
        }

        return heat * Math.max(0f, left);
    }

    private float getCoolSeconds() {
        return Math.max(MIN_COOL_SECONDS, Setting.ARTILLERY_MIN_COOLDOWN.value() * COOL_FRACTION_OF_RELOAD);
    }

    private float getPulseGap(float cool) {
        return cool * PULSE_SPAN / PULSES;
    }

    private Vector2f port(float angle, float dist) {
        double rad = Math.toRadians(angle);
        Vector2f loc = station.getLocation();
        return new Vector2f(loc.x + (float) Math.cos(rad) * dist, loc.y + (float) Math.sin(rad) * dist);
    }

    private Vector2f nozzle(int side) {
        Vector2f rear = port(direction + 180f, NOZZLE_DIST);
        double rad = Math.toRadians(direction + side * 90f);
        rear.x += (float) Math.cos(rad) * NOZZLE_OFFSET;
        rear.y += (float) Math.sin(rad) * NOZZLE_OFFSET;
        return rear;
    }

    private void burst(int count, Vector2f at, float angle, float spread, float minSpeed, float maxSpeed, float minLife, float maxLife,
                       float startSize, float endSize, Color color, float alpha, float drag, float hot) {
        for (int i = 0; i < count; i++) {
            double rad = Math.toRadians(angle + (random.nextFloat() * 2f - 1f) * spread);
            float speed = minSpeed + random.nextFloat() * (maxSpeed - minSpeed);

            Particle p = new Particle();
            p.x = at.x + (random.nextFloat() - 0.5f) * 4f;
            p.y = at.y + (random.nextFloat() - 0.5f) * 4f;
            p.vx = (float) Math.cos(rad) * speed;
            p.vy = (float) Math.sin(rad) * speed;
            p.age = -random.nextFloat() * 0.12f;
            p.life = minLife + random.nextFloat() * (maxLife - minLife);
            p.startSize = startSize;
            p.endSize = endSize * (0.75f + random.nextFloat() * 0.5f);
            p.color = color;
            p.alpha = alpha;
            p.drag = drag;
            p.hot = hot;
            p.angle = random.nextFloat() * 360f;
            p.spin = (random.nextFloat() - 0.5f) * 40f;
            p.cellX = random.nextInt(4);
            p.cellY = random.nextInt(4);
            particles.add(p);
        }
    }

    private void sparks(int count, Vector2f at, float angle, float spread) {
        for (int i = 0; i < count; i++) {
            double rad = Math.toRadians(angle + (random.nextFloat() * 2f - 1f) * spread);
            float speed = SPARK_MIN_SPEED + random.nextFloat() * (SPARK_MAX_SPEED - SPARK_MIN_SPEED);

            Particle p = new Particle();
            p.x = at.x;
            p.y = at.y;
            p.vx = (float) Math.cos(rad) * speed;
            p.vy = (float) Math.sin(rad) * speed;
            p.life = SPARK_MIN_LIFE + random.nextFloat() * (SPARK_MAX_LIFE - SPARK_MIN_LIFE);
            p.drag = 2.5f;
            p.spark = true;
            particles.add(p);
        }
    }

    public void render(float alphaMult, SpriteAPI smoke, SpriteAPI glow, SpriteAPI line) {
        boolean hole = profile.style() == Profile.SINGULARITY;
        if (hole) renderPinpoint(alphaMult);
        renderSmoke(alphaMult, smoke);

        glow.setAdditiveBlend();
        line.setAdditiveBlend();

        renderHotParticles(alphaMult, glow, line);

        Vector2f loc = station.getLocation();
        float current = getHeat();

        if (hole) {
            renderDrawIn(alphaMult, glow);
            if (current > 0f) {
                float f = venting ? 1f : 0.75f + 0.25f * SingularityField.flicker(time);
                glow(glow, loc.x, loc.y, HEAT_GLOW_SIZE, profile.hot, alphaMult * HOLE_HEAT_ALPHA * current * f);
                renderCircle(loc.x, loc.y, RIM_RADIUS, HOLE_RIM_WIDTH, HOLE_RING, alphaMult * HOLE_RIM_ALPHA * current * f);
            }
            return;
        }

        if (charge > 0f) {
            Vector2f at = port(chargeAngle, profile.style() == Profile.MISSILE ? TUBE_DIST : MUZZLE_DIST);
            float size = (4f + 9f * charge) * 3f;
            glow(glow, at.x, at.y, size, profile.hot, alphaMult * (0.35f + 0.5f * charge));
        }

        if (current > 0f) {
            glow(glow, loc.x, loc.y, HEAT_GLOW_SIZE, HEAT, alphaMult * MAX_HEAT_ALPHA * current);
            renderRim(loc, alphaMult * MAX_RIM_ALPHA * current);
        }

        if (profile.style() == Profile.MORTAR && sincePulse < PULSE_GLOW_SECONDS && current > 0f) {
            float fade = alphaMult * 0.7f * (1f - sincePulse / PULSE_GLOW_SECONDS);
            Vector2f rear = port(direction + 180f, REAR_PORT_DIST);
            glow(glow, rear.x, rear.y, 18f, PORT_GLOW, fade);
            for (int side = -1; side <= 1; side += 2) {
                Vector2f at = port(direction + side * 90f, SIDE_PORT_DIST);
                glow(glow, at.x, at.y, 18f, PORT_GLOW, fade);
            }
        }

        if (profile.style() == Profile.RAILGUN && flow > 0f) {
            for (int side = -1; side <= 1; side += 2) {
                Vector2f at = nozzle(side);
                glow(glow, at.x, at.y, 15f, profile.hot, alphaMult * 0.7f * flow);
            }
        }

        for (Flash flash : flashes) renderFlash(flash, alphaMult, glow, line);
    }

    private void renderSmoke(float alphaMult, SpriteAPI smoke) {
        smoke.setNormalBlend();
        smoke.setTexWidth(0.25f);
        smoke.setTexHeight(0.25f);

        for (Particle p : particles) {
            if (p.spark || p.age < 0f) continue;

            float done = p.age / p.life;
            float eased = 1f - (1f - done) * (1f - done);
            float size = 2f * (p.startSize + (p.endSize - p.startSize) * eased);
            float alpha = p.alpha * Math.min(1f, done * 9f) * (float) Math.pow(1f - done, 1.4f);

            smoke.setTexX(p.cellX * 0.25f);
            smoke.setTexY(p.cellY * 0.25f);
            smoke.setAngle(p.angle);
            smoke.setSize(size, size);
            smoke.setColor(p.color);
            smoke.setAlphaMult(alphaMult * alpha);
            smoke.renderAtCenter(p.x, p.y);
        }
    }

    private void renderHotParticles(float alphaMult, SpriteAPI glow, SpriteAPI line) {
        for (Particle p : particles) {
            if (p.age < 0f) continue;

            float done = p.age / p.life;

            if (p.spark) {
                float length = (float) Math.sqrt(p.vx * p.vx + p.vy * p.vy) * SPARK_LENGTH_SECONDS;
                float x = p.x - p.vx * SPARK_LENGTH_SECONDS / 2f;
                float y = p.y - p.vy * SPARK_LENGTH_SECONDS / 2f;
                line.setAngle((float) Math.toDegrees(Math.atan2(p.vy, p.vx)));
                line.setSize(length, SPARK_WIDTH);
                line.setColor(profile.hot);
                line.setAlphaMult(alphaMult * (1f - done * done));
                line.renderAtCenter(x, y);
                line.setSize(length * 0.6f, SPARK_WIDTH / 2f);
                line.setColor(LANCE);
                line.setAlphaMult(alphaMult * SPARK_CORE_ALPHA * (1f - done));
                line.renderAtCenter(x, y);
            } else if (p.hot > 0f && done < HOT_FRACTION) {
                float size = 3f * (p.startSize + (p.endSize - p.startSize) * done * 2f);
                glow(glow, p.x, p.y, size, profile.hot, alphaMult * p.hot * 0.5f * (1f - done / HOT_FRACTION));
            }
        }
    }

    private void renderFlash(Flash flash, float alphaMult, SpriteAPI glow, SpriteAPI line) {
        float done = flash.age / FLASH_SECONDS;
        float alpha = alphaMult * (1f - done);

        switch (profile.style()) {
            case MORTAR:
                renderStar(flash, alpha, done, glow);
                break;
            case RAILGUN:
                double rad = Math.toRadians(flash.angle);
                line.setAngle(flash.angle);
                line.setSize(LANCE_LENGTH, LANCE_WIDTH * (1f - 0.6f * done));
                line.setColor(LANCE);
                line.setAlphaMult(alpha * LANCE_ALPHA);
                line.renderAtCenter(flash.x + (float) Math.cos(rad) * LANCE_LENGTH / 2f, flash.y + (float) Math.sin(rad) * LANCE_LENGTH / 2f);
                glow(glow, flash.x, flash.y, 48f, profile.hot, alpha);
                break;
            case MISSILE:
                glow(glow, flash.x, flash.y, 40f, FLASH_CORE, alpha);
                glow(glow, flash.x, flash.y, 66f, profile.hot, alpha);
                break;
        }
    }

    private void glow(SpriteAPI glow, float x, float y, float size, Color color, float alpha) {
        glow.setColor(color);
        glow.setAlphaMult(Math.min(1f, alpha));
        glow.setSize(size, size);
        glow.renderAtCenter(x, y);
        glow.setSize(size * GLOW_CORE_FRACTION, size * GLOW_CORE_FRACTION);
        glow.renderAtCenter(x, y);
    }

    private void renderStar(Flash flash, float alpha, float done, SpriteAPI glow) {
        float grow = 1f - (1f - done) * (1f - done);
        float thin = 1f - 0.5f * done;
        float reach = 0.5f + 0.5f * grow;

        glow.setColor(profile.hot);
        glow.setAlphaMult(Math.min(1f, alpha * 0.3f));
        glow.setSize(STAR_LIGHT_SIZE, STAR_LIGHT_SIZE);
        glow.renderAtCenter(flash.x, flash.y);

        streak(flash, glow, 0f, STAR_LENGTH * reach, STAR_WIDTH * thin, profile.hot, alpha);
        streak(flash, glow, 0f, STAR_CORE_LENGTH * reach, STAR_CORE_WIDTH * thin, FLASH_CORE, alpha);
        for (int side = -1; side <= 1; side += 2) {
            streak(flash, glow, side * STAR_SIDE_ANGLE, STAR_SIDE_LENGTH * (0.6f + 0.4f * grow), STAR_SIDE_WIDTH * thin, profile.hot, alpha * 0.9f);
            streak(flash, glow, side * 90f, STAR_CROSS_LENGTH, STAR_CROSS_WIDTH, FLASH_CORE, alpha * 0.8f);
        }

        glow(glow, flash.x, flash.y, 33f, FLASH_CORE, alpha);
    }

    // kite from just behind the muzzle to the tip: white at the muzzle, the colour at 30%, clear at the tip
    private void streak(Flash flash, SpriteAPI glow, float offset, float length, float width, Color color, float alpha) {
        float angle = flash.angle + offset;
        float dx = (float) Math.cos(Math.toRadians(angle));
        float dy = (float) Math.sin(Math.toRadians(angle));
        float r = color.getRed() / 255f;
        float g = color.getGreen() / 255f;
        float b = color.getBlue() / 255f;
        float wr = FLASH_CORE.getRed() / 255f;
        float wg = FLASH_CORE.getGreen() / 255f;
        float wb = FLASH_CORE.getBlue() / 255f;
        float a = Math.min(1f, alpha);

        float[] along = {-0.06f * length, 0.1f * length, 0.3f * length, length};
        float[] half = {0f, width, width * 0.78f, 0f};
        float[][] rgba = {
                {wr, wg, wb, a},
                {wr + (r - wr) * 0.33f, wg + (g - wg) * 0.33f, wb + (b - wb) * 0.33f, a * 0.97f},
                {r, g, b, a * 0.9f},
                {r, g, b, 0f}
        };

        beginShapes();
        GL11.glBegin(GL11.GL_TRIANGLE_STRIP);
        for (int i = 0; i < along.length; i++) {
            GL11.glColor4f(rgba[i][0], rgba[i][1], rgba[i][2], rgba[i][3]);
            GL11.glVertex2f(flash.x + dx * along[i] - dy * half[i], flash.y + dy * along[i] + dx * half[i]);
            GL11.glVertex2f(flash.x + dx * along[i] + dy * half[i], flash.y + dy * along[i] - dx * half[i]);
        }
        GL11.glEnd();
        endShapes();

        glow.setColor(color);
        glow.setAlphaMult(a * 0.5f);
        glow.setAngle(angle);
        glow.setSize(length * 0.9f, width * 4f);
        glow.renderAtCenter(flash.x + dx * length * 0.35f, flash.y + dy * length * 0.35f);
        glow.setAngle(0f);
    }

    private void renderRim(Vector2f loc, float alpha) {
        renderCircle(loc.x, loc.y, RIM_RADIUS, 1.5f, RIM, alpha);
    }

    private void renderCircle(float x, float y, float radius, float width, Color color, float alpha) {
        if (alpha <= 0.002f || radius <= 0f) return;
        beginShapes();
        GL11.glEnable(GL11.GL_LINE_SMOOTH);
        GL11.glLineWidth(width);
        GL11.glColor4f(color.getRed() / 255f, color.getGreen() / 255f, color.getBlue() / 255f, Math.min(1f, alpha));
        GL11.glBegin(GL11.GL_LINE_LOOP);
        for (int i = 0; i < RIM_SEGMENTS; i++) {
            double rad = 2f * Math.PI * i / RIM_SEGMENTS;
            GL11.glVertex2f(x + (float) Math.cos(rad) * radius, y + (float) Math.sin(rad) * radius);
        }
        GL11.glEnd();
        endShapes();
    }

    private Strand[] strands(boolean vent) {
        Strand[] out = new Strand[HOLE_STRANDS];
        for (int i = 0; i < out.length; i++) {
            Strand s = new Strand();
            s.phase = random.nextFloat() * ArtyDraw.TAU;
            if (vent) {
                s.port = i / 2;
                s.side = i % 2 == 0 ? -1 : 1;
                s.reach = (95f + random.nextFloat() * 55f) * (s.port == 0 ? 1.1f : 0.85f);
                s.lag = random.nextFloat() * 0.06f;
            } else {
                s.angle = i / (float) out.length * ArtyDraw.TAU + random.nextFloat() * 0.7f - 0.35f;
                s.reach = 65f + random.nextFloat() * 40f;
                s.curl = 1f + random.nextFloat() * 0.7f;
            }
            out[i] = s;
        }
        return out;
    }

    private float beamDone() {
        return beaming ? Math.min(1f, sinceShot / profile.beam) : 0f;
    }

    private float pinRadius() {
        if (beaming) return 6f * (1f - ArtyDraw.sstep(0.75f, 1f, beamDone()));
        return charge > 0f ? 1.5f + 4.5f * charge : 0f;
    }

    // u runs from the outer end of the strand (0) to the muzzle (1)
    private void drawInPoint(Strand s, Vector2f mz, float u, int i) {
        float r = s.reach * (float) Math.pow(1f - u, 0.9f);
        float a = s.angle + s.curl * u * 1.3f + 0.12f * (float) Math.sin(time * 1.7f + s.phase) * (1f - u);
        xs[i] = mz.x + (float) Math.cos(a) * r;
        ys[i] = mz.y + (float) Math.sin(a) * r;
    }

    private void renderPinpoint(float alphaMult) {
        float r = pinRadius();
        if (r <= 0.2f) return;
        Vector2f mz = port(beaming ? direction : chargeAngle, MUZZLE_DIST);

        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glColor4f(0f, 0f, 0f, Math.min(1f, alphaMult));
        GL11.glBegin(GL11.GL_TRIANGLE_FAN);
        GL11.glVertex2f(mz.x, mz.y);
        for (int i = 0; i <= 16; i++) {
            double rad = 2f * Math.PI * i / 16;
            GL11.glVertex2f(mz.x + (float) Math.cos(rad) * r, mz.y + (float) Math.sin(rad) * r);
        }
        GL11.glEnd();
        GL11.glPopAttrib();
    }

    // draw in: strands curl into a dark pinpoint at the muzzle, the beam eats them from the outside, the vent lets strands out of the ports
    private void renderDrawIn(float alphaMult, SpriteAPI glow) {
        ArtyDraw.load();
        float f = SingularityField.flicker(time);

        if (charge > 0f || beaming) {
            Vector2f mz = port(beaming ? direction : chargeAngle, MUZZLE_DIST);
            float wu = beaming ? 1f : charge, kb = beamDone();
            float lo = beaming ? Math.min(1f, kb * 1.5f) : 1f - ArtyDraw.easeOut(wu * 1.4f);
            float base = 0.5f * (float) Math.pow(wu, 0.6f) * (0.75f + 0.25f * f) * (1f - kb * 0.5f);
            float flowed = (beaming ? profile.windup + sinceShot : wu * profile.windup) * 1.1f + 2.2f * wu * wu + kb * 3.5f;

            for (Strand s : drawIn) {
                for (int j = 0; j < HOLE_STRAND_POINTS; j++) {
                    float u = j / (HOLE_STRAND_POINTS - 1f);
                    drawInPoint(s, mz, u, j);
                    ws[j] = 2.5f + 3f * u;
                    as[j] = base * ArtyDraw.sstep(lo, lo + 0.25f, u) * (0.35f + 0.65f * u);
                }
                ArtyDraw.strip(ArtyDraw.foggy, xs, ys, ws, as, HOLE_STRAND_POINTS, HOLE_BEAM, alphaMult, HOLE_STRAND_REPEAT, -flowed + s.phase);

                for (int j = 0; j < 2; j++) {
                    float u = flowed * 0.45f + j / 2f + s.phase;
                    u -= (float) Math.floor(u);
                    drawInPoint(s, mz, u, 0);
                    glow(glow, xs[0], ys[0], 8f, HOLE_HOT, alphaMult * 1.3f * base * ArtyDraw.sstep(lo, lo + 0.25f, u) * (0.35f + 0.65f * u));
                }
            }

            if (beaming) {
                glow(glow, mz.x, mz.y, 32f + 20f * kb, HOLE_GLOW, alphaMult * (0.3f + 0.35f * f));
                renderCircle(mz.x, mz.y, 70f * (1f - kb) + 7f, 1.5f, HOLE_RING, alphaMult * 0.5f * kb);
            } else glow(glow, mz.x, mz.y, 20f + 40f * wu, profile.hot, alphaMult * 0.4f * wu * (0.7f + 0.3f * f));

            float r = pinRadius();
            if (r > 0.2f) renderCircle(mz.x, mz.y, r + 0.8f, 1.2f, HOLE_HOT, alphaMult * 0.85f * Math.min(1f, wu * 2f) * (0.6f + 0.4f * f));
        }

        if (!venting) return;
        float u0 = ventTime / getCoolSeconds();

        for (Strand s : ventStrands) {
            float u = ArtyDraw.clamp(u0 - s.lag, 0f, 1f);
            if (u <= 0f || u >= 1f) continue;

            int portSide = s.port == 1 ? -1 : 1;
            Vector2f p = s.port == 0 ? port(direction + 180f, REAR_PORT_DIST) : port(direction + portSide * 90f, SIDE_PORT_DIST);
            double out = Math.toRadians(s.port == 0 ? direction + 180f : direction + portSide * SIDE_PORT_ANGLE);
            float dx = (float) Math.cos(out), dy = (float) Math.sin(out);
            float reach = s.reach * ArtyDraw.easeOut(u * 2f), s0 = ArtyDraw.clamp((u - 0.35f) / 0.65f, 0f, 1f) * 0.9f;
            float base = 0.6f * (float) Math.pow(1f - u, 1.3f) * ArtyDraw.sstep(0f, 0.12f, u);

            for (int j = 0; j < HOLE_VENT_POINTS; j++) {
                float v = j / (HOLE_VENT_POINTS - 1f), d = reach * v;
                float side = s.side * v * v * 42f * (0.5f + u) + (float) Math.sin(v * 4f + time * 0.9f + s.phase) * 5f * v;
                xs[j] = p.x + dx * d - dy * side;
                ys[j] = p.y + dy * d + dx * side;
                ws[j] = 3f + 4f * (1f - v) * (1f - u * 0.5f);
                as[j] = base * ArtyDraw.sstep(s0, s0 + 0.2f, v) * (1f - v * 0.85f);
            }
            ArtyDraw.strip(ArtyDraw.foggy, xs, ys, ws, as, HOLE_VENT_POINTS, ArtyDraw.mix(HOLE_BEAM, HOLE_VENT, u), alphaMult, HOLE_STRAND_REPEAT,
                    -2.2f * (1f - (float) Math.exp(-2.5f * u)) + s.phase);
        }

        float portGlow = alphaMult * 0.5f * (1f - Math.min(1f, u0)) * (1f - Math.min(1f, u0));
        Vector2f rear = port(direction + 180f, REAR_PORT_DIST);
        glow(glow, rear.x, rear.y, 18f, profile.hot, portGlow);
        for (int side = -1; side <= 1; side += 2) {
            Vector2f at = port(direction + side * 90f, SIDE_PORT_DIST);
            glow(glow, at.x, at.y, 18f, profile.hot, portGlow);
        }
    }

    private void beginShapes() {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_LINE_BIT);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
    }

    private void endShapes() {
        GL11.glPopAttrib();
    }
}
