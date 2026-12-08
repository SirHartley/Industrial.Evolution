package indevo.industries.memorial.plugins;

import com.fs.starfarer.api.ui.CustomPanelAPI;
import indevo.industries.memorial.memory.LostColony;
import indevo.industries.memorial.memory.LostPet;
import indevo.industries.memorial.memory.LostShip;
import indevo.industries.memorial.memory.MemorialEntry;
import indevo.utils.ui.Ui;
import indevo.utils.ui.UiImages;

import java.awt.Color;

// the picture of an entry in a bordered square: hull sprite, pet portrait, planet or station
final class MemorialPictures {

    static final float BIG = 72f;
    static final float SMALL = 44f;
    static final float FACE_PITCH = 47f;
    static final Color DIM_OVER = new Color(0, 0, 0, 153);

    private MemorialPictures() {
    }

    static void picture(CustomPanelAPI p, float x, float y, float size, MemorialEntry e, boolean dim) {
        if (e instanceof LostShip ship) {
            Ui.well(p, x, y, size, size);
            float pad = UiImages.SHIP_PAD;
            UiImages.img(p, x + pad, y + pad, size - 2f * pad, size - 2f * pad, ship.sprite, null, dim ? UiImages.DIM : 1f);
            return;
        }

        if (e instanceof LostPet pet) {
            face(p, x, y, size, pet, dim);
            return;
        }

        LostColony colony = (LostColony) e;
        Ui.card(p, x, y, size, size);
        float inset = size >= BIG ? 4f : 2f;
        if (colony.entity != null) UiImages.planet(p, x + inset, y + inset, size - 2f * inset, colony.entity);
        // showPlanetInfo has no alpha, a black veil dims it
        if (dim) Ui.box(p, x, y, size, size, null, DIM_OVER);
    }

    static void face(CustomPanelAPI p, float x, float y, float size, LostPet pet, boolean dim) {
        float inset = size >= BIG ? 4f : 0f;
        float s = size - 2f * inset;
        if (pet.grey) UiImages.grey(p, x + inset, y + inset, s, s, pet.icon);
        else UiImages.img(p, x + inset, y + inset, s, s, pet.icon, null, dim ? UiImages.DIM : 1f);
        Ui.card(p, x, y, size, size);
    }
}
