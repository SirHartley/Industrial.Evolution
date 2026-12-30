package indevo.industries.academy.plugins;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.BaseCustomDialogDelegate;
import com.fs.starfarer.api.campaign.CampaignFleetAPI;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.characters.SkillSpecAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.impl.campaign.OfficerLevelupPluginImpl;
import com.fs.starfarer.api.impl.campaign.ids.Commodities;
import com.fs.starfarer.api.plugins.OfficerLevelupPlugin;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.ids.ItemIds;
import indevo.industries.academy.industry.Academy;
import indevo.industries.academy.industry.Academy.QueuedTraining;
import indevo.items.installable.SpecialItemEffectsRepo;
import indevo.utils.helper.BillingHelper;
import indevo.utils.ui.*;
import indevo.utils.ui.UiData.GridRow;

import java.awt.*;
import java.util.List;
import java.util.*;

public class AcademyPanelDelegate extends BaseCustomDialogDelegate {

    public static final float BOARD_W = 1104f;
    public static final float BOARD_H = 780f;
    static final float DETAIL_W = 295f;
    static final float BODY_Y = 64f;
    static final float TAB_W = 210f;
    static final float ROW_H = 60f;
    static final float ROW_GAP = 4f;
    static final float GROUP_GAP = 10f;
    static final float EMPTY_H = 24f;
    static final float PORTRAIT = 46f;
    static final float SKILL = 40f;
    static final float MARKER = 28f;
    // portrait, ship and colony box keep the same space on every side
    static final float PAD = (ROW_H - PORTRAIT) / 2f;
    static final float SKILL_Y = (ROW_H - SKILL) / 2f;
    static final float TEXT_X = PAD + PORTRAIT + 9f;
    static final float STATE_X = TEXT_X + 168f;
    // two ins15 lines, 19 apart and 17 high
    static final float LINE_1 = (ROW_H - 36f) / 2f;
    static final float LINE_2 = LINE_1 + 19f;
    static final float PIP_W = 14f;
    static final float PIP_H = 5f;
    static final float PIP_GAP = 2f;
    static final float SALARY_W = 70f;
    static final float SKILL_X = 363f;
    static final float ASSIGN_X = 493f;
    static final float NAME_W = 162f;
    static final float BAR_X = STATE_X + 90f;

    private final Academy academy;
    private final AcademyView view;
    private final Runnable onLeave;
    private CustomDialogCallback callback;
    private UiRoot root;
    private boolean open = false;

    record Skill(SkillSpecAPI spec, boolean elite) {
    }

    public AcademyPanelDelegate(Academy academy, AcademyView view, Runnable onLeave) {
        this.academy = academy;
        this.view = view;
        this.onLeave = onLeave;
    }

    public static float getWidth() {
        return UiFrame.width(BOARD_W);
    }

    public static float getHeight() {
        return UiFrame.height(BOARD_H);
    }

    @Override
    public void createCustomDialog(CustomPanelAPI panel, CustomDialogCallback callback) {
        this.callback = callback;
        open = true;
        root = new UiRoot(panel, view.scroll, this::build);
        root.refresh();
    }

    @Override
    public boolean hasCancelButton() {
        return false;
    }

    @Override
    public String getConfirmText() {
        return "Return";
    }

    @Override
    public void customDialogConfirm() {
        open = false;
        onLeave.run();
    }

    @Override
    public void customDialogCancel() {
        open = false;
        onLeave.run();
    }

    public boolean isOpen() {
        return open;
    }

    public void cancel() {
        callback.dismissCustomDialog(1);
    }

    void refresh() {
        root.refresh();
    }

    private void build(CustomPanelAPI p, float w, float h) {
        PersonAPI selected = resolveSelection();
        float rx = w - DETAIL_W;

        addHeader(p, w);
        addList(p, UiScroll.listWidth(0f, rx), h - BODY_Y);
        Ui.vrule(p, UiScroll.ruleX(rx), BODY_Y, h - BODY_Y);
        new AcademyDetail(academy, view, this).build(p, rx, BODY_Y, DETAIL_W, h - BODY_Y, selected);
    }

    private PersonAPI resolveSelection() {
        PersonAPI trainee = trainee();
        List<PersonAPI> all = new ArrayList<>();
        if (trainee != null) all.add(trainee);
        for (QueuedTraining queued : academy.getQueue(view.admins)) all.add(queued.person);
        all.addAll(active());
        all.addAll(stored());

        PersonAPI selected = null;
        for (PersonAPI person : all) {
            if (person.getId().equals(view.selected)) selected = person;
        }

        if (selected == null && !all.isEmpty()) selected = all.get(0);
        view.selected = selected != null ? selected.getId() : null;

        view.skills = selected != null && view.admins ? Math.max(1, Math.min(view.skills, Academy.getMaxAdminSkillsToTrain(selected))) : 1;
        if (selected != null && !view.admins && selected != trainee && academy.getQueued(selected) == null) {
            List<String> reachable = academy.getReachablePersonalities(selected);
            if (!reachable.contains(view.rung)) view.rung = nearestRung(selected, reachable);
        } else view.rung = null;

        return selected;
    }

    private String nearestRung(PersonAPI person, List<String> reachable) {
        String current = person.getPersonalityAPI().getId();
        String nearest = null;
        int best = Integer.MAX_VALUE;

        for (String id : reachable) {
            int steps = Academy.getPersonalitySteps(current, id);
            int score = steps + (BillingHelper.canAfford(academy.getOfficerTrainingFee(steps)) ? 0 : 100);
            if (score < best) {
                nearest = id;
                best = score;
            }
        }

        return nearest;
    }

    PersonAPI trainee() {
        return view.admins ? academy.getAdminInTraining() : academy.getOfficerInTraining();
    }

    List<PersonAPI> active() {
        List<PersonAPI> people = new ArrayList<>(view.admins ? academy.getStaffAdmins() : academy.getFleetOfficers());
        people.sort(order());
        return people;
    }

    List<PersonAPI> stored() {
        List<PersonAPI> people = new ArrayList<>(view.admins ? academy.getAdminStorage() : academy.getOfficerStorage());
        for (QueuedTraining queued : academy.getQueue(view.admins)) people.remove(queued.person);
        people.sort(order());
        return people;
    }

    private Comparator<PersonAPI> order() {
        return view.admins
                ? Comparator.comparingInt((PersonAPI p) -> Academy.getAdminSkillCount(p)).reversed()
                : Comparator.comparingInt((PersonAPI p) -> p.getStats().getLevel()).reversed();
    }

    void select(PersonAPI person) {
        if (!person.getId().equals(view.selected)) {
            view.selected = person.getId();
            view.rung = null;
            view.skills = 1;
            view.scroll.reset(AcademyView.DETAIL);
        }

        refresh();
    }

    private void switchTab(boolean admins) {
        if (view.admins != admins) {
            view.admins = admins;
            view.selected = null;
            view.rung = null;
            view.skills = 1;
            view.scroll.reset(AcademyView.LIST);
            view.scroll.reset(AcademyView.DETAIL);
        }

        refresh();
    }

    private void addHeader(CustomPanelAPI p, float w) {
        CampaignFleetAPI fleet = Global.getSector().getPlayerFleet();
        UiFrame.title(p, w, academy.getCurrentName(), academy.getMarket().getName(), this::addHelp);

        String officers = "Officers " + Misc.getNumActiveNonMercOfficers(fleet) + " / " + Misc.getMaxOfficers(fleet);
        String admins = "Administrators " + Global.getSector().getCharacterData().getAdmins().size()
                + " / " + fleet.getCommander().getStats().getAdminNumber().getModifiedInt();
        UiButtons.tabs(p, 0f, UiFrame.HEADER_Y, w, TAB_W, UiFrame.HEADER_H, new String[]{officers, admins}, view.admins ? 1 : 0, null, i -> switchTab(i == 1));

        float right = UiFrame.credits(p, w, UiFrame.HEADER_Y);
        if (view.admins) return;

        float tabsEnd = 2f * TAB_W + UiButtons.TAB_GAP + 10f;
        if (academy.hasHolobench()) {
            String name = Global.getSettings().getSpecialItemSpec(ItemIds.HOLOBENCH).getName();
            if (right - slotWidth(name) > tabsEnd) {
                right = UiFrame.slot(p, right, UiFrame.HEADER_Y, Global.getSettings().getSpecialItemSpec(ItemIds.HOLOBENCH).getIconName(), name, name,
                        "Officers leave training mentored and get one more personality step.",
                        "Stored officers gain " + Misc.getWithDGS(SpecialItemEffectsRepo.HOLOBENCH_MONTHLY_XP) + " experience per month.");
            }
        }

        if (academy.hasAlphaCore()) {
            String name = Global.getSettings().getCommoditySpec(Commodities.ALPHA_CORE).getName();
            if (right - slotWidth(name) > tabsEnd) {
                UiFrame.slot(p, right, UiFrame.HEADER_Y, UiImages.commoditySprite(Commodities.ALPHA_CORE), name, name,
                        "Officers get one more personality step.");
            }
        }
    }

    private static float slotWidth(String text) {
        return Ui.width(text, Ui.INS15) + 2f + 4f + UiFrame.SLOT_ICON;
    }

    private void addHelp(TooltipMakerAPI tooltip) {
        Color hl = Misc.getHighlightColor();
        float pad = 10f;
        boolean own = academy.ownedByPlayer();

        if (!view.admins) {
            String days = academy.getOfficerTrainingDays() + " days";

            if (own) tooltip.addPara("Training is free and takes %s per personality step.", 0f, hl, days);
            else tooltip.addPara("Training costs %s and takes %s per personality step.", 0f, hl, Misc.getDGSCredits(academy.getOfficerTrainingFee(1)), days);
            String steps = Academy.getStepCountText(academy.getMaxOfficerSteps());
            if (academy.hasAlphaCore()) tooltip.addPara("Up to %s per officer.", pad, hl, steps);
            else tooltip.addPara("%s per officer, %s with an alpha core.", pad, hl, Misc.ucFirst(steps), Academy.getStepCountText(academy.getMaxOfficerSteps(true)));
        } else {
            String days = academy.getAdminTrainingDays() + " days";

            if (own) tooltip.addPara("Training is free and takes %s per skill.", 0f, hl, days);
            else tooltip.addPara("Training costs %s and takes %s per skill.", 0f, hl, Misc.getDGSCredits(academy.getAdminTrainingFee()), days);
        }

        tooltip.addPara("Training continues with the next in the queue.", pad);
    }

    private void addList(CustomPanelAPI p, float w, float h) {
        UiScroll.Column list = UiScroll.list(p, 0f, BODY_Y, w, h, view.scroll, AcademyView.LIST);
        float rw = list.width();
        PersonAPI trainee = trainee();

        heading(list, rw, "In training", null, 0f);
        if (trainee != null) addStrip(list.block(ROW_H, ROW_GAP), rw, trainee);
        else empty(list, rw, view.admins ? "No administrator in training." : "No officer in training.");

        heading(list, rw, "Queue", null, GROUP_GAP);
        List<QueuedTraining> queue = academy.getQueue(view.admins);
        for (QueuedTraining queued : queue) addQueueRow(list, rw, queued);
        if (queue.isEmpty()) empty(list, rw, view.admins ? "No administrators in the queue." : "No officers in the queue.");

        heading(list, rw, view.admins ? "On staff" : "In fleet", null, GROUP_GAP);
        List<PersonAPI> active = active();
        for (PersonAPI person : active) addRow(list, rw, person, false);
        if (active.isEmpty()) empty(list, rw, view.admins ? "No administrators on staff." : "No officers in your fleet.");

        boolean own = academy.ownedByPlayer();
        String note = own ? null : Misc.getDGSCredits(Setting.MONTHLY_AI_STORAGE_COST.intValue()) + " storage fee per month each";
        heading(list, rw, "Stored here", note, GROUP_GAP);
        List<PersonAPI> stored = stored();
        for (PersonAPI person : stored) addRow(list, rw, person, true);
        if (stored.isEmpty()) empty(list, rw, view.admins ? "No administrators in storage." : "No officers in storage.");

        list.end();
    }

    private static void heading(UiScroll.Column list, float w, String title, String note, float gap) {
        CustomPanelAPI block = list.heading(gap);
        if (note != null) Ui.heading(block, 0f, 0f, w, title, note);
        else Ui.heading(block, 0f, 0f, w, title, Ui.LEFT);
    }

    private static void empty(UiScroll.Column list, float w, String text) {
        CustomPanelAPI block = list.block(EMPTY_H, ROW_GAP);
        Ui.text(block, 8f, 2f, w - 16f, text, Ui.gray());
    }

    private void addRow(UiScroll.Column list, float w, PersonAPI person, boolean stored) {
        boolean selected = person.getId().equals(view.selected);
        CustomPanelAPI row = UiButtons.row(list.block(ROW_H, ROW_GAP), 0f, 0f, w, ROW_H, selected, true, null, () -> select(person));

        UiImages.portrait(row, PAD, PAD, PORTRAIT, person);
        if (view.admins) addAdminRow(row, w, person, stored, selected);
        else addOfficerRow(row, w, person, stored, selected);
    }

    private void addQueueRow(UiScroll.Column list, float w, QueuedTraining queued) {
        PersonAPI person = queued.person;
        boolean selected = person.getId().equals(view.selected);
        CustomPanelAPI row = UiButtons.row(list.block(ROW_H, ROW_GAP), 0f, 0f, w, ROW_H, selected, true, null, () -> select(person));
        int wait = academy.getQueueWait(view.admins, queued);
        String done = "Done on " + getDoneDate(wait + academy.getQueuedDays(queued));

        UiImages.portrait(row, PAD, PAD, PORTRAIT, person);
        Ui.text(row, TEXT_X, LINE_1, NAME_W, person.getNameString(), selected ? Ui.bright() : Ui.text());
        if (view.admins) {
            Ui.text(row, TEXT_X, LINE_2, NAME_W, Academy.getAdminSkillText(person) + " skills", Ui.gray());
            addAdminSkills(row, person);
            float textW = w - SALARY_W - 12f - ASSIGN_X;
            Ui.text(row, ASSIGN_X, LINE_1, textW, "Learns " + getSkillsWord(queued.skills), Ui.text());
            Ui.text(row, ASSIGN_X, LINE_2, textW, done, Ui.gray());
            addSalary(row, w - SALARY_W - 10f, Misc.getAdminSalary(person) * 0.1f);
            return;
        }

        float salaryX = getOfficerSalaryX(w);
        float textW = salaryX - 8f - ASSIGN_X;
        Ui.text(row, TEXT_X, LINE_2, NAME_W, "Level " + person.getStats().getLevel(), Ui.gray());
        addMentored(row, person);
        addPersonalityChange(row, person.getPersonalityAPI().getId(), queued.targetId);
        Ui.text(row, BAR_X, LINE_1, textW, "Starts on " + getDoneDate(wait), Ui.text());
        Ui.text(row, BAR_X, LINE_2, textW, done, Ui.gray());
        addSalary(row, salaryX, Academy.getBaseSalary(person) * Academy.getStoredOfficerSalaryMult());
    }

    private static float getOfficerSalaryX(float w) {
        return w - PAD - PORTRAIT - 8f - SALARY_W;
    }

    private static void addPersonalityChange(CustomPanelAPI row, String from, String to) {
        Ui.text(row, STATE_X, LINE_1, 84f, getPersonalityName(from), getPersonalityColor(from));
        Ui.runs(row, STATE_X, LINE_2, 84f, Ui.INS15, Ui.gray(), Ui.LEFT, "to " + getPersonalityName(to), new String[]{getPersonalityName(to)}, new Color[]{getPersonalityColor(to)});
    }

    private void addOfficerRow(CustomPanelAPI row, float w, PersonAPI person, boolean stored, boolean selected) {
        String personality = person.getPersonalityAPI().getId();
        Ui.text(row, TEXT_X, LINE_1, NAME_W, person.getNameString(), selected ? Ui.bright() : Ui.text());
        Ui.text(row, TEXT_X, LINE_2, NAME_W, "Level " + person.getStats().getLevel(), Ui.gray());
        addMentored(row, person);
        Ui.text(row, STATE_X, LINE_1, 80f, getPersonalityName(personality), getPersonalityColor(personality));
        pips(row, STATE_X, LINE_1 + 24f, personality);

        // ship slot mirrors the portrait at the right end, salary left of it; six skill cells fit to the pixel
        float shipX = w - PAD - PORTRAIT;
        float salaryX = getOfficerSalaryX(w);
        addSkillIcons(row, SKILL_X, salaryX - 10f, person);
        addSalary(row, salaryX, Academy.getBaseSalary(person) * (stored ? Academy.getStoredOfficerSalaryMult() : 1f));
        if (stored) return;

        FleetMemberAPI ship = Academy.getCommandedShip(person);
        if (ship != null) UiImages.ship(row, shipX, PAD, PORTRAIT, ship, true, false);
        else Ui.tooltip(row, Ui.dashbox(row, shipX, PAD, PORTRAIT, PORTRAIT), null, "Unassigned");
    }

    // 22 px icon box 8 px over the portrait's right edge and 4 px over its top, as on the pet tiles; the sprite carries its 3 px outline
    private static void addMentored(CustomPanelAPI row, PersonAPI person) {
        if (!Misc.isMentored(person)) return;

        CustomPanelAPI icon = UiImages.img(row, PAD + PORTRAIT - 17f, PAD - 7f, MARKER, MARKER, Global.getSettings().getSpriteName("IndEvo", "marker_mentored"));
        Ui.tooltip(row, icon, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.BELOW, t -> {
            t.addPara("Mentored", Ui.hl(), 0f);
            t.addPara("Chooses from %s skills at a level up instead of %s.", 10f, Ui.hl(),
                    OfficerLevelupPluginImpl.OFFICER_SKILL_CHOICES_MENTORED + "", OfficerLevelupPluginImpl.OFFICER_SKILL_CHOICES_BASE + "");
        });
    }

    // null without a Holobench
    GridRow getDrillsRow(PersonAPI person) {
        if (!academy.hasHolobench()) return null;
        if (Misc.isMercenary(person)) return GridRow.of("Reserve drills", "None, mercenary", Ui.gray());

        OfficerLevelupPlugin levels = (OfficerLevelupPlugin) Global.getSettings().getPlugin("officerLevelUp");
        if (person.getStats().getLevel() >= levels.getMaxLevel(person)) return GridRow.of("Reserve drills", "None, max level", Ui.gray());
        return GridRow.of("Reserve drills", "+" + Misc.getWithDGS(SpecialItemEffectsRepo.HOLOBENCH_MONTHLY_XP) + " XP per month", Ui.pos());
    }

    private void addAdminRow(CustomPanelAPI row, float w, PersonAPI person, boolean stored, boolean selected) {
        Ui.text(row, TEXT_X, LINE_1, 164f, person.getNameString(), selected ? Ui.bright() : Ui.text());
        Ui.text(row, TEXT_X, LINE_2, 164f, Academy.getAdminSkillText(person) + " skills", Ui.gray());

        addAdminSkills(row, person);

        float textX = ASSIGN_X + PORTRAIT + 8f;
        float textW = w - SALARY_W - 12f - textX;
        MarketAPI governed = stored ? null : Academy.getGovernedMarket(person);
        if (governed != null) {
            Ui.well(row, ASSIGN_X, PAD, PORTRAIT, PORTRAIT);
            UiImages.planet(row, ASSIGN_X + 5f, PAD + 5f, PORTRAIT - 10f, governed);
            Ui.nameLines(row, textX, LINE_1, LINE_2 - LINE_1, textW, governed.getName(), Ui.text(), getMarketLine(governed, textW), textW);
        } else if (!stored) {
            Ui.dashbox(row, ASSIGN_X, PAD, PORTRAIT, PORTRAIT);
            oneLine(row, textX, textW, "Unassigned");
        }

        addSalary(row, w - SALARY_W - 10f, Misc.getAdminSalary(person) * (stored ? 0.1f : 1f));
    }
    private static void addAdminSkills(CustomPanelAPI row, PersonAPI person) {
        List<Skill> skills = getSkills(person, true);
        float skillX = STATE_X + 4f;
        float skillW = ASSIGN_X - 8f - skillX;
        UiImages.iconrow(row, skillX, SKILL_Y, skillW, skills, SKILL, SKILL, 4f, 1, AcademyPanelDelegate::skillCell, AcademyPanelDelegate::skillName);
        int cells = Math.min(Setting.ADMIN_MAX_SKILLS.intValue(), (int) ((skillW + 4f) / (SKILL + 4f)));
        for (int i = skills.size(); i < cells; i++) Ui.dashbox(row, skillX + i * (SKILL + 4f), SKILL_Y, SKILL, SKILL);
    }

    // size and system, the system alone when both do not fit
    static String getMarketLine(MarketAPI market, float w) {
        String line = getMarketLine(market);
        if (Ui.width(line, Ui.INS15) + 2f <= w || market.getStarSystem() == null) return line;
        return market.getStarSystem().getBaseName();
    }

    static String getMarketLine(MarketAPI market) {
        String size = "Size " + market.getSize();
        return market.getStarSystem() != null ? size + " · " + market.getStarSystem().getBaseName() : size;
    }

    private static void addSalary(CustomPanelAPI row, float x, float salary) {
        Ui.text(row, x, LINE_1, SALARY_W, Misc.getDGSCredits(salary), Ui.hl(), Ui.RIGHT);
        Ui.text(row, x, LINE_2, SALARY_W, "per month", Ui.gray(), Ui.RIGHT);
    }

    private static void oneLine(CustomPanelAPI row, float x, float w, String text) {
        Ui.textIn(row, x, 0f, w, ROW_H, text, Ui.INS15, Ui.gray(), Ui.LEFT, new String[0], new Color[0]);
    }

    private void addSkillIcons(CustomPanelAPI row, float x, float right, PersonAPI person) {
        List<Skill> skills = getSkills(person, false);
        if (skills.isEmpty()) {
            oneLine(row, x, right - x, "No skills");
            return;
        }

        UiImages.iconrow(row, x, SKILL_Y, right - x, skills, SKILL, SKILL, 4f, 1, AcademyPanelDelegate::skillCell, AcademyPanelDelegate::skillName);
    }

    private static void skillCell(CustomPanelAPI p, float x, float y, float w, float h, Skill skill) {
        UiImages.skill(p, x, y, w, skill.spec(), skill.elite());
    }

    private static String skillName(Skill skill) {
        return skill.elite() ? skill.spec().getName() + " (elite)" : skill.spec().getName();
    }

    private void addStrip(CustomPanelAPI block, float w, PersonAPI person) {
        boolean selected = person.getId().equals(view.selected);
        CustomPanelAPI row = UiButtons.row(block, 0f, 0f, w, ROW_H, selected, true, null, () -> select(person));

        UiImages.portrait(row, PAD, PAD, PORTRAIT, person);
        Ui.text(row, TEXT_X, LINE_1, NAME_W, person.getNameString(), selected ? Ui.bright() : Ui.text());

        int total;
        int left;
        if (!view.admins) {
            String from = person.getPersonalityAPI().getId();
            String to = academy.getOfficerTrainingTarget();
            addMentored(row, person);
            Ui.text(row, TEXT_X, LINE_2, NAME_W, "Level " + person.getStats().getLevel(), Ui.gray());
            addPersonalityChange(row, from, to);
            total = academy.getCurrentOfficerTrainingDays();
            left = Math.max(0, academy.getRemainingOfficerTrainingDays());
        } else {
            Ui.text(row, TEXT_X, LINE_2, NAME_W, Academy.getAdminSkillText(person) + " skills", Ui.gray());
            Ui.text(row, STATE_X, LINE_1, 84f, "Learns " + getCountWord(academy.getAdminSkillsLeft()), Ui.gray());
            Ui.text(row, STATE_X, LINE_2, 84f, academy.getAdminSkillsLeft() == 1 ? "random skill" : "random skills", Ui.gray());
            total = academy.getCurrentAdminTrainingDays();
            left = Math.max(0, academy.getRemainingAdminTrainingDays());
        }

        String paused = getPausedReason();
        float barW = 200f;
        float rightX = w - 150f;
        UiData.bar(row, BAR_X, LINE_1 + 1f, barW, 20f, progress(total, left), paused != null ? Ui.barColor("progressBarWarningColor") : Ui.barBlue(), getDayLabel(total, left));
        if (paused != null) Ui.text(row, BAR_X, LINE_1 + 24f, rightX - 8f - BAR_X, "Paused: " + paused, Ui.neg());
        else Ui.text(row, BAR_X, LINE_1 + 24f, rightX - 8f - BAR_X, "Done on " + getDoneDate(left), Ui.gray());

        Ui.text(row, rightX, LINE_1, 140f, left + " " + (left == 1 ? "day" : "days") + " left", Ui.hl(), Ui.RIGHT);
        String steps = view.admins ? getSkillsWord(academy.getAdminSkillsLeft()) : getStepsWord(academy.getCurrentOfficerTrainingSteps());
        Ui.text(row, rightX, LINE_2, 140f, steps, Ui.gray(), Ui.RIGHT);
    }

    static float progress(int total, int left) {
        return total <= 0 ? 1f : Math.max(0f, Math.min(1f, (total - left) / (float) total));
    }

    static String getDayLabel(int total, int left) {
        return "Day " + Math.max(0, total - left) + " of " + total;
    }

    static String getCountWord(int count) {
        String[] words = {"no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};
        return count >= 0 && count < words.length ? words[count] : count + "";
    }

    static String getSkillsWord(int skills) {
        return getCountWord(skills) + (skills == 1 ? " skill" : " skills");
    }

    static String getStepsWord(int steps) {
        String[] words = {"no steps", "one step", "two steps", "three steps", "four steps"};
        return steps >= 0 && steps < words.length ? words[steps] : steps + " steps";
    }

    static String getDoneDate(int days) {
        long ms = Global.getSector().getClock().getTimestamp() + (long) (days * 8.64E7);
        return Global.getSector().getClock().createClock(ms).getDateString();
    }

    String getPausedReason() {
        if (!academy.isFunctional()) return "the Academy is not functional";
        if (academy.getMarket().getFaction().isHostileTo(Global.getSector().getPlayerFaction())) return "the market is hostile to you";
        return null;
    }

    static void pips(CustomPanelAPI p, float x, float y, String personality) {
        List<String> ladder = new ArrayList<>(Academy.COLOURS_BY_PERSONALITY.keySet());
        int index = ladder.indexOf(personality);
        UiData.pips(p, x, y, ladder.size(), index, index + 1, PIP_W, PIP_H, PIP_GAP, getPersonalityColor(personality));
    }

    static List<Skill> getSkills(PersonAPI person, boolean admin) {
        List<Skill> skills = new ArrayList<>();
        for (String id : Global.getSettings().getSortedSkillIds()) {
            int level = (int) person.getStats().getSkillLevel(id);
            if (level <= 0) continue;

            SkillSpecAPI spec = Global.getSettings().getSkillSpec(id);
            if (admin ? !spec.isAdminSkill() : !spec.isCombatOfficerSkill()) continue;
            skills.add(new Skill(spec, !admin && level > 1));
        }

        return skills;
    }

    // raw COLOURS_BY_PERSONALITY blue and red are too dark on the panel background
    public static Color getPersonalityColor(String id) {
        Color color = Academy.COLOURS_BY_PERSONALITY.get(id);
        return color != null ? Misc.interpolateColor(color, Color.WHITE, 0.4f) : Misc.getTextColor();
    }

    public static String getPersonalityName(String id) {
        return Global.getSettings().getPersonaltySpec(id).getDisplayName();
    }
}
