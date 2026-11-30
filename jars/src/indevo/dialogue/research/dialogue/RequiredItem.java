package indevo.dialogue.research.dialogue;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CargoStackAPI;

public class RequiredItem {
    public String id;
    public CargoAPI.CargoItemType type;
    public float points;

    public RequiredItem(String id, CargoAPI.CargoItemType type, float pointsPerItem) {
        this.id = id;
        this.type = type;
        this.points = pointsPerItem;
    }

    public boolean matches(CargoStackAPI stack) {
        return stack.getType() == type && id.equals(ResearchProjectDialoguePlugin.getStackItemId(stack));
    }

    public float getQuantity(CargoStackAPI stack) {
        return matches(stack) ? stack.getSize() : 0f;
    }

    public float getPoints(CargoStackAPI stack) {
        return matches(stack) ? points : 0f;
    }

    public String getName() {
        return getName(type, id);
    }

    public String getSprite() {
        return getSprite(type, id);
    }

    public static String getName(CargoAPI.CargoItemType type, String id) {
        return switch (type) {
            case RESOURCES -> Global.getSettings().getCommoditySpec(id).getName();
            case WEAPONS -> Global.getSettings().getWeaponSpec(id).getWeaponName();
            case FIGHTER_CHIP -> Global.getSettings().getFighterWingSpec(id).getWingName();
            case SPECIAL -> Global.getSettings().getSpecialItemSpec(id).getName();
            default -> throw new IllegalStateException("Unsupported item type " + type + " for " + id);
        };
    }

    // weapons show the turret sprite, the vanilla cargo icon is a composite the api does not expose
    public static String getSprite(CargoAPI.CargoItemType type, String id) {
        return switch (type) {
            case RESOURCES -> Global.getSettings().getCommoditySpec(id).getIconName();
            case WEAPONS -> Global.getSettings().getWeaponSpec(id).getTurretSpriteName();
            case FIGHTER_CHIP -> Global.getSettings().getFighterWingSpec(id).getVariant().getHullSpec().getSpriteName();
            case SPECIAL -> Global.getSettings().getSpecialItemSpec(id).getIconName();
            default -> null;
        };
    }
}
