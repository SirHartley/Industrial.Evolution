package indevo.industries.academy.plugins;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import com.fs.starfarer.api.fleet.FleetMemberAPI;
import com.fs.starfarer.api.ui.ButtonAPI;
import com.fs.starfarer.api.ui.CustomPanelAPI;
import com.fs.starfarer.api.ui.CutStyle;
import com.fs.starfarer.api.ui.TooltipMakerAPI;
import com.fs.starfarer.api.util.Misc;
import indevo.config.Setting;
import indevo.economy.RelicSpeedUpTarget;
import indevo.economy.plugins.RelicSpeedUpDialog;
import indevo.industries.academy.industry.Academy;
import indevo.industries.academy.industry.Academy.QueuedTraining;
import indevo.utils.helper.BillingHelper;
import indevo.utils.helper.RelicHelper;
import indevo.utils.helper.StringHelper;
import indevo.utils.ui.*;
import indevo.utils.ui.UiData.GridRow;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

import static indevo.utils.helper.StringHelper.getDayOrDays;

// detail column of the Academy panel: officer, administrator or trainee
// information scrolls, the action block from pin() on stays at the bottom
class AcademyDetail {

    static final float PORTRAIT = 96f;
    static final float GRID_X = 106f;
    static final float GRID_ROW = 19f;
    static final float LINE = 24f;
    static final float RUNG_H = 28f;
    static final float RUNG_STEP = 30f;
    static final float GAP = 4f;
    static final float SECTION_GAP = 6f;
    static final float TRAIN_H = 28f;
    static final float STORE_H = 26f;
    static final float BAR_H = 20f;

    private interface Draw {
        void draw(CustomPanelAPI b);
    }

    private record Block(float h, float gap, boolean heading, Draw draw) {
    }

    private final Academy academy;
    private final AcademyView view;
    private final AcademyPanelDelegate panel;
    private final List<Block> info = new ArrayList<>();
    private final List<Block> actions = new ArrayList<>();
    private List<Block> target = info;
    private float w;

    AcademyDetail(Academy academy, AcademyView view, AcademyPanelDelegate panel) {
        this.academy = academy;
        this.view = view;
        this.panel = panel;
    }

    void build(CustomPanelAPI p, float x, float y, float width, float h, PersonAPI person) {
        w = width - UiScroll.GUTTER;

        if (person == null) {
            heading(view.admins ? "Administrators" : "Officers", 0f);
            text(view.admins ? "No administrator to show." : "No officer to show.", Ui.gray(), GAP);
        } else if (person == panel.trainee()) addTrainee(person);
        else if (academy.getQueued(person) != null) addQueued(academy.getQueued(person));
        else if (view.admins) addAdmin(person, academy.getAdminStorage().contains(person));
        else addOfficer(person, academy.getOfficerStorage().contains(person));

        float actionsH = 0f;
        for (int i = 0; i < actions.size(); i++) actionsH += actions.get(i).h() + (i == 0 ? 0f : actions.get(i).gap());
        float infoH = actions.isEmpty() ? h : h - actionsH - SECTION_GAP;

        UiScroll.Column column = UiScroll.list(p, x, y, width, infoH, view.scroll, AcademyView.DETAIL);
        for (Block b : info) b.draw().draw(b.heading() ? column.heading(b.gap()) : column.block(b.h(), b.gap()));
        column.end();

        if (actions.isEmpty()) return;
        CustomPanelAPI pinned = Ui.panel(p, x, y + h - actionsH, w, actionsH);
        float by = 0f;
        for (int i = 0; i < actions.size(); i++) {
            Block b = actions.get(i);
            if (i > 0) by += b.gap();
            b.draw().draw(Ui.panel(pinned, 0f, by, w, b.h()));
            by += b.h();
        }
    }

    // everything added after this call goes into the action block at the bottom
    private void pin() {
        target = actions;
    }

    private void add(float h, float gap, Draw draw) {
        target.add(new Block(h, gap, false, draw));
    }

    private void addOfficer(PersonAPI person, boolean stored) {
        addOfficerInfo(person, stored ? "Stored here" : null, stored ? Academy.getStoredOfficerSalaryMult() : 1f);
        GridRow drills = stored ? panel.getDrillsRow(person) : null;
        if (drills != null) grid(GAP, drills);

        String current = person.getPersonalityAPI().getId();
        heading("Personality training", SECTION_GAP);
        addLadder(person, current);

        String blocker = academy.getOfficerTrainBlocker(person);
        float fee = 0f;
        int days = 0;
        if (view.rung != null) {
            int steps = Academy.getPersonalitySteps(current, view.rung);
            days = academy.getOfficerTrainingDays(steps);
            fee = academy.getOfficerTrainingFee(steps);

            if (blocker == null && !BillingHelper.canAfford(fee)) blocker = "Not enough credits.";
        }
        pin();
        if (view.rung != null) {
            if (isSlotTaken()) addQueueDates(days);
            else grid(0f, GridRow.of("Duration", days + " " + getDayOrDays(days)),
                    GridRow.of(stored ? "Done on" : "Leaves the fleet until", AcademyPanelDelegate.getDoneDate(days)));
            addFee(fee);
        }
        String rung = view.rung;
        guarded(getTrainLabel(), UiButtons.Kind.GREEN, TRAIN_H, blocker, SECTION_GAP, getTrainTooltip(stored), () -> {
            academy.setOfficerForTraining(person, rung);
            view.rung = null;
            panel.refresh();
        });

        if (stored) guarded("Retrieve", UiButtons.Kind.STD, STORE_H, null, GAP, null, () -> {
            academy.returnOfficer(person);
            panel.refresh();
        });
        else {
            // store is never blocked, no reason line reserved below it
            add(STORE_H, GAP, b -> {
                ButtonAPI store = UiButtons.button(b, 0f, 0f, w, STORE_H, "Store", UiButtons.Kind.STD, () -> {
                    academy.storeOfficer(person);
                    panel.refresh();
                });
                Ui.tooltip(b, store, null, getStoreTooltip());
            });
        }
    }

    private boolean isSlotTaken() {
        return panel.trainee() != null;
    }

    private String getTrainLabel() {
        return isSlotTaken() ? "Add to queue" : "Train";
    }

    private String getTrainTooltip(boolean stored) {
        return isSlotTaken() && !stored ? "Stored here until training starts." : null;
    }

    private void addQueueDates(int days) {
        int wait = academy.getQueueWait(view.admins, null);
        grid(0f, GridRow.of("Starts on", AcademyPanelDelegate.getDoneDate(wait)), GridRow.of("Done on", AcademyPanelDelegate.getDoneDate(wait + days)));
    }

    private void addQueued(QueuedTraining queued) {
        PersonAPI person = queued.person;
        List<GridRow> rows = new ArrayList<>();

        if (queued.isAdmin()) {
            addAdminInfo(person, "In the queue", true, null);
            heading("Administrator training", SECTION_GAP);
            rows.add(GridRow.of("Gains", Misc.ucFirst(AcademyPanelDelegate.getCountWord(queued.skills)) + (queued.skills == 1 ? " random skill" : " random skills")));
        } else {
            addOfficerInfo(person, "In the queue", Academy.getStoredOfficerSalaryMult());
            heading("Personality training", SECTION_GAP);
            addPersonalityChange(person.getPersonalityAPI().getId(), queued.targetId);
        }

        int wait = academy.getQueueWait(view.admins, queued);
        rows.add(GridRow.of("Starts on", AcademyPanelDelegate.getDoneDate(wait)));
        rows.add(GridRow.of("Done on", AcademyPanelDelegate.getDoneDate(wait + academy.getQueuedDays(queued))));
        rows.add(queued.fee > 0f ? GridRow.of("Fee paid", Misc.getDGSCredits(queued.fee)) : GridRow.of("Fee paid", "Free", Ui.pos()));
        grid(GAP, rows.toArray(new GridRow[0]));

        pin();
        boolean first = academy.getQueue(view.admins).indexOf(queued) == 0;
        guarded("Move to front", UiButtons.Kind.STD, STORE_H, first ? "Already first." : null, 0f, null, () -> {
            academy.moveToQueueFront(queued);
            panel.refresh();
        });
        add(STORE_H, GAP, b -> {
            ButtonAPI remove = UiButtons.button(b, 0f, 0f, w, STORE_H, "Remove from queue", UiButtons.Kind.RED, () -> {
                academy.removeFromQueue(queued);
                panel.refresh();
            });
            if (queued.fee > 0f) Ui.tooltip(b, remove, null, "The fee is refunded.");
        });
    }

    private void addPersonalityChange(String from, String to) {
        String line = AcademyPanelDelegate.getPersonalityName(from) + " to " + AcademyPanelDelegate.getPersonalityName(to);
        add(LINE - 2f, GAP, b -> Ui.textIn(b, 0f, 0f, w, LINE - 2f, line, Ui.INS15, Ui.gray(), Ui.CENTER,
                new String[]{AcademyPanelDelegate.getPersonalityName(from), AcademyPanelDelegate.getPersonalityName(to)},
                new Color[]{AcademyPanelDelegate.getPersonalityColor(from), AcademyPanelDelegate.getPersonalityColor(to)}));
    }

    private void addOfficerInfo(PersonAPI person, String assignment, float salaryMult) {
        String personality = person.getPersonalityAPI().getId();
        int used = academy.getTrainedSteps(person);

        heading(person.getNameString(), 0f);
        FleetMemberAPI ship = assignment == null ? Academy.getCommandedShip(person) : null;
        float shipW = w - GRID_X - 24f;
        float infoH = ship != null && Ui.width(ship.getShipName(), Ui.INS15) + 2f > shipW ? Math.max(PORTRAIT, 2f + 4f * GRID_ROW + 2f * Ui.wrapHeight("Ag", Ui.INS15, shipW) + 2f) : PORTRAIT;
        add(infoH, GAP, b -> {
            UiImages.portrait(b, 0f, 0f, PORTRAIT, person);
            UiData.grid(b, GRID_X, 2f, w - GRID_X, GRID_ROW, List.of(
                    GridRow.of("Level", person.getStats().getLevel() + ""),
                    GridRow.of("Personality", AcademyPanelDelegate.getPersonalityName(personality), AcademyPanelDelegate.getPersonalityColor(personality)),
                    GridRow.of("Salary", Misc.getDGSCredits(Academy.getBaseSalary(person) * salaryMult)),
                    GridRow.of("Steps used", used + " of " + Math.max(used, academy.getMaxOfficerSteps()))));

            float lineY = 2f + 4f * GRID_ROW;
            if (ship != null) {
                UiImages.ship(b, GRID_X, lineY, 18f, ship, false, false);
                Ui.wrap(b, GRID_X + 24f, lineY, shipW, Ui.lines(ship.getShipName(), Ui.INS15, shipW, 2), Ui.gray());
            } else Ui.text(b, GRID_X, lineY, w - GRID_X, assignment != null ? assignment : "Unassigned", Ui.gray());
        });
    }

    private void addLadder(PersonAPI person, String current) {
        List<String> ladder = new ArrayList<>(Academy.COLOURS_BY_PERSONALITY.keySet());
        List<String> reachable = academy.getReachablePersonalities(person);
        boolean own = academy.ownedByPlayer();

        // one block per rung, so the column ends on a whole rung
        for (int i = 0; i < ladder.size(); i++) {
            String id = ladder.get(i);
            boolean isCurrent = id.equals(current);
            boolean isReachable = reachable.contains(id);
            boolean selected = id.equals(view.rung);
            boolean live = isCurrent || isReachable;
            int steps = Academy.getPersonalitySteps(current, id);

            Runnable pick = isReachable ? () -> {
                view.rung = id;
                panel.refresh();
            } : isCurrent ? panel::refresh : null;

            String right;
            Color color;
            String[] parts = new String[0];
            Color[] colors = new Color[0];
            if (isCurrent) {
                right = "Current";
                color = Ui.hl();
            } else if (isReachable) {
                int days = academy.getOfficerTrainingDays(steps);
                float fee = academy.getOfficerTrainingFee(steps);
                String feeText = Misc.getDGSCredits(fee);
                right = own ? days + " days" : days + " days · " + feeText;
                color = selected ? Ui.hl() : Ui.text();
                if (!own && !BillingHelper.canAfford(fee)) {
                    parts = new String[]{feeText};
                    colors = new Color[]{Ui.neg()};
                }
            } else {
                boolean needsAlpha = !academy.hasAlphaCore() && steps <= academy.getMaxOfficerSteps(true) - academy.getTrainedSteps(person)
                        && steps > academy.getOfficerStepsLeft(person);
                right = needsAlpha ? "Needs an alpha core" : "Out of reach";
                color = Ui.gray();
            }

            String[] rightParts = parts;
            Color[] rightColors = colors;
            String description = Global.getSettings().getPersonaltySpec(id).getDescription();
            add(RUNG_H, i == 0 ? GAP : RUNG_STEP - RUNG_H, b -> {
                CustomPanelAPI row = Ui.panel(b, 0f, 0f, w, RUNG_H);
                ButtonAPI area = UiButtons.area(row, 0f, 0f, w, RUNG_H, null, selected, live, AcademyPanelDelegate.getPersonalityColor(id), Ui.CENTER, pick);
                if (description != null && !description.isEmpty()) Ui.tooltip(row, area, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.LEFT, t -> {
                    t.addPara(AcademyPanelDelegate.getPersonalityName(id), AcademyPanelDelegate.getPersonalityColor(id), 0f);
                    t.addPara(description, 10f);
                });
                Ui.textIn(row, 14f, 0f, 96f, RUNG_H, AcademyPanelDelegate.getPersonalityName(id), Ui.INS15,
                        live ? AcademyPanelDelegate.getPersonalityColor(id) : Ui.gray(), Ui.LEFT, new String[0], new Color[0]);
                Ui.textIn(row, 116f, 0f, w - 126f, RUNG_H, right, Ui.INS15, color, Ui.RIGHT, rightParts, rightColors);
                if (isCurrent) Ui.box(b, 0f, 0f, w, RUNG_H, Ui.hl(), null);
            });
        }
    }

    private void addAdmin(PersonAPI person, boolean stored) {
        MarketAPI governed = stored ? null : Academy.getGovernedMarket(person);
        addAdminInfo(person, stored ? "Stored here" : null, stored, governed);

        String blocker = academy.getAdminTrainBlocker(person);
        int most = Academy.getMaxAdminSkillsToTrain(person);
        int skills = view.skills;
        int days = skills * academy.getAdminTrainingDays();
        float fee = skills * academy.getAdminTrainingFee();
        if (blocker == null && !BillingHelper.canAfford(fee)) blocker = "Not enough credits.";
        heading("Administrator training", SECTION_GAP);
        if (most > 1) addSkillChoice(most);
        else grid(GAP, GridRow.of("Gains", "One random skill"));

        pin();
        if (blocker == null && isSlotTaken()) addQueueDates(days);
        else if (blocker == null) grid(0f, GridRow.of("Duration", days + " " + getDayOrDays(days)), GridRow.of("Away until", AcademyPanelDelegate.getDoneDate(days)));
        else grid(0f, GridRow.of("Duration", days + " " + getDayOrDays(days)));
        addFee(fee);
        guarded(getTrainLabel(), UiButtons.Kind.GREEN, TRAIN_H, blocker, SECTION_GAP, getTrainTooltip(stored), () -> {
            academy.setAdminInTraining(person, skills);
            panel.refresh();
        });

        if (stored) guarded("Retrieve", UiButtons.Kind.STD, STORE_H, Academy.getAdminSlotBlocker(), GAP, null, () -> {
            academy.returnAdmin(person);
            panel.refresh();
        });
        else {
            guarded("Store", UiButtons.Kind.STD, STORE_H, null, GAP, getStoreTooltip(), () -> {
                academy.storeAdmin(person);
                panel.refresh();
            });
            if (governed != null) text("Storing them makes you governor of " + governed.getName() + ".", Ui.hl(), 0f);
        }
    }

    private void addSkillChoice(int most) {
        for (int i = 1; i <= most; i++) {
            int skills = i;
            boolean selected = skills == view.skills;
            int days = skills * academy.getAdminTrainingDays();
            float fee = skills * academy.getAdminTrainingFee();
            boolean own = academy.ownedByPlayer();
            String feeText = Misc.getDGSCredits(fee);
            boolean blocked = !own && !BillingHelper.canAfford(fee);
            String label = Misc.ucFirst(AcademyPanelDelegate.getCountWord(skills)) + (skills == 1 ? " random skill" : " random skills");

            add(RUNG_H, i == 1 ? GAP : RUNG_STEP - RUNG_H, b -> {
                CustomPanelAPI row = Ui.panel(b, 0f, 0f, w, RUNG_H);
                UiButtons.area(row, 0f, 0f, w, RUNG_H, null, selected, true, null, Ui.CENTER, () -> {
                    view.skills = skills;
                    panel.refresh();
                });
                Ui.textIn(row, 14f, 0f, 130f, RUNG_H, label, Ui.INS15, Ui.text(), Ui.LEFT, new String[0], new Color[0]);
                Ui.textIn(row, 146f, 0f, w - 156f, RUNG_H, own ? days + " days" : days + " days · " + feeText, Ui.INS15, selected ? Ui.hl() : Ui.text(), Ui.RIGHT,
                        blocked ? new String[]{feeText} : new String[0], blocked ? new Color[]{Ui.neg()} : new Color[0]);
            });
        }
    }

    // place is the grey line below the grid, null for a colony or nothing
    private void addAdminInfo(PersonAPI person, String place, boolean stored, MarketAPI governed) {
        float salary = Misc.getAdminSalary(person) * (stored ? 0.1f : 1f);

        heading(person.getNameString(), 0f);
        add(PORTRAIT, GAP, b -> {
            UiImages.portrait(b, 0f, 0f, PORTRAIT, person);
            UiData.grid(b, GRID_X, 2f, w - GRID_X, GRID_ROW, List.of(
                    GridRow.of("Skills", Academy.getAdminSkillText(person)),
                    GridRow.of("Salary", Misc.getDGSCredits(salary)),
                    GridRow.of("Governs", governed != null ? governed.getName() : "No colony")));

            float lineY = 2f + 3f * GRID_ROW + 4f;
            if (place != null) {
                Ui.text(b, GRID_X, lineY, w - GRID_X, place, Ui.gray());
            } else if (governed != null) {
                UiImages.planet(b, GRID_X, lineY, 30f, governed);
                Ui.text(b, GRID_X + 36f, lineY + 7f, w - GRID_X - 36f, AcademyPanelDelegate.getMarketLine(governed, w - GRID_X - 36f), Ui.gray());
            }
        });
    }

    private void addTrainee(PersonAPI person) {
        int total;
        int left;
        float fee;

        if (!view.admins) {
            addOfficerInfo(person, "In training", 1f);
            String from = person.getPersonalityAPI().getId();
            String to = academy.getOfficerTrainingTarget();

            heading("In training", SECTION_GAP);
            addPersonalityChange(from, to);
            total = academy.getCurrentOfficerTrainingDays();
            left = Math.max(0, academy.getRemainingOfficerTrainingDays());
            fee = academy.getOfficerTrainingFee(academy.getCurrentOfficerTrainingSteps());
        } else {
            addAdminInfo(person, "In training", false, null);
            int skills = academy.getAdminSkillsLeft();
            String learns = "Learns " + AcademyPanelDelegate.getCountWord(skills) + (skills == 1 ? " random skill" : " random skills");
            heading("In training", SECTION_GAP);
            add(LINE - 2f, GAP, b -> Ui.textIn(b, 0f, 0f, w, LINE - 2f, learns, Ui.INS15, Ui.gray(), Ui.CENTER, new String[0], new Color[0]));
            total = academy.getCurrentAdminTrainingDays();
            left = Math.max(0, academy.getRemainingAdminTrainingDays());
            fee = academy.getAdminFeePaid();
        }

        String paused = panel.getPausedReason();
        add(BAR_H, 2f, b -> UiData.bar(b, 0f, 0f, w, BAR_H, AcademyPanelDelegate.progress(total, left), paused != null ? Ui.barColor("progressBarWarningColor") : Ui.barBlue(),
                AcademyPanelDelegate.getDayLabel(total, left)));
        if (paused != null) text("Paused: " + paused, Ui.neg(), 4f);

        boolean own = academy.ownedByPlayer();
        List<GridRow> rows = new ArrayList<>();
        rows.add(GridRow.of("Days left", left + ""));
        rows.add(GridRow.of("Done on", AcademyPanelDelegate.getDoneDate(left)));
        rows.add(own ? GridRow.of("Fee paid", "Free", Ui.pos()) : GridRow.of("Fee paid", Misc.getDGSCredits(fee)));
        if (!view.admins) rows.add(GridRow.of("Mentored on completion", academy.hasHolobench() || Misc.isMentored(person) ? "Yes" : "No"));
        grid(8f, rows.toArray(new GridRow[0]));

        pin();
        addAccelerate();
        addAbort();
    }

    private void addAccelerate() {
        RelicSpeedUpTarget target = academy.getTrainingSpeedUp(view.admins);
        int cost = target.getSpeedUpCost();
        MarketAPI market = academy.getMarket();

        heading(target.getSpeedUpLabel(), 0f);
        add(UiData.COST_ROW_H, 4f, b -> UiData.relicRow(b, 0f, 0f, w, RelicHelper.getName(), cost, market));
        int left = target.getSpeedUpDaysLeft();
        int after = target.getSpeedUpDaysAfter();
        if (after < left) add(GRID_ROW, 4f, b -> UiData.change(b, 0f, 0f, w, GRID_ROW, "Days left", left + "", after + ""));
        else grid(4f, GridRow.of("Days left", left + ""));

        String reason;
        float cooldown = target.getSpeedUpCooldownLeft();
        if (cooldown > 0f) {
            int days = (int) Math.ceil(cooldown);
            reason = "Unavailable for another " + days + " " + getDayOrDays(days) + ".";
        } else if (!target.canSpeedUp()) reason = "Too few days left.";
        else reason = RelicHelper.getBlockedReason(market, cost);

        boolean blocked = reason != null;
        add(UiButtons.guardHeight(w, TRAIN_H, reason), GAP, row -> {
            ButtonAPI button = UiButtons.relic(row, 0f, 0f, w, TRAIN_H, target.getSpeedUpLabel(), cost, RelicHelper.hasEnough(market, cost), CutStyle.ALL, blocked ? null : () -> {
                RelicSpeedUpDialog.apply(target);
                panel.refresh();
            });
            if (blocked) Ui.wrap(row, 0f, TRAIN_H + UiButtons.REASON_GAP, w, reason, Ui.neg());
            Ui.tooltip(row, button, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.LEFT, t -> RelicSpeedUpDialog.addPanelTooltip(t, target));
        });
    }

    private void addAbort() {
        String blocker = view.admins ? Academy.getAdminSlotBlocker() : null;
        heading("Abort", SECTION_GAP);

        String lost = "The fee and the progress are lost." + (academy.getQueue(view.admins).isEmpty() ? "" : " The next in the queue starts training.");
        float half = Math.round((w - 7f) / 2f);
        add(UiButtons.guardHeight(w, STORE_H, blocker), GAP, row -> {
            ButtonAPI fleet = UiButtons.button(row, 0f, 0f, half, STORE_H, "Abort to fleet", blocker != null ? UiButtons.Kind.OFF : UiButtons.Kind.RED, CutStyle.TL_BR,
                    blocker != null ? null : () -> abort(false));
            Ui.tooltip(row, fleet, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.LEFT, t -> t.addPara(lost, 0f));
            ButtonAPI storage = UiButtons.button(row, w - half, 0f, half, STORE_H, "Abort to storage", UiButtons.Kind.RED, CutStyle.TL_BR, () -> abort(true));
            Ui.tooltip(row, storage, Ui.TOOLTIP_W, TooltipMakerAPI.TooltipLocation.LEFT, t -> t.addPara(lost, 0f));
            if (blocker != null) Ui.wrap(row, 0f, STORE_H + UiButtons.REASON_GAP, w, blocker, Ui.neg());
        });
    }

    private void abort(boolean toStorage) {
        if (view.admins) academy.abortAdminTraining(toStorage);
        else academy.abortOfficerTraining(toStorage);
        panel.refresh();
    }

    private void addFee(float fee) {
        add(UiData.COST_ROW_H, 4f, b -> {
            if (academy.ownedByPlayer()) {
                UiData.value(b, 0f, 0f, w, UiData.COST_ROW_H, "Fee", "Free own Academy", Ui.gray(), new String[]{"Free"}, new Color[]{Ui.pos()});
            } else UiData.creditsRow(b, 0f, 0f, w, "Fee", fee);
        });
    }

    private String getStoreTooltip() {
        boolean own = academy.ownedByPlayer();
        String fee = Misc.getDGSCredits(Setting.MONTHLY_AI_STORAGE_COST.intValue());
        String text;

        String salaryShare = StringHelper.getAbsPercentString(Academy.getStoredOfficerSalaryMult(), false);
        if (!view.admins) text = own ? "Stored officers draw " + salaryShare + " of their salary." : "Storage costs " + fee + " per month plus " + salaryShare + " of salary.";
        else text = own ? "Stored administrators draw 10% of their salary." : "Storage costs " + fee + " per month plus 10% of salary.";
        return text;
    }

    private void heading(String title, float gap) {
        target.add(new Block(Ui.HEADING_H, gap, true, b -> Ui.heading(b, 0f, 0f, w, title)));
    }

    private void text(String text, Color color, float gap) {
        add(Ui.wrapHeight(text, Ui.INS15, w), gap, b -> Ui.wrap(b, 0f, 0f, w, text, color));
    }

    private void grid(float gap, GridRow... rows) {
        add(rows.length * GRID_ROW, gap, b -> UiData.grid(b, 0f, 0f, w, GRID_ROW, List.of(rows)));
    }

    private void guarded(String label, UiButtons.Kind kind, float h, String reason, float gap, String tooltip, Runnable action) {
        add(UiButtons.guardHeight(w, h, reason), gap, b -> {
            ButtonAPI button = UiButtons.guarded(b, 0f, 0f, w, h, label, kind, reason, action);
            if (tooltip != null) Ui.tooltip(b, button, null, tooltip);
        });
    }
}
