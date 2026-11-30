package indevo.dialogue.research.dialogue;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CargoPickerListener;
import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.dialogue.research.ResearchProjectTemplateRepo;
import org.apache.log4j.Logger;

public class ResearchProjectDonationCargoPicker {

    public static final Logger log = Global.getLogger(ResearchProjectDonationCargoPicker.class);

    public static String getStackId(CargoStackAPI stack) {
        switch (stack.getType()) {
            case RESOURCES:
                return stack.getCommodityId();
            case WEAPONS:
                return stack.getWeaponSpecIfWeapon().getWeaponId();
            case FIGHTER_CHIP:
                return stack.getFighterWingSpecIfWing().getId();
            case SPECIAL:
                return stack.getSpecialDataIfSpecial().getId();
            case NULL:
                return null;
        }

        return null;
    }

    public static float getPointsPerItem(ResearchProject project, CargoStackAPI stack) {
        float points = 0f;
        for (RequiredItem item : project.getRequiredItems()) points += item.getPoints(stack);

        return points;
    }

    public static void init(ResearchProjectDialoguePlugin plugin, String id) {
        final float width = 310;
        InteractionDialogAPI dialog = plugin.dialog;
        final ResearchProject project = ResearchProjectTemplateRepo.RESEARCH_PROJECTS.get(id);

        final CargoAPI allowedItemsInPlayerCargo = Global.getFactory().createCargo(false);

        for (CargoStackAPI stack : Global.getSector().getPlayerFleet().getCargo().createCopy().getStacksCopy()) {
            if (getPointsPerItem(project, stack) > 0f) allowedItemsInPlayerCargo.addFromStack(stack);
        }

        dialog.showCargoPickerDialog("Select items to hand in", "Confirm", "Cancel", false, width, allowedItemsInPlayerCargo, new CargoPickerListener() {
            public void pickedCargo(CargoAPI cargo) {

                if (!cargo.isEmpty()) {
                    ResearchProject.Progress progress = project.getProgress();

                    CargoAPI playerCargo = Global.getSector().getPlayerFleet().getCargo();

                    for (CargoStackAPI stack : cargo.getStacksCopy()) {
                        float num = stack.getSize();
                        float pointsPerItem = getPointsPerItem(project, stack);
                        if (pointsPerItem <= 0f) continue;

                        float totalPointsFromStack = num * pointsPerItem;
                        if (project.allowsOverflow()) {
                            Global.getSector().getPlayerFleet().getCargo().removeItems(stack.getType(), stack.getData(), stack.getSize());
                            progress.points += totalPointsFromStack;
                            continue;
                        }

                        float requiredPointsToFinish = project.getRequiredPoints() - progress.points;
                        //2/4 = 0.75 round up = 1
                        float neededWeaponsToFinish = (float) Math.ceil(requiredPointsToFinish / pointsPerItem);

                        //lower or equal
                        if (requiredPointsToFinish >= totalPointsFromStack) {
                            playerCargo.removeItems(stack.getType(), stack.getData(), stack.getSize());
                            progress.points += totalPointsFromStack;

                        } else if (FishRequiredItem.isContainer(stack)) {
                            float wholeContainers = (float) Math.floor(requiredPointsToFinish / pointsPerItem);
                            playerCargo.removeItems(stack.getType(), stack.getData(), wholeContainers);
                            progress.points += wholeContainers * pointsPerItem;

                            float rest = requiredPointsToFinish - wholeContainers * pointsPerItem;
                            if (rest > 0f) progress.points += FishRequiredItem.takeFromContainer(playerCargo, stack, rest);

                            //higher, remove only what is needed
                        } else {
                            playerCargo.removeItems(stack.getType(), stack.getData(), neededWeaponsToFinish);
                            progress.points += neededWeaponsToFinish * pointsPerItem;
                        }

                        if (progress.points >= project.getRequiredPoints()) {
                            break;
                        }
                    }

                    if (progress.points >= project.getRequiredPoints()) {
                        Global.getSoundPlayer().playUISound("ui_objective_constructed", 1f, 1f);
                    }

                    ResearchProjectDialoguePlugin.getCurrentDialoguePlugin().refreshCustomPanel();
                }
            }

            public void cancelledCargoSelection() {
            }

            public void recreateTextPanel(TooltipMakerAPI panel, CargoAPI cargo, CargoStackAPI pickedUp, boolean pickedUpFromSource, CargoAPI combined) {
                float opad = 10f;
                //panel.addImage("cargo_loading", width * 1f, 3f);
                panel.addSectionHeading("Select the items you would like to donate.", Alignment.MID, opad);
                if (project.allowsOverflow()) panel.addPara("All selected items will be handed in. Progress past %s carries over to the next reward.", opad, Misc.getHighlightColor(), "100%");
                else panel.addPara("If more items than required are handed in, the excess will remain with you.", opad, Misc.getGrayColor());
                panel.addPara("", opad);

                panel.setGridFontDefault();
                panel.beginGridFlipped(300, 1, 100f, 10f);

                int i = 0;
                float total = 0f;

                for (CargoStackAPI stack : cargo.getStacksCopy()) {
                    if (stack.getSize() < 1) continue;

                    float points = getPointsPerItem(project, stack);
                    float progress = (points / project.getRequiredPoints()) * stack.getSize();
                    total += progress;

                    String percentPerItem = Math.abs(Math.floor(total * 100f)) + "%";

                    if (i < 10) {
                        panel.addToGrid(0, i, (int) stack.getSize() + "x " + stack.getDisplayName(), percentPerItem);
                        i++;
                    }
                }

                panel.addGrid(opad);
                if (i > 9) {
                    panel.addPara("... and " + (cargo.getStacksCopy().size() - 10) + " more.", 3f);
                }
                panel.setParaFontDefault();

                panel.addPara("Total progress: %s", opad, Misc.getPositiveHighlightColor(), Math.abs(Math.floor(total * 100f)) + "%");
            }
        });
    }

}
