package iecheck;

import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.econ.MarketAPI;
import com.fs.starfarer.api.characters.PersonAPI;
import indevo.config.Setting;
import indevo.ids.Ids;
import indevo.industries.academy.industry.Academy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

// the training queues over real days, a save and load, and the fees at Galatia
public final class AcademyQueueChecks {
    private static final int ADMIN_DAYS = 3;
    private static final int OFFICER_DAYS = 2;

    private AcademyQueueChecks() {
    }

    private static void shortTraining() throws Exception {
        Colony.setting(Setting.ADMIN_TRAINING_DAY_COUNT, ADMIN_DAYS);
        Colony.setting(Setting.PERSONALITY_TRAINING_DAY_COUNT, OFFICER_DAYS);
    }

    private static Academy galatia() {
        MarketAPI market = Global.getSector().getEconomy().getMarket(Ids.ACADEMY_MARKET_ID);
        return Academy.get(market);
    }

    private static float credits() {
        return Global.getSector().getPlayerFleet().getCargo().getCredits().get();
    }

    private static float elapsed(Ctx c) {
        return Global.getSector().getClock().getElapsedDaysSince((Long) c.get("queue_time"));
    }

    private static List<String> names(Academy academy, boolean admins) {
        List<String> names = new ArrayList<>();
        for (Academy.QueuedTraining queued : academy.getQueue(admins)) names.add(queued.person.getNameString());
        return names;
    }

    private static String name(PersonAPI person) {
        return person == null ? "nobody" : person.getNameString();
    }

    private static PersonAPI find(Ctx c, String key) {
        return (PersonAPI) c.get("queue_" + key);
    }

    private static void keep(Ctx c, String key) {
        c.put("queue_" + key, AcademyUiChecks.person(c, key));
    }

    public static List<Step> steps() {
        List<Step> steps = new ArrayList<>();
        steps.add(c -> {
            Academy galatia = galatia();
            c.expect(galatia != null, "galatia academy in the base save");
            c.note("raw queue fields of the base save: officers " + RatFlowChecks.field(galatia, "officerQueue", List.class) + ", admins " + RatFlowChecks.field(galatia, "adminQueue", List.class));
            c.expect(galatia.getQueue(true).isEmpty() && galatia.getQueue(false).isEmpty(), "base save academy has empty queues");
        });
        steps.add(AcademyUiChecks::setup);
        steps.add(c -> {
            shortTraining();
            Academy academy = AcademyUiChecks.academy(c);
            for (String key : new String[]{"stored1", "admin1", "trainee", "stored", "laststored", "selected"}) keep(c, key);

            float before = credits();
            academy.setAdminInTraining(find(c, "stored1"), 2);
            academy.setAdminInTraining(find(c, "admin1"), 1);
            c.expect(academy.getAdminInTraining() == find(c, "stored1") && academy.getAdminSkillsLeft() == 2, "first admin trains for two skills");
            c.expect(names(academy, true).equals(List.of(name(find(c, "admin1")))), "second admin waits " + names(academy, true));
            c.expect(!academy.getStaffAdmins().contains(find(c, "admin1")) && academy.getAdminStorage().contains(find(c, "admin1")), "queued admin moved from staff to storage");

            for (String key : new String[]{"trainee", "stored", "laststored", "selected"}) {
                PersonAPI person = find(c, key);
                academy.setOfficerForTraining(person, academy.getReachablePersonalities(person).get(0));
            }
            c.expect(academy.getOfficerInTraining() == find(c, "trainee") && academy.getQueue(false).size() == 3, "one officer trains, three wait");
            c.expect(!academy.getFleetOfficers().contains(find(c, "selected")), "queued officer left the fleet");
            academy.moveToQueueFront(academy.getQueued(find(c, "laststored")));
            c.expect(names(academy, false).get(0).equals(name(find(c, "laststored"))), "move to front " + names(academy, false));
            academy.returnOfficer(find(c, "selected"));
            c.expect(academy.getQueue(false).size() == 2 && academy.getFleetOfficers().contains(find(c, "selected")), "retrieve takes the officer out of the queue");
            c.near(credits(), before, 1f, "own academy is free");
            c.put("queue_target", academy.getQueued(find(c, "stored")).targetId);
            c.put("queue_order", String.join(",", names(academy, false)));
            c.put("queue_wait", academy.getQueueWait(false, null));
            c.days(1.5f);
        });
        steps.add(c -> {
            Academy academy = AcademyUiChecks.academy(c);
            c.put("queue_left", academy.getRemainingAdminTrainingDays());
            c.put("queue_officerleft", academy.getRemainingOfficerTrainingDays());
            c.reload();
        });
        steps.add(c -> {
            shortTraining();
            Academy academy = AcademyUiChecks.academy(c);
            c.expect(academy.getAdminInTraining() == find(c, "stored1") && academy.getAdminSkillsLeft() == 2, "admin trainee after the load");
            c.expect(names(academy, true).equals(List.of(name(find(c, "admin1")))) && academy.getQueue(true).get(0).person == find(c, "admin1") && academy.getQueue(true).get(0).skills == 1, "admin queue after the load " + names(academy, true));
            c.expect(academy.getAdminStorage().contains(find(c, "admin1")), "queued admin still stored after the load");
            c.expect(String.join(",", names(academy, false)).equals(c.get("queue_order")), "officer queue order after the load " + names(academy, false));
            c.expect(c.get("queue_target").equals(academy.getQueued(find(c, "stored")).targetId), "queued target after the load");
            c.near(academy.getRemainingAdminTrainingDays(), (Integer) c.get("queue_left"), 0f, "admin days left after the load");
            c.near(academy.getRemainingOfficerTrainingDays(), (Integer) c.get("queue_officerleft"), 0f, "officer days left after the load");
            c.put("queue_skills", Academy.getAdminSkillCount(find(c, "stored1")));
            c.until(() -> AcademyUiChecks.academy(c).getOfficerInTraining() == find(c, "laststored"), 8f, "next officer starts by itself");
        });
        steps.add(c -> {
            Academy academy = AcademyUiChecks.academy(c);
            c.expect(academy.getOfficerStorage().contains(find(c, "trainee")), "finished officer is stored");
            c.expect(academy.getTrainedSteps(find(c, "trainee")) == 1, "finished officer has a trained step");
            c.shot("academy-queue-officer-message");
        });
        steps.add(c -> c.until(() -> Academy.getAdminSkillCount(find(c, "stored1")) == (Integer) c.get("queue_skills") + 1, 8f, "first admin skill learned"));
        steps.add(c -> {
            Academy academy = AcademyUiChecks.academy(c);
            c.expect(academy.getAdminInTraining() == find(c, "stored1") && academy.getAdminSkillsLeft() == 1, "admin goes on with the second skill");
            c.put("queue_time", Global.getSector().getClock().getTimestamp());
            c.shot("academy-queue-admin-skill-message");
        });
        steps.add(c -> c.until(() -> AcademyUiChecks.academy(c).getAdminInTraining() == find(c, "admin1"), 8f, "next admin starts by itself"));
        steps.add(c -> {
            Academy academy = AcademyUiChecks.academy(c);
            c.expect(Academy.getAdminSkillCount(find(c, "stored1")) == (Integer) c.get("queue_skills") + 2 && academy.getAdminStorage().contains(find(c, "stored1")), "first admin has both skills and is stored");
            c.near(elapsed(c), academy.getAdminTrainingDays(), 0.5f, "a skill takes the shown days");
            c.shot("academy-queue-admin-next-message");
        });
        steps.add(c -> c.until(() -> !AcademyUiChecks.academy(c).isTrainingAdmin() && !AcademyUiChecks.academy(c).isTrainingOfficer(), 16f, "both queues run out"));
        steps.add(c -> {
            Academy academy = AcademyUiChecks.academy(c);
            c.expect(academy.getQueue(true).isEmpty() && academy.getQueue(false).isEmpty(), "both queues are empty");
            c.expect(Academy.getAdminSkillCount(find(c, "admin1")) == 2, "second admin learned a skill");
            c.expect(find(c, "stored").getPersonalityAPI().getId().equals(c.get("queue_target")), "last officer has the queued personality");
            c.shot("academy-queue-empty-message");
        });
        steps.add(c -> {
            Academy galatia = galatia();
            AcademyUiChecks.academy(c).returnOfficer(find(c, "laststored"));
            float before = credits();
            List<PersonAPI> officers = new ArrayList<>();
            for (PersonAPI person : galatia.getFleetOfficers()) if (galatia.isOfficerTrainingAllowed(person) && !galatia.getReachablePersonalities(person).isEmpty()) officers.add(person);
            c.expect(officers.size() >= 3, "three trainable officers in the fleet (" + officers.size() + ")");
            for (PersonAPI person : officers.subList(0, 3)) galatia.setOfficerForTraining(person, galatia.getReachablePersonalities(person).get(0));
            float fee = galatia.getOfficerTrainingFee(1);
            c.near(before - credits(), 3f * fee, 1f, "galatia takes three fees up front");
            c.expect(galatia.getQueue(false).size() == 2, "two officers wait at galatia " + names(galatia, false));
            galatia.removeFromQueue(galatia.getQueued(officers.get(2)));
            c.near(before - credits(), 2f * fee, 1f, "remove gives the fee back");
            c.expect(galatia.getOfficerStorage().contains(officers.get(2)), "removed officer stays stored");
            c.put("queue_remote", officers.get(1));
            c.put("queue_away", Global.getSector().getPlayerFleet().getContainingLocation() != galatia.getMarket().getContainingLocation());
            c.put("queue_time", Global.getSector().getClock().getTimestamp());
            c.until(() -> galatia().getOfficerInTraining() == find(c, "remote"), 8f, "galatia starts the next officer with the player away");
        });
        steps.add(c -> {
            c.expect((Boolean) c.get("queue_away"), "player was in another system");
            // the first day is a partial one
            c.near(elapsed(c), galatia().getOfficerTrainingDays() - 0.5f, 0.6f, "a step takes the shown days");
            for (String key : Arrays.asList("stored1", "admin1", "trainee", "stored", "laststored", "selected", "remote")) c.data().remove("ie_check_queue_" + key);
        });
        return steps;
    }
}
