package indevo.utils;

import com.fs.starfarer.api.BaseModPlugin;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.PluginPick;
import com.fs.starfarer.api.campaign.*;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.FullName;
import com.fs.starfarer.api.characters.ImportantPeopleAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.combat.MissileAIPlugin;
import com.fs.starfarer.api.combat.MissileAPI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.impl.campaign.econ.impl.MilitaryBase;
import com.fs.starfarer.api.impl.campaign.ids.Conditions;
import com.fs.starfarer.api.impl.campaign.ids.Factions;
import com.fs.starfarer.api.impl.campaign.ids.Industries;
import com.fs.starfarer.api.impl.campaign.intel.contacts.ContactIntel;
import com.fs.starfarer.api.impl.campaign.intel.deciv.DecivTracker;
import com.fs.starfarer.api.impl.campaign.submarkets.BaseSubmarketPlugin;
import com.fs.starfarer.api.impl.campaign.terrain.AsteroidSource;
import com.fs.starfarer.api.loading.IndustrySpecAPI;
import com.fs.starfarer.api.util.Misc;
import data.scripts.weapons.ai.IndEvo_missileProjectileAI;
import data.scripts.weapons.ai.IndEvo_concussiveProjectileAI;
import data.scripts.weapons.ai.IndEvo_dangerMineAI;
import data.scripts.weapons.combatEntities.IndEvo_DangerMines;
import data.scripts.weapons.ai.IndEvo_mortarProjectileAI;
import indevo.abilities.skills.scripts.AdminGovernTimeTracker;
import indevo.abilities.splitfleet.OrbitFocus;
import indevo.abilities.splitfleet.SplinterFleetCampignPlugin;
import indevo.abilities.splitfleet.listeners.DetachmentAbilityAdder;
import indevo.abilities.splitfleet.listeners.DetachmentPayroll;
import indevo.achievements.listeners.AchievementCampaignListener;
import indevo.ambience.shuttletraffic.renderers.ShuttleTrafficRenderer;
import indevo.exploration.meteor.renderers.MeteorTrailRenderer;
import indevo.exploration.meteor.renderers.RogueRockDustRenderer;
import indevo.config.PlayerSettings;
import indevo.config.Setting;
import indevo.dialogue.beacons.dialogue.BeaconDialogueListener;
import indevo.dialogue.research.listeners.*;
import indevo.dialogue.research.scripts.RefitUIOpenChecker;
import indevo.economy.listeners.RelicBuildTimeReductionButtonAdder;
import indevo.economy.listeners.RelicSpeedUpOptionProvider;
import indevo.economy.listeners.TechMiningRelicOptionProvider;
import indevo.economy.listeners.ResourceConditionApplicator;
import indevo.exploration.gacha.GachaStationCampaignPlugin;
import indevo.exploration.gacha.GachaStationSpawner;
import indevo.exploration.fog.FogWeatherManager;
import indevo.exploration.meteor.MeteorSwarmManager;
import indevo.exploration.meteor.scripts.TutorialEncounterScript;
import indevo.exploration.minefields.conditions.MineFieldCondition;
import indevo.exploration.minefields.listeners.InterdictionPulseAbilityListener;
import indevo.exploration.minefields.listeners.RecentJumpListener;
import indevo.exploration.salvage.utils.IndEvo_SalvageSpecialAssigner;
import indevo.exploration.stations.DerelictStationPlacer;
import indevo.ids.Ids;
import indevo.industries.compatibility.AotdManager;
import indevo.industries.academy.plugins.AcademyOptionProvider;
import indevo.industries.engineeringhub.plugins.EngineeringHubOptionProvider;
import indevo.industries.artillery.listener.WatchtowerFactionResetListener;
import indevo.industries.artillery.renderers.DetectionRenderer;
import indevo.industries.artillery.scripts.EyeIndicatorScript;
import indevo.industries.artillery.saveshim.ArtilleryTypeSaveShim;
import indevo.industries.artillery.utils.ArtilleryStationPlacer;
import indevo.industries.assembler.listeners.DepositMessage;
import indevo.industries.changeling.industry.population.RuralPolitySubIndustry;
import indevo.industries.changeling.listener.ChangelingApplyListener;
import indevo.industries.changeling.listener.ManagedDemocracyNexerelinListenerPlugin;
import indevo.industries.changeling.listener.MarineLossAmplifcationHullmodEffectListener;
import indevo.industries.changeling.plugins.ChangelingMiningOptionProvider;
import indevo.industries.changeling.plugins.ChangelingPopulationOptionProvider;
import indevo.industries.changeling.plugins.ChangelingRefiningOptionProvider;
import indevo.industries.changeling.plugins.CorporateGovernanceCampaignPlugin;
import indevo.industries.courierport.listeners.ShippingManager;
import indevo.industries.courierport.plugin.CourierPortOptionProvider;
import indevo.industries.derelicts.listeners.AncientLabCommoditySwitchOptionProvider;
import indevo.industries.derelicts.plugins.AncientLabRelicOptionProvider;
import indevo.industries.derelicts.plugins.RemoveIndustryOptionWarningProvider;
import indevo.industries.derelicts.plugins.RiftGenOptionProvider;
import indevo.industries.derelicts.utils.RuinsManager;
import indevo.industries.embassy.listeners.AmbassadorPersonManager;
import indevo.industries.embassy.scripts.HostileActivityEventSubRegisterListener;
import indevo.industries.relay.listener.RelayNetworkBrain;
import indevo.industries.warehouses.plugin.WarehouseAddSubmarketOptionProvider;
import indevo.industries.memorial.memory.MemorialRecords;
import indevo.industries.memorial.plugins.DedicateMemorialOptionProvider;
import indevo.industries.museum.plugins.MuseumManageParadeOptionProvider;
import indevo.industries.orbitalworks.plugins.OrbitalWorksSlotOptionProvider;
import indevo.industries.orbitalworks.scripts.OrbitalWorksSlotManager;
import indevo.industries.warehouses.plugin.WarehouseRemoveSubmarketOptionProvider;
import indevo.industries.petshop.PetLongevity;
import indevo.industries.petshop.codex.PetCodex;
import indevo.industries.petshop.memory.PetData;
import indevo.industries.petshop.memory.PetDataRepo;
import indevo.industries.petshop.plugins.PetCampaignPlugin;
import indevo.industries.petshop.plugins.PetCenterOptionProvider;
import indevo.industries.petshop.renderers.WakeRiderRenderer;
import indevo.industries.relay.industry.MilitaryRelay;
import indevo.industries.ruinfra.listener.RuinfraOnDecivListener;
import indevo.industries.ruinfra.utils.DerelictInfrastructurePlacer;
import indevo.industries.salvageyards.listeners.SalvageDronesBattleListener;
import indevo.industries.salvageyards.plugins.SalvageYardsOptionProvider;
import indevo.industries.senate.plugins.SenateOptionProvider;
import indevo.industries.worldwonder.plugins.ShieldVisualsOptionProvider;
import indevo.industries.worldwonder.plugins.WorldWonderAltImageOptionProvider;
import indevo.industries.worldwonder.plugins.WorldWonderTexChangeOptionProvider;
import indevo.items.consumables.fleet.FleetConsumableInventoryManager;
import indevo.items.consumables.listeners.*;
import indevo.items.installable.SpecialItemEffectsRepo;
import indevo.items.listeners.ShipComponentLootManager;
import indevo.items.listeners.SpecialItemDropsListener;
import indevo.items.listeners.VPCLootResolver;
import indevo.skillshot.SkillshotFramework;
import indevo.submarkets.IndustrySubmarkets;
import indevo.utils.helper.MiscIE;
import indevo.utils.timers.RaidTimeout;
import indevo.utils.timers.TimeTracker;
import indevo.utils.trails.MagicCampaignTrailPlugin;
import indevo.utils.ui.DevZoomReadout;
import indevo.utils.update.NewGameIndustryPlacer;
import org.dark.shaders.light.LightData;
import org.dark.shaders.util.ShaderLib;
import org.dark.shaders.util.TextureData;
import org.lazywizard.lazylib.MathUtils;
import org.lwjgl.util.vector.Vector2f;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static indevo.ids.Ids.ACADEMY_MARKET_ID;

public class ModPlugin extends BaseModPlugin {
    public static void log(String Text) {
        if (Global.getSettings().isDevMode()) Global.getLogger(ModPlugin.class).info(Text);
    }

    @Override
    public void onApplicationLoad() {
        PlayerSettings.install();

        boolean hasGraphicsLib = Global.getSettings().getModManager().isModEnabled("shaderLib");
        if (hasGraphicsLib) {
            ShaderLib.init();
            LightData.readLightDataCSV("data/lights/IndEvo_lights.csv");
            TextureData.readTextureDataCSV("data/lights/IndEvo_textures.csv");
        }

        //Warehouses.adjustWormholeAnchorSpec();
        SpecialItemEffectsRepo.addItemEffectsToVanillaRepo();
        AotdManager.lockProductionItems();
    }

    @Override
    public void onAboutToStartGeneratingCodex() {
        super.onAboutToStartGeneratingCodex();

        var path = "graphics/icons/cargo/IndEvo_consumable_nanites.png";
        try {
            Global.getSettings().loadTexture(path);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

        //todo add the codex stuff and make own cat for consumables
    }

    @Override
    public void onCodexDataGenerated() {
        super.onCodexDataGenerated();
        PetCodex.install();
    }

    @Override
    public void onGameLoad(boolean newGame) {
        PlayerSettings.install();

        //dev
        devActions(Global.getSettings().isDevMode() && false);

        //core
        createAcademyMarket();
        setListenersIfNeeded();
        setScriptsIfNeeded();
        IndustrySubmarkets.removeOrphans();

        ResourceConditionApplicator.applyResourceConditionToAllMarkets();
        loadTransientMemory();
        OrbitFocus.removeUnusedOrbitFoci();

        //balance and spec changes

        addTypePrefaceToIndustrySpecs();

        LocatorSystemRatingUpdater.updateAllSystems();
        resetDerelictRep();

        PlayerSettings.applyCampaignSettings();
        if (newGame && Setting.PETS.enabled()) addLordFoogRep();
        if (Setting.PETS.enabled()) PetLongevity.placeSyringes();

        // temporary save shim, delete with indevo.industries.artillery.saveshim
        ArtilleryTypeSaveShim.run(newGame);
    }

    public void devActions(boolean active){
        if (active) {

            StarSystemAPI sys = Global.getSector().getPlayerFleet().getStarSystem();
            CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();

            CargoAPI newCargo = Global.getFactory().createCargo(true);
            for (MarketAPI m : Misc.getPlayerMarkets(true)) {
                newCargo.addAll(Misc.getStorageCargo(m));
                Misc.getStorageCargo(m).clear();
                ((BaseSubmarketPlugin) Misc.getStorage(m)).setCargo(newCargo);
            }

            if (sys != null && !sys.isHyperspace()) {

                Global.getSector().addScript(new TutorialEncounterScript());

                Vector2f startPoint = MathUtils.getPointOnCircumference(sys.getCenter().getLocation(), 30000, Misc.getAngleInDegrees(sys.getCenter().getLocation(), fleet.getLocation()) - 90f);
                Vector2f endPoint = MathUtils.getPointOnCircumference(sys.getCenter().getLocation(), 30000, Misc.getAngleInDegrees(sys.getCenter().getLocation(), fleet.getLocation()) + 90f);
                //sys.addScript(new StandardSwarmSpawner(sys, 2, 2, startPoint, fleet.getLocation(), endPoint, 4000f, System.currentTimeMillis()));

                //fleet.addScript(new YeetScript(fleet, new Vector2f(30000,-30000)));
            }

//            PersonAPI admin = OfficerManagerEvent.createAdmin(Global.getSector().getPlayerFaction(), 0, new Random());
//            admin.getStats().setSkillLevel("indevo_Micromanagement", 1);
//            Global.getSector().getCharacterData().addAdmin(admin);
            //CrucibleSpawner.spawn();



            //y.setLocation(Global.getSector().getPlayerFleet().getLocation().x, Global.getSector().getPlayerFleet().getLocation().y);

            /*
            t.addScript(new CampaignAttackScript(t, CampaignAttackScript.TYPE_RAILGUN));

            SubspaceSystem.gen();

            for (FleetMemberAPI m : Global.getSector().getPlayerFleet().getFleetData().getMembersListCopy()){
                Pet.cycleToCustomVariant(m);
                m.getVariant().addPermaMod("IndEvo_handBuilt");
            }

            for (PetData d : PetDataRepo.getAll()){
                Global.getSector().getPlayerFleet().getCargo().addSpecial(new SpecialItemData(ItemIds.PET_CHAMBER, d.id), 1);
            }*/
        }

    }

    public void addLordFoogRep(){
        String id = "foogAristo";
        String marketId = "athulf";
        MarketAPI market = Global.getSector().getEconomy().getMarket(marketId);

        if (market == null) return;

        ImportantPeopleAPI ip = Global.getSector().getImportantPeople();
        if (ip.getPerson(id) != null) return;

        PersonAPI person = market.getFaction().createRandomPerson(FullName.Gender.FEMALE);
        person.setId(id);
        person.setRankId("aristocrat");
        person.setPostId("Knight of Foog");
        person.setPortraitSprite("graphics/portraits/indevo_persean_aristocrat.png");
        person.setFaction(Factions.PERSEAN);

        market.getCommDirectory().addPerson(person);
        market.addPerson(person);
        ip.addPerson(person);
        ip.getData(person).getLocation().setMarket(market);
        ip.checkOutPerson(person, "permanent_staff");
    }

    public void addTypePrefaceToIndustrySpecs(){
        for (IndustrySpecAPI spec : Global.getSettings().getAllIndustrySpecs()){
            String preface = "Type: ";
            if (spec.getDesc().startsWith(preface)) continue;

            List<String> tagList = new ArrayList<>();
            if (spec.getTags().contains("industrial")) tagList.add("industrial");
            if (spec.getTags().contains("rural")) tagList.add("rural");
            if (spec.getTags().contains("military")
                    || spec.getTags().contains("patrol")
                    || spec.getTags().contains("command")
                    || spec.getTags().contains(Industries.TAG_GROUNDDEFENSES)
                    || spec.getTags().contains(Industries.TAG_STATION)
                    || spec.getNewPluginInstance(Global.getFactory().createMarket(Misc.genUID(), "", 1)) instanceof MilitaryBase) tagList.add("military");

            if (tagList.isEmpty()) continue;

            StringBuilder type = new StringBuilder();

            for (String tag : tagList){
                if (!type.isEmpty() && tagList.get(tagList.size()-1).equals(tag)) type.append(", ");
                type.append(Misc.ucFirst(tag));
            }

            type.insert(0, preface).append("\n\n");
            spec.setDesc(type + spec.getDesc());
        }
    }

    @Override
    public void onNewGame() {
        // lunalib calls no listener for a save in the new game settings panel
        PlayerSettings.reload();
    }

    @Override
    public void onNewGameAfterEconomyLoad() {
        super.onNewGameAfterEconomyLoad();

        LocatorSystemRatingUpdater.updateAllSystems();
        RuinsManager.forceCleanCoreRuins();
        NewGameIndustryPlacer.run();
        ArtilleryStationPlacer.placeDerelictArtilleries();
        ArtilleryStationPlacer.placeCoreWorldArtilleries();
        GachaStationSpawner.spawn();
        //CrucibleSpawner.spawn();
        createAcademyMarket();

        if (Setting.ENABLE_DERELICTS.enabled()) {
            new DerelictStationPlacer().init();
            new IndEvo_SalvageSpecialAssigner().init();
        }

        spawnMineFields();
        DerelictInfrastructurePlacer.placeRuinedInfrastructure();
        RuinsManager.placeIndustrialRuins();

        //ConverterRepRestetter.resetConverterRep();
    }

    protected Map<SectorEntityToken, LocationAPI> mines = new HashMap<>();

    @Override
    public void beforeGameSave() {
        super.beforeGameSave();
        SkillshotFramework.reset();

        mines.clear();

        for (LocationAPI loc : Global.getSector().getAllLocations()) {
            for (SectorEntityToken mine : new ArrayList<>(loc.getEntitiesWithTag("IndEvo_Mine"))) {
                //count++;
                AsteroidSource source = Misc.getAsteroidSource(mine);
                if (source == null || !mine.getMemoryWithoutUpdate().isEmpty()) {
                    if (source != null) {
                        source.reportAsteroidPersisted(mine);
                        Misc.clearAsteroidSource(mine);
                    }

                } else {
                    this.mines.put(mine, loc);
                    loc.removeEntity(mine);
                }
            }
        }
    }

    @Override
    public void afterGameSave() {
        restoreRemovedEntities();
    }

    @Override
    public void onGameSaveFailed() {
        restoreRemovedEntities();
    }

    protected void restoreRemovedEntities() {
        if (!Setting.ENABLE_MINEFIELDS.enabled()) return;

        for (SectorEntityToken mine : mines.keySet()) {
            mines.get(mine).addEntity(mine);
        }
        mines.clear();
    }

    public void spawnMineFields() {
        if (Global.getSector().getEconomy().getMarket("culann") == null || !Setting.ENABLE_MINEFIELDS.enabled())
            return;

        MarketAPI m = Global.getSector().getEconomy().getMarket("culann");
        m.addCondition("IndEvo_mineFieldCondition");

        m = Global.getSector().getEconomy().getMarket("chicomoztoc");
        m.getMemoryWithoutUpdate().set(MineFieldCondition.NO_ADD_BELT_VISUAL, true);
        m.addCondition("IndEvo_mineFieldCondition");

        m = Global.getSector().getEconomy().getMarket("kantas_den");
        m.getMemoryWithoutUpdate().set(MineFieldCondition.NO_ADD_BELT_VISUAL, true);
        m.addCondition("IndEvo_mineFieldCondition");
    }

    @Override
    public PluginPick<MissileAIPlugin> pickMissileAI(MissileAPI missile, ShipAPI launchingShip) {
        if (missile.getProjectileSpecId().equals("IndEvo_mortar_projectile"))
            return new PluginPick<>(new IndEvo_mortarProjectileAI(missile, launchingShip), CampaignPlugin.PickPriority.MOD_SPECIFIC);
        if (missile.getProjectileSpecId().equals("IndEvo_missile_projectile"))
            return new PluginPick<>(new IndEvo_missileProjectileAI(missile, launchingShip), CampaignPlugin.PickPriority.MOD_SPECIFIC);
        if (missile.getProjectileSpecId().equals("IndEvo_concussive_projectile"))
            return new PluginPick<>(new IndEvo_concussiveProjectileAI(missile, launchingShip), CampaignPlugin.PickPriority.MOD_SPECIFIC);
        if (missile.getProjectileSpecId().equals(IndEvo_DangerMines.PROJECTILE_ID))
            return new PluginPick<>(new IndEvo_dangerMineAI(), CampaignPlugin.PickPriority.MOD_SPECIFIC);

        return super.pickMissileAI(missile, launchingShip);
    }

    private void createAcademyMarket() {
        if (Global.getSector().getEconomy().getMarket(ACADEMY_MARKET_ID) == null
                && Global.getSector().getEntityById("station_galatia_academy") != null) {

            log("Creating academy market");

            MarketAPI market = Global.getFactory().createMarket(ACADEMY_MARKET_ID, "Galatia Academy", 3);
            market.setHidden(true);
            market.getMemoryWithoutUpdate().set(ContactIntel.NO_CONTACTS_ON_MARKET, true);
            market.getMemoryWithoutUpdate().set(DecivTracker.NO_DECIV_KEY, true);

            market.setFactionId(Factions.INDEPENDENT);
            market.setSurveyLevel(MarketAPI.SurveyLevel.NONE);
            market.addCondition(Conditions.POPULATION_3);

            market.addIndustry(Industries.POPULATION);
            market.addIndustry(Ids.ACADEMY);

            market.setPrimaryEntity(Global.getSector().getEntityById("station_galatia_academy"));
            Global.getSector().getEconomy().addMarket(market, false);
        }
    }

    private void loadTransientMemory() {
        indevo.items.memory.VPCCommodityRepo.getAll();
        MiscIE.getVayraBossShips();
        MiscIE.getPrismBossShips();

        MiscIE.getCSVSetFromMemory(Ids.EMBASSY_LIST);
        MiscIE.getCSVSetFromMemory(Ids.ORDER_LIST);
        MiscIE.getCSVSetFromMemory(Ids.PRINT_LIST);
        MiscIE.getCSVSetFromMemory(Ids.REVERSE_LIST);
        MiscIE.getCSVSetFromMemory(Ids.SHIPPING_LIST);
        MiscIE.getCSVSetFromMemory(Ids.BUREAU_LIST);
        MiscIE.getCSVSetFromMemory(Ids.RUIND_LIST);
        MiscIE.getCSVSetFromMemory(Ids.CLOUD_LIST);
        MiscIE.getCSVSetFromMemory(Ids.LAB_LIST);
        MiscIE.getCSVSetFromMemory(Ids.TREE_LIST);
        MiscIE.getCSVSetFromMemory(Ids.RURAL_LIST);
        MiscIE.getCSVSetFromMemory(Ids.ARCOLOGIES_LIST);
        MiscIE.getCSVSetFromMemory(Ids.ARCOLOGIES_COND_LIST);
        MiscIE.getCSVSetFromMemory(Ids.ACADEMY_SKILL_LIST);
        MiscIE.getCSVSetFromMemory(Ids.RIFT_BLOCKED_SYSTEMS_LIST);
        MiscIE.getCSVSetFromMemory(Ids.RIFT_BLOCKING_ENTITIES_LIST);
    }

    private void setListenersIfNeeded() {
        SpecialItemEffectsRepo.initEffectListeners();
        ResourceConditionApplicator.register();
        DepositMessage.register();
        AmbassadorPersonManager.register();
        RaidTimeout.register();
        ShipComponentLootManager.PartsCargoInterceptor.register();
        DoritoGunFoundChecker.register();
        ShipComponentLootManager.PartsLootAdder.register();
        AmbassadorPersonManager.checkAmbassadorPresence.register();
        RuinsManager.DerelictRuinsPlacer.register();
        RuinsManager.ResolveRuinsToUpgradeListener.register();
        ShippingManager.getInstanceOrRegister();
        DetachmentAbilityAdder.register();
        DetachmentPayroll.register();
        LocatorSystemRatingUpdater.register();
        ConsumableItemDropListener.register();
        ConsumableItemMarketAdder.register();
        ConsumableAbilityAdder.register();
        SpecialItemDropsListener.register();
        VPCLootResolver.register();
        RecentJumpListener.register();
        SpooferItemKeypressListener.register();
        InterdictionPulseAbilityListener.register();
        WorldWonderAltImageOptionProvider.register();
        WorldWonderTexChangeOptionProvider.register();
        MemorialRecords.getInstanceOrRegister();
        DedicateMemorialOptionProvider.register();
        ChangelingApplyListener.register();
        ChangelingPopulationOptionProvider.register();
        ChangelingMiningOptionProvider.register();
        ChangelingRefiningOptionProvider.register();
        AncientLabCommoditySwitchOptionProvider.register();
        AncientLabRelicOptionProvider.register();
        PetCenterOptionProvider.register();
        PetCodex.register();
        RuralPolitySubIndustry.RuralPolityTooltipAdder.register();
        RuralPolitySubIndustry.RuralPolityImageChanger.register();
        RuinfraOnDecivListener.register();
        MarineLossAmplifcationHullmodEffectListener.register();
        WatchtowerFactionResetListener.register();
        HyperspaceTopoProgressChecker.register();
        AdminGovernTimeTracker.getInstanceOrRegister();
        SlowShipInFleetChecker.register();
        AutopulseUseChecker.register();
        RefitUIOpenChecker.register();
        CamouflageRefitListener.register();
        HasUniqueShipChecker.register();
        CorruptedNanoforgeChecker.register();
        SingularityProjectChecker.register();
        ItemPatternChecker.register();
        SalvageYardsOptionProvider.register();
        SalvageDronesBattleListener.register();
        CourierPortOptionProvider.register();
        SenateOptionProvider.register();
        AcademyOptionProvider.register();
        RiftGenOptionProvider.register();
        SkillshotFramework.register();
        FleetConsumableInventoryManager.register();
        if (Global.getSettings().getModManager().isModEnabled("nexerelin")) ManagedDemocracyNexerelinListenerPlugin.register();
        BeaconDialogueListener.register();
        HostileActivityEventSubRegisterListener.register();
        ShieldVisualsOptionProvider.register();
        MilitaryRelay.RelayItemRemovalButtonListener.register();
        MeteorSwarmManager.register();
        MeteorTrailRenderer.register();
        RogueRockDustRenderer.register();
        FogWeatherManager.register();
        ShuttleTrafficRenderer.register();
        WakeRiderRenderer.register();
        DetectionRenderer.register();
        AchievementCampaignListener.register();
        RemoveIndustryOptionWarningProvider.register();
        WarehouseAddSubmarketOptionProvider.register();
        WarehouseRemoveSubmarketOptionProvider.register();
        MuseumManageParadeOptionProvider.register();
        RelicBuildTimeReductionButtonAdder.register();
        EngineeringHubOptionProvider.register();
        OrbitalWorksSlotManager.getInstanceOrRegister();
        OrbitalWorksSlotOptionProvider.register();
        RelicSpeedUpOptionProvider.register();
        TechMiningRelicOptionProvider.register();
        SurveyDataTooltipAmender.register();
        RelayNetworkBrain.getInstanceOrRegister();
        DevZoomReadout.register();

        //DistressCallManager.getInstanceOrRegister();
        //HullmodTimeTracker.getInstanceOrRegister();
    }

    private void setScriptsIfNeeded() {
        //Scripts:
        Global.getSector().registerPlugin(new SplinterFleetCampignPlugin());
        Global.getSector().registerPlugin(new GachaStationCampaignPlugin());
        Global.getSector().registerPlugin(new CorporateGovernanceCampaignPlugin());
        Global.getSector().registerPlugin(new PetCampaignPlugin());

        if (!Global.getSector().hasScript(TimeTracker.class)) {
            Global.getSector().addScript(new TimeTracker());
        }

        MagicCampaignTrailPlugin.register();
        EyeIndicatorScript.register();
    }

    public void resetDerelictRep() {
        for (FactionAPI f : Global.getSector().getAllFactions()) {
            if (f.isShowInIntelTab()) f.setRelationship(Ids.DERELICT_FACTION_ID, -1);
            else f.setRelationship(Ids.DERELICT_FACTION_ID, 1);
        }

        Global.getSector().getPlayerFaction().setRelationship(Ids.DERELICT_FACTION_ID, -1);

        //just to make sure
        Global.getSector().getFaction(Factions.DERELICT).setRelationship("ML_bounty", 1);

        if (Global.getSettings().getModManager().isModEnabled("swp")) {
            Global.getSector().getFaction(Factions.DERELICT).setRelationship("famous_bounty", 1);
        }
    }
}
