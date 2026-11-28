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
        return stack.getType() == type && id.equals(ResearchProjectDonationCargoPicker.getStackId(stack));
    }

    public float getQuantity(CargoStackAPI stack) {
        return matches(stack) ? stack.getSize() : 0f;
    }

    public float getPoints(CargoStackAPI stack) {
        return matches(stack) ? points : 0f;
    }

    public String getName() {
        switch (type) {
            case WEAPONS:
                return Global.getSettings().getWeaponSpec(id).getWeaponName();
            case RESOURCES:
                return Global.getSettings().getCommoditySpec(id).getName();
            case SPECIAL:
                return Global.getSettings().getSpecialItemSpec(id).getName();
            default:
                return null;
        }
    }

    public String getIconName() {
        switch (type) {
            case WEAPONS:
                return Global.getSettings().getWeaponSpec(id).getTurretSpriteName();
            case RESOURCES:
                return Global.getSettings().getCommoditySpec(id).getIconName();
            case SPECIAL:
                return Global.getSettings().getSpecialItemSpec(id).getIconName();
            default:
                return null;
        }
    }
}
