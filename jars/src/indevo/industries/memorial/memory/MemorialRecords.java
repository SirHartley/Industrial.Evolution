package indevo.industries.memorial.memory;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCampaignEventListener;
import com.fs.starfarer.api.campaign.BattleAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.PlanetAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.ColonyDecivListener;
import com.fs.starfarer.api.campaign.listeners.EconomyTickListener;
import com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI;
import com.fs.starfarer.api.campaign.listeners.PlayerColonizationListener;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.abilities.splitfleet.FleetUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

// lost ships and colonies a Memorial can be dedicated to, newest first; pets come from PetMemorial.remembered
public class MemorialRecords extends BaseCampaignEventListener implements ColonyDecivListener, PlayerColonizationListener, EconomyTickListener {

    public static final int MAX_SHIPS = 200;

    private final List<LostShip> ships = new ArrayList<>();
    private final List<LostColony> colonies = new ArrayList<>();
    // player colony ids at the last economy tick, a takeover has no callback
    private Set<String> owned = new HashSet<>();

    public MemorialRecords() {
        super(true);
    }

    public static MemorialRecords getInstanceOrRegister() {
        ListenerManagerAPI manager = Global.getSector().getListenerManager();
        if (manager.hasListenerOfClass(MemorialRecords.class)) return manager.getListeners(MemorialRecords.class).get(0);

        MemorialRecords records = new MemorialRecords();
        records.owned = playerColonyIds();
        manager.addListener(records);
        return records;
    }

    public List<LostShip> getShips() {
        return ships;
    }

    public List<LostColony> getColonies() {
        return colonies;
    }

    // the global report also comes for battles of detachments; autoresolve reports every round, so members dedupe by id
    @Override
    public void reportBattleOccurred(CampaignFleetAPI primaryWinner, BattleAPI battle) {
        long now = Global.getSector().getClock().getTimestamp();
        for (CampaignFleetAPI fleet : battle.getSnapshotBothSides()) {
            boolean detachment = FleetUtils.isDetachmentFleet(fleet);
            if (!fleet.isPlayerFleet() && !detachment) continue;

            List<FleetMemberAPI> lost = Misc.getSnapshotMembersLost(fleet);
            if (lost.isEmpty()) continue;

            List<CampaignFleetAPI> other = battle.getOtherSideSnapshotFor(fleet);
            CampaignFleetAPI enemy = other == null || other.isEmpty() ? null : battle.getPrimary(other);
            for (FleetMemberAPI member : lost) {
                if (member.isFighterWing() || hasShip(member.getId())) continue;
                ships.add(0, new LostShip(member, fleet, enemy, detachment ? fleet.getName() : null, now));
            }
        }

        while (ships.size() > MAX_SHIPS) ships.remove(ships.size() - 1);
    }

    @Override
    public void reportColonyAboutToBeDecivilized(MarketAPI market, boolean fullyDestroyed) {
        if (market.isPlayerOwned()) lose(market, LostColony.Cause.DECIVILIZED);
    }

    @Override
    public void reportColonyDecivilized(MarketAPI market, boolean fullyDestroyed) {
    }

    @Override
    public void reportPlayerColonizedPlanet(PlanetAPI planet) {
    }

    @Override
    public void reportPlayerAbandonedColony(MarketAPI colony) {
        lose(colony, LostColony.Cause.ABANDONED);
    }

    // a takeover (Knights of Ludd expedition) only sets the faction, so a colony that left the player without a callback is taken
    @Override
    public void reportEconomyTick(int iterIndex) {
        Set<String> now = playerColonyIds();
        for (String id : new ArrayList<>(owned)) {
            if (now.contains(id)) continue;
            MarketAPI market = Global.getSector().getEconomy().getMarket(id);
            if (market != null && !market.isPlayerOwned()) lose(market, LostColony.Cause.TAKEN);
        }
        owned = now;
    }

    @Override
    public void reportEconomyMonthEnd() {
    }

    private void lose(MarketAPI market, LostColony.Cause cause) {
        owned.remove(market.getId());
        colonies.removeIf(c -> c.id.equals(market.getId()));
        colonies.add(0, new LostColony(market, cause, Global.getSector().getClock().getTimestamp()));
    }

    private boolean hasShip(String id) {
        for (LostShip ship : ships) if (ship.id.equals(id)) return true;
        return false;
    }

    private static Set<String> playerColonyIds() {
        Set<String> ids = new HashSet<>();
        for (MarketAPI market : Misc.getPlayerMarkets(true)) if (market.isPlayerOwned()) ids.add(market.getId());
        return ids;
    }
}
