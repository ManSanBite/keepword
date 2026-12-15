// SPDX-License-Identifier: GPL-3.0-only
// learning-keyboard: tells Android which languages are enabled in the keyboard, so Android's own
// keyboard button under the keyboard (and its picker) lists them, as it does for Gboard.
package helium314.keyboard.latin.learning

import android.inputmethodservice.InputMethodService
import android.os.Build
import android.view.inputmethod.InputMethodInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional

object SystemSubtypes {
    private const val TAG = "SystemSubtypes"
    private var lastSynced: List<Int>? = null

    /** Enabling subtypes from the keyboard itself needs Android 14. */
    private val supported get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    /** Registers [enabled] with Android and marks them as the enabled ones. Cheap when nothing changed. */
    @Synchronized
    fun sync(imm: InputMethodManager, ime: InputMethodInfo, enabled: List<InputMethodSubtype>) {
        if (!supported || enabled.isEmpty()) return
        val ids = enabled.map { it.hashCode() }.sorted()
        if (ids == lastSynced) return
        try {
            // Built-in layouts are in method.xml. Custom layouts are only known to Android as "additional" subtypes.
            @Suppress("DEPRECATION")
            imm.setAdditionalInputMethodSubtypes(ime.id, enabled.filter { SubtypeUtilsAdditional.isAdditionalSubtype(it) }.toTypedArray())
            imm.setExplicitlyEnabledInputMethodSubtypes(ime.id, ids.toIntArray())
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
