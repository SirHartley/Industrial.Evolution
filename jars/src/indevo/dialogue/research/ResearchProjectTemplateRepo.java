package indevo.dialogue.research;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.campaign.rules.MemoryAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.impl.campaign.ids.Drops;
import com.fs.starfarer.api.impl.campaign.ids.Items;
import com.fs.starfarer.api.impl.campaign.intel.events.ht.HyperspaceTopographyEventIntel;
import com.fs.starfarer.api.impl.campaign.procgen.SalvageEntityGenDataSpec;
import com.fs.starfarer.api.impl.campaign.rulecmd.salvage.SalvageEntity;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.dialogue.research.dialogue.DropDataCreator;
import indevo.dialogue.research.dialogue.FishRequiredItem;
import indevo.dialogue.research.dialogue.RedeemRequirement;
import indevo.dialogue.research.dialogue.RequiredItem;
import indevo.dialogue.research.dialogue.ResearchProject;
import indevo.dialogue.research.dialogue.ResearchProjectDialoguePlugin;
import indevo.dialogue.research.hullmods.CamouflageFieldEmitter;
import indevo.dialogue.research.intel.HyperspaceTopographyProjectFactor;
import indevo.dialogue.research.listeners.AutopulseUseChecker;
import indevo.dialogue.research.listeners.CorruptedNanoforgeChecker;
import indevo.dialogue.research.listeners.DoritoGunFoundChecker;
import indevo.dialogue.research.listeners.HasUniqueShipChecker;
import indevo.dialogue.research.listeners.SingularityProjectChecker;
import indevo.dialogue.research.listeners.SlowShipInFleetChecker;
import indevo.ids.Ids;
import indevo.ids.ItemIds;
import indevo.industries.artillery.entities.ArtilleryStationEntityPlugin;
import indevo.industries.artillery.industry.ArtilleryStation;
import indevo.industries.compatibility.AotdManager;
import indevo.industries.petshop.memory.PetDataRepo;
import indevo.utils.ModPlugin;

import java.util.*;

public class ResearchProjectTemplateRepo {

    public static Map<String, ResearchProject> RESEARCH_PROJECTS = new HashMap<String, ResearchProject>() {{

        put(Ids.PROJ_MORGANA, new ResearchProject(Ids.PROJ_MORGANA,
                "Project Morgana", 250, false) {

            @Override
            public boolean display() {
                return HasUniqueShipChecker.isDone();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addHullmods(CamouflageFieldEmitter.ID, 1);
                return c;
            }

            @Override
            public void addTooltipOutputOnCompletion(TooltipMakerAPI tooltip) {
                tooltip.addPara("I told you it'd work.", 10f);
                tooltip.addPara("  - Ruddy the Greatest, Scientist (esq.)", Misc.getGrayColor(), 3f);
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(ItemIds.RARE_PARTS, CargoAPI.CargoItemType.RESOURCES, 1f));
                list.add(new RequiredItem(ItemIds.TRANSMITTER, CargoAPI.CargoItemType.SPECIAL, 150f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A one-off project headed by an eccentric scientist trying to make what amounts to a stealth field. Unlikely to succeed.";
            }

            @Override
            public String getShortDesc() {
                return "They see, but they do not realize. Hide in plain sight, because sensors are not eyes.";
            }
        });

        put(Ids.PROJ_PULSE, new ResearchProject(Ids.PROJ_PULSE, "Project Pulse", 4, false) {

            @Override
            public boolean display() {
                return AutopulseUseChecker.isGunFound();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addWeapons("hartpulse", 2);
                c.addSpecial(new SpecialItemData(Items.WEAPON_BP, "hartpulse"), 1);

                return c;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem("autopulse", CargoAPI.CargoItemType.WEAPONS, 1f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A one-off project by an intern that thinks the autopulse is not cool enough. Most people think he is right. Most people also consider doing something about it a massive waste of funds.";
            }

            @Override
            public String getShortDesc() {
                return "Autopulse is a neat gun. It's also boring and ugly. Let's change that!";
            }

            @Override
            public void addTooltipOutputOnCompletion(TooltipMakerAPI tooltip) {
                super.addTooltipOutputOnCompletion(tooltip);

                tooltip.addPara("Ah yes, the autopulse. The autopulse for Hartley. The autopulse made especially for Hartley, Hartley's autopulse... that autopulse.", 10f);
            }
        });

        put(Ids.PROJ_SONIC, new ResearchProject(Ids.PROJ_SONIC,
                "Project Sonic", 5000, false) {

            @Override
            public boolean display() {
                return Global.getSector().getMemoryWithoutUpdate().getBoolean(SlowShipInFleetChecker.MEM_KEY);
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addHullmods(Ids.DRIVE_PROTOCOLS, 1);
                return c;
            }

            @Override
            public void addTooltipOutputOnCompletion(TooltipMakerAPI tooltip) {
                tooltip.addPara("Gotta go fast, as they say.", 10f);
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(Commodities.FUEL, CargoAPI.CargoItemType.RESOURCES, 1f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A one-off project investigating alternative drive field parameters, aiming to balance speed and drive signature.";
            }

            @Override
            public String getShortDesc() {
                return "The fat don't run, they waddle. Applies to some ships as well. Let's fix it.";
            }
        });


        put(Ids.PROJ_PROSPECTOR, new ResearchProject(Ids.PROJ_PROSPECTOR,
                "Project Prospector", 100, true) {

            public static final int POINTS_ON_COMPLETION = 75;

            @Override
            public boolean display() {
                HyperspaceTopographyEventIntel intel = HyperspaceTopographyEventIntel.get();

                if (intel == null) return false;
                int progress = intel.getProgress();
                return progress > 100 && progress < 1000;
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addSpecial(new SpecialItemData(Items.TOPOGRAPHIC_DATA, null), 1);

                HyperspaceTopographyEventIntel.addFactorCreateIfNecessary(new HyperspaceTopographyProjectFactor(POINTS_ON_COMPLETION), null);

                return c;
            }

            @Override
            public void addTooltipOutputOnCompletion(TooltipMakerAPI tooltip) {
                tooltip.addPara(HyperspaceTopographyEventIntel.get().getSmallDescriptionTitle() + " progress gained: %s points", 10f, Misc.getPositiveHighlightColor(), "" + POINTS_ON_COMPLETION);
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                //outputs 50k so needs 100k input for 5% progress
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(Commodities.SURVEY_DATA_1, CargoAPI.CargoItemType.RESOURCES, 1f));
                list.add(new RequiredItem(Commodities.SURVEY_DATA_2, CargoAPI.CargoItemType.RESOURCES, 3f));
                list.add(new RequiredItem(Commodities.SURVEY_DATA_3, CargoAPI.CargoItemType.RESOURCES, 5f));
                list.add(new RequiredItem(Commodities.SURVEY_DATA_4, CargoAPI.CargoItemType.RESOURCES, 10f));
                list.add(new RequiredItem(Commodities.SURVEY_DATA_5, CargoAPI.CargoItemType.RESOURCES, 30f));

                if (Global.getSettings().getModManager().isModEnabled("sun_perilous_expanse")) list.add(new RequiredItem("sun_data", CargoAPI.CargoItemType.RESOURCES, 1f));
                list.addAll(FishRequiredItem.getAll());

                return list;
            }

            @Override
            public String getLongDesc() {
                return "An ongoing project researching the influence of topological data on hyperspace wells. Completing it will provide insights on hyperspace topology.";
            }

            @Override
            public String getShortDesc() {
                return "Further your knowledge of the ethereal by contributing data about the mundane.";
            }
        });

        put(Ids.PROJ_NAVI, new ResearchProject(Ids.PROJ_NAVI,
                "Project Navi", 200, false) {

            @Override
            public boolean display() {
                return Setting.PETS.enabled();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addSpecial(new SpecialItemData(ItemIds.PET_CHAMBER, "fairy"), 1);

                return c;
            }

            @Override
            public void addTooltipOutputOnCompletion(TooltipMakerAPI tooltip) {
                tooltip.addPara(Misc.ucFirst("The " + PetDataRepo.get("fairy").species) + " will now be available for purchase at the " + Global.getSettings().getIndustrySpec(Ids.PET_STORE).getName(), 10f);
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(ItemIds.RARE_PARTS, CargoAPI.CargoItemType.RESOURCES, 1f));
                list.add(new RequiredItem(ItemIds.PARTS, CargoAPI.CargoItemType.RESOURCES, 0.1f));
                list.add(new RequiredItem(Items.DRONE_REPLICATOR, CargoAPI.CargoItemType.SPECIAL, 200f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A one-off project attempting to create clockwork-mechanical life by a graduate student. While this may not instill confidence, remember that better things have come from worse circumstances in the past.";
            }

            @Override
            public String getShortDesc() {
                return "Hey! Hey! Hey! Captain! You want a fairy, right? Right? Hey!";
            }
        });

        put(Ids.PROJ_LONGEVITY, new ResearchProject(Ids.PROJ_LONGEVITY, "Project Methuselah", 50, true) {

            @Override
            public boolean display() {
                return Setting.PETS.enabled();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addSpecial(new SpecialItemData(ItemIds.LONGEVITY_SYRINGE, null), 1);

                return c;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(ItemIds.RARE_PARTS, CargoAPI.CargoItemType.RESOURCES, 1f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "An ongoing project of the biology department, rebuilding a pre-Collapse cell repair formula for animals. Each round of relic components pays for the equipment that makes one more Longevity Syringe.";
            }

            @Override
            public String getShortDesc() {
                return "The department cat has outlived four professors. We would like to know why.";
            }
        });

        put(Ids.PROJ_SNOWBLIND, new ResearchProject(Ids.PROJ_SNOWBLIND,
                "Project Snowblind", 4, false) {

            @Override
            public boolean display() {
                return DoritoGunFoundChecker.isGunFound();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addWeapons("IndEvo_cryoartillery", 2);
                c.addSpecial(new SpecialItemData(Items.WEAPON_BP, "IndEvo_cryoartillery"), 1);

                return c;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem("cryoflux", CargoAPI.CargoItemType.WEAPONS, 2f));
                list.add(new RequiredItem("cryoblaster", CargoAPI.CargoItemType.WEAPONS, 2f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A one-off project attempting to unravel the secrets of the artifact-tech cryogenic weapons. Completion may give access to exotic firing solutions.";
            }

            @Override
            public String getShortDesc() {
                return "An attempt to reverse engineer the surreal freezing capabilities of the artifact weapons. What could go wrong?";
            }
        });

        put(Ids.PROJ_SPITFIRE, new ResearchProject(Ids.PROJ_SPITFIRE, "Project Spitfire", 4, false) {

            @Override
            public boolean display() {
                return DoritoGunFoundChecker.isGunFound();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addWeapons("IndEvo_degrader", 3);
                c.addSpecial(new SpecialItemData(Items.WEAPON_BP, "IndEvo_degrader"), 1);

                return c;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem("amsrm", CargoAPI.CargoItemType.WEAPONS, 1.5f));
                list.add(new RequiredItem("resonatormrm", CargoAPI.CargoItemType.WEAPONS, 2f));
                list.add(new RequiredItem("disintegrator", CargoAPI.CargoItemType.WEAPONS, 2f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A one-off project attempting to unravel the secrets of the artifact-tech anti-armor weapons. Completion may give access to exotic firing solutions.";
            }

            @Override
            public String getShortDesc() {
                return "Nothing can punch through armor like a Disintegrator, and the Galatian Academy already has customers lining up for the results of this project.";
            }
        });

        put(Ids.PROJ_EUREKA, new ResearchProject(Ids.PROJ_EUREKA, "Project Eureka", 4, false) {

            @Override
            public boolean display() {
                return DoritoGunFoundChecker.isGunFound();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addWeapons("IndEvo_causalitygun", 1);
                c.addSpecial(new SpecialItemData(Items.WEAPON_BP, "IndEvo_causalitygun"), 1);

                return c;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem("disintegrator", CargoAPI.CargoItemType.WEAPONS, 2f));
                list.add(new RequiredItem("rifttorpedo", CargoAPI.CargoItemType.WEAPONS, 4f));
                list.add(new RequiredItem("realitydisruptor", CargoAPI.CargoItemType.WEAPONS, 4f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "Behold, death.";
            }

            @Override
            public String getShortDesc() {
                return "There used to be a saying, that some things should best be left untouched. Used to. Reality shall bend to our will.";
            }
        });

        put(Ids.PROJ_PARALLAX, new ResearchProject(Ids.PROJ_PARALLAX, "Project Parallax", 4, false) {

            @Override
            public boolean display() {
                return DoritoGunFoundChecker.isGunFound();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addWeapons("IndEvo_pulsedcarbine", 3);
                c.addSpecial(new SpecialItemData(Items.WEAPON_BP, "IndEvo_pulsedcarbine"), 1);

                return c;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem("minipulser", CargoAPI.CargoItemType.WEAPONS, 1.5f));
                list.add(new RequiredItem("shockrepeater", CargoAPI.CargoItemType.WEAPONS, 1.5f));
                list.add(new RequiredItem("vpdriver", CargoAPI.CargoItemType.WEAPONS, 4f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A one-off project attempting to unravel the secrets of the artifact-tech projectile weapons. Completion may give access to exotic firing solutions.";
            }

            @Override
            public String getShortDesc() {
                return "The possibilities of this new tech are endless - as is the profit, once the Academy manages to get the components to cooperate.";
            }
        });

        put(Ids.PROJ_KEYHOLE, new ResearchProject(Ids.PROJ_KEYHOLE, "Project Keyhole", 4, false) {

            @Override
            public boolean display() {
                return DoritoGunFoundChecker.isGunFound();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addWeapons("IndEvo_riftgun", 3);
                c.addSpecial(new SpecialItemData(Items.WEAPON_BP, "IndEvo_riftgun"), 1);

                return c;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem("riftlance", CargoAPI.CargoItemType.WEAPONS, 1.5f));
                list.add(new RequiredItem("shockrepeater", CargoAPI.CargoItemType.WEAPONS, 1.5f));
                list.add(new RequiredItem("amsrm", CargoAPI.CargoItemType.WEAPONS, 1.5f));
                list.add(new RequiredItem("riftbeam", CargoAPI.CargoItemType.WEAPONS, 2f));
                list.add(new RequiredItem("riftcascade", CargoAPI.CargoItemType.WEAPONS, 4f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A one-off project attempting to unravel the secrets of the artifact-tech rift weapons. Completion may give access to exotic firing solutions.";
            }

            @Override
            public String getShortDesc() {
                return "The most common of the arcane tech that recently surfaced is still leagues ahead of anything contemporary. Once reverse engineered, this will make a fine addition to any collection.";
            }
        });

        put(Ids.PROJ_SPYGLASS, new ResearchProject(Ids.PROJ_SPYGLASS, "Project Spyglass", 500, true) {

            @Override
            public boolean display() {
                return true;
            }

            @Override
            public CargoAPI getRewards() {
                List<Random> randomList = getRandomForProj(Ids.PROJ_SPYGLASS); //Anti-save-scum

                List<SalvageEntityGenDataSpec.DropData> dropRandom = new ArrayList<>();

                dropRandom.add(DropDataCreator.createPaidDropData(Drops.AI_CORES2, 3));
                dropRandom.add(DropDataCreator.createPaidDropData(Drops.AI_CORES3, 2));
                dropRandom.add(DropDataCreator.createPaidDropData("blueprints_low", 4));
                dropRandom.add(DropDataCreator.createPaidDropData("indEvo_tech", 4));
                dropRandom.add(DropDataCreator.createPaidDropData(Drops.ANY_HULLMOD_MEDIUM, 4));
                dropRandom.add(DropDataCreator.createPaidDropData("rare_tech_low", 1));

                //create 5 rolls and return the best

                float max = 0f;
                CargoAPI extra = null;
                for (Random r : randomList) {
                    CargoAPI cargo = SalvageEntity.generateSalvage(r, 1f, 1f, 1f, 1f, null, dropRandom);

                    float val = 0f;
                    for (CargoStackAPI stack : cargo.getStacksCopy()) {
                        val += stack.getBaseValuePerUnit() * stack.getSize();
                    }

                    ModPlugin.log("drop value " + val);

                    if (val > max) {
                        extra = cargo;
                        max = val;
                    }
                }

                //1% chance to reward 9.999 units of a random, cheap weapon like vulcans
                //Add a stupid flavour text like "Look man, we don't know what else to do with that, the boss has a serious hoarding problem"
                if (new Random().nextFloat() > 0.99) {
                    extra.clear();
                    extra.addWeapons("vulcan", 9999);
                }

                return extra;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(ItemIds.RARE_PARTS, CargoAPI.CargoItemType.RESOURCES, 1f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "An ongoing project trading relic components for artifact-level inventory no longer needed by the Academy. Who knows what you'll get?";
            }

            @Override
            public String getShortDesc() {
                return "You bring us some old junk, and we trade it for stuff we got lying around. Sound fair?";
            }
        });

        put(Ids.PROJ_MJOLNIR, new ResearchProject(Ids.PROJ_MJOLNIR, "Project Mjölnir", 120, true) {

            @Override
            public boolean display() {
                return Setting.CONSUMABLE_RESEARCH.enabled();
            }

            @Override
            public CargoAPI getRewards() {
                List<Random> randomList = getRandomForProj(Ids.PROJ_TRANSISTOR); //Anti-save-scum

                List<SalvageEntityGenDataSpec.DropData> dropRandom = new ArrayList<>();
                dropRandom.add(DropDataCreator.createPaidDropData("indEvo_missiles_always", 5));
                Random random = randomList.get(0);

                return SalvageEntity.generateSalvage(random, 1f, 1f, 1f, 1f, null, dropRandom);
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(ItemIds.RARE_PARTS, CargoAPI.CargoItemType.RESOURCES, 1f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "The weapons department has missile stockpiles exceeded only by Hegemony arsenal stations, and they will gladly trade them for relics. You will not be getting a receipt, naturally.";
            }

            @Override
            public String getShortDesc() {
                return "Look, we do not call it \"illegal weapons trading\". It's a cross-donation, okay?";
            }
        });

        put(Ids.PROJ_TRANSISTOR, new ResearchProject(Ids.PROJ_TRANSISTOR, "Project Transistor", 80, true) {

            @Override
            public boolean display() {
                return true;
            }

            @Override
            public CargoAPI getRewards() {
                List<Random> randomList = getRandomForProj(Ids.PROJ_TRANSISTOR); //Anti-save-scum

                List<SalvageEntityGenDataSpec.DropData> dropRandom = new ArrayList<>();
                dropRandom.add(DropDataCreator.createPaidDropData("indEvo_consumables_always", 5));
                Random random = randomList.get(0);

                return SalvageEntity.generateSalvage(random, 1f, 1f, 1f, 1f, null, dropRandom);
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(ItemIds.RARE_PARTS, CargoAPI.CargoItemType.RESOURCES, 1f));

                return list;
            }

            @Override
            public String getLongDesc() {
                return "A clear display of the mercantile spirit of the academy, this \"research project\" is really just trading new consumable items for relic components. It's a solid deal.";
            }

            @Override
            public String getShortDesc() {
                return "Five brand new pieces of tech for random scrap you picked up! Greatest deal of your life, right?";
            }
        });

        put(Ids.PROJ_REFORGE, new ResearchProject(Ids.PROJ_REFORGE, "Project Reforge", 500, false) {

            @Override
            public boolean display() {
                return CorruptedNanoforgeChecker.isDone();
            }

            @Override
            public CargoAPI getRewards() {
                CargoAPI c = Global.getFactory().createCargo(true);
                c.addSpecial(new SpecialItemData(Items.PRISTINE_NANOFORGE, null), 1);
                return c;
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(ItemIds.RARE_PARTS, CargoAPI.CargoItemType.RESOURCES, 1f));
                return list;
            }

            @Override
            public RedeemRequirement getRedeemRequirement() {
                return new RedeemRequirement(Items.CORRUPTED_NANOFORGE, CargoAPI.CargoItemType.SPECIAL, 1);
            }

            @Override
            public String getRedeemLore() {
                return "Beneath the corrupted nanoforge's burnt-out assemblers, its pattern archive remains intact. Relic components could restore the machinery needed to read it.";
            }

            @Override
            public String getLongDesc() {
                return "Restore a Corrupted Nanoforge using Relic Components. Deliver the nanoforge from fleet cargo when the research is complete.";
            }

            @Override
            public String getShortDesc() {
                return "Restore a Corrupted Nanoforge to pristine condition.";
            }
        });

        put(Ids.PROJ_SINGULARITY, new ResearchProject(Ids.PROJ_SINGULARITY, "Project Charybdis", 10, false) {

            @Override
            public boolean display() {
                return SingularityProjectChecker.isVisible();
            }

            @Override
            public CargoAPI getRewards() {
                return Global.getFactory().createCargo(true);
            }

            @Override
            public List<RequiredItem> getRequiredItems() {
                List<RequiredItem> list = new ArrayList<>();
                list.add(new RequiredItem(Items.SHROUDED_SUBSTRATE, CargoAPI.CargoItemType.SPECIAL, 1f));
                list.add(new RequiredItem(Items.SHROUDED_LENS, CargoAPI.CargoItemType.SPECIAL, 5f));
                list.add(new RequiredItem(Items.SHROUDED_THUNDERHEAD, CargoAPI.CargoItemType.SPECIAL, 5f));
                list.add(new RequiredItem(Items.SHROUDED_MANTLE, CargoAPI.CargoItemType.SPECIAL, 8f));
                return list;
            }

            @Override
            public void onRedeem() {
                ArtilleryStation.unlock(ArtilleryStationEntityPlugin.TYPE_SINGULARITY);
            }

            @Override
            public void addTooltipOutputOnCompletion(TooltipMakerAPI tooltip) {
                tooltip.addPara("The %s can now be built on colonies with a Domain Artillery Station.", 10f, Misc.getHighlightColor(), "Singularity Artillery");
                tooltip.addPara("It is perfectly safe, provided nobody stands in front of it. Or near it.", 10f);
                tooltip.addPara("  - Lead Physicist, Gravitational Hazards Lab", Misc.getGrayColor(), 3f);
            }

            @Override
            public String getLongDesc() {
                return "A project to rebuild the projector of the Domain's singularity artillery, powered by dweller technology. The academy has vacated a remote annex station for this work - none of the departments neighbouring the weapon labs would have agreed to host the project otherwise.";
            }

            @Override
            public String getShortDesc() {
                return "The Domain kept black holes on a leash as guard dogs. Would you like a guard dog?";
            }
        });

        for (String itemId : AotdManager.PRODUCTION_ITEMS) {
            ItemPatternProject project = new ItemPatternProject(itemId);
            put(project.getId(), project);
        }
    }};

    public static List<Random> getRandomForProj(String id) {
        String key = "$IndEvo_ProjRand_" + id;
        MemoryAPI mem = Global.getSector().getMemoryWithoutUpdate();

        if (mem.contains(key)) return (List<Random>) mem.get(key);
        else {
            List<Random> l = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                Random r = new Random();
                l.add(r);
            }

            mem.set(key, l);
            return l;
        }
    }

    public static int getNumProjectsPlayerCanContribute() {
        int i = 0;
        CargoAPI playerCargo = Global.getSector().getPlayerFleet().getCargo();
        OUTER:
        for (Map.Entry<String, ResearchProject> proj : RESEARCH_PROJECTS.entrySet()) {
            if (proj.getValue().display() && !proj.getValue().getProgress().redeemed) {
                for (RequiredItem item : proj.getValue().getRequiredItems()) {
                    if (ResearchProjectDialoguePlugin.getQuantity(playerCargo, item) > 0) {
                        i++;
                        continue OUTER;
                    }
                }
            }
            ;
        }

        return i;
    }
}
