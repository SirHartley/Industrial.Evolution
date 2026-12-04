package data.scripts.weapons.combatEntities;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.combat.CollisionClass;
import com.fs.starfarer.api.combat.CombatEngineAPI;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.List;

// invisible mines that only carry the mine flags, ship ai steers around primed mines in CollisionAnalysisModule
public class IndEvo_DangerMines {

    public static final String WEAPON_ID = "IndEvo_artillery_danger_minelayer";
    public static final String PROJECTILE_ID = "IndEvo_artillery_danger_mine";

    // the ai ignores a mine it sits in until the mine is 3 s from going off (CollisionAnalysisModule), so the timer never reads more
    public static final float AI_SOON = 2.5f;

    private final List<MissileAPI> mines = new ArrayList<>();
    private final List<Float> ranges = new ArrayList<>();

    // the ai pads a mine range by max(50, 25%), this range makes the padded circle match the given reach
    public static float aiRange(float reach) {
        return reach > 250f ? reach / 1.25f : Math.max(0f, reach - 50f);
    }

    public static boolean isDangerMine(Object o) {
        return o instanceof MissileAPI m && PROJECTILE_ID.equals(m.getProjectileSpecId());
    }

    public void add(ShipAPI source, Vector2f loc, float range) {
        CombatEngineAPI engine = Global.getCombatEngine();
        MissileAPI mine = (MissileAPI) engine.spawnProjectile(source, null, WEAPON_ID, new Vector2f(loc), 0f, null);
        if (mine == null) return;

        mine.getVelocity().set(0f, 0f);
        mine.setCollisionClass(CollisionClass.NONE);
        mine.setMine(true);
        mine.setNoMineFFConcerns(false);
        mine.setMineExplosionRange(range);
        mine.setMinePrimed(true);
        mine.setUntilMineExplosion(AI_SOON);
        mines.add(mine);
        ranges.add(range);
    }

    // mine i moves to loc, spawned when the list ends at i
    public void set(int i, ShipAPI source, Vector2f loc, float range, float untilHit) {
        if (i == mines.size()) add(source, loc, range);
        if (i >= mines.size()) return;
        mines.get(i).getLocation().set(loc);
        ranges.set(i, range);
        update(i, untilHit);
    }

    public void trim(int size) {
        CombatEngineAPI engine = Global.getCombatEngine();
        while (mines.size() > size) {
            MissileAPI m = mines.remove(mines.size() - 1);
            ranges.remove(ranges.size() - 1);
            if (engine.isEntityInPlay(m)) engine.removeEntity(m);
        }
    }

    public int size() {
        return mines.size();
    }

    // seconds until the danger hits, per mine
    public void update(int i, float untilHit) {
        if (i >= mines.size()) return;
        MissileAPI m = mines.get(i);
        m.setFlightTime(0f);
        m.getVelocity().set(0f, 0f);
        m.setMinePrimed(true);
        m.setMineExplosionRange(ranges.get(i));
        m.setUntilMineExplosion(Math.max(0.01f, Math.min(AI_SOON, untilHit)));
    }

    public void update(float untilHit) {
        for (int i = 0; i < mines.size(); i++) update(i, untilHit);
    }

    public void clear() {
        CombatEngineAPI engine = Global.getCombatEngine();
        for (MissileAPI m : mines) if (engine.isEntityInPlay(m)) engine.removeEntity(m);
        mines.clear();
        ranges.clear();
    }
}
