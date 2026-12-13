package indevo.industries.artillery.utils;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.impl.campaign.ids.Tags;
import com.fs.starfarer.api.util.Misc;
import indevo.exploration.meteor.MeteorSwarmManager;
import indevo.exploration.meteor.entities.MeteorEntity;
import indevo.items.consumables.fleet.MissileMemFlags;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

// artillery blasts break meteors in view the way the consumable missiles do: MeteorEntity collides with a token on the rock
public final class ArtilleryMeteors {

    public static final int MAX_ROCKS_PER_BLAST = 12;

    private ArtilleryMeteors() {
    }

    public static boolean isBreakable(SectorEntityToken t) {
        return t.getCustomPlugin() instanceof MeteorEntity m && !m.colliding
                && !t.hasTag(Tags.FADING_OUT_AND_EXPIRING)
                && !t.getMemoryWithoutUpdate().contains(MissileMemFlags.MEM_CAUGHT_BY_MISSILE)
                && Global.getSector().getViewport().isNearViewport(t.getLocation(), t.getRadius());
    }

    public static void breakRocks(LocationAPI loc, Vector2f at, float radius) {
        if (!loc.isCurrentLocation()) return;

        List<SectorEntityToken> rocks = new ArrayList<>();
        for (SectorEntityToken t : loc.getEntitiesWithTag(MeteorSwarmManager.METEOR_TAG)) {
            if (Misc.getDistance(at, t.getLocation()) <= radius + t.getRadius() && isBreakable(t)) rocks.add(t);
        }

        rocks.sort(Comparator.comparingDouble(t -> Misc.getDistance(at, t.getLocation())));
        for (int i = 0; i < rocks.size() && i < MAX_ROCKS_PER_BLAST; i++) breakRock(rocks.get(i), at);
    }

    // the token sits on the far side of the rock, so the fragments fly away from the blast
    public static void breakRock(SectorEntityToken rock, Vector2f from) {
        if (!rock.getContainingLocation().isCurrentLocation() || !isBreakable(rock)) return;
        Vector2f l = rock.getLocation();
        float d = Misc.getDistance(from, l);
        Vector2f out = d > 1f ? new Vector2f((l.x - from.x) / d, (l.y - from.y) / d) : Misc.getUnitVectorAtDegreeAngle(rock.getFacing());
        rock.getMemoryWithoutUpdate().set(MissileMemFlags.MEM_CAUGHT_BY_MISSILE, new Vector2f(l.x + out.x * rock.getRadius(), l.y + out.y * rock.getRadius()), 1f);
    }
}
