package indevo.console;

import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import indevo.abilities.splitfleet.FleetUtils;
import indevo.abilities.splitfleet.dialogue.FleetStatus;
import indevo.abilities.splitfleet.fleetManagement.Behaviour;
import indevo.abilities.splitfleet.fleetManagement.DetachmentMemory;
import org.lazywizard.console.BaseCommand;
import org.lazywizard.console.CommonStrings;
import org.lazywizard.console.Console;

public class DetachmentCommand implements BaseCommand {
    private static final String SYNTAX = "Use indevo_detachment list, indevo_detachment recall <slot> or indevo_detachment merge <slot>.";

    @Override
    public CommandResult runCommand(String args, CommandContext context) {
        if (!context.isInCampaign()) {
            Console.showMessage(CommonStrings.ERROR_CAMPAIGN_ONLY);
            return CommandResult.WRONG_CONTEXT;
        }

        String[] parts = args.trim().toLowerCase().split("\\s+");

        if (parts[0].equals("list")) {
            for (int slot : DetachmentMemory.SLOTS) Console.showMessage(slot + ": " + describe(DetachmentMemory.getDetachment(slot)));
            return CommandResult.SUCCESS;
        }

        if (parts.length < 2 || !(parts[0].equals("recall") || parts[0].equals("merge"))) {
            Console.showMessage(SYNTAX);
            return CommandResult.BAD_SYNTAX;
        }

        int slot;
        try {
            slot = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            Console.showMessage(SYNTAX);
            return CommandResult.BAD_SYNTAX;
        }

        if (!DetachmentMemory.SLOTS.contains(slot) || !DetachmentMemory.isDetachmentActive(slot)) {
            Console.showMessage("No detachment in slot " + slot + ".");
            return CommandResult.ERROR;
        }

        CampaignFleetAPI fleet = DetachmentMemory.getDetachment(slot);

        if (parts[0].equals("merge")) {
            FleetUtils.mergeDetachment(slot);
            Console.showMessage(fleet.getName() + " merged into your fleet.");
        } else {
            Behaviour.setReturning(fleet, true);
            Console.showMessage(fleet.getName() + " is returning to your fleet.");
        }

        return CommandResult.SUCCESS;
    }

    private static String describe(CampaignFleetAPI fleet) {
        if (fleet == null) return "empty";

        String state = FleetStatus.getStateName(Behaviour.getFleetBehaviour(fleet, false));
        if (state == null) state = String.valueOf(Behaviour.getFleetBehaviour(fleet, true)).toLowerCase();

        String location = fleet.getContainingLocation() != null ? fleet.getContainingLocation().getName() : "nowhere";
        return fleet.getName() + ", " + fleet.getFleetData().getNumMembers() + " ships, " + state + ", in " + location;
    }
}
