package indevo.industries.petshop.codex;

import com.fs.starfarer.api.GameState;
import com.fs.starfarer.api.Global;
import com.fs.starfarer.api.campaign.listeners.CodexEventListener;
import com.fs.starfarer.api.campaign.listeners.ListenerManagerAPI;
import com.fs.starfarer.api.impl.codex.CodexDataV2;
import com.fs.starfarer.api.impl.codex.CodexEntryPlugin;
import com.fs.starfarer.api.impl.codex.CodexEntryV2;
import com.fs.starfarer.api.impl.codex.CodexIntelAdder;
import com.fs.starfarer.api.ui.TagDisplayAPI;
import indevo.industries.petshop.listener.PetStatusManager;
import indevo.industries.petshop.memory.PetData;
import indevo.industries.petshop.memory.PetDataRepo;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;

// codex category Pets: one entry per species, locked until the species is in PetBestiaryFile, so it carries over between games
public class PetCodex implements CodexEventListener {

    // entry ids are saved in vanilla's Codex Update intel, never rename
    public static final String CATEGORY_ID = "IndEvo_pets";
    public static final String ENTRY_PREFIX = "IndEvo_pet_";
    static final String TITLE = "Pets";
    static final String ICON = "graphics/icons/abilities/pets.png";
    static final String ALL = "All";

    public static String entryId(String speciesId) {
        return ENTRY_PREFIX + speciesId;
    }

    // onCodexDataGenerated: once per game start against a throwaway sector, again on a dev mode Ctrl+R rebuild
    public static void install() {
        if (CodexDataV2.getEntry(CATEGORY_ID) != null) return;

        // the list row and the page draw only loaded textures, portraits are loaded only by the pets ability otherwise
        PetDataRepo.loadTextures();

        CodexEntryV2 category = new CodexEntryV2(CATEGORY_ID, TITLE, ICON) {
            @Override
            public boolean hasTagDisplay() {
                return true;
            }

            @Override
            public void configureTagDisplay(TagDisplayAPI tags) {
                Map<String, Integer> counts = new TreeMap<>();
                int total = 0;
                for (CodexEntryPlugin curr : getChildren()) {
                    if (!(curr instanceof PetCodexEntry entry) || !curr.isVisible() || curr.isLocked() || curr.skipForTags()) continue;
                    counts.merge(entry.className(), 1, Integer::sum);
                    total++;
                }

                tags.beginGroup(false, ALL);
                for (Map.Entry<String, Integer> e : counts.entrySet()) tags.addTag(e.getKey(), e.getValue());
                tags.setTotalOverrideForCurrentGroup(total);
                tags.addGroup(0f);
                tags.checkAll();
            }
        };

        for (PetData data : PetDataRepo.getAll()) category.addChild(new PetCodexEntry(data));

        CodexDataV2.ROOT.addChild(category);
        CodexDataV2.rebuildIdToEntryMap();
    }

    // species new to PetBestiaryFile; vanilla posts the Codex Update intel
    public static void unlocked(Collection<String> speciesIds) {
        if (speciesIds.isEmpty() || Global.getCurrentState() != GameState.CAMPAIGN) return;
        for (String id : speciesIds) CodexIntelAdder.get().addEntry(entryId(id));
    }

    public static void register() {
        ListenerManagerAPI listeners = Global.getSector().getListenerManager();
        if (!listeners.hasListenerOfClass(PetCodex.class)) listeners.addListener(new PetCodex(), true);
    }

    // runs before the codex builds its list: pets of older saves and a lost bestiary file unlock here, as vanilla CodexUnlocker does
    @Override
    public void reportAboutToOpenCodex() {
        if (Global.getCurrentState() != GameState.CAMPAIGN) return;
        if (!Global.getSector().getListenerManager().hasListenerOfClass(PetStatusManager.class)) return;
        PetStatusManager.getInstance().seeAll();
    }

    @Override
    public void reportClosedCodex() {
    }
}
