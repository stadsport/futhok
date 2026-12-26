package dev.flowtype.lint

import com.android.tools.lint.detector.api.Category
import com.android.tools.lint.detector.api.Detector
import com.android.tools.lint.detector.api.Implementation
import com.android.tools.lint.detector.api.Issue
import com.android.tools.lint.detector.api.JavaContext
import com.android.tools.lint.detector.api.Scope
import com.android.tools.lint.detector.api.Severity
import com.android.tools.lint.detector.api.SourceCodeScanner
import com.intellij.psi.PsiArrayType
import com.intellij.psi.PsiMethod
import com.intellij.psi.PsiPrimitiveType
import com.intellij.psi.PsiType
import org.jetbrains.uast.UCallExpression
import org.jetbrains.uast.UElement
import org.jetbrains.uast.UExpression
import org.jetbrains.uast.ULiteralExpression
import org.jetbrains.uast.UReferenceExpression
import org.jetbrains.uast.UQualifiedReferenceExpression
import org.jetbrains.uast.visitor.AbstractUastVisitor

/**
 * Flags log and console calls that may print typed text, transcripts or other user input.
 * CLAUDE.md: "Never log, store or transmit typed text, transcripts or audio."
 *
 * A call is flagged when one of its arguments contains, anywhere inside it:
 * - a value of a type that holds typed text (WordComposer, SuggestedWords, ExtractedText...),
 * - a call that reads text from the editor (getTextBeforeCursor, getSelectedText...), or
 * - a text-typed value (String, CharSequence, char or code point arrays...) whose name says it
 *   is text: word, text, typed, composing, transcript, suggestion and similar.
 * Parts with a number or boolean type, such as `word.length()`, are not looked into, so
 * lengths, counts and flags may be logged.
 */
class TypedTextLogDetector : Detector(), SourceCodeScanner {

    override fun getApplicableMethodNames(): List<String> =
        listOf("v", "d", "i", "w", "e", "wtf", "println", "print", "printf", "format")

    override fun visitMethodCall(context: JavaContext, node: UCallExpression, method: PsiMethod) {
        val owner = method.containingClass?.qualifiedName ?: return
        if (owner !in LOGGERS) return
        // String.format and friends share names with loggers; only real outputs count.
        if (owner == "java.io.PrintStream" && method.name == "format" && node.valueArgumentCount == 0) return
        for (argument in node.valueArguments) {
            val leak = findTypedText(argument) ?: continue
            context.report(
                ISSUE, node, context.getLocation(node),
                "Do not log typed text: `${leak.sourcePsi?.text?.take(60) ?: "this value"}` may hold what the user typed or said"
            )
            return
        }
    }

    private fun findTypedText(argument: UExpression): UElement? {
        var found: UElement? = null
        argument.accept(object : AbstractUastVisitor() {
            override fun visitElement(node: UElement): Boolean {
                if (found != null) return true
                if (node !is UExpression || node is ULiteralExpression) return false
                val type = node.getExpressionType()
                // Numbers and booleans (lengths, counts, flags) say nothing about the text.
                if (type is PsiPrimitiveType) return true
                if (isTypedText(node, type)) {
                    found = node
                    return true
                }
                return false
            }
        })
        return found
    }

    private fun isTypedText(node: UExpression, type: PsiType?): Boolean {
        val typeName = type?.canonicalText?.substringBefore('<')
        if (typeName != null && TEXT_HOLDER_TYPES.any { typeName == it || typeName == "$it[]" }) return true
        if (node is UCallExpression && node.methodName in TEXT_READING_METHODS && type != null && isTextType(type)) {
            return true
        }
        if (node is UQualifiedReferenceExpression) return false // judged by its selector, visited next
        val name = when (node) {
            is UCallExpression -> node.methodName
            is UReferenceExpression -> node.resolvedName
            else -> null
        } ?: return false
        return type != null && isTextType(type) && hasTextName(name)
    }

    private fun isTextType(type: PsiType): Boolean {
        if (type is PsiArrayType) {
            val component = type.componentType
            return component == PsiType.CHAR || component == PsiType.INT || isTextType(component)
        }
        val name = type.canonicalText.substringBefore('<')
        return name in TEXT_TYPES || name.startsWith("java.util.") && type.canonicalText.let { generic ->
            TEXT_TYPES.any { generic.contains("<$it>") || generic.contains("<? extends $it>") }
        }
    }

    private fun hasTextName(identifier: String): Boolean {
        val words = identifier
            .removePrefix("get")
            .replace(Regex("^[ms](?=[A-Z])"), "")
            .split(Regex("(?<=[a-z0-9])(?=[A-Z])|_|\\s"))
            .map { it.lowercase() }
            .filter { it.isNotEmpty() }
        val joined = words.joinToString("")
        return words.any { it in TEXT_NAME_WORDS } || TEXT_NAME_PARTS.any { joined.contains(it) }
    }

    companion object {
        private val LOGGERS = setOf(
            "android.util.Log",
            "java.io.PrintStream",
            "kotlin.io.ConsoleKt",
            "java.util.logging.Logger",
        )

        /** Types whose values are typed text or carry it. */
        private val TEXT_HOLDER_TYPES = setOf(
            "com.android.inputmethod.latin.WordComposer",
            "com.android.inputmethod.latin.SuggestedWords",
            "com.android.inputmethod.latin.SuggestedWords.SuggestedWordInfo",
            "com.android.inputmethod.latin.NgramContext",
            "com.android.inputmethod.latin.LastComposedWord",
            "com.android.inputmethod.latin.common.InputPointers",
            "android.view.inputmethod.ExtractedText",
            "android.view.inputmethod.SurroundingText",
            "android.view.inputmethod.CompletionInfo",
            "android.view.inputmethod.CorrectionInfo",
            "android.text.Editable",
        )

        /** Editor methods that return the user's text. */
        private val TEXT_READING_METHODS = setOf(
            "getTextBeforeCursor", "getTextAfterCursor", "getSelectedText", "getSurroundingText",
            "getExtractedText", "getTypedWord", "getText", "getWord", "getCommittedWordString",
        )

        private val TEXT_TYPES = setOf(
            "java.lang.String", "java.lang.CharSequence", "java.lang.StringBuilder", "java.lang.StringBuffer",
            "android.text.Spanned", "android.text.SpannableString", "android.text.SpannableStringBuilder",
            "kotlin.String", "kotlin.CharSequence",
        )

        /** Whole words in an identifier that mark it as user text. */
        private val TEXT_NAME_WORDS = setOf(
            "word", "words", "text", "texts", "typed", "composing", "composed", "committed",
            "transcript", "transcripts", "utterance", "dictation", "dictated", "suggestion",
            "suggestions", "sentence", "phrase", "prefix", "candidate", "candidates",
            "keystrokes",
        )

        /** Parts that mark an identifier as user text wherever they appear in it. */
        private val TEXT_NAME_PARTS = setOf("codepoint", "beforecursor", "aftercursor", "cleanedtext")

        @JvmField
        val ISSUE: Issue = Issue.create(
            id = "LogsTypedText",
            briefDescription = "Logs typed text",
            explanation = """
                FlowType never logs, stores or transmits typed text, transcripts or audio \
                (CLAUDE.md, docs/GUARDRAILS.md). Logcat can be read by anyone with a USB cable \
                and ends up in bug reports. Log lengths, counts and flags instead of the text.
                """,
            category = Category.SECURITY,
            priority = 10,
            severity = Severity.FATAL,
            implementation = Implementation(TypedTextLogDetector::class.java, Scope.JAVA_FILE_SCOPE),
        )
    }
}
