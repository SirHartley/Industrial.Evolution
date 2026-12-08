package indevo.industries.memorial.plugins;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomDialogDelegate;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.FactionAPI;
import com.fs.starfarer.api.campaign.econ.Industry;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.campaign.listeners.DialogCreatorUI;
import com.fs.starfarer.api.combat.ShipAPI;
import com.fs.starfarer.api.ui.Alignment;
import com.fs.starfarer.api.ui.CutStyle;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.LabelAPI;
import com.fs.starfarer.api.ui.TextFieldAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.ids.Ids;
import indevo.industries.memorial.memory.Dedication;
import indevo.industries.memorial.memory.LostColony;
import indevo.industries.memorial.memory.LostPet;
import indevo.industries.memorial.memory.LostShip;
import indevo.industries.memorial.memory.MemorialEntry;
import indevo.industries.memorial.memory.MemorialRecords;
import indevo.industries.petshop.plugins.PetMemorial;
import indevo.industries.worldwonder.industry.WorldWonder;
import indevo.utils.ui.Ui;
import indevo.utils.ui.UiButtons;
import indevo.utils.ui.UiData;
import indevo.utils.ui.UiFilter;
import indevo.utils.ui.UiFrame;
import indevo.utils.ui.UiImages;
import indevo.utils.ui.UiRoot;
import indevo.utils.ui.UiScroll;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// dedicate a Memorial: tabs with the lost ships, pets and colonies at the left, the strip and card of the pick at the right
public class DedicationPanel extends BaseCustomDialogDelegate {

    static final float BOARD_W = 1000f;
    static final float BOARD_H = 640f;
    static final float BODY_Y = 64f;
    static final float TAB_W = 120f;
    static final float LIST_W = 560f;
    static final float CARD_X = 572f;
    static final float HEAD_GAP = 22f;
    static final float ROW_H = 50f;
    static final float ROW_GAP = 4f;
    static final float PIC_XY = 3f;
    static final float TEXT_X = 56f;
    static final float LINE1_Y = 7f;
    static final float LINE2_Y = 26f;
    static final float C2X = 300f;
    static final float C2W = 116f;
    static final float C3X = 422f;
    static final float C3W = 120f;
    static final float NAME_W = C2X - TEXT_X - 8f;
    static final float COUNT_W = 120f;
    static final float TILE_W = 86f;
    static final float TILE_H = 144f;
    static final float TILE_PITCH = 92f;
    static final float TILE_GAP = 6f;
    static final int PER_ROW = 6;
    static final float PORTRAIT = 64f;
    static final float STRIP_Y = 22f;
    static final float STRIP_H = 50f;
    static final float REMOVE_W = 80f;
    static final float INFO_Y = 92f;
    static final float GRID_X = 84f;
    static final float BUTTON_W = 120f;
    static final float BUTTON_H = 24f;
    static final float FIELD_H = 26f;
    static final float FIELD_INSET = 4f;
    static final float BLOCK_GAP = 16f;
    // a pet died with the ship when its death is this close to the ship's loss
    static final float SAME_BATTLE_DAYS = 2f;

    static final int TAB_SHIPS = 0;
    static final int TAB_PETS = 1;
    static final int TAB_COLONIES = 2;
    static final String LIST = "list";
    static final String LATEST = "Latest";
    static final String ALL = "All";
    static final List<UiFilter.Item> SIZES = List.of(
            new UiFilter.Item(ALL, 40f),
            new UiFilter.Item("Frigate", 72f),
            new UiFilter.Item("Destroyer", 90f),
            new UiFilter.Item("Cruiser", 74f),
            new UiFilter.Item("Capital", 74f));
    static final List<UiFilter.Item> SHIP_KEYS = List.of(
            new UiFilter.Item(LATEST, 76f),
            new UiFilter.Item("Name", 70f),
            new UiFilter.Item("Size", 62f));
    static final List<UiFilter.Item> PET_KEYS = List.of(
            new UiFilter.Item(LATEST, 76f),
            new UiFilter.Item("Name", 70f),
            new UiFilter.Item("Species", 86f),
            new UiFilter.Item("Age", 62f));

    private final WorldWonder memorial;
    private final MarketAPI market;
    private final UiScroll.Offsets scroll = new UiScroll.Offsets();
    private final UiFilter.State shipFilter = new UiFilter.State(LATEST, ALL);
    private final UiFilter.State petFilter = new UiFilter.State(LATEST);
    private UiRoot root;
    private int tab;
    private String selected;
    // the entry the inscription text belongs to
    private String lineKey;
    private String line = "";
    private TextFieldAPI field;
    private LabelAPI hint;
    private Map<String, String> elsewhere = new HashMap<>();
    private List<LostPet> pets = new ArrayList<>();

    public DedicationPanel(WorldWonder memorial) {
        this.memorial = memorial;
        market = memorial.getMarket();
        tab = firstTab();
    }

    public static void show(DialogCreatorUI ui, WorldWonder memorial) {
        ui.showDialog(UiFrame.width(BOARD_W), UiFrame.height(BOARD_H), new DedicationPanel(memorial));
    }

    // every lost ship, pet or colony on record; pets only while the pet feature is on
    public static boolean hasEntries() {
        MemorialRecords records = MemorialRecords.getInstanceOrRegister();
        return !records.getShips().isEmpty() || !records.getColonies().isEmpty() || (Setting.PETS.enabled() && !PetMemorial.remembered().isEmpty());
    }

    // entry key to the colony of the other player Memorial that honours it
    static Map<String, String> honouredElsewhere(MarketAPI here) {
        Map<String, String> map = new HashMap<>();
        for (MarketAPI m : Misc.getPlayerMarkets(true)) {
            if (!m.isPlayerOwned() || m.getId().equals(here.getId())) continue;
            Industry ind = m.getIndustry(Ids.MEMORIAL);
            if (ind instanceof WorldWonder wonder && wonder.getDedication() != null) map.put(wonder.getDedication().entry.key(), m.getName());
        }
        return map;
    }

    @Override
    public void createCustomDialog(CustomPanelAPI panel, CustomDialogCallback callback) {
        root = new UiRoot(panel, scroll, this::build);
        root.refresh();
    }

    @Override
    public CustomUIPanelPlugin getCustomPanelPlugin() {
        return new BaseCustomUIPanelPlugin() {
            @Override
            public void advance(float amount) {
                UiFilter.State filter = tab == TAB_SHIPS ? shipFilter : tab == TAB_PETS ? petFilter : null;
                if (filter != null && filter.poll()) filtered();
                readLine();
            }
        };
    }

    @Override
    public boolean hasCancelButton() {
        return false;
    }

    @Override
    public String getConfirmText() {
        return "Return";
    }

    private void refresh() {
        readLine();
        root.refresh();
    }

    private void filtered() {
        scroll.reset(LIST);
        refresh();
    }

    // the field has no change callback; the panel keeps its text every frame and hides the hint while it holds text
    private void readLine() {
        if (field == null) return;
        line = field.getText();
        if (hint != null) hint.setOpacity(line.isEmpty() ? 1f : 0f);
    }

    private void build(CustomPanelAPI p, float w, float h) {
        MemorialRecords records = MemorialRecords.getInstanceOrRegister();
        elsewhere = honouredElsewhere(market);
        pets = pets();
        if (tab == TAB_PETS && !petsOn()) tab = TAB_SHIPS;
        field = null;
        hint = null;

        UiFrame.title(p, w, "Dedicate Memorial on " + market.getName(), null, DedicationPanel::addHelp);
        addTabs(p, w, records);

        MemorialEntry picked;
        if (tab == TAB_SHIPS) {
            picked = resolve(records.getShips());
            addShips(p, h, records.getShips(), picked);
        } else if (tab == TAB_PETS) {
            picked = resolve(pets);
            addPets(p, h, picked);
        } else {
            picked = resolve(records.getColonies());
            addColonies(p, h, records.getColonies(), picked);
        }

        Ui.vrule(p, LIST_W + 5f, BODY_Y, h - BODY_Y);
        float cw = w - CARD_X;
        float ch = h - BODY_Y;
        addColumn(Ui.panel(p, CARD_X, BODY_Y, cw, ch), cw, ch, picked);
    }

    private static void addHelp(TooltipMakerAPI tooltip) {
        tooltip.addTitle("Dedications");
        tooltip.addPara("A Memorial honours one lost ship, pet or colony. A new dedication replaces the old one.", 10f);
        tooltip.addPara("Ships count when they are lost in battle and not recovered. Colonies count when they decivilize, are taken or are abandoned.", 10f);
        tooltip.addPara("Each loss can be honoured by one Memorial at a time. The ship list keeps the last %s.", 10f, Misc.getHighlightColor(),
                String.valueOf(MemorialRecords.MAX_SHIPS));
    }

    private void addTabs(CustomPanelAPI p, float w, MemorialRecords records) {
        List<Integer> ids = new ArrayList<>(List.of(TAB_SHIPS));
        List<String> labels = new ArrayList<>(List.of("Ships " + records.getShips().size()));
        if (petsOn()) {
            ids.add(TAB_PETS);
            labels.add("Pets " + pets.size());
        }
        ids.add(TAB_COLONIES);
        labels.add("Colonies " + records.getColonies().size());

        UiButtons.tabs(p, 0f, UiFrame.HEADER_Y, w, TAB_W, UiFrame.HEADER_H, labels.toArray(new String[0]), ids.indexOf(tab), null, i -> {
            if (ids.get(i) == tab) return;
            tab = ids.get(i);
            selected = null;
            scroll.reset(LIST);
            refresh();
        });
    }

    private int firstTab() {
        Dedication d = memorial.getDedication();
        if (d != null) {
            MemorialEntry.Kind kind = d.entry.kind();
            if (kind == MemorialEntry.Kind.COLONY) return TAB_COLONIES;
            if (kind == MemorialEntry.Kind.PET && petsOn()) return TAB_PETS;
            if (kind == MemorialEntry.Kind.SHIP) return TAB_SHIPS;
        }

        MemorialRecords records = MemorialRecords.getInstanceOrRegister();
        if (!records.getShips().isEmpty()) return TAB_SHIPS;
        if (petsOn() && !PetMemorial.remembered().isEmpty()) return TAB_PETS;
        if (!records.getColonies().isEmpty()) return TAB_COLONIES;
        return TAB_SHIPS;
    }

    // the picked entry, else the one honoured here, else the newest; a pick hidden by the filter keeps its card
    private MemorialEntry resolve(List<? extends MemorialEntry> all) {
        for (MemorialEntry e : all) if (e.key().equals(selected)) return e;

        Dedication d = memorial.getDedication();
        MemorialEntry pick = all.isEmpty() ? null : all.get(0);
        if (d != null) for (MemorialEntry e : all) if (e.key().equals(d.entry.key())) pick = e;
        selected = pick == null ? null : pick.key();
        return pick;
    }

    private void select(MemorialEntry e) {
        selected = e.key();
        refresh();
    }

    private static boolean petsOn() {
        return Setting.PETS.enabled();
    }

    private static List<LostPet> pets() {
        List<LostPet> list = new ArrayList<>();
        if (!petsOn()) return list;
        for (PetMemorial.Gone gone : PetMemorial.remembered()) list.add(new LostPet(gone));
        return list;
    }

    private boolean here(MemorialEntry e) {
        Dedication d = memorial.getDedication();
        return d != null && d.entry.key().equals(e.key());
    }

    private void addShips(CustomPanelAPI p, float h, List<LostShip> all, MemorialEntry picked) {
        float top = UiFilter.bar(p, 2f, BODY_Y, shipFilter, "Name, class or system", null, SIZES, this::toggleSize, SHIP_KEYS, this::filtered, this::refresh);

        List<LostShip> shown = new ArrayList<>();
        for (LostShip s : all) if (sizeShown(s) && shipFilter.matches(s.name, s.hull, s.system)) shown.add(s);
        shipFilter.sort(shown, shipOrder(shipFilter.sortKey()));
        if (shipFilter.isFiltering()) count(p, shown.size(), all.size());

        float y = BODY_Y + top + UiFilter.BELOW;
        thead(p, y, "Ship", "Lost at");
        if (all.isEmpty()) {
            Ui.text(p, 8f, y + HEAD_GAP + 4f, LIST_W, "No lost ships on record.", Ui.gray());
            return;
        }

        UiScroll.Column list = UiScroll.list(p, 0f, y + HEAD_GAP, LIST_W, h - y - HEAD_GAP, scroll, LIST);
        for (int i = 0; i < shown.size(); i++) shipRow(list.block(ROW_H, i == 0 ? 0f : ROW_GAP), list.width(), shown.get(i), shown.get(i) == picked);
        list.end();
    }

    private void addPets(CustomPanelAPI p, float h, MemorialEntry picked) {
        float top = UiFilter.bar(p, 2f, BODY_Y, petFilter, "Name or species", null, List.of(), null, PET_KEYS, this::filtered, this::refresh);

        List<LostPet> shown = new ArrayList<>();
        for (LostPet pet : pets) if (petFilter.matches(pet.name, pet.species)) shown.add(pet);
        petFilter.sort(shown, petOrder(petFilter.sortKey()));
        if (petFilter.isFiltering()) count(p, shown.size(), pets.size());

        float y = BODY_Y + top + UiFilter.BELOW;
        if (pets.isEmpty()) {
            Ui.text(p, 8f, y, LIST_W, "No pet has died.", Ui.gray());
            return;
        }

        UiScroll.Column list = UiScroll.list(p, 0f, y, LIST_W, h - y, scroll, LIST);
        for (int row = 0; row * PER_ROW < shown.size(); row++) {
            CustomPanelAPI b = list.block(TILE_H, row == 0 ? 0f : TILE_GAP);
            for (int i = row * PER_ROW; i < Math.min(shown.size(), (row + 1) * PER_ROW); i++) {
                LostPet pet = shown.get(i);
                petTile(b, 2f + (i % PER_ROW) * TILE_PITCH, pet, pet == picked);
            }
        }
        list.end();
    }

    private void addColonies(CustomPanelAPI p, float h, List<LostColony> all, MemorialEntry picked) {
        float y = BODY_Y;
        thead(p, y, "Colony", "Lost");
        if (all.isEmpty()) {
            Ui.text(p, 8f, y + HEAD_GAP + 4f, LIST_W, "No lost colonies on record.", Ui.gray());
            return;
        }

        UiScroll.Column list = UiScroll.list(p, 0f, y + HEAD_GAP, LIST_W, h - y - HEAD_GAP, scroll, LIST);
        for (int i = 0; i < all.size(); i++) colonyRow(list.block(ROW_H, i == 0 ? 0f : ROW_GAP), list.width(), all.get(i), all.get(i) == picked);
        list.end();
    }

    private static void thead(CustomPanelAPI p, float y, String first, String second) {
        Ui.thead(p, 0f, y, LIST_W - UiScroll.GUTTER, new String[]{first, second, "Cycle"}, new float[]{8f, C2X, C3X}, new float[]{200f, C2W, C3W},
                new Alignment[]{Ui.LEFT, Ui.LEFT, Ui.RIGHT});
    }

    private static void count(CustomPanelAPI p, int shown, int total) {
        String n = String.valueOf(shown);
        String t = String.valueOf(total);
        Ui.textIn(p, LIST_W - UiScroll.GUTTER - COUNT_W, BODY_Y, COUNT_W, UiFilter.H, n + " of " + t, Ui.INS15, Ui.gray(), Ui.RIGHT,
                new String[]{n, t}, new Color[]{Ui.hl(), Ui.hl()});
    }

    private void shipRow(CustomPanelAPI b, float w, LostShip s, boolean on) {
        CustomPanelAPI r = UiButtons.row(b, 0f, 0f, w, ROW_H, on, true, null, () -> select(s));
        boolean off = isOff(s);
        Color c = off ? Ui.gray() : Ui.text();

        MemorialPictures.picture(r, PIC_XY, PIC_XY, MemorialPictures.SMALL, s, off);
        Ui.nameLines(r, TEXT_X, LINE1_Y, LINE2_Y - LINE1_Y, NAME_W, s.name, c, s.hull, NAME_W);
        Ui.text(r, C2X, LINE1_Y, C2W, s.system, c);
        Ui.text(r, C2X, LINE2_Y, C2W, s.factionName, off ? Ui.gray() : factionColor(s.factionId));
        cycleAndState(r, s, c);
    }

    private void colonyRow(CustomPanelAPI b, float w, LostColony colony, boolean on) {
        CustomPanelAPI r = UiButtons.row(b, 0f, 0f, w, ROW_H, on, true, null, () -> select(colony));
        boolean off = isOff(colony);
        Color c = off ? Ui.gray() : Ui.text();

        MemorialPictures.picture(r, PIC_XY, PIC_XY, MemorialPictures.SMALL, colony, off);
        Ui.nameLines(r, TEXT_X, LINE1_Y, LINE2_Y - LINE1_Y, NAME_W, colony.name, c, colony.about(), NAME_W);
        Ui.text(r, C2X, LINE1_Y, C2W, colony.word(), c);
        if (colony.factionName != null) Ui.text(r, C2X, LINE2_Y, C2W, colony.factionName, off ? Ui.gray() : factionColor(colony.factionId));
        cycleAndState(r, colony, c);
    }

    private void cycleAndState(CustomPanelAPI r, MemorialEntry e, Color c) {
        if (e.cycle() >= 0) Ui.text(r, C3X, LINE1_Y, C3W, String.valueOf(e.cycle()), c, Ui.RIGHT);
        String where = elsewhere.get(e.key());
        if (here(e)) Ui.text(r, C3X, LINE2_Y, C3W, "Honoured here", Ui.base(), Ui.RIGHT);
        else if (where != null) Ui.text(r, C3X, LINE2_Y, C3W, "On " + where, Ui.gray(), Ui.RIGHT);
    }

    private void petTile(CustomPanelAPI b, float x, LostPet pet, boolean on) {
        CustomPanelAPI t = UiButtons.row(b, x, 0f, TILE_W, TILE_H, on, true, null, () -> select(pet));
        boolean off = isOff(pet);
        float px = (TILE_W - PORTRAIT) / 2f;
        if (pet.grey) UiImages.grey(t, px, 5f, PORTRAIT, PORTRAIT, pet.icon);
        else UiImages.img(t, px, 5f, PORTRAIT, PORTRAIT, pet.icon, null, off ? UiImages.DIM : 1f);

        Ui.text(t, 4f, 71f, TILE_W - 8f, pet.name, off ? Ui.gray() : Ui.text(), Ui.CENTER);
        Ui.text(t, 4f, 88f, TILE_W - 8f, pet.cause, Ui.gray(), Ui.CENTER);
        Ui.rule(t, 13f, 107f, 60f);

        String where = elsewhere.get(pet.key());
        if (here(pet)) Ui.text(t, 4f, 118f, TILE_W - 8f, "Honoured", Ui.base(), Ui.CENTER);
        else if (where != null) Ui.text(t, 4f, 118f, TILE_W - 8f, "On " + where, Ui.gray(), Ui.CENTER);
        else if (pet.cycle() >= 0) Ui.text(t, 4f, 118f, TILE_W - 8f, "Cycle " + pet.cycle(), Ui.gray(), Ui.CENTER);
    }

    private boolean isOff(MemorialEntry e) {
        return elsewhere.containsKey(e.key()) && !here(e);
    }

    private static Color factionColor(String id) {
        FactionAPI faction = id == null ? null : Global.getSector().getFaction(id);
        return faction == null ? Ui.gray() : faction.getColor();
    }

    // All clears the sizes, the last size off turns All back on
    private void toggleSize(String label) {
        Set<String> on = shipFilter.on;
        if (label.equals(ALL)) {
            on.clear();
            on.add(ALL);
            return;
        }

        on.remove(ALL);
        if (!on.remove(label)) on.add(label);
        if (on.isEmpty()) on.add(ALL);
    }

    private boolean sizeShown(LostShip s) {
        return shipFilter.on.contains(ALL) || shipFilter.on.contains(sizeLabel(s.size));
    }

    private static String sizeLabel(ShipAPI.HullSize size) {
        if (size == null) return "";
        return switch (size) {
            case FRIGATE -> "Frigate";
            case DESTROYER -> "Destroyer";
            case CRUISER -> "Cruiser";
            case CAPITAL_SHIP -> "Capital";
            default -> "";
        };
    }

    // null keeps the newest first order of the records
    private static Comparator<LostShip> shipOrder(String key) {
        Comparator<LostShip> name = Comparator.comparing((LostShip s) -> s.name, String.CASE_INSENSITIVE_ORDER);
        return switch (key) {
            case "Name" -> name;
            case "Size" -> Comparator.comparingInt((LostShip s) -> -s.sizeOrder()).thenComparing(name);
            default -> null;
        };
    }

    private static Comparator<LostPet> petOrder(String key) {
        Comparator<LostPet> name = Comparator.comparing((LostPet pet) -> pet.name, String.CASE_INSENSITIVE_ORDER);
        return switch (key) {
            case "Name" -> name;
            case "Species" -> Comparator.comparing((LostPet pet) -> pet.species, String.CASE_INSENSITIVE_ORDER).thenComparing(name);
            case "Age" -> Comparator.comparingDouble((LostPet pet) -> -pet.days).thenComparing(name);
            default -> null;
        };
    }

    private void addColumn(CustomPanelAPI c, float w, float h, MemorialEntry picked) {
        addStrip(c, w);
        if (picked == null) return;

        addInfo(c, w, picked);
        float by = h - BUTTON_H;
        float ruleY = by - 12f;
        float fieldY = ruleY - BLOCK_GAP - FIELD_H;
        addInscription(c, w, fieldY, picked);
        addCommit(c, w, by, ruleY, picked);
    }

    private void addStrip(CustomPanelAPI c, float w) {
        Ui.heading(c, 0f, 0f, w, "Dedicated to", Ui.LEFT);
        Dedication d = memorial.getDedication();
        if (d == null) {
            Ui.dashbox(c, 0f, STRIP_Y, w, STRIP_H);
            Ui.textIn(c, 0f, STRIP_Y, w, STRIP_H, "Not dedicated", Ui.INS15, Ui.gray(), Ui.CENTER, new String[0], new Color[0]);
            return;
        }

        Ui.card(c, 0f, STRIP_Y, w, STRIP_H);
        MemorialPictures.picture(c, PIC_XY, STRIP_Y + PIC_XY, MemorialPictures.SMALL, d.entry, false);
        float tw = w - TEXT_X - REMOVE_W - 16f;
        Ui.text(c, TEXT_X, STRIP_Y + LINE1_Y, tw, d.entry.name);
        Ui.text(c, TEXT_X, STRIP_Y + LINE2_Y, tw, d.inscription.isEmpty() ? "No inscription" : "\"" + d.inscription + "\"", Ui.gray());
        UiButtons.button(c, w - 8f - REMOVE_W, STRIP_Y + (STRIP_H - BUTTON_H) / 2f, REMOVE_W, BUTTON_H, "Remove", UiButtons.Kind.RED, CutStyle.TL_BR, () -> {
            memorial.setDedication(null);
            lineKey = null;
            refresh();
        });
    }

    private void addInfo(CustomPanelAPI c, float w, MemorialEntry e) {
        float y = INFO_Y;
        Ui.heading(c, 0f, y, w, e.name);
        Ui.text(c, 0f, y + 26f, w, e.tagline(), Ui.gray(), Ui.CENTER);

        float iy = y + 26f + 17f + BLOCK_GAP;
        float gw = w - GRID_X;
        float row = UiData.GRID_ROW_H;
        MemorialPictures.picture(c, 0f, iy, MemorialPictures.BIG, e, false);
        float below = iy + MemorialPictures.BIG + BLOCK_GAP;

        if (e instanceof LostShip ship) {
            boolean captain = ship.flagship || ship.captain != null;
            grid(c, GRID_X, iy, gw, List.of(
                    UiData.GridRow.of("Class", ship.hull, Ui.text()),
                    UiData.GridRow.of("Captain", ship.flagship ? "You" : captain ? ship.captain : "None", captain ? Ui.text() : Ui.gray()),
                    UiData.GridRow.of("Crew", Misc.getWithDGS(ship.crew), Ui.hl()),
                    UiData.GridRow.of("Against", ship.against, factionColor(ship.factionId))));

            if (ship.fleet != null) {
                grid(c, 0f, below, w, List.of(UiData.GridRow.of("Fleet", ship.fleet, Ui.text())));
                below += row + BLOCK_GAP;
            }

            List<LostPet> with = petsLostWith(ship);
            if (with.isEmpty()) return;
            below += 4f;
            Ui.heading(c, 0f, below, w, "Pets lost with it", Ui.LEFT);
            int fit = (int) ((w + MemorialPictures.FACE_PITCH - MemorialPictures.SMALL) / MemorialPictures.FACE_PITCH);
            for (int i = 0; i < Math.min(fit, with.size()); i++) {
                MemorialPictures.face(c, i * MemorialPictures.FACE_PITCH, below + Ui.HEADING_H + 4f, MemorialPictures.SMALL, with.get(i), false);
            }
            return;
        }

        if (e instanceof LostPet pet) {
            grid(c, GRID_X, iy, gw, List.of(
                    UiData.GridRow.of("Species", pet.species, Ui.text()),
                    UiData.GridRow.of("Age", "Died at " + pet.age, Ui.text())));
            Ui.text(c, GRID_X, iy + 2f * row, 120f, "Hearts");
            PetMemorial.hearts(c, w - PetMemorial.heartsWidth(), iy + 2f * row + 3f, pet.hearts);
            if (pet.star) {
                Ui.text(c, GRID_X, iy + 3f * row, 120f, "Favourite");
                PetMemorial.star(c, w - 15f, iy + 3f * row + 2f);
            }

            Ui.text(c, 0f, below, 60f, "Titles");
            boolean any = !pet.titles.isEmpty();
            Ui.wrap(c, GRID_X, below, gw, any ? String.join(", ", pet.titles) : "None", Ui.INS15, any ? Ui.text() : Ui.gray(), Alignment.TR,
                    new String[0], new Color[0]);
            return;
        }

        LostColony colony = (LostColony) e;
        grid(c, GRID_X, iy, gw, List.of(
                UiData.GridRow.of("Type", colony.type, Ui.text()),
                UiData.GridRow.of("Star system", colony.system, Ui.text()),
                UiData.GridRow.of("Size", String.valueOf(colony.size), Ui.hl()),
                UiData.GridRow.of("Held", Misc.getWithDGS(colony.held) + " days", Ui.hl())));
    }

    // label left, value right aligned on the column edge in what the label leaves
    private static void grid(CustomPanelAPI p, float x, float y, float w, List<UiData.GridRow> rows) {
        for (int i = 0; i < rows.size(); i++) {
            UiData.GridRow r = rows.get(i);
            float ry = y + i * UiData.GRID_ROW_H;
            float lw = Ui.width(r.label(), Ui.INS15) + 12f;
            Ui.text(p, x, ry, lw, r.label());
            Ui.text(p, x + lw, ry, w - lw, r.value(), r.color(), Ui.RIGHT);
        }
    }

    private List<LostPet> petsLostWith(LostShip ship) {
        List<LostPet> with = new ArrayList<>();
        if (ship.timestamp == 0L) return with;
        float shipDays = Global.getSector().getClock().getElapsedDaysSince(ship.timestamp);
        for (LostPet pet : pets) {
            if (pet.ship == null || pet.timestamp == 0L || !pet.ship.equals(ship.name)) continue;
            if (Math.abs(Global.getSector().getClock().getElapsedDaysSince(pet.timestamp) - shipDays) < SAME_BATTLE_DAYS) with.add(pet);
        }
        return with;
    }

    private void addInscription(CustomPanelAPI c, float w, float fieldY, MemorialEntry e) {
        Ui.heading(c, 0f, fieldY - 4f - Ui.HEADING_H, w, "Inscription", Ui.LEFT);
        if (!e.key().equals(lineKey)) {
            lineKey = e.key();
            line = here(e) ? memorial.getDedication().inscription : e.defaultLine();
        }

        field = UiButtons.boxed(c, 0f, fieldY, w, FIELD_H, UiButtons.field(c, 0f, fieldY, w, FIELD_H, line, MemorialEntry.MAX_LINE));
        hint = Ui.textIn(c, FIELD_INSET, fieldY, w - 2f * FIELD_INSET, FIELD_H, "No inscription", Ui.INS15, Ui.gray(), Ui.LEFT, new String[0], new Color[0]);
        hint.setOpacity(line.isEmpty() ? 1f : 0f);
    }

    private void addCommit(CustomPanelAPI c, float w, float by, float ruleY, MemorialEntry e) {
        Ui.rule(c, 0f, ruleY, w);
        boolean here = here(e);
        String where = here ? null : elsewhere.get(e.key());
        if (where != null) {
            UiButtons.button(c, w - BUTTON_W, by, BUTTON_W, BUTTON_H, "Dedicate", UiButtons.Kind.OFF, CutStyle.TL_BR, null);
            Ui.textIn(c, 0f, by, w - BUTTON_W - 12f, BUTTON_H, "Honoured on " + where, Ui.INS15, Ui.neg(), Ui.RIGHT, new String[0], new Color[0]);
            return;
        }

        UiButtons.button(c, w - BUTTON_W, by, BUTTON_W, BUTTON_H, here ? "Save" : "Dedicate", UiButtons.Kind.GREEN, CutStyle.TL_BR, () -> {
            readLine();
            Dedication d = new Dedication(e, line);
            memorial.setDedication(d);
            line = d.inscription;
            lineKey = e.key();
            root.refresh();
        });
    }
}
