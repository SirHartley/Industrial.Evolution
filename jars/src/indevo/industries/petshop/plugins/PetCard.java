package indevo.industries.petshop.plugins;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomUIPanelPlugin;
import com.fs.starfarer.api.campaign.CampaignClockAPI;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.econ.CommoditySpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.graphics.SpriteAPI;
import com.fs.starfarer.api.input.InputEventAPI;
import com.fs.starfarer.api.ui.*;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.industries.academy.industry.Academy;
import indevo.industries.petshop.PetConstants;
import indevo.industries.petshop.PetGenetics;
import indevo.industries.petshop.PetMood;
import indevo.industries.petshop.PetTitle;
import indevo.industries.petshop.PetWant;
import indevo.industries.petshop.hullmods.PetHullmod;
import indevo.industries.petshop.industry.PetShop;
import indevo.industries.petshop.item.PetItemPlugin;
import indevo.industries.petshop.listener.PetStatusManager;
import indevo.industries.petshop.memory.DeathData;
import indevo.industries.petshop.memory.Pet;
import indevo.industries.petshop.memory.PetBrood;
import indevo.industries.petshop.memory.PetData;
import indevo.industries.petshop.memory.PetDataRepo;
import indevo.utils.helper.MiscIE;
import indevo.utils.helper.RelicHelper;
import indevo.utils.ui.*;
import indevo.utils.ui.UiData.GridRow;
import org.lazywizard.lazylib.ui.LazyFont;
import org.lwjgl.opengl.GL11;

import java.awt.*;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

// the tiles of the Pets list and the card of the selected pet, column coordinates
public class PetCard {

    // pet art colour, not a kit colour
    static final Color HEART_RED = new Color(226, 78, 98);
    static final Color HEART_OFF = new Color(120, 120, 120);
    static final float HEART_EMPTY = 0.18f;
    static final Color STAR_OFF = new Color(175, 175, 175, 128);
    // the favourite star in a 20 unit box, y down; the outline lies on its edge
    static final float[] STAR = {10f, 1f, 12.2f, 7f, 18.6f, 7.2f, 13.5f, 11.1f, 15.3f, 17.3f, 10f, 13.7f, 4.7f, 17.3f, 6.5f, 11.1f, 1.4f, 7.2f, 7.8f, 7f};
    static final float STAR_SIZE = 18f;
    static final float WANT_H = 40f;
    static final float WANT_W = 120f;
    static final float[] HEART = {7, 13, 1, 7, 1, 3, 3, 1, 5, 1, 7, 3, 9, 1, 11, 1, 13, 3, 13, 7};
    static final float HEART_LIFE = 0.8f;
    static final float PET_TIME = 0.5f;
    static final float PET_GROW = 0.2f;
    static final float PORTRAIT = 64f;
    static final String[] MENAGERIE_TIP = {"It travels with the fleet without a ship. It eats from the fleet cargo and ages.",
            "Its mascot effect and talents are off.", "Hearts do not grow with time. A favourite still gains them from answered wants."};
    static final float MARKER = 28f;
    static final float UNKNOWN_BOX = 22f;
    static final float NAME_H = 26f;
    static final float TAG_Y = 34f;
    static final float IDENT_Y = 82f;
    static final float IDENT = 72f;
    static final float GRID_X = 84f;
    static final float HEARTS_Y = 170f;
    static final float STRIP_H = 50f;
    static final float BUTTON_W = 96f;
    static final float WIDE_W = 116f;
    static final float SCAN_W = 136f;
    static final float ADOPT_W = 150f;
    static final float TREE_W = 104f;
    static final float BUTTON_H = 24f;
    static final float HOVER_W = 340f;
    static final float LINE_H = 17f;
    private static final float FOOD_ICON = 16f;
    private static final float FOOD_GAP = 4f;
    private static final String FOOD_SEP = "/";
    static final float HOVER_HEART = 11f;
    static final float HOVER_HEART_GAP = 3f;
    static final float CARD_HEART = 14f;
    static final float CARD_HEART_GAP = 4f;
    static final float HEART_LINE_X = 60f;
    static final float HEART_LINE_GAP = 10f;
    static final float GRADE_X = 4f;
    static final float GRADE_W = 44f;
    static final float TALENT_X = 58f;
    static final float TALENT_W = 180f;
    static final float EFFECT_X = 254f;
    static final float DIM = 0.4f;
    static final float GREY_TILE = 0.35f;
    static final float PICK_ROW_H = 50f;
    static final float PICK_GAP = 4f;
    static final float PICK_PORTRAIT = 44f;
    static final float PICK_TEXT_X = 56f;
    static final float CLEAR_W = 60f;
    static final float CARGO_W = 88f;
    static final float FEE_W = 140f;
    static final float TITLES_GAP = 16f;
    static final String NO_SHIP = "Effects work only on a ship.";
    public static final float REFIT_ICON = 34f;
    static final float REFIT_CUT = 12f;
    static final float REFIT_GAP = 3f;
    // the refit button: both left corners cut by 6, in a 34 box with y down
    static final float[] CUT = {6, 0, 12, 0, 12, 34, 6, 34, 0, 28, 0, 6};
    private static LazyFont.DrawableString qmark;

    private final PetsPanel panel;
    private final PetsView view;
    private final PetShop shop;

    record Marker(String sprite, String title, String line) {
    }

    // number is highlighted, null for none
    record HeartLine(String text, String number, Color color) {
    }

    PetCard(PetsPanel panel, PetsView view) {
        this.panel = panel;
        this.view = view;
        this.shop = panel.shop();
    }

    // grey: several are picked and this one can not join; its click still shows it
    static void tile(PetsPanel panel, CustomPanelAPI p, float x, float y, Pet pet, boolean selected, boolean grey) {
        CustomPanelAPI row = UiButtons.row(p, x, y, PetsPanel.TILE_W, PetsPanel.TILE_H, selected, true, null, () -> panel.click(pet));
        CustomPanelAPI t = grey ? Ui.panel(row, 0f, 0f, PetsPanel.TILE_W, PetsPanel.TILE_H) : row;
        UiImages.img(t, 11f, 5f, PORTRAIT, PORTRAIT, pet.getIcon());

        Marker marker = marker(pet);
        if (marker != null) {
            CustomPanelAPI icon = UiImages.img(t, 58f, -2f, MARKER, MARKER, marker.sprite());
            Ui.tooltip(t, icon, marker.title(), marker.line());
        }

        Ui.text(t, 4f, 71f, 78f, pet.name, grey ? Ui.gray() : Ui.text(), Ui.CENTER);
        hearts(t, 17f, 91f, pet, 9f, 2f);
        Ui.rule(t, 13f, 107f, 60f);
        if (pet.assignedFleetMember != null) UiImages.ship(t, 30f, 114f, 26f, pet.assignedFleetMember, false, false);
        if (grey) t.setOpacity(GREY_TILE);
    }

    // a pet of the Remembered list: dimmed portrait (grey from another game), grey name, the cause where the hearts are, the cycle where the ship is
    static void goneTile(PetsPanel panel, CustomPanelAPI p, float x, float y, PetMemorial.Gone gone, boolean selected) {
        CustomPanelAPI t = UiButtons.row(p, x, y, PetsPanel.TILE_W, PetsPanel.TILE_H, selected, true, null, () -> panel.select(gone.id()));
        if (gone.grey()) UiImages.grey(t, 11f, 5f, PORTRAIT, PORTRAIT, gone.icon());
        else UiImages.img(t, 11f, 5f, PORTRAIT, PORTRAIT, gone.icon(), null, DIM);

        Ui.text(t, 4f, 71f, 78f, gone.name(), Ui.gray(), Ui.CENTER);
        Ui.text(t, 4f, 88f, 78f, gone.cause(), Ui.gray(), Ui.CENTER);
        Ui.rule(t, 13f, 107f, 60f);
        if (gone.cycle() >= 0) Ui.text(t, 4f, 118f, 78f, "Cycle " + gone.cycle(), Ui.gray(), Ui.CENTER);
    }

    static boolean marked(Pet pet) {
        return marker(pet) != null;
    }

    // one marker per tile, the worst first
    private static Marker marker(Pet pet) {
        if (pet.isStarving()) return new Marker(sprite("pet_marker_starving"), "Starving", "Missed a meal. It does not survive a second one.");
        if (pet.storage == null && !PetStatusManager.getInstance().hasFood(pet))
            return new Marker(sprite("pet_marker_hungry"), "Hungry", "No food aboard for its next meal.");
        if (pet.shellShockedDays > 0f) return new Marker(sprite("pet_marker_shock"), "Shell shocked", "Its ship was in a hard fight.");
        if (pet.want != null) return new Marker(sprite("pet_marker_want"), pet.want.label, daysLeft(pet.wantDaysLeft) + ".");
        return null;
    }

    static String sprite(String id) {
        return Global.getSettings().getSpriteName("IndEvo", id);
    }

    // the vanilla question mark, the unknown traits marker
    static String unknownSprite() {
        return Global.getSettings().getSpriteName("misc", "question_mark_actual");
    }

    // the unknown traits marker of the boards: the question mark in base colour with a 2 px black outline stamped every 30 degrees, in a 22 px box
    static CustomPanelAPI unknownMarker(CustomPanelAPI p, float x, float y) {
        return Ui.painted(p, x, y, UNKNOWN_BOX, UNKNOWN_BOX, null, (pos, a) -> {
            float cx = pos.getX() + UNKNOWN_BOX / 2f;
            float cy = pos.getY() + UNKNOWN_BOX / 2f;
            for (int deg = 0; deg < 360; deg += 30) {
                double r = Math.toRadians(deg);
                paintQmark(cx + (float) (2 * Math.cos(r)), cy + (float) (2 * Math.sin(r)), 1f, Color.BLACK, a * 0.75f);
            }
            paintQmark(cx, cy, 1f, Ui.base(), a);
        });
    }

    // the question mark glyph (ORBITRON_24AABOLD, 15 px high) centred on cx, cy
    static void paintQmark(float cx, float cy, float scale, Color c, float alpha) {
        LazyFont.DrawableString q = qmark();
        if (q == null) return;

        q.setBaseColor(Misc.scaleAlpha(c, alpha));
        GL11.glPushMatrix();
        GL11.glTranslatef(cx, cy, 0f);
        GL11.glScalef(scale, scale, 1f);
        q.draw(-Math.round(q.getWidth() / 2f), Math.round(q.getHeight() / 2f));
        GL11.glPopMatrix();
    }

    private static LazyFont.DrawableString qmark() {
        if (qmark != null) return qmark;

        try {
            LazyFont font = LazyFont.loadFont(Fonts.ORBITRON_24AABOLD);
            qmark = font.createText("?", Color.WHITE, font.getBaseHeight());
        } catch (Exception e) {
            Global.getLogger(PetCard.class).warn("IndEvo: no font for the pet question mark", e);
        }
        return qmark;
    }

    // the vanilla intel (!), the quest marker
    static String quest() {
        return Global.getSettings().getSpriteName("intel", "important");
    }

    static String daysLeft(float days) {
        int n = Math.max(1, (int) Math.ceil(days));
        return n + (n == 1 ? " day left" : " days left");
    }

    private static String daysLeftNumber(float days) {
        return String.valueOf(Math.max(1, (int) Math.ceil(days)));
    }

    // five hearts, the earned ones red, grey while Unsettled
    static CustomPanelAPI hearts(CustomPanelAPI p, float x, float y, Pet pet, float size, float gap) {
        int n = pet.getHearts();
        Color on = pet.isUnsettled() ? HEART_OFF : HEART_RED;
        Color empty = Misc.scaleAlpha(Ui.base(), HEART_EMPTY);

        return Ui.painted(p, x, y, heartsWidth(size, gap), size, (pos, a) -> {
            for (int i = 0; i < PetConstants.MAX_HEARTS; i++) {
                UiDraw.fan(pos.getX() + i * (size + gap), pos.getY(), size, 14f, HEART, 7f, 7f, i < n ? on : empty, a);
            }
        }, null);
    }

    static float heartsWidth(float size, float gap) {
        return PetConstants.MAX_HEARTS * size + (PetConstants.MAX_HEARTS - 1) * gap;
    }

    // the mascot effect value with its sign, as the hull mod applies it
    static String mascotValue(Pet pet) {
        return "-" + Misc.getRoundedValueMaxOneAfterDecimal(PetHullmod.BASE_DECREASE * pet.getMascotMult()) + "%";
    }

    // the pet picture on a vanilla screen, the marker hangs over its top right corner as on the tiles
    public static CustomPanelAPI shipIcon(Pet pet, float size) {
        CustomPanelAPI icon = Global.getSettings().createCustom(size, size, new UiCanvas());
        picture(icon, 0f, 0f, size, pet, true);
        return icon;
    }

    // same with the hover block; a click opens the Pets panel on this pet and runs onClose after it
    public static CustomPanelAPI shipButton(Pet pet, float size, Runnable onClose) {
        CustomPanelAPI icon = Global.getSettings().createCustom(size, size, new Click(() -> PetsDialogPlugin.over(pet, onClose), true));
        picture(icon, 0f, 0f, size, pet, true);
        Ui.tooltip(icon, icon, HOVER_W, TooltipMakerAPI.TooltipLocation.RIGHT, t -> {
            t.setBgAlpha(1f);
            hover(t, pet, false, true);
        });
        return icon;
    }

    // refit row: the cut button and the framed picture over the hull mod icon, which keeps its tooltip; the caller opens the panel
    public static CustomPanelAPI refitButton(Pet pet, Runnable action) {
        Click click = new Click(action, false);
        CustomPanelAPI p = Global.getSettings().createCustom(REFIT_CUT + REFIT_GAP + REFIT_ICON, REFIT_ICON, click);
        Ui.painted(p, 0f, 0f, REFIT_CUT, REFIT_ICON, (pos, a) -> UiDraw.fan(pos.getX(), pos.getY(), REFIT_ICON, REFIT_ICON, CUT, 6f, 17f, click.hover ? Ui.base() : Ui.dark(), a), null);

        float x = REFIT_CUT + REFIT_GAP;
        Ui.painted(p, x, 0f, REFIT_ICON, REFIT_ICON, (pos, a) -> UiDraw.quad(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), Color.BLACK, a), null);
        picture(p, x + 1f, 1f, REFIT_ICON - 2f, pet, false);
        Ui.painted(p, x, 0f, REFIT_ICON, REFIT_ICON, null, (pos, a) -> UiDraw.outline(pos.getX(), pos.getY(), pos.getWidth(), pos.getHeight(), click.hover ? Ui.bright() : Ui.line(), a));
        return p;
    }

    // dim while Unsettled; hang puts the marker over the corner, else inside it
    private static void picture(CustomPanelAPI p, float x, float y, float size, Pet pet, boolean hang) {
        UiImages.img(p, x, y, size, size, pet.getIcon(), null, pet.isUnsettled() ? DIM : 1f);

        Marker marker = marker(pet);
        if (marker == null) return;

        float s = size <= 32f ? 16f : 22f;
        UiImages.img(p, hang ? x + size - s + 6f : x + size - s, hang ? y - 5f : y, s, s, marker.sprite());
    }

    // the hover of the pet picture on a ship card; with heading it is the pet part of the hull mod tooltip
    public static void hover(TooltipMakerAPI t, Pet pet, boolean heading, boolean click) {
        float gw = t.getWidthSoFar();
        if (heading) {
            t.addSectionHeading(pet.name, Alignment.MID, 10f);
            t.addCustom(heartsLine(gw, species(pet), Ui.gray(), pet), 10f);
        } else {
            t.addCustom(heartsLine(gw, pet.name, Ui.hl(), pet), 0f);
            t.addPara(species(pet), Ui.gray(), 2f);
        }

        String line = dailyLine(pet);
        if (!line.isEmpty()) t.addPara(line, Ui.gray(), 10f);

        PetMood mood = pet.getMood();
        List<String> titles = new ArrayList<>();
        for (PetTitle title : pet.getTitles()) titles.add(title.label);
        int rows = 3 + (pet.lastMealSupplies ? 1 : 0) + (titles.isEmpty() ? 0 : 1);
        CustomPanelAPI grid = Global.getSettings().createCustom(gw, rows * UiData.GRID_ROW_H, new UiCanvas());
        float y = 0f;
        y += hoverRow(grid, y, gw, "Mood", Ui.text(), mood.label, mood.getColor(), null);
        if (!titles.isEmpty()) y += hoverRow(grid, y, gw, "Titles", Ui.text(), String.join(", ", titles), Ui.text(), null);
        if (pet.lastMealSupplies) y += hoverRow(grid, y, gw, "Last meal", Ui.text(), "Supplies", Ui.neg(), null);
        if (!PetStatusManager.getInstance().hasFood(pet)) y += hoverRow(grid, y, gw, "Next meal", Ui.text(), "No food aboard", Ui.neg(), null);
        else {
            int days = Math.max(1, (int) Math.ceil(pet.getDaysToMeal()));
            y += hoverRow(grid, y, gw, "Next meal", Ui.text(), "in " + days + (days == 1 ? " day" : " days"), Ui.text(), String.valueOf(days));
        }
        eats(grid, y, gw, pet.getData(), pet.getFoodPerMonth(), false);
        t.addCustom(grid, 10f);

        if (pet.lastMealSupplies && pet.getDaysToHeart() >= 0f) {
            String share = Math.round(PetConstants.SUPPLIES_HEART_RATE * 100f) + "%";
            String food = realFood(pet);
            t.addPara("Hearts grow at %s." + (food != null ? " Wants " + food + "." : ""), 10f, Ui.neg(), Ui.hl(), share);
        }

        boolean off = pet.isUnsettled();
        if (off) {
            int days = (int) Math.ceil(pet.unsettledDays);
            t.addPara("Moved here. Effects are off for %s " + (days == 1 ? "day." : "days."), 10f, Ui.neg(), Ui.hl(), String.valueOf(days));
        }

        if (pet.want != null) {
            CustomPanelAPI want = Global.getSettings().createCustom(gw, LINE_H, new UiCanvas());
            UiImages.img(want, 0f, 0f, 16f, 16f, quest());
            Ui.textIn(want, 22f, 0f, gw - 22f - WANT_W, LINE_H, pet.want.label, Ui.INS15, Ui.text(), Ui.LEFT, new String[0], new Color[0]);
            Ui.textIn(want, gw - WANT_W, 0f, WANT_W, LINE_H, daysLeft(pet.wantDaysLeft), Ui.INS15, Ui.gray(), Ui.RIGHT,
                    new String[]{daysLeftNumber(pet.wantDaysLeft)}, new Color[]{Ui.hl()});
            t.addCustom(want, 10f);
        }

        List<String> active = pet.getActiveTalents();
        CustomPanelAPI effects = Global.getSettings().createCustom(gw, (1 + active.size()) * UiData.GRID_ROW_H, new UiCanvas());
        String value = mascotValue(pet);
        if (off) hoverRow(effects, 0f, gw, "Mascot effect", Ui.gray(), "off", Ui.gray(), null);
        else if (pet.getHearts() < PetConstants.MASCOT_HEARTS) hoverRow(effects, 0f, gw, "Mascot effect", Ui.gray(), "at 1 heart", Ui.gray(), null);
        else hoverRow(effects, 0f, gw, "Mascot effect", Ui.text(), "Combat CR decay " + value, Ui.text(), value);

        float ty = UiData.GRID_ROW_H;
        for (String id : active) {
            PetDataRepo.Trait trait = PetDataRepo.getTrait(id);
            if (offReason(pet, trait) != null) ty += hoverRow(effects, ty, gw, trait.name(), Ui.gray(), "off", Ui.gray(), null);
            else {
                String v = trait.format(pet.getTalentValue(id));
                ty += hoverRow(effects, ty, gw, trait.name(), Ui.text(), effectText(trait, v), Ui.text(), v.isEmpty() ? null : v);
            }
        }
        t.addCustom(effects, 10f);

        String more = moreTalents(pet);
        if (more != null) t.addPara(more, Ui.gray(), 0f);

        if (click) t.addPara("Click to open the Pets panel.", Ui.gray(), 10f);
    }

    // one text line with the hearts at its right end
    private static CustomPanelAPI heartsLine(float w, String text, Color color, Pet pet) {
        CustomPanelAPI line = Global.getSettings().createCustom(w, LINE_H, new UiCanvas());
        float hw = heartsWidth(HOVER_HEART, HOVER_HEART_GAP);
        Ui.textIn(line, 0f, 0f, w - hw - 8f, LINE_H, text, Ui.INS15, color, Ui.LEFT, new String[0], new Color[0]);
        hearts(line, w - hw, 3f, pet, HOVER_HEART, HOVER_HEART_GAP);
        return line;
    }

    // the first food that is not Supplies, by its commodity name
    private static String realFood(Pet pet) {
        for (String food : pet.getData().foodCommodities) {
            if (!Commodities.SUPPLIES.equals(food)) return Global.getSettings().getCommoditySpec(food).getName();
        }

        return null;
    }

    private static float hoverRow(CustomPanelAPI p, float y, float w, String label, Color labelColor, String value, Color color, String hl) {
        float h = UiData.GRID_ROW_H;
        String shown = Ui.fit(value, Ui.INS15, w * UiData.VALUE_SHARE);
        float vw = Math.min(Ui.width(shown, Ui.INS15) + 2f, w * UiData.VALUE_SHARE);
        String[] parts = hl == null ? new String[0] : new String[]{hl};
        Color[] colors = hl == null ? new Color[0] : new Color[]{Ui.hl()};
        Ui.textIn(p, w - vw, y, vw, h, shown, Ui.INS15, color, Ui.RIGHT, parts, colors);
        Ui.textIn(p, 0f, y, w - vw - 8f, h, label, Ui.INS15, labelColor, Ui.LEFT, new String[0], new Color[0]);
        return h;
    }

    // one status line a pet and day, so the hover does not change on every show
    private static String dailyLine(Pet pet) {
        CampaignClockAPI clock = Global.getSector().getClock();
        Random random = new Random(Objects.hash(pet.id, clock.getCycle(), clock.getMonth(), clock.getDay()));
        String line = PetStatusManager.getInstance().getLine(pet, PetDataRepo.EVENT_STATUS, MiscIE.getCurrentInteractionTargetMarket() != null, random);
        return line == null ? "" : status(pet, line);
    }

    // takes the left click on its rect before the vanilla screen under it; takeMoves also hides the hover from what lies under it
    static class Click extends BaseCustomUIPanelPlugin {
        private final Runnable action;
        private final boolean takeMoves;
        private PositionAPI pos;
        private boolean down = false;
        boolean hover = false;

        Click(Runnable action, boolean takeMoves) {
            this.action = action;
            this.takeMoves = takeMoves;
        }

        @Override
        public void positionChanged(PositionAPI position) {
            pos = position;
        }

        @Override
        public void advance(float amount) {
            if (pos == null) return;
            float mx = Global.getSettings().getMouseX();
            float my = Global.getSettings().getMouseY();
            hover = mx >= pos.getX() && mx < pos.getX() + pos.getWidth() && my >= pos.getY() && my < pos.getY() + pos.getHeight();
        }

        @Override
        public void processInput(List<InputEventAPI> events) {
            if (pos == null) return;

            for (InputEventAPI event : events) {
                if (event.isConsumed() || !pos.containsEvent(event)) continue;

                if (event.isMouseMoveEvent()) {
                    if (takeMoves) event.consume();
                } else if (event.isLMBDownEvent()) {
                    event.consume();
                    down = true;
                } else if (event.isLMBUpEvent()) {
                    event.consume();
                    if (!down || action == null) continue;

                    down = false;
                    Global.getSoundPlayer().playUISound("ui_button_pressed", 1f, 1f);
                    action.run();
                }
            }
        }
    }

    void build(CustomPanelAPI parent, float x, float y, float w, float h, Pet pet) {
        CustomPanelAPI p = Ui.panel(parent, x, y, w, h);
        if (pet.isDead()) {
            buildGone(p, w, h, pet);
            return;
        }

        CampaignFleetAPI away = PetsPanel.awayFleet(pet);

        addName(p, w, pet);
        addTagline(p, w, pet);
        addIdent(p, w, pet, away);
        float shipY = addWant(p, addHearts(p, w, pet), w, pet, away);
        addPlace(p, shipY, w, pet, away);
        addTalents(p, shipY + STRIP_H + PetsPanel.HEAD_GAP, w, h - 44f, pet, true);
        addBottom(p, w, h, pet, heldReason(pet, away), away);
        SpriteAPI portrait = Global.getSettings().getSprite(pet.getIcon());
        Ui.painted(p, 0f, 0f, w, h, null, (pos, a) -> {
            if (view.play != null) view.play.paint(portrait, pos.getX() + IDENT / 2f, pos.getY() + pos.getHeight() - IDENT_Y - IDENT / 2f, PORTRAIT, view.clock, a);
            paintHearts(pos, a);
        });
        if (view.reveal.on(pet)) view.reveal.border(parent, x, y, w, h);
    }

    // two or more pets picked with shift click on the Pets tab: a row each, the bottom row acts on all of them
    void buildPicked(CustomPanelAPI parent, float x, float y, float w, float h, List<Pet> pets) {
        CustomPanelAPI p = Ui.panel(parent, x, y, w, h);
        Ui.heading(p, 0f, 0f, w, "Selected", String.valueOf(pets.size()));

        float top = Ui.HEADING_H + 4f;
        float vh = h - 44f - top;
        boolean scrolls = pets.size() * (PICK_ROW_H + PICK_GAP) - PICK_GAP > vh;
        UiScroll.Column list = scrolls ? UiScroll.list(p, 0f, top, w, vh, view.scroll, PetsView.PICKED) : null;
        float rw = scrolls ? list.width() : w;
        for (int i = 0; i < pets.size(); i++) {
            CustomPanelAPI r = scrolls ? list.block(PICK_ROW_H, i == 0 ? 0f : PICK_GAP) : Ui.panel(p, 0f, top + i * (PICK_ROW_H + PICK_GAP), w, PICK_ROW_H);
            pickedRow(r, rw, pets.get(i));
        }
        if (scrolls) list.end();

        addPickedBottom(p, w, h, pets);
    }

    private static void pickedRow(CustomPanelAPI r, float w, Pet pet) {
        Ui.card(r, 0f, 0f, w, PICK_ROW_H);
        UiImages.img(r, 3f, 3f, PICK_PORTRAIT, PICK_PORTRAIT, pet.getIcon());
        float hx = w - 8f - heartsWidth(HOVER_HEART, HOVER_HEART_GAP);
        float tw = hx - 8f - PICK_TEXT_X;
        Ui.text(r, PICK_TEXT_X, 7f, tw, pet.name);
        Ui.text(r, PICK_TEXT_X, 26f, tw, species(pet) + ", " + age(pet), Ui.gray());
        hearts(r, hx, 19f, pet, HOVER_HEART, HOVER_HEART_GAP);
    }

    // Clear, To cargo, Rehome with the total fee, Euthanize; in flight Clear and Euthanize only
    private void addPickedBottom(CustomPanelAPI p, float w, float h, List<Pet> pets) {
        Ui.rule(p, 0f, h - 36f, w);
        float y = h - BUTTON_H;
        Color hl = Misc.getHighlightColor();
        String count = String.valueOf(pets.size());
        String[] names = new String[pets.size()];
        for (int i = 0; i < names.length; i++) names[i] = pets.get(i).name;

        UiButtons.button(p, 0f, y, CLEAR_W, BUTTON_H, "Clear", UiButtons.Kind.STD, CutStyle.TL_BR, panel::clearPicked);
        UiButtons.button(p, w - BUTTON_W, y, BUTTON_W, BUTTON_H, "Euthanize", UiButtons.Kind.RED, CutStyle.TL_BR,
                () -> panel.popup(new UiConfirm("Confirm", info -> {
                    info.addPara("Euthanize %s pets?", 0f, hl, count);
                    names(info, names);
                }, () -> {
                    view.picked.clear();
                    for (Pet pet : pets) PetStatusManager.getInstance().reportPetDied(pet, PetStatusManager.PetDeathCause.EUTHANIZED);
                })));
        if (shop == null) return;

        List<String> older = new ArrayList<>();
        for (Pet pet : pets) if (pet.age >= PetConstants.BOX_DAYS) older.add(pet.name);
        ButtonAPI box = UiButtons.button(p, CLEAR_W + 6f, y, CARGO_W, BUTTON_H, "To cargo", older.isEmpty() ? UiButtons.Kind.STD : UiButtons.Kind.OFF, CutStyle.TL_BR,
                older.isEmpty() ? () -> {
                    view.picked.clear();
                    for (Pet pet : pets) PetStatusManager.getInstance().toChamber(pet);
                    panel.refresh();
                } : null);
        if (older.isEmpty()) Ui.bottomTooltip(p, box, "To cargo", "A young in a Cryochamber does not age and can be sold.");
        else if (older.size() > 3) bottomTip(p, box, "To cargo", "Only young under a week fit into a Cryochamber. %s of the selected pets are older.", String.valueOf(older.size()));
        else bottomTip(p, box, "To cargo", "Only young under a week fit into a Cryochamber. " + nameList(older.size()) + (older.size() == 1 ? " is older." : " are older."), older.toArray(new String[0]));

        float fee = pets.size() * PetConstants.REHOME_FEE;
        String feeText = Misc.getDGSCredits(fee);
        float credits = Global.getSector().getPlayerFleet().getCargo().getCredits().get();
        boolean broke = credits < fee;
        ButtonAPI rehome = UiButtons.button(p, w - BUTTON_W - 6f - FEE_W, y, FEE_W, BUTTON_H, "Rehome", broke ? UiButtons.Kind.OFF : UiButtons.Kind.RED, CutStyle.TL_BR,
                null, feeText, broke ? Ui.neg() : null, Ui.ORB12, broke ? null : () -> panel.popup(new UiConfirm("Confirm", info -> {
                    info.addPara("Rehome %s pets for a fee of %s?", 0f, hl, count, feeText);
                    names(info, names);
                }, () -> {
                    view.picked.clear();
                    for (Pet pet : pets) shop.rehome(pet);
                })));
        if (broke) bottomTip(p, rehome, "Rehome", "Rehoming %s pets costs %s. You have %s.", count, feeText, Misc.getDGSCredits(credits));
    }

    // the names after an empty line, comma separated
    private static void names(TooltipMakerAPI info, String[] names) {
        info.addPara(String.join(", ", Collections.nCopies(names.length, "%s")), Ui.wrapHeight("Ag", Ui.INS21, 100f), Misc.getHighlightColor(), names);
    }

    // %s, %s and %s
    private static String nameList(int n) {
        return n == 1 ? "%s" : String.join(", ", Collections.nCopies(n - 1, "%s")) + " and %s";
    }

    private static void bottomTip(CustomPanelAPI p, UIComponentAPI target, String title, String format, String... hl) {
        Ui.tooltip(p, target, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.ABOVE, t -> {
            t.setBgAlpha(1f);
            t.addPara(title, Misc.getHighlightColor(), 0f);
            t.addPara(format, 10f, Misc.getHighlightColor(), hl);
        });
    }

    // a dead, sold or rehomed pet: the top part with no star, want or ship, its titles, the tables; Family tree only on the Remembered list
    private void buildGone(CustomPanelAPI p, float w, float h, Pet pet) {
        PetHusbandry.title(p, w, pet.name);
        PetHusbandry.tagline(p, w, goneLine(pet));

        Ui.card(p, 0f, IDENT_Y, IDENT, IDENT);
        speciesTip(p, UiImages.img(p, 4f, IDENT_Y + 4f, PORTRAIT, PORTRAIT, pet.getIcon(), null, DIM), pet, null);
        List<GridRow> rows = new ArrayList<>();
        rows.add(GridRow.of("Species", species(pet), Ui.text()));
        rows.add(GridRow.of("Disposition", Misc.ucFirst(pet.sheet.disposition), Academy.COLOURS_BY_PERSONALITY.get(pet.sheet.disposition)));
        rows.add(GridRow.of("Age", PetTree.goneAge(pet), Ui.text()));
        rows.add(GridRow.of("Young", String.valueOf(PetTree.young(pet)), Ui.hl()));
        UiData.grid(p, GRID_X, IDENT_Y, w - GRID_X, UiData.GRID_ROW_H, rows);
        dispositionTip(p, GRID_X, IDENT_Y + UiData.GRID_ROW_H, w - GRID_X, pet);

        float y = IDENT_Y + IDENT + TITLES_GAP;
        List<PetTitle> titles = pet.getTitles();
        List<String> names = new ArrayList<>();
        for (PetTitle title : titles) names.add(title.label);
        float th = hoverRow(p, y, w, "Titles", Ui.text(), names.isEmpty() ? "None" : String.join(", ", names), names.isEmpty() ? Ui.gray() : Ui.text(), null);
        Ui.tooltip(p, Ui.panel(p, 0f, y, w, th), Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.BELOW, t -> titlesTip(t, titles));

        boolean listed = view.tab == PetsView.TAB_PETS;
        addTalents(p, y + th + PetsPanel.HEAD_GAP, w, listed ? h - 44f : h, pet, true);
        if (!listed) return;
        Ui.rule(p, 0f, h - 36f, w);
        PetsPanel.tabButton(p, 0f, h - BUTTON_H, TREE_W, BUTTON_H, "Family tree", PetStatusManager.Unlock.TREE, () -> panel.showTree(pet));
    }

    // a favourite that died in another game: what PetMemorialFile keeps of it
    void buildLost(CustomPanelAPI parent, float x, float y, float w, float h, PetMemorial.Gone gone) {
        CustomPanelAPI p = Ui.panel(parent, x, y, w, h);
        PetHusbandry.title(p, w, gone.name());
        PetHusbandry.tagline(p, w, gone.name() + " was lost in another universe.");

        Ui.card(p, 0f, IDENT_Y, IDENT, IDENT);
        UiImages.grey(p, 4f, IDENT_Y + 4f, PORTRAIT, PORTRAIT, gone.icon());
        UiData.grid(p, GRID_X, IDENT_Y, w - GRID_X, UiData.GRID_ROW_H, List.of(
                GridRow.of("Species", gone.species(), Ui.text()),
                GridRow.of("Age", "Died at " + gone.age(), Ui.text())));

        List<String> titles = gone.titles();
        hoverRow(p, IDENT_Y + IDENT + TITLES_GAP, w, "Titles", Ui.text(), titles.isEmpty() ? "None" : String.join(", ", titles), titles.isEmpty() ? Ui.gray() : Ui.text(), null);
    }

    // an offer of the Adoption tab: no name field, no hearts or ship; Keeping, then talents only (an offer has no mutation or flaw)
    void buildOffer(CustomPanelAPI parent, float x, float y, float w, float h, Pet offer) {
        CustomPanelAPI p = Ui.panel(parent, x, y, w, h);
        PetHusbandry.title(p, w, offer.name);
        PetHusbandry.tagline(p, w, status(offer, view.lines.computeIfAbsent(offer.id, id -> offerLine(offer))));

        Ui.card(p, 0f, IDENT_Y, IDENT, IDENT);
        speciesTip(p, UiImages.img(p, 4f, IDENT_Y + 4f, PORTRAIT, PORTRAIT, offer.getIcon()), offer, null);
        UiData.grid(p, GRID_X, IDENT_Y, w - GRID_X, UiData.GRID_ROW_H, List.of(
                GridRow.of("Species", species(offer), Ui.text()),
                GridRow.of("Disposition", Misc.ucFirst(offer.sheet.disposition), Academy.COLOURS_BY_PERSONALITY.get(offer.sheet.disposition)),
                GridRow.of("Age", age(offer), Ui.text()),
                GridRow.of("Life left", PetPlaceDialog.about(offer.getLifetime() - offer.age), Ui.text())));
        dispositionTip(p, GRID_X, IDENT_Y + UiData.GRID_ROW_H, w - GRID_X, offer);

        float ky = IDENT_Y + IDENT + PetsPanel.HEAD_GAP;
        addKeeping(p, ky, w, offer);
        addTalents(p, ky + Ui.HEADING_H + 42f + PetsPanel.HEAD_GAP, w, h - 44f, offer, false);

        Ui.rule(p, 0f, h - 36f, w);
        float by = h - BUTTON_H;
        scanButton(p, 0f, by, shop, offer, view.reveal, null, () -> {
            view.reveal.begin(offer, view.clock);
            shop.geneScan(offer);
            panel.refresh();
        });
        adoptButton(p, w, by, offer);
    }

    private static String offerLine(Pet offer) {
        PetDataRepo.Line line = PetDataRepo.pickLine(PetDataRepo.getLines(), PetDataRepo.EVENT_STATUS, offer.getData(), PetMood.CONTENT.id(),
                offer.sheet.disposition, Set.of(PetDataRepo.CONTEXT_STORAGE), Misc.random);
        return line == null ? "" : line.text();
    }

    private static void addKeeping(CustomPanelAPI p, float y, float w, Pet pet) {
        Ui.thead(p, 0f, y, w, new String[]{"Keeping"}, new float[]{8f}, new float[]{200f}, new Alignment[]{Ui.LEFT});
        eats(p, y + Ui.HEADING_H + 4f, w, pet.getData(), pet.getFoodPerMonth(), true);

        int days = Math.round(PetGenetics.broodDays(pet.getData(), pet.sheet, pet.sheet, PetDataRepo.getTraits()));
        UiData.grid(p, 0f, y + Ui.HEADING_H + 24f, w, 18f, List.of(GridRow.of("Incubation time", days + " days", Ui.text())));
    }

    // grey with the amount in red when short
    private void adoptButton(CustomPanelAPI p, float w, float y, Pet offer) {
        float price = shop.getOfferPrice(offer);
        float credits = Global.getSector().getPlayerFleet().getCargo().getCredits().get();
        boolean afford = credits >= price;
        String cost = Ui.credits(price);
        ButtonAPI button = UiButtons.button(p, w - ADOPT_W, y, ADOPT_W, BUTTON_H, "Adopt", afford ? UiButtons.Kind.GREEN : UiButtons.Kind.OFF, CutStyle.TL_BR,
                UiImages.creditsSprite(), cost, afford ? null : Ui.neg(), Ui.ORB12, afford ? () -> panel.popup(PetPlaceDialog.adopt(offer, shop)) : null);
        if (!afford) Ui.bottomTooltip(p, button, "Adopt", "Adopting " + offer.name + " costs " + cost + ". You have " + Ui.credits(credits) + ".");
    }

    static String goneLine(Pet pet) {
        DeathData data = pet.deathData;
        if (data == null || data.cause == null) return pet.name + " is gone.";

        String on = data.date != null ? " on " + data.date + "." : ".";
        String ship = data.shipName != null ? " the " + data.shipName : " its ship";
        return switch (data.cause) {
            case NATURAL -> pet.name + " died of old age" + on;
            case COMBAT -> pet.name + " was lost with" + ship + on;
            case STARVED -> pet.name + " starved" + on;
            case SOLD -> pet.name + " was sold with" + ship + on;
            case EUTHANIZED -> pet.name + " was put to sleep" + on;
            case REHOMED -> pet.name + " went to a new home" + on;
            default -> pet.name + " was lost" + on;
        };
    }

    private void addName(CustomPanelAPI p, float w, Pet pet) {
        view.nameField = nameField(p, 0f, 0f, w, pet.name);
        view.namePet = pet.id;
        addStar(p, w - 24f, 4f, pet);
    }

    // gold when set, an outline when not, grey when every favourite slot is taken
    private void addStar(CustomPanelAPI p, float x, float y, Pet pet) {
        boolean can = PetStatusManager.getInstance().canFavourite(pet);
        // a blocked star still takes the click, the name field under it would start editing
        Click click = new Click(can ? () -> {
            pet.setFavourite(!pet.favourite);
            panel.refresh();
        } : null, false);

        CustomPanelAPI star = p.createCustomPanel(STAR_SIZE, STAR_SIZE, click);
        p.addComponent(star).inTL(x, y);
        Ui.painted(star, 0f, 0f, STAR_SIZE, STAR_SIZE, null, (pos, a) -> {
            Color c = pet.favourite ? Ui.hl() : can ? (click.hover ? Ui.bright() : Ui.base()) : STAR_OFF;
            paintStar(pos.getX(), pos.getY(), pet.favourite, c, a);
        });

        String rule = "Up to " + PetConstants.MAX_FAVOURITES + " pets. Only favourites have wants, and only they reach hearts 4 and 5.";
        if (can) Ui.tooltip(p, star, pet.favourite ? "Favourite" : "Make a favourite", rule);
        else Ui.tooltip(p, star, "Make a favourite", rule, "Unstar another pet first.");
    }

    private static void paintStar(float x, float y, boolean filled, Color c, float alpha) {
        float s = STAR_SIZE / 20f;
        if (filled) {
            UiDraw.fan(x, y, STAR_SIZE, 20f, STAR, 10f, 10f, c, alpha);
            return;
        }

        int n = STAR.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            UiDraw.line(x + STAR[2 * i] * s, y + STAR_SIZE - STAR[2 * i + 1] * s, x + STAR[2 * j] * s, y + STAR_SIZE - STAR[2 * j + 1] * s,
                    1.2f, c, 1f, 1f, 1f, alpha, false);
        }
    }

    // To cargo left of right while the pet is young enough for a Cryochamber; returns where the text left of it ends
    private float boxButton(CustomPanelAPI p, float right, float by, Pet pet) {
        if (pet.age >= PetConstants.BOX_DAYS) return right;
        float x = right - 6f - BUTTON_W;
        ButtonAPI box = UiButtons.button(p, x, by, BUTTON_W, BUTTON_H, "To cargo", UiButtons.Kind.STD, CutStyle.TL_BR, () -> {
            PetStatusManager.getInstance().toChamber(pet);
            panel.refresh();
        });
        Ui.tooltip(p, box, "To cargo", "A Cryochamber in the fleet cargo. It does not age there.", "Only young under a week fit into a Cryochamber.");
        return x;
    }

    static TextFieldAPI nameField(CustomPanelAPI p, float x, float y, float w, String name) {
        TextFieldAPI field = UiButtons.field(p, x, y, w, NAME_H, name, PetConstants.NAME_MAX_CHARS, Ui.ORB20);
        field.setMidAlignment();
        field.setColor(Ui.bright());
        return UiButtons.boxed(p, x, y, w, NAME_H, field);
    }

    static String trimName(String typed) {
        String name = typed.trim();
        return name.length() > PetConstants.NAME_MAX_CHARS ? name.substring(0, PetConstants.NAME_MAX_CHARS).trim() : name;
    }

    private void addTagline(CustomPanelAPI p, float w, Pet pet) {
        boolean answer = view.answer != null;
        String text = answer ? view.answer.replace("%s", pet.name) : status(pet, view.lines.computeIfAbsent(pet.id, id -> line(pet)));
        if (text == null || text.isEmpty()) return;

        String shown = Ui.lines(text, Ui.INS15, w, 2);
        Ui.wrap(p, 0f, TAG_Y, w, shown, Ui.INS15, answer ? Ui.text() : Ui.gray(), Alignment.TMID, new String[0], new Color[0]);
    }

    // the line is kept with its %s, so a rename shows at once
    private String line(Pet pet) {
        String line = PetStatusManager.getInstance().getLine(pet, PetDataRepo.EVENT_STATUS, shop != null);
        return line == null ? "" : line;
    }

    // the pet box tooltip's species part; name is the full name of a cut row label, else null
    static void speciesTip(CustomPanelAPI p, UIComponentAPI target, Pet pet, String name) {
        PetData data = pet.getData();
        float perMonth = pet.getFoodPerMonth();
        Ui.tooltip(p, target, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.BELOW, t -> {
            if (name != null) t.addPara(name, Ui.hl(), 0f);
            t.addPara(data.species, Ui.hl(), name != null ? 10f : 0f);
            PetItemPlugin.addSpeciesInfo(t, data, perMonth, 3f);
        });
    }

    // the food row of a tooltip
    public static CustomPanelAPI eatsLine(float w, PetData data, float perMonth) {
        CustomPanelAPI line = Global.getSettings().createCustom(w, UiData.GRID_ROW_H, new UiCanvas());
        eats(line, 0f, w, data, perMonth, false);
        return line;
    }

    // amount left, the foods right in meal order split by a slash; tips gives each icon its name, a tooltip cannot hover its own content
    public static void eats(CustomPanelAPI p, float y, float w, PetData data, float perMonth, boolean tips) {
        float h = UiData.GRID_ROW_H;
        float sw = Ui.width(FOOD_SEP, Ui.INS15) + 2f;
        float x = w;
        List<String> foods = data.getMealOrder();
        for (int i = foods.size() - 1; i >= 0; i--) {
            CommoditySpecAPI spec = Global.getSettings().getCommoditySpec(foods.get(i));
            if (spec == null) continue;
            x -= FOOD_ICON;
            CustomPanelAPI icon = UiImages.img(p, x, y + (h - FOOD_ICON) / 2f, FOOD_ICON, FOOD_ICON, spec.getIconName());
            if (tips && Commodities.SUPPLIES.equals(spec.getId())) Ui.tooltip(p, icon, spec.getName(), "Only when nothing else is aboard. Hearts grow at "
                    + Math.round(PetConstants.SUPPLIES_HEART_RATE * 100f) + "% while it eats them.");
            else if (tips) Ui.tooltip(p, icon, null, spec.getName());
            if (i > 0) {
                x -= FOOD_GAP + sw;
                Ui.textIn(p, x, y, sw, h, FOOD_SEP, Ui.INS15, Ui.gray(), Ui.CENTER, new String[0], new Color[0]);
                x -= FOOD_GAP;
            }
        }

        String amount = Misc.getRoundedValueMaxOneAfterDecimal(perMonth);
        Ui.textIn(p, 0f, y, x - 8f, h, "Eats " + amount + " per month", Ui.INS15, Ui.text(), Ui.LEFT, new String[]{amount}, new Color[]{Ui.hl()});
    }

    private static String status(Pet pet, String line) {
        return line.isEmpty() ? "" : line.replace("%s", pet.name) + ".";
    }

    private void addIdent(CustomPanelAPI p, float w, Pet pet, CampaignFleetAPI away) {
        boolean canPet = away == null;
        CustomPanelAPI card = UiButtons.row(p, 0f, IDENT_Y, IDENT, IDENT, false, canPet, null, canPet ? () -> pet(pet) : null);
        SpriteAPI sprite = Global.getSettings().getSprite(pet.getIcon());
        Ui.painted(card, 4f, 4f, PORTRAIT, PORTRAIT, null, (pos, a) -> paintPortrait(sprite, pos, a));
        if (!canPet) Ui.tooltip(p, card, null, pet.name + " is out with " + away.getName() + ".");
        else speciesTip(p, card, pet, null);
        if (pet.want != null) UiImages.img(p, IDENT - 18f, IDENT_Y, 16f, 16f, quest());

        if (view.clicks > 0) UiData.thinbar(p, 0f, IDENT_Y + IDENT + 3f, IDENT, view.clicks / (float) PetConstants.PETTING_CLICKS, HEART_RED);

        PetMood mood = pet.getMood();
        List<GridRow> rows = new ArrayList<>();
        rows.add(GridRow.of("Species", species(pet), Ui.text()));
        rows.add(GridRow.of("Disposition", Misc.ucFirst(pet.sheet.disposition), Academy.COLOURS_BY_PERSONALITY.get(pet.sheet.disposition)));
        rows.add(GridRow.of("Age", age(pet), Ui.text()));
        rows.add(GridRow.of("Mood", mood.label, mood.getColor()));
        UiData.grid(p, GRID_X, IDENT_Y, w - GRID_X, UiData.GRID_ROW_H, rows);

        dispositionTip(p, GRID_X, IDENT_Y + UiData.GRID_ROW_H, w - GRID_X, pet);
        String tip = moodTip(pet, mood);
        if (tip != null) Ui.solidTooltip(p, Ui.panel(p, GRID_X, IDENT_Y + (rows.size() - 1) * UiData.GRID_ROW_H, w - GRID_X, UiData.GRID_ROW_H), mood.label, tip);
    }

    static void dispositionTip(CustomPanelAPI p, float x, float y, float w, Pet pet) {
        String d = pet.sheet.disposition;
        String captain = captainSeen(pet) ? "With the Captain talent, it commands its ship as " + (d.startsWith("a") ? "an " : "a ") + d + " officer." : "Affects an unknown talent.";
        Ui.solidTooltip(p, Ui.panel(p, x, y, w, UiData.GRID_ROW_H), Misc.ucFirst(d), captain, "Affects lines on board and after a fight.", "Disposition is hereditary.");
    }

    // read on this pet or on any pet the player has or had
    static boolean captainSeen(Pet pet) {
        return pet.sheet.isKnown(PetHullmod.CAPTAIN) || PetStatusManager.getInstance().getSeenTraits().contains(PetHullmod.CAPTAIN);
    }

    // the cause and the fix
    private static String moodTip(Pet pet, PetMood mood) {
        String share = Math.round(PetConstants.SUPPLIES_HEART_RATE * 100f) + "%";
        String food = realFood(pet);
        return switch (mood) {
            case HUNGRY -> "No food for its next meal. It eats " + foods(pet) + ".";
            case UNSETTLED -> "Moved to a new ship. Its talents are off for " + days(pet.unsettledDays) + ".";
            case SHELL_SHOCKED -> "It was in a fight. It calms down in " + days(pet.shellShockedDays) + ".";
            case SULKING -> "It missed " + PetConstants.SULK_LAPSES + " wants in a row. Answer the next one, or unstar it.";
            case UNHAPPY_WITH_FOOD -> "It ate Supplies. Hearts grow at " + share + (food != null ? " until it gets " + food + "." : ".");
            case HAPPY -> "Petted or got what it wanted lately.";
            case SLEEPY -> "Getting old.";
            case CONTENT -> null;
        };
    }

    private static String days(float days) {
        int n = Math.max(1, (int) Math.ceil(days));
        return n + (n == 1 ? " day" : " days");
    }

    // every food by its commodity name, in the order it eats them
    private static String foods(Pet pet) {
        List<String> names = new ArrayList<>();
        for (String food : pet.getData().getMealOrder()) names.add(Global.getSettings().getCommoditySpec(food).getName());
        if (names.size() < 2) return names.isEmpty() ? "nothing listed" : names.get(0);
        return String.join(", ", names.subList(0, names.size() - 1)) + " or " + names.get(names.size() - 1);
    }

    static String age(Pet pet) {
        return (pet.isYoung() ? "Young, " : pet.isOld() ? "Old, " : "Adult, ") + pet.getSpan();
    }

    private void pet(Pet pet) {
        boolean motion = Setting.PET_MOTION.enabled();
        view.clicks++;
        if (motion) view.hearts.add(new PetsView.Heart(view.clock, Misc.random.nextFloat() * 24f - 12f, 40f, 10f));

        if (view.clicks >= PetConstants.PETTING_CLICKS) {
            view.clicks = 0;
            pet.pet();
            String event = pet.isStarving() ? PetDataRepo.EVENT_PETTING_STARVING : PetDataRepo.EVENT_PETTING;
            String line = PetStatusManager.getInstance().getLine(pet, event, shop != null);
            view.answer = line;

            if (motion) {
                view.pettedAt = view.clock;
                for (int i = 0; i < 6; i++) {
                    float angle = (float) Math.toRadians(30f + i * 24f);
                    view.hearts.add(new PetsView.Heart(view.clock, (float) Math.cos(angle) * 52f, (float) Math.sin(angle) * 52f, 8f + (i % 3) * 2f));
                }
            }
        }

        panel.refresh();
    }

    // grow to 1.2 and back with one eased full turn over PET_TIME after the last petting click
    private void paintPortrait(SpriteAPI sprite, PositionAPI pos, float alpha) {
        if (view.play != null && view.play.holdsPortrait(view.clock)) return;
        float t = view.pettedAt < 0f ? 1f : (view.clock - view.pettedAt) / PET_TIME;
        float scale = 1f;
        float angle = 0f;
        if (t >= 0f && t < 1f) {
            scale = 1f + PET_GROW * (float) Math.sin(Math.PI * t);
            angle = -360f * t * t * (3f - 2f * t);
        }

        float size = Math.round(PORTRAIT * scale);
        sprite.setSize(size, size);
        sprite.setAngle(angle);
        sprite.setColor(Color.WHITE);
        sprite.setAlphaMult(alpha);
        sprite.setNormalBlend();
        sprite.renderAtCenter(Math.round(pos.getX() + pos.getWidth() / 2f), Math.round(pos.getY() + pos.getHeight() / 2f));
        sprite.setAngle(0f);
    }

    // hearts rise from the top of the portrait and fade, the column is the painter's frame
    private void paintHearts(PositionAPI pos, float alpha) {
        float ox = pos.getX() + IDENT / 2f;
        float oy = pos.getY() + pos.getHeight() - IDENT_Y - 8f;

        for (PetsView.Heart heart : view.hearts) {
            float t = (view.clock - heart.start()) / HEART_LIFE;
            if (t < 0f || t >= 1f) continue;

            float ease = 1f - (1f - t) * (1f - t);
            float hx = ox + heart.dx() * ease - heart.size() / 2f;
            float hy = oy + heart.dy() * ease;
            UiDraw.fan(Math.round(hx), Math.round(hy), heart.size(), 14f, HEART, 7f, 7f, HEART_RED, alpha * (1f - t));
        }
    }

    // returns the top of the ship strip
    private float addHearts(CustomPanelAPI p, float w, Pet pet) {
        float y = HEARTS_Y;
        boolean off = pet.isUnsettled();
        Ui.text(p, 0f, y, 120f, "Hearts");
        float hx = w - heartsWidth(CARD_HEART, CARD_HEART_GAP);
        hearts(p, hx, y + 2f, pet, CARD_HEART, CARD_HEART_GAP);
        HeartLine next = nextHeart(pet);
        if (next != null) Ui.runs(p, HEART_LINE_X, y, hx - HEART_LINE_GAP - HEART_LINE_X, Ui.INS15, next.color(), Ui.RIGHT, next.text(),
                new String[]{next.number()}, new Color[]{Ui.hl()});
        UiData.thinbar(p, 0f, y + 21f, w, pet.getHeartProgress(), off ? HEART_OFF : HEART_RED);
        Ui.tooltip(p, Ui.panel(p, 0f, y, w, 24f), Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.BELOW, t -> heartsTip(t, pet));
        y += 28f;

        List<PetTitle> titles = pet.getTitles();
        List<String> names = new ArrayList<>();
        for (PetTitle title : titles) names.add(title.label);
        float th = hoverRow(p, y, w, "Titles", Ui.text(), names.isEmpty() ? "None" : String.join(", ", names), names.isEmpty() ? Ui.gray() : Ui.text(), null);
        Ui.tooltip(p, Ui.panel(p, 0f, y, w, th), Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.BELOW, t -> titlesTip(t, titles));
        y += th;

        if (off) {
            int days = (int) Math.ceil(pet.unsettledDays);
            y += hoverRow(p, y, w, "Effects off", Ui.gray(), days + (days == 1 ? " day left" : " days left"), Ui.gray(), String.valueOf(days));
        }

        return y + 16f;
    }

    private static void titlesTip(TooltipMakerAPI t, List<PetTitle> titles) {
        t.addPara("Titles", Ui.hl(), 0f);
        if (titles.isEmpty()) t.addPara("None yet.", 10f);
        for (int i = 0; i < titles.size(); i++) {
            PetTitle title = titles.get(i);
            t.addPara("%s: " + title.getReason(), i == 0 ? 10f : 3f, Ui.hl(), title.label);
        }
    }

    // the open want as a strip over the ship strip; a want with no button shows what answers it. returns the top of the ship strip
    private float addWant(CustomPanelAPI p, float y, float w, Pet pet, CampaignFleetAPI away) {
        PetWant want = pet.want;
        if (want == null) return y;

        Ui.card(p, 0f, y, w, WANT_H);
        UiImages.img(p, 10f, y + 10f, 20f, 20f, quest());
        // columns from the measured text: the longest row (come along, 30 days) needs 445 of the 468 px card
        float lw = Ui.width(want.label, Ui.INS15) + 4f;
        Ui.textIn(p, 40f, y, lw, WANT_H, want.label, Ui.INS15, Ui.text(), Ui.LEFT, new String[0], new Color[0]);
        String days = daysLeft(pet.wantDaysLeft);
        float dx = 40f + lw + 12f;
        float dw = Ui.width(days, Ui.INS15) + 4f;
        Ui.textIn(p, dx, y, dw, WANT_H, days, Ui.INS15, Ui.gray(), Ui.LEFT, new String[]{daysLeftNumber(pet.wantDaysLeft)}, new Color[]{Ui.hl()});

        if (want.button == null) {
            float hx = dx + dw + 12f;
            Ui.textIn(p, hx, y, w - 8f - hx, WANT_H, want.hint, Ui.INS15, Ui.gray(), Ui.RIGHT, new String[0], new Color[0]);
            return y + WANT_H + 8f;
        }

        PetStatusManager manager = PetStatusManager.getInstance();
        String food = pet.getData().getFavouriteFood();
        String reason = away != null ? pet.name + " is out with " + away.getName() + "."
                : pet.storage != null ? pet.name + " is in pet storage."
                : want == PetWant.TREAT && !manager.hasTreat(pet) ? "No " + Global.getSettings().getCommoditySpec(food).getName() + " aboard." : null;

        ButtonAPI button = UiButtons.button(p, w - 6f - WANT_W, y + 8f, WANT_W, BUTTON_H, want.button, reason != null ? UiButtons.Kind.OFF : UiButtons.Kind.STD,
                reason != null ? null : () -> answer(pet, want));
        if (reason != null) Ui.tooltip(p, button, want.button, reason);
        else if (want == PetWant.TREAT) Ui.tooltip(p, button, want.button, "Takes 1 " + Global.getSettings().getCommoditySpec(food).getName() + ".");
        return y + WANT_H + 8f;
    }

    private void answer(Pet pet, PetWant want) {
        if (want == PetWant.TREAT) PetStatusManager.getInstance().treat(pet);
        else {
            pet.play();
            if (Setting.PET_MOTION.enabled()) view.play = new PetPlay(view.clock, Misc.random);
        }

        view.answer = PetStatusManager.getInstance().getLine(pet, want == PetWant.TREAT ? PetDataRepo.EVENT_TREAT : PetDataRepo.EVENT_PLAY, shop != null);
        panel.refresh();
    }

    // every heart with how it comes and what it gives: reached in text, the next highlighted, the rest grey; the next step is on the card
    private static void heartsTip(TooltipMakerAPI t, Pet pet) {
        t.setBgAlpha(1f);
        t.addPara("Hearts", Ui.hl(), 0f);

        int hearts = pet.getHearts();
        float pad = 10f;
        for (int i = 1; i <= PetConstants.MAX_HEARTS; i++) {
            Color c = i <= hearts ? Ui.text() : i == hearts + 1 ? Ui.hl() : Ui.gray();
            t.addPara("Heart " + i + ": " + heartHow(i) + ". " + heartGives(i) + ".", c, pad);
            pad = 3f;
        }

        String pod = Math.round(PetConstants.POD_CHANCE_PER_HEART * 100f) + "%";
        String share = Math.round(PetConstants.SUPPLIES_HEART_RATE * 100f) + "%";
        t.addPara("Each heart adds %s to its escape pod chance. On Supplies, hearts grow at %s.", 10f, Ui.gray(), Ui.hl(), pod, share);
    }

    // the card's next heart line, null at five hearts; a pause has a cause the player can fix, so it is in the negative colour
    static HeartLine nextHeart(Pet pet) {
        int hearts = pet.getHearts();
        if (hearts >= PetConstants.MAX_HEARTS) return null;
        if (hearts >= PetConstants.TIME_HEARTS) {
            if (!pet.favourite) return new HeartLine("Star it to pass " + PetConstants.TIME_HEARTS + " hearts", null, Ui.gray());
            float need = PetConstants.HEART_DAYS[hearts] - pet.bondDays;
            float perWant = PetConstants.WANT_BOND_DAYS * PetGenetics.heartMult(pet.sheet, PetDataRepo.getTraits());
            String wants = String.valueOf(Math.max(1, (int) Math.ceil(need / perWant)));
            return new HeartLine("Answer its wants, about " + wants + " more", wants, Ui.gray());
        }

        if (!pet.isAboard()) return new HeartLine("Grows only on a ship", null, Ui.gray());
        if (pet.isUnsettled()) return new HeartLine("Paused while Unsettled", null, Ui.neg());
        if (pet.isStarving()) return new HeartLine("Paused while starving", null, Ui.neg());

        String days = days(pet.getDaysToHeart());
        return new HeartLine("Next heart in " + days + (pet.lastMealSupplies ? " (Supplies)" : ""), days.substring(0, days.indexOf(' ')), Ui.gray());
    }

    private static String heartHow(int heart) {
        if (heart > PetConstants.TIME_HEARTS) return "Favourites only, from answered wants, jumps and fights";
        return Math.round(PetConstants.HEART_DAYS[heart - 1]) + " days aboard";
    }

    private static String heartGives(int heart) {
        List<String> gives = new ArrayList<>();
        if (heart == PetConstants.MASCOT_HEARTS) gives.add("mascot effect");
        if (heart == PetConstants.NEST_HEARTS) gives.add("nest");
        gives.add(heart >= PetConstants.MAX_HEARTS ? "every talent on" : heart + (heart == 1 ? " talent on" : " talents on"));
        if (heart == PetConstants.READ_HEARTS) gives.add("every talent read");
        if (heart == PetConstants.MAX_HEARTS) gives.add("the " + PetTitle.BELOVED.label + " title");
        return Misc.ucFirst(String.join(", ", gives));
    }

    // mascot effect, then the talents best first, then mutations and flaws; only the rows scroll, unknown talents last
    private void addTalents(CustomPanelAPI p, float y, float w, float h, Pet pet, boolean body) {
        float ew = w - EFFECT_X - UiScroll.GUTTER;
        Ui.thead(p, 0f, y, w, new String[]{"Grade", "Talents", "Effect"}, new float[]{GRADE_X, TALENT_X, EFFECT_X},
                new float[]{GRADE_W, TALENT_W, ew}, new Alignment[]{Ui.CENTER, Ui.LEFT, Ui.RIGHT});
        float ty = y + Ui.HEADING_H + 4f;
        UiScroll.Column rows = UiScroll.list(p, 0f, ty, w, h - ty, view.scroll, PetsView.TALENTS);
        boolean gone = pet.isDead();
        if (!gone) mascotRow(rows, ew, pet);

        List<String> talents = pet.getTalents();
        int active = PetGenetics.activeCount(talents.size(), pet.getHearts());
        List<Integer> order = new ArrayList<>();
        PetReveal reveal = view.reveal;
        for (int i = 0; i < talents.size(); i++) if (pet.sheet.isKnown(talents.get(i)) && !reveal.scanned(pet, talents.get(i))) order.add(i);
        for (int i = 0; i < talents.size(); i++) if (!order.contains(i)) order.add(i);

        for (int i : order) {
            String id = talents.get(i);
            PetDataRepo.Trait trait = PetDataRepo.getTrait(id);
            CustomPanelAPI row = rows.block(UiData.GRID_ROW_H, 0f);
            if (reveal.lit(pet, id)) reveal.bar(row, rows.width(), UiData.GRID_ROW_H);

            if (!reveal.known(pet, id)) {
                talentRow(row, ew, "?", "Unknown", "", null, false);
                Ui.tooltip(row, row, "Unknown", "It shows itself once a heart switches it on, or with a gene scan.");
                continue;
            }

            String grade = trait.hasLevels() ? String.valueOf(pet.sheet.getGrade(id)) : null;
            String off = i < active && !gone ? offReason(pet, trait) : null;
            if (gone) talentRow(row, ew, grade, trait.name(), effectText(trait, trait.format(trait.value(pet.sheet.getGrade(id), 1f))), null, false);
            else if (i >= active) {
                int at = Math.min(PetConstants.MAX_HEARTS, i + 1);
                talentRow(row, ew, grade, trait.name(), "at " + at + (at == 1 ? " heart" : " hearts"), null, false);
            } else if (off != null) talentRow(row, ew, grade, trait.name(), "off", null, false);
            else {
                String v = trait.format(pet.getTalentValue(id));
                talentRow(row, ew, grade, trait.name(), effectText(trait, v), v.isEmpty() ? null : v, true);
            }

            Ui.tooltip(row, row, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.BELOW, t -> talentTip(t, pet, trait, off));
        }

        if (body) addBody(rows, ew, pet, reveal);
        rows.end();
    }

    private static void mascotRow(UiScroll.Column rows, float ew, Pet pet) {
        String value = mascotValue(pet);
        boolean on = pet.getMascotMult() > 0f && pet.isAboard();
        String effect = pet.isUnsettled() ? "off" : pet.getHearts() < PetConstants.MASCOT_HEARTS ? "at 1 heart" : on ? "Combat CR decay " + value : "off";
        CustomPanelAPI mascot = rows.block(UiData.GRID_ROW_H, 0f);
        talentRow(mascot, ew, null, "Mascot effect", effect, on ? value : null, on);

        String nest = Math.round((PetConstants.NEST_MULT - 1f) * 100f) + "%";
        List<String> tip = new ArrayList<>(List.of("A nest adds " + nest + "."));
        if (pet.getData().isHamster()) tip.add("A hamster counts twice.");
        if (pet.getHearts() >= PetConstants.MASCOT_HEARTS && !pet.isUnsettled() && !pet.isAboard()) tip.add(NO_SHIP);
        Ui.tooltip(mascot, mascot, "Mascot effect", tip.toArray(new String[0]));
    }

    // mutations are always known, flaws once read; a flaw on a ship stat is off without a ship
    private static void addBody(UiScroll.Column rows, float ew, Pet pet, PetReveal reveal) {
        Ui.thead(rows.heading(PetsPanel.HEAD_GAP), 0f, 0f, rows.width(), new String[]{"Level", "Mutations, flaws", "Effect"},
                new float[]{GRADE_X, TALENT_X, EFFECT_X}, new float[]{GRADE_W, TALENT_W, ew}, new Alignment[]{Ui.CENTER, Ui.LEFT, Ui.RIGHT});

        List<PetDataRepo.Trait> flaws = new ArrayList<>();
        float gap = 4f;
        for (String id : pet.sheet.traits.keySet()) {
            PetDataRepo.Trait trait = PetDataRepo.getTrait(id);
            if (trait == null) continue;
            if (trait.isFlaw() && reveal.known(pet, id)) flaws.add(trait);
            if (!trait.isMutation()) continue;

            bodyRow(rows.block(UiData.GRID_ROW_H, gap), ew, pet, trait);
            gap = 0f;
        }
        for (PetDataRepo.Trait trait : flaws) {
            CustomPanelAPI row = rows.block(UiData.GRID_ROW_H, gap);
            if (reveal.lit(pet, trait.id())) reveal.bar(row, rows.width(), UiData.GRID_ROW_H);
            bodyRow(row, ew, pet, trait);
            gap = 0f;
        }

        boolean read = reveal.flawsRead(pet);
        if (read && !flaws.isEmpty()) return;
        CustomPanelAPI row = rows.block(UiData.GRID_ROW_H, gap);
        if (reveal.lit(pet, PetReveal.FLAWS)) reveal.bar(row, rows.width(), UiData.GRID_ROW_H);
        if (read) {
            talentRow(row, ew, null, "No flaws", "", null, false);
        } else {
            talentRow(row, ew, "?", "Flaws: Unknown", "", null, false);
            Ui.tooltip(row, row, "Flaws: Unknown", "Flaws are read only by a gene scan.");
        }
    }

    private static void bodyRow(CustomPanelAPI row, float ew, Pet pet, PetDataRepo.Trait trait) {
        boolean off = trait.isFlaw() && !trait.stat().isEmpty() && !pet.isAboard() && !pet.isDead();
        String level = trait.hasLevels() ? String.valueOf(pet.sheet.getGrade(trait.id())) : null;
        String v = trait.format(trait.value(pet.sheet.getGrade(trait.id()), 1f));

        if (off) talentRow(row, ew, level, trait.name(), "off", null, false);
        else if (pet.isDead()) talentRow(row, ew, level, trait.name(), v.isEmpty() ? trait.effect() : trait.effect() + " " + v, null, false);
        else if (v.isEmpty()) talentRow(row, ew, level, trait.name(), trait.effect(), null, true);
        else talentRow(row, ew, level, trait.name(), trait.effect() + " " + v, v, true, trait.isFlaw() ? Ui.neg() : Ui.hl());
        Ui.tooltip(row, row, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.BELOW, t -> bodyTip(t, pet, trait, off));
    }

    private static void bodyTip(TooltipMakerAPI t, Pet pet, PetDataRepo.Trait trait, boolean off) {
        t.addPara(trait.name(), trait.isFlaw() ? Ui.neg() : Ui.hl(), 0f);
        if (trait.hasLevels()) t.addPara(trait.desc(), 10f, trait.isFlaw() ? Ui.neg() : Ui.hl(), trait.format(trait.value(trait.per(), 1f)));
        else t.addPara(trait.desc(), 10f);
        if (trait.cap() > 0f) t.addPara("At most %s.", 0f, Ui.hl(), trait.format(trait.cap()));
        if (off) t.addPara(NO_SHIP, Ui.gray(), 10f);
        if (!trait.flavour().isEmpty()) t.addPara(trait.flavour().replace("%s", pet.name), 10f);
    }

    private static String effectText(PetDataRepo.Trait trait, String v) {
        return v.isEmpty() ? trait.effect() : trait.effect() + " " + v;
    }

    private static void talentRow(CustomPanelAPI b, float ew, String grade, String name, String effect, String hl, boolean on) {
        talentRow(b, ew, grade, name, effect, hl, on, Ui.hl());
    }

    private static void talentRow(CustomPanelAPI b, float ew, String grade, String name, String effect, String hl, boolean on, Color hlColor) {
        Color c = on ? Ui.text() : Ui.gray();
        if (grade != null) Ui.textIn(b, GRADE_X, 0f, GRADE_W, UiData.GRID_ROW_H, grade, Ui.INS15, on ? Ui.hl() : c, Ui.CENTER, new String[0], new Color[0]);
        Ui.textIn(b, TALENT_X, 0f, TALENT_W, UiData.GRID_ROW_H, name, Ui.INS15, c, Ui.LEFT, new String[0], new Color[0]);
        Ui.textIn(b, EFFECT_X, 0f, ew, UiData.GRID_ROW_H, effect, Ui.INS15, c, Ui.RIGHT,
                hl != null ? new String[]{hl} : new String[0], hl != null ? new Color[]{hlColor} : new Color[0]);
    }

    private static void talentTip(TooltipMakerAPI t, Pet pet, PetDataRepo.Trait trait, String off) {
        t.addPara(trait.name(), Ui.hl(), 0f);
        if (trait.hasLevels()) t.addPara(trait.desc(), 10f, Ui.hl(), trait.format(trait.value(trait.per(), 1f)));
        else t.addPara(trait.desc(), 10f);
        if (trait.cap() > 0f) t.addPara("At most %s.", 0f, Ui.hl(), trait.format(trait.cap()));
        if (trait.isFleet()) t.addPara("Counts once per fleet, from the best pet.", 0f);
        if (trait.isSignature()) t.addPara("A signature talent.", 0f);
        if (off != null) t.addPara(off, Ui.neg(), 10f);
        if (!trait.flavour().isEmpty()) t.addPara(trait.flavour().replace("%s", pet.name), 10f);
    }

    // why an active talent gives nothing now, null when it works
    private static String offReason(Pet pet, PetDataRepo.Trait trait) {
        if (pet.isUnsettled()) return "Effects are off while it is Unsettled.";
        if (!pet.isAboard()) return NO_SHIP;
        if (trait.id().equals(PetHullmod.WAKE_RIDER) && !pet.favourite) return "Swims only while it is a favourite.";
        if (trait.id().equals(PetHullmod.CAPTAIN) && pet.captain != null && pet.assignedFleetMember.getCaptain() != pet.captain) {
            return "Another captain commands the " + pet.assignedFleetMember.getShipName() + ".";
        }
        if (!trait.isFleet()) return null;

        Pet lead = PetStatusManager.getInstance().getLead(pet.assignedFleetMember.getFleetData().getFleet(), trait.id());
        return lead == null || lead == pet ? null : lead.name + " has a better " + trait.name() + " in this fleet.";
    }

    // "2 more talents at 4 and 5 hearts.", null when every talent is on
    private static String moreTalents(Pet pet) {
        List<String> talents = pet.getTalents();
        int active = PetGenetics.activeCount(talents.size(), pet.getHearts());
        int n = talents.size() - active;
        if (n <= 0) return null;

        List<String> at = new ArrayList<>();
        for (int i = active; i < talents.size(); i++) {
            String heart = String.valueOf(Math.min(PetConstants.MAX_HEARTS, i + 1));
            if (!at.contains(heart)) at.add(heart);
        }

        String hearts = at.size() == 1 ? at.get(0) : String.join(", ", at.subList(0, at.size() - 1)) + " and " + at.get(at.size() - 1);
        return n + (n == 1 ? " more talent at " : " more talents at ") + hearts + (at.size() == 1 && at.get(0).equals("1") ? " heart." : " hearts.");
    }

    private void addPlace(CustomPanelAPI p, float y, float w, Pet pet, CampaignFleetAPI away) {
        Ui.card(p, 0f, y, w, STRIP_H);
        float by = y + 13f;
        List<FleetMemberAPI> free = PetStatusManager.getInstance().getFreeShips(Global.getSector().getPlayerFleet());
        String noShip = free.isEmpty() ? "No ship without a pet." : null;
        FleetMemberAPI member = pet.assignedFleetMember;

        if (member != null) {
            float bx = w - 6f - BUTTON_W - 6f - BUTTON_W;
            String reason = away != null ? "Out with " + away.getName() : shop == null ? noShip : null;
            UiImages.ship(p, 3f, y + 3f, 44f, member, true, false);
            Ui.text(p, 56f, y + 7f, bx - 64f, member.getShipName());
            Ui.text(p, 56f, y + 26f, bx - 64f, reason != null ? reason : shipClass(member), reason != null ? Ui.neg() : Ui.gray());

            UiButtons.button(p, bx, by, BUTTON_W, BUTTON_H, "Move...", reason != null ? UiButtons.Kind.OFF : UiButtons.Kind.STD, CutStyle.TL_BR,
                    reason != null ? null : () -> panel.popup(new PetPlaceDialog(pet, "Move", free, shop)));
            ButtonAPI unassign = UiButtons.button(p, w - 6f - BUTTON_W, by, BUTTON_W, BUTTON_H, "Unassign", away != null ? UiButtons.Kind.OFF : UiButtons.Kind.STD, CutStyle.TL_BR,
                    away != null ? null : () -> {
                        pet.place(null, null);
                        panel.refresh();
                    });
            if (away == null) Ui.tooltip(p, unassign, "Unassign", MENAGERIE_TIP);
            return;
        }

        Ui.dashbox(p, 3f, y + 3f, 44f, 44f);

        PetBrood brood = habitat(pet);
        if (brood != null) {
            Pet other = PetStatusManager.getInstance().get(brood.parentA.equals(pet.id) ? brood.parentB : brood.parentA);
            Ui.text(p, 56f, y + 7f, w - 64f, "Habitat " + (brood.habitat + 1));
            Ui.text(p, 56f, y + 26f, w - 64f, pet.storage.getMarket().getName() + (other != null ? ", with " + other.name : ""), Ui.gray());
            return;
        }

        if (pet.storage != null) {
            float bx = w - 6f - WIDE_W - 6f - BUTTON_W;
            float tw = boxButton(p, bx, by, pet) - 64f;
            Ui.text(p, 56f, y + 7f, tw, Ui.fit("Pet storage", Ui.INS15, tw));
            String where = noShip != null ? noShip : pet.storage.getMarket().getName();
            Ui.text(p, 56f, y + 26f, tw, Ui.fit(where, Ui.INS15, tw), noShip != null ? Ui.neg() : Ui.gray());

            UiButtons.button(p, bx, by, BUTTON_W, BUTTON_H, "Assign...", noShip != null ? UiButtons.Kind.OFF : UiButtons.Kind.STD, CutStyle.TL_BR,
                    noShip != null ? null : () -> panel.popup(new PetPlaceDialog(pet, "Assign", free, null)));
            ButtonAPI menagerie = UiButtons.button(p, w - 6f - WIDE_W, by, WIDE_W, BUTTON_H, "To menagerie", UiButtons.Kind.STD, CutStyle.TL_BR, () -> {
                pet.place(null, null);
                panel.refresh();
            });
            Ui.tooltip(p, menagerie, "To menagerie", MENAGERIE_TIP);
            return;
        }

        float bx = w - 6f - BUTTON_W;
        String reason = shop == null ? noShip : null;
        float tx = boxButton(p, bx, by, pet);
        Ui.text(p, 56f, y + 7f, tx - 64f, "Menagerie");
        Ui.text(p, 56f, y + 26f, tx - 64f, reason != null ? reason : "In the fleet, on no ship", reason != null ? Ui.neg() : Ui.gray());
        UiButtons.button(p, bx, by, BUTTON_W, BUTTON_H, "Assign...", reason != null ? UiButtons.Kind.OFF : UiButtons.Kind.STD, CutStyle.TL_BR,
                reason != null ? null : () -> panel.popup(new PetPlaceDialog(pet, "Assign", free, shop)));
    }

    static String shipClass(FleetMemberAPI member) {
        return member.getHullSpec().getHullName() + " class " + member.getHullSpec().getDesignation().toLowerCase();
    }

    // why the pet cannot be rehomed or euthanized from here, null when it can
    private static String heldReason(Pet pet, CampaignFleetAPI away) {
        if (away != null) return pet.name + " is out with " + away.getName() + ".";
        return habitat(pet) != null ? pet.name + " is in a habitat." : null;
    }

    static PetBrood habitat(Pet pet) {
        return pet.storage instanceof PetShop at ? at.getBrood(pet) : null;
    }

    private void addBottom(CustomPanelAPI p, float w, float h, Pet pet, String held, CampaignFleetAPI away) {
        Ui.rule(p, 0f, h - 36f, w);
        float y = h - BUTTON_H;
        Color hl = Misc.getHighlightColor();
        treeButton(p, y, pet, away);
        if (view.tab == PetsView.TAB_TREE) {
            planButton(p, TREE_W + 6f, y, pet);
            return;
        }

        if (shop != null) scanButton(p, TREE_W + 6f, y, shop, pet, view.reveal, scanHeld(pet, shop, away), () -> {
            view.reveal.begin(pet, view.clock);
            shop.geneScan(pet);
            panel.refresh();
        });

        if (shop == null) {
            euthanizeButton(p, w - WIDE_W, y, WIDE_W, pet, held);
            return;
        }

        String fee = Misc.getDGSCredits(PetConstants.REHOME_FEE);
        float credits = Global.getSector().getPlayerFleet().getCargo().getCredits().get();
        boolean broke = credits < PetConstants.REHOME_FEE;
        boolean blocked = held != null || broke;

        ButtonAPI rehome = UiButtons.button(p, w - 2f * BUTTON_W - 6f, y, BUTTON_W, BUTTON_H, "Rehome", blocked ? UiButtons.Kind.OFF : UiButtons.Kind.RED, CutStyle.TL_BR,
                blocked ? null : () -> panel.popup(new UiConfirm("Confirm", info -> info.addPara("Rehome %s for a fee of %s?", 0f,
                        new Color[]{hl, hl}, pet.name, fee), () -> shop.rehome(pet))));
        if (held != null) Ui.bottomTooltip(p, rehome, "Rehome", held);
        else if (broke) Ui.bottomTooltip(p, rehome, "Rehome", "Rehoming costs " + fee + ". You have " + Misc.getDGSCredits(credits) + ".");

        euthanizeButton(p, w - BUTTON_W, y, BUTTON_W, pet, held);
    }

    // Family tree on the Pets tab; in the tree it reads Show in Pets, grey for a pet the Pets list here does not show
    private void treeButton(CustomPanelAPI p, float y, Pet pet, CampaignFleetAPI away) {
        if (view.tab != PetsView.TAB_TREE) {
            PetsPanel.tabButton(p, 0f, y, TREE_W, BUTTON_H, "Family tree", PetStatusManager.Unlock.TREE, () -> panel.showTree(pet));
            return;
        }

        boolean listed = pet.isWithPlayer() || away != null || shop != null && pet.storage == shop;
        String reason = listed ? null : pet.storage instanceof PetShop at ? pet.name + " is in Pet storage at " + at.getMarket().getName() + "." : pet.name + " is not with your fleet.";
        ButtonAPI button = UiButtons.button(p, 0f, y, TREE_W, BUTTON_H, "Show in Pets", listed ? UiButtons.Kind.STD : UiButtons.Kind.OFF, CutStyle.TL_BR,
                listed ? () -> panel.showInPets(pet) : null);
        if (reason != null) Ui.tooltip(p, button, "Show in Pets", reason);
    }

    // the look before the species name, none for Wild type
    public static String species(Pet pet) {
        PetDataRepo.Look look = pet.getLook();
        return look != null ? look.name() + " " + pet.getData().species : pet.getData().species;
    }

    // a planned young with this pet in the first place, on the Planner tab
    private void planButton(CustomPanelAPI p, float x, float y, Pet pet) {
        String block = pet.getData().isNoSell() ? "This one does not pair." : pet.sheet.isKnown(PetGenetics.STERILE) && pet.sheet.getGrade(PetGenetics.STERILE) > 0 ? "Sterile." : null;
        if (block == null && !PetStatusManager.getInstance().isOpen(PetStatusManager.Unlock.PLAN)) block = PetStatusManager.Unlock.PLAN.reason;
        ButtonAPI button = UiButtons.button(p, x, y, BUTTON_W, BUTTON_H, "Plan pairing", block != null ? UiButtons.Kind.OFF : UiButtons.Kind.STD, CutStyle.TL_BR,
                block != null ? null : () -> panel.newPlan(pet.typeID, pet.id, null));
        if (block != null) Ui.tooltip(p, button, "Plan pairing", block);
    }

    // gone once everything is read; grey while its reveal runs, when the pet is not here, or with too few relics (cost in red)
    static void scanButton(CustomPanelAPI p, float x, float y, PetShop shop, Pet pet, PetReveal reveal, String held, Runnable scan) {
        boolean reading = reveal.reading(pet);
        if (pet.isRead() && !reading) return;

        String cost = String.valueOf(PetConstants.GENE_SCAN_COST);
        boolean afford = shop.canAffordScan();
        boolean ready = !reading && held == null && afford;
        ButtonAPI button = UiButtons.relic(p, x, y, SCAN_W, BUTTON_H, "Gene scan", PetConstants.GENE_SCAN_COST, afford, CutStyle.TL_BR, ready ? scan : null);
        if (reading) return;

        if (held != null) Ui.tooltip(p, button, "Gene scan", held);
        else Ui.tooltip(p, button, "Gene scan", "Reads every talent and flaw of " + pet.name + ".",
                "Costs " + cost + " " + RelicHelper.getName() + ". You have " + shop.getRelics() + ".");
    }

    // a scan needs the pet here: with the fleet, in storage or a habitat of this center
    static String scanHeld(Pet pet, PetShop shop, CampaignFleetAPI away) {
        if (away != null) return pet.name + " is out with " + away.getName() + ".";
        if (pet.storage instanceof PetShop at && at != shop) return pet.name + " is in Pet storage at " + at.getMarket().getName() + ".";
        return pet.isWithPlayer() || pet.storage == shop ? null : pet.name + " is not with your fleet.";
    }

    private void euthanizeButton(CustomPanelAPI p, float x, float y, float w, Pet pet, String held) {
        ButtonAPI button = UiButtons.button(p, x, y, w, BUTTON_H, "Euthanize", held != null ? UiButtons.Kind.OFF : UiButtons.Kind.RED, CutStyle.TL_BR,
                held != null ? null : () -> euthanize(pet));
        if (held != null) Ui.bottomTooltip(p, button, "Euthanize", held);
    }

    private void euthanize(Pet pet) {
        panel.popup(new UiConfirm("Confirm", info -> info.addPara("Euthanize %s?", 0f, Misc.getHighlightColor(), pet.name),
                () -> PetStatusManager.getInstance().reportPetDied(pet, PetStatusManager.PetDeathCause.EUTHANIZED)));
    }
}
