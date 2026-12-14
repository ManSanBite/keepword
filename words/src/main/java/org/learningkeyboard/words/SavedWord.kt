package org.learningkeyboard.words

/**
 * A word or phrase the learner saved. Matches the data model in the coding plan.
 * Phase 1 turns this into a Room entity. No typed messages are ever stored:
 * a use is saved as a number only.
 */
data class SavedWord(
    val id: Long,
    val text: String,                       // "exhausted"
    val language: String,                   // "en" or "ar"
    val tone: Tone,
    val topics: List<String>,               // ["work", "feelings"]
    val replaces: List<String>,             // ["very tired", "so tired"]
    val explanations: Map<String, String>,  // "very tired|ar" -> short line
    val embedding: FloatArray? = null,      // made once, on the phone (Phase 2)
    val useCount: Int = 0,
    val status: Status = Status.NEW,
) {
    override fun equals(other: Any?): Boolean = other is SavedWord && other.id == id
    override fun hashCode(): Int = id.hashCode()
}

enum class Tone { FORMAL, NEUTRAL, CASUAL, SLANG }

enum class Status { NEW, IN_USE, LEARNED }
