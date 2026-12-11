package indevo.industries.artillery.utils;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Stats;
import com.fs.starfarer.api.impl.campaign.terrain.HyperspaceTerrainPlugin;
import com.fs.starfarer.api.util.Misc;
import com.fs.starfarer.api.util.WeightedRandomPicker;

import java.util.List;

// fleet damage the way vanilla ExplosionEntityPlugin.applyDamageToFleet does it, without its shove
public final class ArtilleryStrike {

    private ArtilleryStrike() {
    }

    // fraction: vanilla explosion damage level, 0.1 low, 0.3 medium, 0.6 high, 0.9 extreme
    public static void damage(CampaignFleetAPI fleet, float fraction, String id, String desc) {
        damage(fleet, fraction, 1f, false, id, desc);
    }

    // scale and shielding (CORONA_EFFECT_MULT) multiply each strike after the STORM_MAX_STRIKE_DAMAGE cap, which flattens fraction for small ships
    public static void damage(CampaignFleetAPI fleet, float fraction, float scale, boolean shielded, String id, String desc) {
        if (fleet == null || !fleet.isAlive() || fraction <= 0f || scale <= 0f) return;
        List<FleetMemberAPI> members = fleet.getFleetData().getMembersListCopy();
        if (members.isEmpty()) return;

        if (fleet.isInCurrentLocation() && Misc.getDistance(fleet, Global.getSector().getPlayerFleet()) < HyperspaceTerrainPlugin.STORM_STRIKE_SOUND_RANGE) {
            Global.getSoundPlayer().playSound("gate_explosion_fleet_impact", 1f, 0.5f + 0.5f * fraction * scale, fleet.getLocation(), Misc.ZERO);
        }

        WeightedRandomPicker<FleetMemberAPI> picker = new WeightedRandomPicker<>();
        for (FleetMemberAPI member : members) {
            float w = 1f;
            if (member.isFrigate()) w *= 0.1f;
            if (member.isDestroyer()) w *= 0.2f;
            if (member.isCruiser()) w *= 0.5f;
            picker.add(member, w);
        }

        int strikes = picker.getItems().size();
        for (int i = 0; i < strikes; i++) {
            FleetMemberAPI member = picker.pick();
            if (member == null) return;

            float crPerDep = member.getDeployCost();
            float suppliesPerDep = member.getStats().getSuppliesToRecover().getModifiedValue();
            if (suppliesPerDep <= 0 || crPerDep <= 0) return;
            float suppliesPer100CR = suppliesPerDep / Math.max(0.01f, crPerDep);

            float strikeSupplies = (250f + suppliesPer100CR) * 0.5f * fraction;
            float strikeDamage = Math.min(strikeSupplies / suppliesPer100CR * (0.75f + (float) Math.random() * 0.5f), HyperspaceTerrainPlugin.STORM_MAX_STRIKE_DAMAGE) * scale;
            if (shielded) strikeDamage *= shielding(member);
            if (strikeDamage <= 0) continue;

            float crDamage = Math.min(member.getRepairTracker().getBaseCR(), strikeDamage);
            if (crDamage > 0) member.getRepairTracker().applyCREvent(-crDamage, id, desc);

            float hitStrength = member.getStats().getArmorBonus().computeEffective(member.getHullSpec().getArmorRating());
            int hits = Math.max(1, (int) (strikeDamage / 0.1f));
            for (int j = 0; j < hits; j++) member.getStatus().applyDamage(hitStrength);

            if (member.getStatus().getHullFraction() < 0.01f) {
                member.getStatus().setHullFraction(0.01f);
                picker.remove(member);
            } else {
                picker.setWeight(picker.getItems().indexOf(member), picker.getWeight(member) * 0.5f);
            }
        }
    }

    // hull fraction per second times solar shielding on every ship, stops at 1% hull; adds the repair rate since repairs keep running, as burnCR adds recovery
    // never applyHullFractionDamage: each call also hits armor with 2x the armor rating, so a per frame burn strips armor in a second
    public static void burnHull(CampaignFleetAPI fleet, float fractionPerSecond, float amount) {
        float days = Global.getSector().getClock().convertToDays(amount);
        for (FleetMemberAPI member : fleet.getFleetData().getMembersListCopy()) {
            float shielding = shielding(member);
            if (shielding <= 0f) continue;

            float loss = fractionPerSecond * amount * shielding;
            if (member.canBeRepaired()) loss += member.getRepairTracker().getRepairRatePerDay() * days;
            float hull = member.getStatus().getHullFraction();
            loss = Math.min(loss, hull - 0.01f);
            if (loss > 0f) member.getStatus().setHullFraction(hull - loss);
        }
    }

    // cr fraction per second times solar shielding of every ship; adds the recovery rate so recovery stops, as in a star corona
    public static void burnCR(CampaignFleetAPI fleet, float fractionPerSecond, float amount, String id, String desc) {
        float days = Global.getSector().getClock().convertToDays(amount);
        for (FleetMemberAPI member : fleet.getFleetData().getMembersListCopy()) {
            float shielding = shielding(member);
            if (shielding <= 0f) continue;

            float recovery = member.getStats().getBaseCRRecoveryRatePercentPerDay().getModifiedValue();
            float loss = Math.min(member.getRepairTracker().getBaseCR(), fractionPerSecond * amount * shielding + recovery * days * 0.01f);
            if (loss > 0f) member.getRepairTracker().applyCREvent(-loss, id, desc);
        }
    }

    private static float shielding(FleetMemberAPI member) {
        return member.getStats().getDynamic().getValue(Stats.CORONA_EFFECT_MULT);
    }
}
