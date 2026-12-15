// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: optionally tells Android which languages are enabled in the keyboard, so Android's
// own keyboard button under the keyboard (and its picker) lists them, as it does for Gboard.
// Off by default: HeliBoard keeps its languages away from Android on purpose (see method_dummy.xml),
// because the system picker misbehaves on some devices.
package helium314.keyboard.latin.learning

import android.content.SharedPreferences
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import helium314.keyboard.latin.utils.Log

object SystemSubtypes {
    private const val TAG = "SystemSubtypes"
    const val PREF = "learning_system_languages"
    const val DEFAULT = false
    private var lastSynced: List<Int>? = null

    /** Enabling subtypes from the keyboard itself needs Android 14. */
    val supported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    fun isOn(prefs: SharedPreferences) = supported && prefs.getBoolean(PREF, DEFAULT)

    /**
     * Registers [enabled] with Android and marks them as the enabled ones, or, when the setting is off,
     * removes what an earlier sync registered. Cheap when nothing changed.
     */
    @Synchronized
    fun sync(prefs: SharedPreferences, imm: InputMethodManager, ime: InputMethodInfo, enabled: List<InputMethodSubtype>) {
        if (!supported) return
        val wanted = if (isOn(prefs)) enabled else emptyList()
        val ids = wanted.map { it.hashCode() }.sorted()
        if (ids == lastSynced) return
        try {
            // The manifest only declares a placeholder subtype (method_dummy.xml), so Android knows
            // our languages only once they are added as "additional" subtypes.
            @Suppress("DEPRECATION")
            imm.setAdditionalInputMethodSubtypes(ime.id, wanted.toTypedArray())
            if (wanted.isNotEmpty()) imm.setExplicitlyEnabledInputMethodSubtypes(ime.id, ids.toIntArray())
            lastSynced = ids
        } catch (e: Exception) {
            Log.w(TAG, "could not register subtypes with the system", e)
        }
    }

    /** After the keyboard switches language itself, tell Android, so its button and picker show the same one. */
    fun reportCurrent(service: InputMethodService, ime: () -> InputMethodInfo, subtype: InputMethodSubtype) {
        if (!supported || lastSynced?.contains(subtype.hashCode()) != true) return
        try {
            service.switchInputMethod(ime().id, subtype)
        } catch (e: Exception) {
            Log.w(TAG, "could not report the current subtype", e)
        }
    }
}
