package indevo.industries.memorial.memory;

import indevo.industries.petshop.listener.PetStatusManager;
import indevo.industries.petshop.memory.DeathData;
import indevo.industries.petshop.plugins.PetMemorial;

import java.util.ArrayList;
import java.util.List;

// a copy of a remembered pet, so a dedication outlives the pet data and the carry over file
public class LostPet extends MemorialEntry {

    public final String species;
    public final String icon;
    public final String age;
    public final float days;
    public final String cause;
    public final String how;
    public final List<String> titles;
    public final int hearts;
    public final boolean star;
    // a starred pet of another save
    public final boolean grey;
    public final int petCycle;
    // ship it died with, null for other causes
    public final String ship;
    private final String tagline;

    public LostPet(PetMemorial.Gone gone) {
        super(gone.id(), gone.name(), gone.pet() != null ? gone.pet().deathData.timestamp : 0L);
        species = gone.species();
        icon = gone.icon();
        age = gone.age();
        days = gone.days();
        cause = gone.cause();
        how = gone.how();
        titles = new ArrayList<>(gone.titles());
        hearts = gone.hearts();
        star = gone.star();
        grey = gone.grey();
        petCycle = gone.cycle();

        DeathData data = gone.pet() != null ? gone.pet().deathData : null;
        ship = data != null && data.cause == PetStatusManager.PetDeathCause.COMBAT ? data.shipName : null;
        tagline = data == null ? name + " was lost in another universe." : name + " " + what(data) + (data.date != null ? " on " + data.date : "") + ".";
    }

    private static String what(DeathData data) {
        return switch (data.cause) {
            case NATURAL -> "died of old age";
            case COMBAT -> data.shipName != null ? "was lost with the " + data.shipName : "was lost";
            case STARVED -> "starved";
            case EUTHANIZED -> "was put to sleep";
            default -> "was lost";
        };
    }

    @Override
    public Kind kind() {
        return Kind.PET;
    }

    @Override
    public String tagline() {
        return tagline;
    }

    @Override
    protected String defaultPrefix() {
        return "In memory of ";
    }

    @Override
    public int cycle() {
        return petCycle;
    }

    public String about() {
        return species + ", " + age;
    }
}
