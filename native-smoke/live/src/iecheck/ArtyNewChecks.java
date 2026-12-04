package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.FleetAssignment;
import com.fs.starfarer.api.campaign.LocationAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.SectorEntityToken;
import com.fs.starfarer.api.campaign.StarSystemAPI;
import com.fs.starfarer.api.combat.MutableStat;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.MemFlags;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.ids.Ids;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.projectiles.ConcussiveShotEntity;
import indevo.industries.artillery.projectiles.MortarProjectileEntityPlugin;
import indevo.industries.artillery.projectiles.NapalmField;
import indevo.industries.artillery.projectiles.NapalmVolleyEntity;
import indevo.industries.artillery.projectiles.SingularityEntity;
import indevo.industries.artillery.projectiles.SingularityField;
import indevo.industries.artillery.scripts.ArtilleryStationScript;
import indevo.industries.artillery.utils.ArtilleryStationPlacer.VisionType;
import indevo.industries.artillery.vfx.ArtyShaders;
import indevo.utils.helper.ReflectionUtils;
import org.lwjgl.util.vector.Vector2f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static iecheck.ArtilleryChecks.*;

// campaign side of the concussive, napalm and singularity artillery: fire, warnings, throws, burn, pull, collapse, npc avoidance, reload, low fidelity
public final class ArtyNewChecks {
    private ArtyNewChecks() {
    }

    static final String CONCUSSIVE = ArtilleryStationEntityPlugin.TYPE_CONCUSSIVE;
    static final String NAPALM = ArtilleryStationEntityPlugin.TYPE_NAPALM;
    static final String SINGULARITY = ArtilleryStationEntityPlugin.TYPE_SINGULARITY;

    // positions and values kept across steps and over a quickLoad
    static final Map<String, Vector2f> where = new HashMap<>();
    static final Map<String, Float> val = new HashMap<>();
    static float maxZoomBefore = -1f;

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        concussive(steps);
        napalm(steps);
        singularity(steps);
        mortarAvoid(steps);
        steps.add(c -> {
            Colony.setting(Setting.FOG_WEATHER, "Default Fidelity");
            for (Setting s : new Setting[]{Setting.ARTILLERY_VISION_WEIGHT_LIGHTHOUSE, Setting.ARTILLERY_VISION_WEIGHT_DRONES, Setting.ARTILLERY_VISION_WEIGHT_SEARCHLIGHT}) Colony.setting(s, 1.0);
            unpinAll();
            wideReset();
            fastTime();
            c.note("artillery settings back to default");
        });
        return steps;
    }

    // ---------------------------------------------------------------- helpers

    // independent and without ai: the station never targets it (isValid wants an ai) and it never moves by itself
    static CampaignFleetAPI dummy(Ctx c, LocationAPI s, String key, String variant, Vector2f at) {
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(Factions.INDEPENDENT, "Arty Dummy " + key, true);
        f.getFleetData().addFleetMember(variant);
        f.getFleetData().ensureHasFlagship();
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) m.getRepairTracker().setCR(0.7f);
        s.addEntity(f);
        f.setLocation(at.x, at.y);
        f.setAI(null);
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS, true);
        c.put("fleet_" + key, f.getId());
        where.put(key, new Vector2f(at));
        return f;
    }

    // an ai fleet holding a spot, for the npc avoidance checks
    static CampaignFleetAPI holder(Ctx c, LocationAPI s, String key, Vector2f at) {
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(Factions.INDEPENDENT, "Arty Holder " + key, true);
        f.getFleetData().addFleetMember("wolf_Assault");
        f.getFleetData().ensureHasFlagship();
        s.addEntity(f);
        f.setLocation(at.x, at.y);
        SectorEntityToken spot = token(s, "ieart_" + key + "_spot", at);
        f.addAssignment(FleetAssignment.HOLD, spot, 1000f);
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS, true);
        c.put("fleet_" + key, f.getId());
        where.put(key, new Vector2f(at));
        return f;
    }

    static CampaignFleetAPI fleet(Ctx c, StarSystemAPI s, String key) {
        Object id = c.get("fleet_" + key);
        return id == null ? null : (CampaignFleetAPI) s.getEntityById((String) id);
    }

    static float moved(Ctx c, StarSystemAPI s, String key) {
        CampaignFleetAPI f = fleet(c, s, key);
        return f == null ? -1f : Misc.getDistance(f.getLocation(), where.get(key));
    }

    // angle of the move against the angle away from a point, degrees
    static float offAngle(Ctx c, StarSystemAPI s, String key, Vector2f from) {
        CampaignFleetAPI f = fleet(c, s, key);
        Vector2f start = where.get(key);
        float want = Misc.getAngleInDegrees(from, start);
        float got = Misc.getAngleInDegrees(start, f.getLocation());
        return Math.abs(Misc.getAngleDiff(want, got));
    }

    // derelict station fleets carry no tag, the planet's station script holds the fleet
    static CampaignFleetAPI stationFleet(StarSystemAPI s) {
        Object script = planet(s, 1).getMemoryWithoutUpdate().get(ArtilleryStationScript.SCRIPT_KEY);
        Object f = script == null ? null : ReflectionUtils.get("stationFleet", script);
        return f instanceof CampaignFleetAPI fleet ? fleet : null;
    }

    // wide enough to frame a whole effect, the campaign caps the zoom out factor
    static void wide(float factor) {
        com.fs.starfarer.api.campaign.CampaignUIAPI ui = Global.getSector().getCampaignUI();
        if (maxZoomBefore < 0f) maxZoomBefore = ui.getMaxZoomFactor();
        if (factor > ui.getMaxZoomFactor()) ui.setMaxZoomFactor(factor);
        zoom(factor);
    }

    static void wideReset() {
        zoomReset();
        if (maxZoomBefore > 0f) Global.getSector().getCampaignUI().setMaxZoomFactor(maxZoomBefore);
        maxZoomBefore = -1f;
    }

    // an ai fleet flying from one point to another, for the npc avoidance checks
    static CampaignFleetAPI crosser(Ctx c, LocationAPI s, String key, Vector2f from, Vector2f to) {
        CampaignFleetAPI f = Global.getFactory().createEmptyFleet(Factions.INDEPENDENT, "Arty Crosser " + key, true);
        f.getFleetData().addFleetMember("wolf_Assault");
        f.getFleetData().ensureHasFlagship();
        s.addEntity(f);
        f.setLocation(from.x, from.y);
        SectorEntityToken dest = token(s, "ieart_" + key + "_dest", to);
        f.addAssignment(FleetAssignment.GO_TO_LOCATION, dest, 1000f);
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_IGNORES_OTHER_FLEETS, true);
        f.getMemoryWithoutUpdate().set(MemFlags.FLEET_IGNORED_BY_OTHER_FLEETS, true);
        c.put("fleet_" + key, f.getId());
        where.put(key, new Vector2f(from));
        return f;
    }

    static float cr(CampaignFleetAPI f) {
        float sum = 0f;
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) sum += m.getRepairTracker().getCR();
        return sum / Math.max(1, f.getFleetData().getNumMembers());
    }

    static float hull(CampaignFleetAPI f) {
        float sum = 0f;
        for (FleetMemberAPI m : f.getFleetData().getMembersListCopy()) sum += m.getStatus().getHullFraction();
        return sum / Math.max(1, f.getFleetData().getNumMembers());
    }

    static boolean burnMod(CampaignFleetAPI f) {
        MutableStat.StatMod mod = f.getStats().getFleetwideMaxBurnMod().getMultBonus(NapalmVolleyEntity.BURN_ID);
        return mod != null && Math.abs(mod.getValue() - NapalmVolleyEntity.BURN_SPEED_MULT) < 0.001f;
    }

    static <T> T plugin(StarSystemAPI s, String entityId) {
        List<SectorEntityToken> list = entities(s, entityId);
        if (list.isEmpty()) return null;
        @SuppressWarnings("unchecked") T p = (T) list.get(list.size() - 1).getCustomPlugin();
        return p;
    }

    static SectorEntityToken ent(StarSystemAPI s, String entityId) {
        List<SectorEntityToken> list = entities(s, entityId);
        return list.isEmpty() ? null : list.get(list.size() - 1);
    }

    static Vector2f along(Vector2f from, float rad, float dist) {
        return new Vector2f(from.x + (float) Math.cos(rad) * dist, from.y + (float) Math.sin(rad) * dist);
    }

    static StarSystemAPI setup(Ctx c, String key, String type) throws Exception {
        StarSystemAPI s = make(c, key, VisionType.WATCHTOWER, type);
        s.getMemoryWithoutUpdate().set(Ids.MEM_SYSTEM_DISABLE_WATCHTOWERS, true);
        clearFleets(s);
        where.clear();
        val.clear();
        return s;
    }

    static void lowFi(boolean on) throws Exception {
        Colony.setting(Setting.FOG_WEATHER, on ? "Low Fidelity" : "Default Fidelity");
    }

    // ---------------------------------------------------------------- concussive

    private static void concussive(List<Step> steps) {
        String key = "nc";
        steps.add(c -> setup(c, key, CONCUSSIVE));
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            c.expect(st != null && CONCUSSIVE.equals(((ArtilleryStationEntityPlugin) st.getCustomPlugin()).getType()), "C1 concussive station spawned");
            c.expect(stationFleet(s) != null, "C1 concussive station fleet present");
            st.setDiscoverable(false);
            float axis = 0f;
            Vector2f tl = at(st, 0f, 3000f);
            SectorEntityToken target = token(s, "ieart_" + key + "_t1", tl);
            pin(target, () -> tl);
            Vector2f apex = along(tl, (float) Math.PI, ConcussiveShotEntity.APEX_LEAD);
            where.put("apex", apex);
            dummy(c, s, "center", "onslaught_Elite", along(apex, axis, 800f));
            dummy(c, s, "side", "wolf_Assault", along(apex, axis + ConcussiveShotEntity.BLADE_SPREAD, 700f));
            dummy(c, s, "gap", "wolf_Assault", along(apex, axis + ConcussiveShotEntity.BLADE_SPREAD * 0.5f, 700f));
            dummy(c, s, "far", "wolf_Assault", along(apex, axis, ConcussiveShotEntity.BLADE_LENGTH + 200f));
            Vector2f circle = along(apex, axis, ConcussiveShotEntity.BLADE_LENGTH * 0.5f);
            where.put("circle", circle);
            holder(c, s, "ai", new Vector2f(circle.x, circle.y + 650f));
            Vector2f cam = new Vector2f(apex.x + 750f, apex.y - 1000f);
            pinPlayer(() -> cam);
            wide(4f);
            realTime();
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(target, 30f);
            c.until(() -> count(s, ConcussiveShotEntity.ENTITY_ID) > 0, 1f, "C1 concussive volley entity spawned", fx::sample);
        });
        steps.add(c -> {
            ConcussiveShotEntity e = plugin(sys(c, key), ConcussiveShotEntity.ENTITY_ID);
            c.note("C1 concussive timing: launch " + e.launchSeconds + " s, reveal " + e.revealSeconds + " s, impact " + e.impactSeconds + " s, apex " + e.apex + " (planned " + where.get("apex") + ")");
            c.near(Misc.getDistance(e.apex, where.get("apex")), 0f, 20f, "C1 apex sits APEX_LEAD short of a still target (the axis follows the orbiting station)");
            c.until(() -> !fx.shotTimes.isEmpty(), 1.5f, "C2 concussive station reports its shot", fx::sample);
        });
        steps.add(c -> {
            c.expect(fx.maxCharge >= 0.5f, "C2 concussive wind-up glow before the shot (charge " + fx.maxCharge + ")");
            c.shot(key + "-launch");
        });
        steps.add(c -> {
            ConcussiveShotEntity e = plugin(sys(c, key), ConcussiveShotEntity.ENTITY_ID);
            c.until(() -> e.revealed && e.elapsed >= e.revealSeconds + 0.6f, 1f, "C3 concussive warning revealed", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            CampaignFleetAPI ai = fleet(c, s, "ai");
            String mem = MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + ent(s, ConcussiveShotEntity.ENTITY_ID).getId();
            c.expect(ai.getMemoryWithoutUpdate().contains(mem), "C3 npc fleet near the blades gets the avoid script (" + mem + ")");
            val.put("aiStart", Misc.getDistance(where.get("circle"), where.get("ai")));
            c.shot(key + "-warn");
        });
        steps.add(c -> {
            ConcussiveShotEntity e = plugin(sys(c, key), ConcussiveShotEntity.ENTITY_ID);
            c.until(() -> e.burst && e.elapsed >= e.impactSeconds + 0.25f, 1.5f, "C4 concussive blades burst", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            ConcussiveShotEntity e = plugin(s, ConcussiveShotEntity.ENTITY_ID);
            val.put("aiImpact", Misc.getDistance(where.get("circle"), fleet(c, s, "ai").getLocation()));
            List<String> hit = new ArrayList<>();
            for (ConcussiveShotEntity.Hit h : e.hits) hit.add(h.fleet.getName());
            c.note("C4 blade hits " + hit);
            c.expect(hit.contains("Arty Dummy center"), "C4 fleet in the centre blade is hit");
            c.expect(hit.contains("Arty Dummy side"), "C4 fleet in a side blade is hit");
            c.expect(!hit.contains("Arty Dummy gap"), "C4 fleet between two blades is not hit");
            c.expect(!hit.contains("Arty Dummy far"), "C4 fleet past the blade length is not hit");
            c.shot(key + "-burst");
        });
        steps.add(c -> {
            ConcussiveShotEntity e = plugin(sys(c, key), ConcussiveShotEntity.ENTITY_ID);
            float end = e.impactSeconds + ConcussiveShotEntity.WAVE_SECONDS + 3.4f;
            c.until(() -> e.elapsed >= end, 1f, "C5 throws settle", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            Vector2f apex = where.get("apex");
            float L = ConcussiveShotEntity.BLADE_LENGTH, T = ConcussiveShotEntity.THROW_DISTANCE;
            float wantCenter = T * (1f - 0.55f * 800f / L), wantSide = T * (1f - 0.55f * 700f / L);
            float center = moved(c, s, "center"), side = moved(c, s, "side");
            c.expect(Math.abs(center - wantCenter) < wantCenter * 0.06f, "C5 centre blade throws " + center + " su (want " + wantCenter + ")");
            c.expect(Math.abs(side - wantSide) < wantSide * 0.06f, "C5 side blade throws " + side + " su (want " + wantSide + ")");
            c.expect(offAngle(c, s, "center", apex) < 5f && offAngle(c, s, "side", apex) < 5f, "C5 throws point away from the apex (" + offAngle(c, s, "center", apex) + ", " + offAngle(c, s, "side", apex) + " deg off)");
            c.expect(moved(c, s, "gap") < 5f && moved(c, s, "far") < 5f, "C5 fleets outside the blades stay (" + moved(c, s, "gap") + ", " + moved(c, s, "far") + " su)");
            c.expect(hull(fleet(c, s, "center")) > 0.999f && cr(fleet(c, s, "center")) > 0.699f, "C5 blades do no damage (hull " + hull(fleet(c, s, "center")) + ", cr " + cr(fleet(c, s, "center")) + ")");
            float start = val.get("aiStart"), impact = val.get("aiImpact");
            c.note("C6 npc fleet holding a spot inside the danger circle: " + start + " su from its centre at reveal, " + impact + " at impact (avoid radius " + (L * 0.6f + 100f) + "); avoidLocation steers routes, a holding fleet stays");
            c.shot(key + "-dust");
            c.until(() -> count(s, ConcussiveShotEntity.ENTITY_ID) == 0, 1f, "C7 concussive entity expires after the dust");
        });
        // the station's own fleet sits 80 su behind the apex when the target is at min range
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            CampaignFleetAPI sf = stationFleet(s);
            c.note("C8 station fleet orbit focus " + (sf.getOrbitFocus() == null ? "none" : sf.getOrbitFocus().getId()) + ", " + Misc.getDistance(sf, st) + " su from the station entity");
            dropToken(s, key + "_t1");
            Vector2f tl = at(st, 0f, Setting.ARTILLERY_MIN_RANGE.value() + 20f);
            SectorEntityToken target = token(s, "ieart_" + key + "_t2", tl);
            pin(target, () -> tl);
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(target, 30f);
            c.until(() -> {
                ConcussiveShotEntity e = plugin(s, ConcussiveShotEntity.ENTITY_ID);
                return e != null && e.burst && e.elapsed > e.impactSeconds + 3.5f;
            }, 2f, "C8 volley at min range lands", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            CampaignFleetAPI sf = stationFleet(s);
            ConcussiveShotEntity e = plugin(s, ConcussiveShotEntity.ENTITY_ID);
            boolean hitStation = false;
            for (ConcussiveShotEntity.Hit h : e.hits) if (h.fleet == sf) hitStation = true;
            float d = Misc.getDistance(sf, st);
            c.note("C8 station fleet in the blade hits: " + hitStation + ", now " + d + " su from the station entity, orbit focus " + (sf.getOrbitFocus() == null ? "none" : sf.getOrbitFocus().getId()));
            c.expect(d < 50f && sf.getOrbitFocus() != null, "C8 station fleet stays on its station when a blade covers it (" + d + " su, orbit " + (sf.getOrbitFocus() != null) + ")");
            c.shot(key + "-station");
            dropToken(s, key + "_t2");
            c.until(() -> count(s, ConcussiveShotEntity.ENTITY_ID) == 0, 1f, "C8 entity expires");
        });
        // the player as target: aimed again at reveal, thrown like any fleet
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            Vector2f p = at(st, 0f, 2500f);
            player().setLocation(p.x, p.y);
            pinPlayer(() -> new Vector2f(player().getLocation()));
            where.put("player", new Vector2f(p));
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(player(), 30f);
            c.until(() -> {
                ConcussiveShotEntity e = plugin(s, ConcussiveShotEntity.ENTITY_ID);
                return e != null && e.burst && e.elapsed > e.impactSeconds + 3.5f;
            }, 2f, "C9 volley at the player lands", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            ConcussiveShotEntity e = plugin(s, ConcussiveShotEntity.ENTITY_ID);
            float d = Misc.getDistance(player().getLocation(), where.get("player"));
            float want = ConcussiveShotEntity.THROW_DISTANCE * (1f - 0.55f * ConcussiveShotEntity.APEX_LEAD / ConcussiveShotEntity.BLADE_LENGTH);
            c.expect(Math.abs(d - want) < want * 0.08f, "C9 player fleet thrown " + d + " su (want " + want + ", hits " + e.hits.size() + ")");
            c.shot(key + "-player");
            c.until(() -> count(s, ConcussiveShotEntity.ENTITY_ID) == 0, 1f, "C9 entity expires");
        });
        lowFiVolley(steps, key, CONCUSSIVE, ConcussiveShotEntity.ENTITY_ID, e -> ((ConcussiveShotEntity) e).burst && ((ConcussiveShotEntity) e).elapsed > ((ConcussiveShotEntity) e).impactSeconds + 0.3f);
    }

    // ---------------------------------------------------------------- napalm

    private static void napalm(List<Step> steps) {
        String key = "nn";
        steps.add(c -> setup(c, key, NAPALM));
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            c.expect(st != null && NAPALM.equals(((ArtilleryStationEntityPlugin) st.getCustomPlugin()).getType()), "N1 napalm station spawned");
            st.setDiscoverable(false);
            Vector2f tl = at(st, 0f, 3500f);
            SectorEntityToken target = token(s, "ieart_" + key + "_t1", tl);
            pin(target, () -> tl);
            where.put("target", tl);
            Vector2f cam = new Vector2f(tl.x + 500f, tl.y - 900f);
            where.put("cam", cam);
            pinPlayer(() -> cam);
            wide(4f);
            realTime();
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(target, 30f);
            c.until(() -> count(s, NapalmVolleyEntity.ENTITY_ID) > 0, 1f, "N1 napalm volley entity spawned", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            NapalmVolleyEntity e = plugin(s, NapalmVolleyEntity.ENTITY_ID);
            NapalmField f = e.field;
            c.expect(f.pools.size() == 9, "N1 nine pools (" + f.pools.size() + ")");
            c.note("N1 napalm timing: launch " + f.launchSeconds + " s, reveal " + f.revealSeconds + " s, first land " + f.firstLand + " s, flight " + f.flight + " s");
            NapalmField.Pool q = f.pools.get(0);
            dummy(c, s, "burn", "onslaught_Elite", new Vector2f(q.x, q.y));
            Vector2f far = new Vector2f(where.get("target").x, where.get("target").y + 2200f);
            dummy(c, s, "safe", "onslaught_Elite", far);
            Vector2f c1 = f.cluster(1), mid = new Vector2f((f.clusters[0][0] + f.clusters[1][0] + f.clusters[2][0]) / 3f, (f.clusters[0][1] + f.clusters[1][1] + f.clusters[2][1]) / 3f);
            float out = (float) Math.atan2(c1.y - mid.y, c1.x - mid.x);
            crosser(c, s, "ai", along(c1, out, 900f), along(c1, out + (float) Math.PI, 2500f));
            val.put("aiMin", Float.MAX_VALUE);
            CampaignFleetAPI rec = dummy(c, s, "rec", "onslaught_Elite", new Vector2f(far.x + 1500f, far.y));
            for (FleetMemberAPI m : rec.getFleetData().getMembersListCopy()) m.getRepairTracker().setCR(0.6f);
            CampaignFleetAPI burn = fleet(c, s, "burn");
            val.put("burnLevel", (float) burn.getFleetData().getBurnLevel());
            c.until(() -> e.launched, 1.5f, "N2 napalm shells launched", fx::sample);
        });
        steps.add(c -> {
            c.expect(fx.maxCharge >= 0.5f && fx.shotTimes.size() == 1, "N2 napalm wind-up then one reported shot (charge " + fx.maxCharge + ", shots " + fx.shotTimes.size() + ")");
            c.shot(key + "-launch");
        });
        steps.add(c -> {
            NapalmVolleyEntity e = plugin(sys(c, key), NapalmVolleyEntity.ENTITY_ID);
            c.until(() -> e.revealed && e.field.elapsed >= e.field.revealSeconds + 0.5f, 1f, "N3 napalm warning revealed", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            NapalmVolleyEntity e = plugin(s, NapalmVolleyEntity.ENTITY_ID);
            String mem = MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + ent(s, NapalmVolleyEntity.ENTITY_ID).getId() + "_1";
            c.expect(fleet(c, s, "ai").getMemoryWithoutUpdate().contains(mem), "N3 npc fleet near cluster 1 gets the avoid script (" + mem + ")");
            val.put("aiStart", Misc.getDistance(e.field.cluster(1), fleet(c, s, "ai").getLocation()));
            c.note("N6 crossing npc fleet travel speed " + fleet(c, s, "ai").getTravelSpeed() + " su/s");
            c.shot(key + "-warn");
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            NapalmVolleyEntity e = plugin(s, NapalmVolleyEntity.ENTITY_ID);
            CampaignFleetAPI burn = fleet(c, s, "burn");
            val.put("burnSecs", 0f);
            keep.put("nnEntity", ent(s, NapalmVolleyEntity.ENTITY_ID).getId());
            CampaignFleetAPI rec = fleet(c, s, "rec");
            c.until(() -> e.field.tLand() >= 0f, 1f, "N4 first pool lands", () -> {
                fx.sample();
                cross(e, fleet(c, s, "ai"));
                val.put("cr0", cr(burn));
                val.put("rec0", cr(rec));
            });
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            NapalmVolleyEntity e = plugin(s, NapalmVolleyEntity.ENTITY_ID);
            CampaignFleetAPI burn = fleet(c, s, "burn");
            val.put("lastT", e.field.elapsed);
            CampaignFleetAPI ai = fleet(c, s, "ai");
            c.until(() -> e.field.tLand() >= 1.5f, 1f, "N4 ignition", () -> {
                burnSample(e, burn);
                cross(e, ai);
            });
        });
        steps.add(c -> {
            c.shot(key + "-ignite");
            StarSystemAPI s = sys(c, key);
            NapalmVolleyEntity e = plugin(s, NapalmVolleyEntity.ENTITY_ID);
            CampaignFleetAPI burn = fleet(c, s, "burn");
            CampaignFleetAPI ai = fleet(c, s, "ai");
            c.until(() -> e.field.tLand() >= 5f, 1f, "N5 burn runs", () -> {
                burnSample(e, burn);
                cross(e, ai);
            });
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            NapalmVolleyEntity e = plugin(s, NapalmVolleyEntity.ENTITY_ID);
            CampaignFleetAPI burn = fleet(c, s, "burn"), safe = fleet(c, s, "safe");
            float loss = val.get("cr0") - cr(burn), secs = val.get("burnSecs"), rec = cr(fleet(c, s, "rec")) - val.get("rec0");
            float window = e.field.tLand();
            c.note("N5 burning fleet lost " + loss + " cr over " + secs + " s in the fire (tLand " + window + "); a fleet below max cr recovered " + rec + " in the same time");
            c.expect(secs > 3f, "N5 a fleet on a pool centre is burning (" + secs + " s)");
            float rate = (loss + rec * secs / Math.max(window, 0.01f)) / Math.max(secs, 0.01f);
            c.expect(Math.abs(rate - NapalmVolleyEntity.CR_LOSS_PER_SECOND) < 0.0015f, "N5 burning drains 1% cr per second before normal recovery (" + rate + ", net " + loss / Math.max(secs, 0.01f) + ")");
            c.expect(burnMod(burn), "N5 burning fleet has the x0.5 max burn mod");
            float level = burn.getFleetData().getBurnLevel(), before = val.get("burnLevel");
            c.note("N5 burning fleet burn level " + before + " -> " + level);
            c.expect(level <= before * 0.5f + 0.51f, "N5 max burn halved (" + before + " -> " + level + ")");
            c.expect(cr(safe) > 0.699f && !burnMod(safe), "N5 fleet away from the fire untouched (cr " + cr(safe) + ")");
            float min = val.get("aiMin");
            c.note("N6 crossing npc fleet: " + val.get("aiStart") + " su from cluster 1 at reveal, closest to any cluster " + min + " su, now at " + fleet(c, s, "ai").getLocation() + ", avoid scripts seen " + val.getOrDefault("aiWarned", 0f) + " of 3 (avoid radius 450)");
            c.expect(min > 530f, "N6 npc fleet flying across the volley keeps outside radius + 100 of the clusters (closest " + min + " su, want 550)");
            c.shot(key + "-burn");
        });
        // R: save and load in the middle of the burn
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            NapalmVolleyEntity e = plugin(s, NapalmVolleyEntity.ENTITY_ID);
            keep.put("nnEntity", ent(s, NapalmVolleyEntity.ENTITY_ID).getId());
            val.put("saveElapsed", e.field.elapsed);
            val.put("saveCr", cr(fleet(c, s, "burn")));
            afterLoad = null;
            c.reload();
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken t = s.getEntityById((String) keep.get("nnEntity"));
            c.expect(t != null && t.getCustomPlugin() instanceof NapalmVolleyEntity, "N7 napalm volley survives a save and load");
            NapalmVolleyEntity e = (NapalmVolleyEntity) t.getCustomPlugin();
            c.expect(e.field != null && e.field.pools.size() == 9, "N7 loaded volley keeps its nine pools");
            c.near(e.field.elapsed, val.get("saveElapsed"), 0.5f, "N7 loaded volley keeps its time");
            realTime();
            pinPlayer(() -> where.get("cam"));
            CampaignFleetAPI burn = fleet(c, s, "burn");
            val.put("cr0", cr(burn));
            val.put("burnSecs", 0f);
            val.put("lastT", e.field.elapsed);
            c.until(() -> e.field.tLand() >= 7f, 1f, "N7 burn goes on after the load", () -> burnSample(e, burn));
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            CampaignFleetAPI burn = fleet(c, s, "burn");
            float loss = val.get("cr0") - cr(burn);
            c.expect(loss > 0.005f, "N7 burning fleet still loses cr after the load (" + loss + " over " + val.get("burnSecs") + " s)");
            c.shot(key + "-reload");
            NapalmVolleyEntity e = (NapalmVolleyEntity) s.getEntityById((String) keep.get("nnEntity")).getCustomPlugin();
            c.until(() -> e.field.tLand() >= NapalmField.HEAT_END + 1.5f, 1.5f, "N8 heat ends");
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            CampaignFleetAPI burn = fleet(c, s, "burn");
            NapalmVolleyEntity e = (NapalmVolleyEntity) s.getEntityById((String) keep.get("nnEntity")).getCustomPlugin();
            c.expect(!e.field.isBurning(burn.getLocation(), 0f), "N8 pool no longer burns after HEAT_END");
            c.expect(!burnMod(burn), "N8 max burn mod gone after the heat");
            val.put("cr1", cr(burn));
            c.shot(key + "-smoke");
            CampaignFleetAPI ai = fleet(c, s, "ai");
            c.until(() -> reactionKeys(ai) == 0, 0.3f, "N8 avoid keys expire when the heat ends");
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            c.until(() -> count(s, NapalmVolleyEntity.ENTITY_ID) == 0, 1.5f, "N8 napalm entity expires after the smoke");
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            float now = cr(fleet(c, s, "burn"));
            c.expect(now >= val.get("cr1") - 0.001f, "N8 no cr loss after the heat (" + val.get("cr1") + " -> " + now + ")");
            dropToken(s, key + "_t1");
        });
        lowFiVolley(steps, key, NAPALM, NapalmVolleyEntity.ENTITY_ID, e -> ((NapalmVolleyEntity) e).field.tLand() >= 2f);
    }

    static int reactionKeys(CampaignFleetAPI f) {
        int n = 0;
        for (String k : f.getMemoryWithoutUpdate().getKeys()) if (k.startsWith(MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY)) n++;
        return n;
    }

    // ---------------------------------------------------------------- mortar avoidance

    private static void mortarAvoid(List<Step> steps) {
        String key = "nm";
        steps.add(c -> setup(c, key, MORTAR));
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            st.setDiscoverable(false);
            Vector2f tl = at(st, 0f, 3500f);
            SectorEntityToken target = token(s, "ieart_" + key + "_t1", tl);
            pin(target, () -> tl);
            where.put("target", tl);
            pinPlayer(() -> new Vector2f(tl.x, tl.y - 1200f));
            wide(4f);
            realTime();
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(target, 30f);
            c.until(() -> count(s, projectile(MORTAR)) > 0, 1f, "M1 mortar shells spawned", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            Vector2f tl = where.get("target");
            CampaignFleetAPI ai = crosser(c, s, "mai", new Vector2f(tl.x + 1200f, tl.y), new Vector2f(tl.x - 2500f, tl.y));
            val.put("mMin", Float.MAX_VALUE);
            val.put("mWarned", 0f);
            Set<String> warned = new HashSet<>();
            c.until(() -> count(s, projectile(MORTAR)) == 0, 1.5f, "M2 mortar shells land", () -> {
                fx.sample();
                for (SectorEntityToken t : entities(s, projectile(MORTAR))) {
                    if (!(t.getCustomPlugin() instanceof MortarProjectileEntityPlugin p) || !ai.getMemoryWithoutUpdate().contains(MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + t.getId())) continue;
                    warned.add(t.getId());
                    val.put("mWarned", (float) warned.size());
                    val.put("mMin", Math.min(val.get("mMin"), Misc.getDistance(p.target, ai.getLocation())));
                }
            });
        });
        steps.add(c -> {
            CampaignFleetAPI ai = fleet(c, sys(c, key), "mai");
            float min = val.get("mMin"), want = Setting.ARTILLERY_MORTAR_EXPLOSION_SIZE.value() + 100f;
            c.note("M3 crossing npc fleet warned by " + val.get("mWarned") + " shells, closest to a warned shell's target " + min + " su (want " + want + ")");
            c.expect(val.get("mWarned") > 0f, "M3 npc fleet flying across the mortar target is warned");
            c.expect(min > want - 20f, "M3 warned npc fleet keeps outside radius + 100 of the mortar targets (" + min + ")");
            c.until(() -> reactionKeys(ai) == 0, 0.3f, "M3 mortar avoid keys expire after impact");
        });
        steps.add(c -> {
            dropToken(sys(c, key), key + "_t1");
            unpinAll();
        });
    }

    static void cross(NapalmVolleyEntity e, CampaignFleetAPI ai) {
        if (ai == null || e.field.tLand() < 0f && e.field.elapsed < e.field.revealSeconds) return;
        int warned = 0;
        for (int i = 0; i < 3; i++) {
            val.put("aiMin", Math.min(val.get("aiMin"), Misc.getDistance(e.field.cluster(i), ai.getLocation())));
            if (ai.getMemoryWithoutUpdate().contains(MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + keep.get("nnEntity") + "_" + i)) warned++;
        }
        val.put("aiWarned", Math.max(val.getOrDefault("aiWarned", 0f), warned));
    }

    static void burnSample(NapalmVolleyEntity e, CampaignFleetAPI f) {
        float t = e.field.elapsed, dt = t - val.getOrDefault("lastT", t);
        val.put("lastT", t);
        if (e.field.tLand() > 0f && e.field.isBurning(f.getLocation(), 0f)) val.put("burnSecs", val.get("burnSecs") + dt);
    }

    // ---------------------------------------------------------------- singularity

    private static void singularity(List<Step> steps) {
        String key = "ns";
        steps.add(c -> setup(c, key, SINGULARITY));
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            c.expect(st != null && SINGULARITY.equals(((ArtilleryStationEntityPlugin) st.getCustomPlugin()).getType()), "S1 singularity station spawned");
            st.setDiscoverable(false);
            Vector2f center = at(st, 0f, 3500f);
            where.put("center", center);
            // the target itself sits on the hole and gets swallowed
            CampaignFleetAPI core = dummy(c, s, "core", "onslaught_Elite", center);
            dummy(c, s, "near", "wolf_Assault", new Vector2f(center.x, center.y + 500f));
            dummy(c, s, "edge", "wolf_Assault", new Vector2f(center.x, center.y - 1250f));
            dummy(c, s, "out", "wolf_Assault", new Vector2f(center.x + 1400f, center.y));
            dummy(c, s, "far", "wolf_Assault", new Vector2f(center.x + 2000f, center.y + 400f));
            holder(c, s, "ai", new Vector2f(center.x - 1000f, center.y));
            Vector2f cam = new Vector2f(center.x - 1650f, center.y - 400f);
            where.put("cam", cam);
            pinPlayer(() -> cam);
            wide(4f);
            realTime();
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(core, 30f);
            c.until(() -> count(s, SingularityEntity.ENTITY_ID) > 0, 1f, "S1 singularity entity spawned", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SingularityEntity e = plugin(s, SingularityEntity.ENTITY_ID);
            c.near(Misc.getDistance(e.center, where.get("center")), 0f, 5f, "S1 hole opens on a still target");
            String mem = MortarProjectileEntityPlugin.ARTILLERY_REACTION_SCRIPT_KEY + ent(s, SingularityEntity.ENTITY_ID).getId();
            CampaignFleetAPI ai = fleet(c, s, "ai");
            c.until(() -> ai.getMemoryWithoutUpdate().contains(mem), 0.1f, "S2 npc fleet near the hole gets the avoid script at fire", fx::sample);
        });
        steps.add(c -> {
            SingularityEntity e = plugin(sys(c, key), SingularityEntity.ENTITY_ID);
            c.until(() -> e.elapsed >= SingularityField.BEAM + 0.1f, 1f, "S3 projector link", fx::sample);
        });
        steps.add(c -> {
            c.expect(fx.maxCharge >= 0.5f && fx.shotTimes.size() == 1, "S3 singularity wind-up then one reported shot at the link (charge " + fx.maxCharge + ", shots " + fx.shotTimes.size() + ")");
            c.shot(key + "-link");
            StarSystemAPI s = sys(c, key);
            SingularityEntity e = plugin(s, SingularityEntity.ENTITY_ID);
            Vector2f center = where.get("center"), st = station(s).getLocation();
            float a = (float) Math.atan2(st.y - center.y, st.x - center.x);
            Vector2f mid = new Vector2f(center.x + (float) Math.cos(a) * 500f, center.y + (float) Math.sin(a) * 500f);
            pinPlayer(() -> mid);
            zoom(1f);
            c.until(() -> e.elapsed >= SingularityField.BEAM + 0.3f, 1f, "S3 link at zoom 1", fx::sample);
        });
        steps.add(c -> {
            SingularityEntity le = plugin(sys(c, key), SingularityEntity.ENTITY_ID);
            SingularityField lf = (SingularityField) ReflectionUtils.get("field", le);
            float core = lf == null ? -1f : lf.coreRadius();
            c.expect(le.elapsed < SingularityField.OPEN && core == 0f, "S3 zoom 1 link capture inside the link window (elapsed " + le.elapsed + " s, core radius " + core + ")");
            c.shot(key + "-link-z1");
            pinPlayer(() -> where.get("cam"));
            wide(4f);
            SingularityEntity e = plugin(sys(c, key), SingularityEntity.ENTITY_ID);
            c.until(() -> e.elapsed >= SingularityField.OPEN + 0.6f, 1f, "S4 hole open", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            val.put("aiOpen", Misc.getDistance(where.get("center"), fleet(c, s, "ai").getLocation()));
            c.shot(key + "-open");
            SingularityEntity e = plugin(s, SingularityEntity.ENTITY_ID);
            c.until(() -> e.elapsed >= SingularityField.UNSTABLE + 0.4f, 1f, "S5 hole unstable", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SingularityEntity e = plugin(s, SingularityEntity.ENTITY_ID);
            Vector2f center = where.get("center");
            List<String> eaten = new ArrayList<>();
            for (CampaignFleetAPI f : e.swallowed) eaten.add(f.getName());
            c.note("S5 swallowed " + eaten + "; near " + Misc.getDistance(center, fleet(c, s, "near").getLocation()) + " su, edge " + Misc.getDistance(center, fleet(c, s, "edge").getLocation()) + " su from the centre");
            c.expect(eaten.contains("Arty Dummy core"), "S5 fleet on the hole is swallowed");
            c.expect(eaten.contains("Arty Dummy near") || Misc.getDistance(center, fleet(c, s, "near").getLocation()) < 350f, "S5 fleet 500 su out is pulled in");
            float edge = moved(c, s, "edge"), near = moved(c, s, "near");
            c.expect(edge > 1f && edge < near, "S5 fleet in the fade band is pulled less (" + edge + " vs " + near + " su)");
            c.expect(moved(c, s, "out") < 1f && moved(c, s, "far") < 1f, "S5 fleets outside PULL_RANGE stay (" + moved(c, s, "out") + ", " + moved(c, s, "far") + ")");
            c.near(Misc.getDistance(center, fleet(c, s, "core").getLocation()), 0f, 1f, "S5 swallowed fleet is held on the centre");
            c.shot(key + "-unstable");
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            val.put("coreCr", cr(fleet(c, s, "core")));
            val.put("coreHull", hull(fleet(c, s, "core")));
            keep.put("nsEntity", ent(s, SingularityEntity.ENTITY_ID).getId());
            c.reload();
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken t = s.getEntityById((String) keep.get("nsEntity"));
            c.expect(t != null && t.getCustomPlugin() instanceof SingularityEntity, "S6 singularity survives a save and load");
            SingularityEntity e = (SingularityEntity) t.getCustomPlugin();
            List<String> eaten = new ArrayList<>();
            for (CampaignFleetAPI f : e.swallowed) eaten.add(f.getName());
            c.expect(eaten.contains("Arty Dummy core"), "S6 swallowed fleets kept over the load (" + eaten + ")");
            realTime();
            pinPlayer(() -> where.get("cam"));
            c.until(() -> e.collapsed && e.elapsed >= SingularityField.COLLAPSE + 0.35f, 1f, "S7 collapse");
        });
        steps.add(c -> {
            c.shot(key + "-collapse");
            SingularityEntity e = (SingularityEntity) sys(c, key).getEntityById((String) keep.get("nsEntity")).getCustomPlugin();
            c.until(() -> e.elapsed >= SingularityField.COLLAPSE + 3.6f, 1f, "S8 throws settle");
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            Vector2f center = where.get("center");
            CampaignFleetAPI core = fleet(c, s, "core");
            float coreD = Misc.getDistance(center, core.getLocation());
            c.expect(Math.abs(coreD - SingularityEntity.THROW_SWALLOWED) < 250f, "S8 swallowed fleet thrown " + coreD + " su (want about " + SingularityEntity.THROW_SWALLOWED + ")");
            // storm style strikes always cost cr, the hull hits can land on armor only
            c.expect(cr(core) < val.get("coreCr") - 0.01f, "S8 swallowed fleet damaged (cr " + val.get("coreCr") + " -> " + cr(core) + ", hull " + val.get("coreHull") + " -> " + hull(core) + ")");
            float out = moved(c, s, "out"), want = SingularityEntity.THROW_NEAR * (1f - 1400f / 1700f);
            c.expect(Math.abs(out - want) < want * 0.1f, "S8 fleet at 1400 su thrown " + out + " su (want " + want + ")");
            c.expect(offAngle(c, s, "out", center) < 5f, "S8 throw points away from the hole");
            c.expect(cr(fleet(c, s, "out")) > 0.699f, "S8 only swallowed fleets take damage");
            c.expect(moved(c, s, "far") < 1f, "S8 fleet past THROW_RANGE stays (" + moved(c, s, "far") + ")");
            float start = Misc.getDistance(center, where.get("ai")), open = val.get("aiOpen");
            c.note("S9 npc fleet distance from the hole: " + start + " at fire, " + open + " at open (avoid radius " + SingularityField.PULL_RANGE + ")");
            c.note("S9 npc fleet holding a spot 1000 su from the hole: avoidLocation steers routes, a holding fleet stays");
            c.shot(key + "-after");
            c.until(() -> count(s, SingularityEntity.ENTITY_ID) == 0, 1.5f, "S8 singularity entity expires");
        });
        // the station's own fleet within PULL_RANGE when the target is at min range
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            Vector2f tl = at(st, 0f, Setting.ARTILLERY_MIN_RANGE.value() + 50f);
            SectorEntityToken target = token(s, "ieart_" + key + "_t2", tl);
            pin(target, () -> tl);
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(target, 30f);
            c.until(() -> count(s, SingularityEntity.ENTITY_ID) > 0, 3f, "S10 hole at min range fired", fx::sample);
        });
        steps.add(c -> {
            SingularityEntity e = plugin(sys(c, key), SingularityEntity.ENTITY_ID);
            c.until(() -> e.elapsed > SingularityField.COLLAPSE + 3.6f, 2f, "S10 hole at min range collapses", fx::sample);
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            CampaignFleetAPI sf = stationFleet(s);
            float d = Misc.getDistance(sf, st);
            c.expect(d < 50f && sf.getOrbitFocus() != null, "S10 station fleet stays on its station next to a hole (" + d + " su, orbit " + (sf.getOrbitFocus() != null) + ")");
            c.shot(key + "-station");
            dropToken(s, key + "_t2");
            c.until(() -> count(s, SingularityEntity.ENTITY_ID) == 0, 1.5f, "S10 entity expires");
        });
        // the station look: wind-up, beam and vent at the muzzle, zoomed in on the station
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            // the ai test fleets are valid targets and would draw a second shot into the captures
            clearFleets(s);
            SectorEntityToken st = station(s);
            Vector2f tl = at(st, 0f, 3000f);
            SectorEntityToken target = token(s, "ieart_" + key + "_t3", tl);
            pin(target, () -> tl);
            pinPlayer(() -> at(st, 270f, 110f));
            wideReset();
            zoom(Global.getSector().getCampaignUI().getZoomFactor() / 3f);
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(target, 30f);
            c.until(() -> {
                SingularityEntity e = plugin(s, SingularityEntity.ENTITY_ID);
                return e != null && e.elapsed >= 1.0f;
            }, 1f, "S11 singularity station wind-up", fx::sample);
        });
        steps.add(c -> c.shot(key + "-station-windup"));
        steps.add(c -> {
            SingularityEntity e = plugin(sys(c, key), SingularityEntity.ENTITY_ID);
            c.until(() -> e.elapsed >= 2.0f, 1f, "S11 singularity station beam", fx::sample);
        });
        steps.add(c -> c.shot(key + "-station-beam"));
        steps.add(c -> {
            SingularityEntity e = plugin(sys(c, key), SingularityEntity.ENTITY_ID);
            c.until(() -> e.elapsed >= 4.0f, 1f, "S11 singularity station vent", fx::sample);
        });
        steps.add(c -> {
            c.expect(fx.maxCharge >= 0.5f && fx.shotTimes.size() == 1, "S11 singularity station wind-up then one reported shot (charge " + fx.maxCharge + ", shots at " + fx.shotTimes + " s)");
            c.shot(key + "-station-vent");
        });
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            c.until(() -> count(s, SingularityEntity.ENTITY_ID) == 0, 2f, "S11 entity expires");
        });
        steps.add(c -> {
            dropToken(sys(c, key), key + "_t3");
            zoomReset();
        });
        lowFiVolley(steps, key, SINGULARITY, SingularityEntity.ENTITY_ID, e -> ((SingularityEntity) e).elapsed >= SingularityField.OPEN + 1f);
    }

    // L: the same volley at Low Fidelity draws the sprite fallbacks
    private static void lowFiVolley(List<Step> steps, String key, String type, String entityId, java.util.function.Predicate<Object> ready) {
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            SectorEntityToken st = station(s);
            lowFi(true);
            c.expect(!ArtyShaders.on(), "L " + type + " Low Fidelity turns the shaders off");
            Vector2f tl = at(st, 0f, 3000f);
            SectorEntityToken target = token(s, "ieart_" + key + "_lf", tl);
            pin(target, () -> tl);
            Vector2f cam = new Vector2f(tl.x - 500f, tl.y - 1100f);
            pinPlayer(() -> cam);
            wideReset();
            wide(4f);
            fx = new Fx(st, planet(s, 1));
            attack(st).forceTarget(target, 30f);
            c.until(() -> {
                Object p = plugin(s, entityId);
                return p != null && ready.test(p);
            }, 2f, "L " + type + " low fidelity volley runs", fx::sample);
        });
        steps.add(c -> c.shot(key + "-lowfi"));
        steps.add(c -> {
            StarSystemAPI s = sys(c, key);
            // the forced target stays for 30 days, without it the station refires before the volley ends
            dropToken(s, key + "_lf");
            c.until(() -> count(s, entityId) == 0, 2f, "L " + type + " low fidelity volley ends");
        });
        steps.add(c -> {
            lowFi(false);
            c.expect(ArtyShaders.on(), "L shaders back on at Default Fidelity");
            dropToken(sys(c, key), key + "_lf");
            unpinAll();
            wideReset();
            fastTime();
        });
    }
}
