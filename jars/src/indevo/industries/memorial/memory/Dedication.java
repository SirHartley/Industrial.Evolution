package indevo.industries.memorial.memory;

// saved on the Memorial; it keeps its entry when the record list drops it
public class Dedication {

    public final MemorialEntry entry;
    public final String inscription;

    public Dedication(MemorialEntry entry, String inscription) {
        this.entry = entry;
        this.inscription = inscription == null ? "" : inscription.trim();
    }
}
