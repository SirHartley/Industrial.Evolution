package indevo.dialogue.research.dialogue;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.CargoAPI;
import com.fs.starfarer.api.campaign.CargoStackAPI;
import com.fs.starfarer.api.campaign.SpecialItemData;
import com.fs.starfarer.api.util.Misc;
import org.apache.log4j.Logger;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.*;

public class FishRequiredItem extends RequiredItem {

    public static final Logger log = Global.getLogger(FishRequiredItem.class);

    public static final String MOD_ID = "catchrelease";
    public static final String FISH_CSV = "data/campaign/fish.csv";
    public static final String FISH = "catchrelease_fish";
    public static final String BUNDLE = "catchrelease_fish_bundle";
    public static final String PILE = "catchrelease_fish_pile";
    public static final String ENTRY_SEPARATOR = ";";
    public static final String FIELD_SEPARATOR = "|";

    public static final Map<String, Float> RARITY_POINTS = new LinkedHashMap<String, Float>() {{
        put("COMMON", 1f);
        put("UNCOMMON", 2f);
        put("RARE", 5f);
        put("EPIC", 10f);
        put("LEGENDARY", 30f);
    }};

    private static Map<String, String> speciesRarity = null;

    public String rarity;

    public FishRequiredItem(String rarity) {
        super(FISH, CargoAPI.CargoItemType.SPECIAL, RARITY_POINTS.get(rarity));
        this.rarity = rarity;
    }

    public static List<RequiredItem> getAll() {
        List<RequiredItem> list = new ArrayList<>();
        if (!Global.getSettings().getModManager().isModEnabled(MOD_ID)) return list;

        for (String rarity : RARITY_POINTS.keySet()) list.add(new FishRequiredItem(rarity));
        return list;
    }

    @Override
    public boolean matches(CargoStackAPI stack) {
        return countEntries(stack, rarity) > 0;
    }

    @Override
    public float getQuantity(CargoStackAPI stack) {
        return countEntries(stack, rarity) * stack.getSize();
    }

    @Override
    public float getPoints(CargoStackAPI stack) {
        return countEntries(stack, rarity) * points;
    }

    @Override
    public String getName() {
        return Misc.ucFirst(rarity.toLowerCase()) + " fish";
    }

    @Override
    public String getIconName() {
        return Global.getSettings().getSpecialItemSpec(PILE).getIconName();
    }

    public static boolean isFish(SpecialItemData data) {
        return data != null && (FISH.equals(data.getId()) || BUNDLE.equals(data.getId()) || PILE.equals(data.getId()));
    }

    public static boolean isContainer(CargoStackAPI stack) {
        SpecialItemData data = stack.getSpecialDataIfSpecial();
        return data != null && (BUNDLE.equals(data.getId()) || PILE.equals(data.getId()));
    }

    public static float takeFromContainer(CargoAPI cargo, CargoStackAPI stack, float pointsNeeded) {
        SpecialItemData data = stack.getSpecialDataIfSpecial();
        List<String> remaining = getEntries(data);
        List<String> cheapestFirst = new ArrayList<>(remaining);
        cheapestFirst.sort(Comparator.comparingDouble(FishRequiredItem::getEntryPoints));

        float gained = 0f;
        for (String entry : cheapestFirst) {
            if (gained >= pointsNeeded) break;

            float entryPoints = getEntryPoints(entry);
            if (entryPoints <= 0f) continue;

            gained += entryPoints;
            remaining.remove(entry);
        }

        cargo.removeItems(CargoAPI.CargoItemType.SPECIAL, data, 1);
        if (!remaining.isEmpty()) cargo.addSpecial(new SpecialItemData(data.getId(), String.join(ENTRY_SEPARATOR, remaining)), 1);

        return gained;
    }

    protected static int countEntries(CargoStackAPI stack, String rarity) {
        int count = 0;
        for (String entry : getEntries(stack.getSpecialDataIfSpecial())) {
            if (rarity.equals(getRarity(entry))) count++;
        }

        return count;
    }

    protected static List<String> getEntries(SpecialItemData data) {
        List<String> entries = new ArrayList<>();
        if (!isFish(data) || data.getData() == null) return entries;

        for (String entry : data.getData().split(ENTRY_SEPARATOR)) {
            if (!entry.isEmpty()) entries.add(entry);
        }

        return entries;
    }

    protected static float getEntryPoints(String entry) {
        Float entryPoints = RARITY_POINTS.get(getRarity(entry));
        return entryPoints == null ? 0f : entryPoints;
    }

    // catch.release item data is "species|length|weight|...", bundles and piles join entries with ";"
    protected static String getRarity(String entry) {
        int end = entry.indexOf(FIELD_SEPARATOR);
        String speciesId = end < 0 ? entry : entry.substring(0, end);

        return getSpeciesRarity().get(speciesId);
    }

    protected static Map<String, String> getSpeciesRarity() {
        if (speciesRarity != null) return speciesRarity;

        speciesRarity = new HashMap<>();

        try {
            JSONArray rows = Global.getSettings().getMergedSpreadsheetDataForMod("id", FISH_CSV, MOD_ID);

            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                String id = row.optString("id", "");
                if (id.isEmpty()) continue;

                speciesRarity.put(id, row.optString("rarity", "").trim().toUpperCase());
            }
        } catch (IOException | JSONException e) {
            log.warn("Could not load Catch.Release fish rarities", e);
        }

        return speciesRarity;
    }
}
