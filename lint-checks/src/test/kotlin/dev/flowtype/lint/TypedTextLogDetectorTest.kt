package dev.flowtype.lint

import com.android.tools.lint.checks.infrastructure.LintDetectorTest
import com.android.tools.lint.checks.infrastructure.TestFile
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Issue

class TypedTextLogDetectorTest : LintDetectorTest() {
    override fun getDetector(): Detector = TypedTextLogDetector()
    override fun getIssues(): List<Issue> = listOf(TypedTextLogDetector.ISSUE)

    private val wordComposer: TestFile = java(
        """
        package com.android.inputmethod.latin;
        public class WordComposer {
            public String getTypedWord() { return ""; }
            public int size() { return 0; }
        }
        """
    ).indented()

    fun testFlagsTypedWordInJava() {
        lint().files(
            wordComposer,
            java(
                """
                package test;
                import android.util.Log;
                import com.android.inputmethod.latin.WordComposer;
                class A {
                    void f(WordComposer composer, String word, CharSequence textBeforeCursor) {
                        Log.d("A", "typed: " + composer.getTypedWord());
                        Log.i("A", "word " + word);
                        Log.w("A", "before " + textBeforeCursor);
                        Log.e("A", "composer " + composer);
                    }
                }
                """
            ).indented()
        ).run().expectErrorCount(4)
    }

    fun testFlagsEditorReadsAndCodePoints() {
        lint().files(
            java(
                """
                package test;
                import android.util.Log;
                import android.view.inputmethod.InputConnection;
                import java.util.Arrays;
                class A {
                    void f(InputConnection ic, int[] mCodePoints) {
                        Log.d("A", "got " + ic.getTextBeforeCursor(10, 0));
                        Log.d("A", Arrays.toString(mCodePoints));
                        System.out.println(ic.getSelectedText(0));
                    }
                }
                """
            ).indented()
        ).run().expectErrorCount(3)
    }

    fun testFlagsKotlinTranscripts() {
        lint().files(
            kotlin(
                """
                package test
                import android.util.Log
                class A {
                    fun f(transcript: String, cleanedText: CharSequence, suggestions: List<String>) {
                        Log.d("A", "heard ${'$'}transcript")
                        Log.i("A", cleanedText.toString())
                        println(suggestions)
                    }
                }
                """
            ).indented()
        ).run().expectErrorCount(3)
    }

    fun testAllowsLengthsCountsAndOtherText() {
        lint().files(
            wordComposer,
            java(
                """
                package test;
                import android.util.Log;
                import android.content.Context;
                import com.android.inputmethod.latin.WordComposer;
                class A {
                    private static final String TAG = "A";
                    void f(WordComposer composer, String word, Context context, String locale, String dictName) {
                        Log.d(TAG, "length " + word.length());
                        Log.d(TAG, "size " + composer.size());
                        Log.d(TAG, "empty " + word.isEmpty());
                        Log.d(TAG, "context " + context);
                        Log.d(TAG, "locale " + locale + " dict " + dictName);
                        String s = String.format("%s", word);
                        String[] autoCorrectionThresholdValues = new String[0];
                        Log.w(TAG, "thresholds " + java.util.Arrays.toString(autoCorrectionThresholdValues));
                    }
                }
                """
            ).indented(),
            kotlin(
                """
                package test
                import android.util.Log
                fun g(transcript: String, millis: Long) {
                    Log.d("B", "took ${'$'}millis ms for ${'$'}{transcript.length} chars")
                }
                """
            ).indented()
        ).run().expectClean()
    }
}
