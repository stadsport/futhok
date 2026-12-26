package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Task 7's storage rules, checked in the source: only keyboard geometry may use device-encrypted
 * storage (readable before the first unlock); everything else, learned words above all, stays in
 * credential-encrypted storage. Fields that ask for no learning get none.
 */
public class PrivacyStorageTest {
    private static String read(String path) throws IOException {
        return new String(Files.readAllBytes(new File(path).toPath()), "UTF-8");
    }

    private static List<String> filesUsing(String needle, String... roots) throws IOException {
        List<String> hits = new ArrayList<>();
        for (String root : roots) {
            try (Stream<Path> files = Files.walk(new File(root).toPath())) {
                for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                    if (new String(Files.readAllBytes(file), "UTF-8").contains(needle)) {
                        hits.add(file.getFileName().toString());
                    }
                }
            }
        }
        Collections.sort(hits);
        return hits;
    }

    @Test
    public void onlyKeyboardGeometryUsesPreUnlockStorage() throws IOException {
        List<String> users = filesUsing("createDeviceProtectedStorageContext",
                "src/main/java", "../third_party/latinime/java/src");
        assertEquals(List.of("KeyWidths.java", "KeyboardPlacement.java"), users);
    }

    @Test
    public void keyboardReadsSettingsThroughFlowPrefs() throws IOException {
        // Settings reads that run in the keyboard (not upstream's old settings screens, which
        // can't open before unlock) go through FlowPrefs.
        List<String> direct = filesUsing("PreferenceManager.getDefaultSharedPreferences",
                "src/main/java", "../third_party/latinime/java/src/com/android/inputmethod/keyboard",
                "../third_party/latinime/java/src/com/android/inputmethod/latin");
        direct.removeIf(f -> f.endsWith("Fragment.java") || f.endsWith("Activity.java")
                || f.equals("UserDictionaryList.java") || f.equals("FlowPrefs.java")
                // A receiver that isn't Direct Boot aware: it only runs after unlock.
                || f.equals("SystemBroadcastReceiver.java"));
        assertEquals(List.of(), direct);
    }

    @Test
    public void onlyTheKeyboardServiceRunsBeforeUnlock() throws IOException {
        String manifest = read("src/main/AndroidManifest.xml");
        assertEquals(1, manifest.split("android:directBootAware=\"true\"", -1).length - 1);
        assertTrue(manifest.contains("android:name=\".LatinIME\"\n            android:directBootAware=\"true\""));
    }

    @Test
    public void learnedDictionariesWaitForUnlock() throws IOException {
        String facilitator = read("../third_party/latinime/java/src/com/android/inputmethod/latin/DictionaryFacilitatorImpl.java");
        assertTrue(facilitator.contains("if (unlocked && usePersonalizedDicts)"));
        assertTrue(facilitator.contains("if (unlocked) {\n            subDictTypesToUse.add(Dictionary.TYPE_USER);"));
    }

    @Test
    public void noLearningFieldsLearnNothing() throws IOException {
        String attributes = read("../third_party/latinime/java/src/com/android/inputmethod/latin/InputAttributes.java");
        assertTrue(attributes.contains("IME_FLAG_NO_PERSONALIZED_LEARNING"));
        String logic = read("../third_party/latinime/java/src/com/android/inputmethod/latin/inputlogic/InputLogic.java");
        // Both the learning and the unlearning paths check it.
        assertEquals(2, logic.split("mInputAttributes.mNoLearning\\) return;", -1).length - 1);
        // Words taken back from autocorrect are learned words too.
        assertTrue(logic.contains("final boolean learns = !settingsValues.mInputAttributes.mNoLearning\n"
                + "                && settingsValues.mUsePersonalizedDicts"));
        assertTrue(logic.contains("if (!learns || TextUtils.isEmpty(word)) return;"));
        assertEquals("every use of the list goes through the check or reads only", 1,
                logic.split("kept.keep\\(", -1).length - 1);
    }
}
