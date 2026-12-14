package org.learningkeyboard.wordhelper

/**
 * The only code that talks to the cloud. It sends one saved word, its language
 * and the explanation language, and receives the word's details.
 * Never send typed text through here. Implemented in Phase 3.
 */
interface WordHelperClient {
    suspend fun prepareWord(request: PrepareWordRequest): WordDetails
}

data class PrepareWordRequest(
    val word: String,
    val language: String,            // "en" or "ar"
    val explanationLanguage: String, // "en" or "ar"
)

data class WordDetails(
    val meaning: Map<String, String>,      // language -> meaning
    val tone: String,
    val topics: List<String>,
    val replaces: List<String>,
    val explanations: Map<String, String>, // replaced phrase -> short line
    val example: String,
)
