package org.learningkeyboard.words

/**
 * A word or phrase the learner saved. Matches the data model in the coding plan.
 * Stored on the phone by [SavedWordStore]. No typed messages are ever stored:
 * a use is saved as a number only.
 */
data class SavedWord(
    val id: Long,
    val text: String,                       // "exhausted"
    val language: String,                   // "en" or "ar"
    val tone: Tone = Tone.NEUTRAL,
    val topics: List<String> = emptyList(), // ["work", "feelings"]
    val replaces: List<String> = emptyList(), // ["very tired", "so tired"]
    val explanations: Map<String, String> = emptyMap(), // "very tired|ar" -> short line
    val embedding: FloatArray? = null,      // made once, on the phone (Phase 2)
    val useCount: Int = 0,
    val status: Status = Status.NEW,
    val needsSpellingCheck: Boolean = false, // saved as typed: no spelling fix was found
    val createdAt: Long = 0,                 // epoch millis
) {
    override fun equals(other: Any?): Boolean = other is SavedWord && other.id == id
    override fun hashCode(): Int = id.hashCode()
}

enum class Tone { FORMAL, NEUTRAL, CASUAL, SLANG }

enum class Status { NEW, IN_USE, LEARNED }
