// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: this whole file is ours. Offers a saved word in place of a word in the message,
// anywhere in it, first to last. The brain (learning module) decides; nothing changes without a tap.
package helium314.keyboard.latin.learning

import android.content.Context
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.RichInputConnection
import org.learningkeyboard.learning.QuickSaveRules
import org.learningkeyboard.learning.brain.Offer
import org.learningkeyboard.words.UsageStats

/** How much text around the cursor is looked at. */
private const val SCAN_BEFORE = 400
private const val SCAN_AFTER = 200

/** Words of context shown around the word when the user reviews an offer. */
private const val WORDS_BEFORE = 1
private const val WORDS_AFTER = 3

/**
 * The brain looks only once the typing pauses, so that it does not work for nothing after every letter.
 * The wait is shorter right after a finished word than in the middle of one.
 */
private const val PAUSE_AFTER_WORD_MILLIS = 300L
private const val PAUSE_IN_WORD_MILLIS = 600L

/**
 * @property offer what to offer; its positions are places in [window]
 * @property window the text that was looked at, around the cursor
 * @property cursor where the cursor was in [window]
 * @property explanation why the saved word is better, shown after it is used
 * @property more its meaning and tone, shown if the explanation is tapped
 * @property explanationArabic [explanation] in Arabic
 * @property moreArabic [more] in Arabic
 */
data class ReplacementOffer(
    val offer: Offer, val window: String, val cursor: Int, val explanation: String, val more: String,
    val explanationArabic: String = "", val moreArabic: String = "",
) {
    /** The corrected spelling, or null if this is not a typo. */
    val spelling: String? get() = offer.typo

    /** The saved word that could go in, in its fitting form, or null. */
    val saved: String? get() = offer.swap?.display

    /** What the word to be swapped says now, if the swap is somewhere else than the typo. */
    val elsewhere: String? get() = offer.swap?.takeIf { it.elsewhere }?.replaced

    /** "tired → exhausted", or "hangry → hungry" for a typo. */
    val label: String get() = "${offer.typed} → ${spelling ?: saved}"
    val shortLabel: String get() = "→ ${spelling ?: saved}"

    val contextBefore: String get() = window.substring(0, offer.start).trimEnd().split(' ').takeLast(WORDS_BEFORE).joinToString(" ")
    val contextAfter: String get() = window.substring(offer.end).trimStart().split(' ').take(WORDS_AFTER).joinToString(" ")
}

fun interface OfferListener {
    fun onOffer(offer: ReplacementOffer?)
}

/** Finds [ReplacementOffer]s and applies them. English only for now. UI thread. */
object Replacement {
    /** Settings switch on the "Saved words" page. */
    const val PREF_SHOW_EXPLANATIONS = "learning_show_explanations"

    // offers the user closed with X; forgotten when the text box is empty again
    private val skipped = HashSet<String>()
    // offers already counted as shown, so a redrawn bar does not count one twice
    private val counted = HashSet<String>()

    // the last question and answer, so that typing on does not make the offer blink
    private var askedFor: String? = null
    private var answeredFor: String? = null
    private var answer: ReplacementOffer? = null

    /**
     * Returns the offer known for the text as it is now (maybe null). If the text is new, the brain
     * looks at it in the background and [listener] gets the answer a moment later.
     */
    @JvmStatic
    fun offerFor(
        context: Context, connection: RichInputConnection, facilitator: DictionaryFacilitator, noLearning: Boolean,
        listener: OfferListener,
    ): ReplacementOffer? {
        // a new message: offers closed with X may come back (checked first, since an empty box shows no suggestions)
        if (connection.expectedSelectionStart == 0) {
            skipped.clear()
            counted.clear()
        }
        if (noLearning || !BrainHost.supported || facilitator.currentLocale.language != "en"
            || LearningPrefs.quiet(context)) return forget()
        val store = QuickSave.store(context)
        val saved = store.snapshot()
        if (saved.isEmpty()) return forget()

        var before = connection.getTextBeforeCursor(SCAN_BEFORE, 0)?.toString() ?: return forget()
        if (before.length >= SCAN_BEFORE) before = before.substring(before.indexOfFirst { it.isWhitespace() } + 1) // no half word
        val after = connection.getTextAfterCursor(SCAN_AFTER, 0)?.toString().orEmpty()
        val window = before + after
        if (window.isBlank()) return forget()
        val cursor = before.length

        val extraSure = if (LearningPrefs.level(context) == LearningPrefs.LEVEL_LESS) LearningPrefs.LESS_EXTRA_SURE else 0.0
        val key = "${store.version}|${skipped.size}|$extraSure|$cursor|$window"
        if (key == answeredFor) return answer
        if (key != askedFor) {
            askedFor = key
            BrainHost.isKnownWord = { facilitator.getMainDictionaryFrequency(it) >= 0 }
            // swaps closed twice stay closed, also in later messages
            val skip = skipped + UsageStats.get(context).muted()
            val learned = store.learned()
            val inWord = before.lastOrNull()?.let(QuickSaveRules::isWordChar) == true
            BrainHost.ask(context, if (inWord) PAUSE_IN_WORD_MILLIS else PAUSE_AFTER_WORD_MILLIS, { brain, stale ->
                brain.offers(window, saved, skip, typing = cursor, stale = stale, extraSure = extraSure, learned = learned)
                    .firstOrNull()?.let { offer ->
                        val swap = offer.swap
                        ReplacementOffer(offer, window, cursor, swap?.let(brain::explain).orEmpty(), swap?.let(brain::about).orEmpty(),
                            swap?.let(brain::explainArabic).orEmpty(), swap?.let(brain::aboutArabic).orEmpty())
                    }
            }) { found ->
                if (askedFor != key) return@ask // the features were turned off meanwhile
                answeredFor = key
                answer = found
                listener.onOffer(found)
            }
        }
        // while the brain thinks, keep showing the previous offer if its part of the text has not changed
        return answer?.takeIf { old ->
            val end = old.offer.end
            end <= window.length && window.regionMatches(0, old.window, 0, end) && window.getOrNull(end)?.isLetter() != true
                    && old.offer.key !in skipped
        }?.copy(window = window, cursor = cursor)
    }

    private fun forget(): ReplacementOffer? {
        askedFor = null
        answeredFor = null
        answer = null
        return null
    }

    /** The offer is on screen. Counted once per message. */
    fun shown(context: Context, offer: ReplacementOffer) {
        if (counted.add(offer.offer.key)) UsageStats.get(context).count(UsageStats.Event.OFFERED)
    }

    /** The user closed the review bar: do not offer this again for this message. */
    @JvmStatic
    fun dismiss(context: Context, offer: ReplacementOffer) {
        skipped += offer.offer.key
        UsageStats.get(context).apply {
            count(UsageStats.Event.CLOSED)
            closed(offer.offer.key)
        }
        forget()
    }

    /** True if the text around the cursor is still as it was when [offer] was made. */
    @JvmStatic
    fun stillMatches(offer: ReplacementOffer, connection: RichInputConnection): Boolean {
        val before = offer.window.substring(0, offer.cursor)
        val after = offer.window.substring(offer.cursor)
        return connection.getTextBeforeCursor(before.length, 0)?.toString() == before &&
                (after.isEmpty() || connection.getTextAfterCursor(after.length, 0)?.toString() == after)
    }

    /**
     * Makes the change: the spelling fix, and the saved word if [useSavedWord]. Only those words are
     * touched, so links and mentions elsewhere stay as they are. Check [stillMatches] first.
     */
    @JvmStatic
    fun apply(context: Context, offer: ReplacementOffer, useSavedWord: Boolean, connection: RichInputConnection) {
        val edits = ArrayList<Triple<Int, Int, String>>()
        offer.spelling?.let { edits += Triple(offer.offer.start, offer.offer.end, it) }
        val swap = offer.offer.swap?.takeIf { useSavedWord }
        if (swap != null) edits += Triple(swap.start, swap.end, swap.insert) // positions in the corrected text

        var cursorInWindow = offer.cursor
        var cursor = connection.expectedSelectionStart
        connection.beginBatchEdit()
        for ((start, end, text) in edits) {
            val from = cursor - cursorInWindow + start
            if (from < 0) break
            connection.setSelection(from, from + (end - start))
            connection.commitText(text, 1)
            // the cursor stays where the user had it, or moves to the end of a word it was inside
            val moved = when {
                end <= cursorInWindow -> cursorInWindow + text.length - (end - start)
                start < cursorInWindow -> start + text.length
                else -> cursorInWindow
            }
            cursor += moved - cursorInWindow
            cursorInWindow = moved
            connection.setSelection(cursor, cursor)
        }
        connection.endBatchEdit()
        if (swap != null) {
            UsageStats.get(context).count(UsageStats.Event.USED) // a spelling fix alone does not use a saved word
            val store = QuickSave.store(context)
            // count the use against the word the learner saved, which may be another form of the card's word
            store.snapshot().firstOrNull { BrainHost.cardFor(context, it)?.id == swap.cardId }?.let(store::recordUse)
        }
        forget()
    }
}
