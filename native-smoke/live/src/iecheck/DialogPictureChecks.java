package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.InteractionDialogAPI;
import indevo.industries.petshop.plugins.PetsDialogPlugin;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;

// the market planet picture keeps its size after the Animal Center panel; hide and show stretched it to the 500 x 400 text panel
public final class DialogPictureChecks {
    private static final String OPTION = "IndEvo_openPetCenter";

    private DialogPictureChecks() {
    }

    private static InteractionDialogAPI dialog() {
        return Global.getSector().getCampaignUI().getCurrentInteractionDialog();
    }

    // the showPlanetInfo picture, the only dialog child with a getMinPlanetRadius getter
    private static Object picture() {
        InteractionDialogAPI dialog = dialog();
        if (dialog == null) return null;
        for (Object child : Ui.children(dialog)) if (size(child, "getMinPlanetRadius") >= 0f) return child;
        return null;
    }

    private static float size(Object node, String getter) {
        if (node == null) return -1f;
        try {
            MethodHandle handle = MethodHandles.privateLookupIn(node.getClass(), MethodHandles.lookup()).findVirtual(node.getClass(), getter, MethodType.methodType(float.class));
            return (float) handle.invoke(node);
        } catch (Throwable t) {
            return -1f;
        }
    }

    private static String describe(Object picture) {
        return picture == null ? "none" : (int) size(picture, "getWidth") + " x " + (int) size(picture, "getHeight");
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            c.keepDialog(true);
            c.expect(Global.getSector().getCampaignUI().showInteractionDialog(Global.getSector().getEconomy().getMarket("jangala").getPrimaryEntity()), "the market dialog of Jangala opens");
            c.frames(60);
        });
        steps.add(c -> {
            Object picture = picture();
            c.expect(picture != null, "the market dialog shows the planet picture");
            c.note("planet picture on open: " + describe(picture));
            c.put("pictureWidth", size(picture, "getWidth"));
            c.put("pictureHeight", size(picture, "getHeight"));
            c.expect(dialog().getOptionPanel().hasOption(OPTION), "the market menu offers Visit the Animal Center");
            c.shot("picture-before");
        });
        steps.add(c -> {
            dialog().getPlugin().optionSelected("Visit the Animal Center", OPTION);
            c.frames(120);
        });
        steps.add(c -> {
            c.expect(dialog().getPlugin() instanceof PetsDialogPlugin, "the Animal Center panel is open");
            c.shot("picture-panel");
        });
        steps.add(c -> c.key("Escape"));
        steps.add(c -> c.frames(90));
        steps.add(c -> {
            c.expect(dialog() != null && !(dialog().getPlugin() instanceof PetsDialogPlugin), "Return hands the dialog back to the market menu");
            Object picture = picture();
            float width = (Float) c.get("pictureWidth"), height = (Float) c.get("pictureHeight");
            c.expect(picture != null && size(picture, "getWidth") == width && size(picture, "getHeight") == height,
                    "the planet picture keeps its size (" + (int) width + " x " + (int) height + " on open, " + describe(picture) + " after)");
            c.expect("You decide to...".equals(dialog().getPromptText()), "the menu prompt is back (" + dialog().getPromptText() + ")");
            c.shot("picture-after");
        });
        steps.add(c -> {
            if (dialog() != null) dialog().dismiss();
            c.keepDialog(false);
            c.frames(30);
        });
        return steps;
    }
}
