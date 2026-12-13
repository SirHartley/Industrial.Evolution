package indevo.industries.memorial.memory;

import com.fs.starfarer.api.Global;

// one loss a Memorial can honour; subclasses are saved, never rename their fields
public abstract class MemorialEntry {

    public enum Kind {
        SHIP, PET, COLONY
    }

    public static final int MAX_LINE = 60;

    public final String id;
    public final String name;
    // clock timestamp of the loss, 0 when not known
    public final long timestamp;

    protected MemorialEntry(String id, String name, long timestamp) {
        this.id = id;
        this.name = name;
        this.timestamp = timestamp;
    }

    public abstract Kind kind();

    // the flavour line under the name on the panel card
    public abstract String tagline();

    protected abstract String defaultPrefix();

    // unique over all kinds, a Memorial and the other Memorials compare by it
    public String key() {
        return kind().name() + ":" + id;
    }

    // the line the inscription field starts with, the name alone when it does not fit
    public String defaultLine() {
        String line = defaultPrefix() + name;
        if (line.length() <= MAX_LINE) return line;
        return name.length() <= MAX_LINE ? name : name.substring(0, MAX_LINE);
    }

    public int cycle() {
        return timestamp == 0L ? -1 : Global.getSector().getClock().createClock(timestamp).getCycle();
    }

    public String date() {
        return Global.getSector().getClock().createClock(timestamp).getDateString();
    }
}
