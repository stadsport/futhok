package dev.flowtype.ime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

public class TapTargetsTest {
    private static TapModel taught(final int taps, final float dx, final float dy) {
        final TapModel model = new TapModel();
        for (int i = 0; i < taps; i++) model.learn(0.3f, 0.3f, dx, dy);
        return model;
    }

    @Test
    public void itFollowsTheFingerSlowlyAndNeverFar() {
        assertArrayEquals(new float[] {0, 0}, new TapModel().at(0.5f, 0.5f), 0f);
        assertTrue("a few taps say little", taught(5, 0.3f, 0.3f).at(0.3f, 0.3f)[1] < 0.1f);
        assertEquals("many say a lot", 0.3f, taught(600, 0.3f, 0.3f).at(0.3f, 0.3f)[1], 0.03f);
        assertTrue("half a key at most", taught(2000, 1.2f, 1.1f).at(0.3f, 0.3f)[0] <= TapModel.MOST);
        assertArrayEquals("slips don't count", new float[] {0, 0}, taught(500, 3f, 0f).at(0.3f, 0.3f), 0f);
    }

    @Test
    public void onlyTheBottomEdgeOfANumberIsASlip() {
        assertEquals("the middle", 0, TapTargets.slip(0, 100, 50));
        assertEquals("just above the edge", 0, TapTargets.slip(0, 100, 89));
        assertEquals("the edge: down to the letter", 6, TapTargets.slip(0, 100, 95));
        assertEquals("not this key", 0, TapTargets.slip(0, 100, 101));
    }

    @Test
    public void oneSideCanDifferFromTheOther() {
        final TapModel model = new TapModel();
        for (int i = 0; i < 300; i++) {
            model.learn(0.1f, 0.3f, 0.2f, 0);
            model.learn(0.9f, 0.3f, -0.2f, 0);
        }
        assertTrue(model.at(0.1f, 0.3f)[0] > 0.1f);
        assertTrue(model.at(0.9f, 0.3f)[0] < -0.1f);
    }

    /** The same rule as tools/typing-eval/tap_replay.py, which was measured on real taps. */
    @Test
    public void itIsTheRuleThatWasMeasured() {
        final TapModel model = new TapModel();
        for (int i = 0; i < 300; i++) {
            model.learn((i * 37 % 100) / 100f, (i * 53 % 100) / 100f, .1f + (i % 7) * .03f, -.05f + (i % 5) * .04f);
        }
        final float[] want = {0.18900f, 0.03359f, 0.18338f, 0.02713f, 0.19116f, 0.03279f};
        final float[] a = model.at(.1f, .1f), b = model.at(.6f, .4f), c = model.at(.95f, .9f);
        assertArrayEquals(want, new float[] {a[0], a[1], b[0], b[1], c[0], c[1]}, 0.002f);
    }

    @Test
    public void whatIsSavedComesBackAndDamageStartsOver() {
        final TapModel model = taught(400, 0.2f, 0.3f);
        assertArrayEquals(model.at(0.3f, 0.3f), TapModel.load(model.save()).at(0.3f, 0.3f), 0.001f);
        for (final String bad : new String[] {null, "", "1 2 3", model.save().replace(" ", " x"), model.save().replaceFirst("\\S+", "NaN")}) {
            assertArrayEquals(new float[] {0, 0}, TapModel.load(bad).at(0.3f, 0.3f), 0f);
        }
        assertTrue("numbers only", model.save().matches("[-0-9. ]+"));
    }

    @Test
    public void itLearnsOnlyWhenItIsClearWhatWasMeant() {
        assertTrue(TapTargets.canLearn("hello", "Hello"));
        assertTrue("one letter corrected", TapTargets.canLearn("hwllo", "hello"));
        assertFalse(TapTargets.canLearn("hwklo", "hello"));
        assertFalse("letters missing or added", TapTargets.canLearn("helo", "hello"));
        assertFalse(TapTargets.canLearn("a", "a"));
    }

    @Test
    public void nothingIsLearnedFromPrivateFieldsSwipesOrUnknownWords() throws Exception {
        final String logic = new String(Files.readAllBytes(new File(
                "../third_party/latinime/java/src/com/android/inputmethod/latin/inputlogic/InputLogic.java").toPath()));
        final int at = logic.indexOf("private void learnTaps(");
        final String rule = logic.substring(at, logic.indexOf("TapTargets.get", at));
        assertTrue(rule.contains("mInputAttributes.mNoLearning"));
        assertTrue(rule.contains("mWordComposer.isBatchMode()"));
        assertTrue(rule.contains("!mDictionaryFacilitator.isValidSpellingWord(chosenWord)"));
    }
}
