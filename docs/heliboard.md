# Working with HeliBoard

The keyboard is built on [HeliBoard](https://github.com/HeliBorg/HeliBoard) (GPL-3.0),
imported into `keyboard/` with `git subtree`. Gradle sees `keyboard/app` as the `:keyboard`
module. HeliBoard's own root files in `keyboard/` (its `settings.gradle`, wrapper, fastlane)
are kept only so upstream updates merge cleanly; they are not used by our build.

Imported version: 4.3-beta2, upstream commit `106386356f0f` (2026-11-15).

## Rules for changing HeliBoard code

1. Put new logic in our own modules (`learning`, `words`, `wordhelper-client`, `app`), not in
   `keyboard/`. The keyboard only gets small hooks that call into them.
2. Mark every change inside `keyboard/` with a `// learning-keyboard:` comment, so it is easy
   to find when an upstream update conflicts.
3. Never add network code to `keyboard/`. CI fails if you do (`tools/check-network-usage.sh`).

Changes made so far inside `keyboard/`:
- `App.kt`: `Settings.init` runs before the parallel startup jobs (fixes a startup crash).
- `Preference.kt`: a setting's value is capped at 40% of the screen width, so long values don't push the name off screen.
- `Defaults.kt`: key borders, vibration and emoji key on; clipboard history kept 60 minutes; night colours "darker" (in "dark" the keys look merged); "always show suggestions" on, because many apps mark their text box "no suggestions" (passwords stay excluded).
- `MainSettingsScreen.kt`: HeliBoard's gesture data collection screen is hidden (`SHOW_HELIBOARD_GESTURE_DATA`, also checked in `SettingsActivity.kt` for its reminder dialog).
- `ColorsScreen.kt`: reads the key-borders default from `Defaults` instead of a hard-coded `false`.
- Settings are organized like Gboard's (`screens/SectionScreens.kt`, ours): a first page of sections, and in each
  section the common settings first, then an "Advanced" part with the rest of that topic. `SettingsNavHost.kt`
  routes HeliBoard's Preferences, Appearance, Text correction, Gesture typing, Toolbar and Advanced destinations
  to these sections (plus new Emoji and Clipboard ones). HeliBoard's own list is still at the `MoreSettings` route.
  Our own settings (language switch, floating keyboard, settings colours, secondary layouts link) are in
  `settings/LearningSettings.kt`, registered in `SettingsContainer.kt`.
- `settings/LearningTheme.kt` (ours, used by `SettingsActivity.kt`): optional settings colours taken from the keyboard theme.
- `AdvancedScreen.kt`: the four "Switch to main keyboard after…" settings have their own titles.
- `TextKeyData.kt`: no floating keyboard button in the comma popup (it is a setting now).
- Setup wizard: `WelcomeWizard.kt` calls `LearningSetupExtraSteps` (`settings/LearningSetup.kt`) on its
  last step, to add the Arabic keyboard (and show the globe key) and turn on swipe typing. `LoadGestureLibPreference.kt` was split
  so its dialogs (`LoadGestureLibDialogs`) can be reused there.
- `settings/LanguageSwitchPreference.kt` (new, ours): the "Switch language" choice (globe key,
  space bar swipe, or long-press space only). It writes HeliBoard's own globe key and space swipe settings.
  Also `SystemLanguagesPreference` ("Languages on Android's keyboard button", Android 14+, off by default).
- `latin/learning/SystemSubtypes.kt` (new, ours): when that switch is on, tells Android which languages are
  enabled, so Android's keyboard button under the keyboard lists them; when off, removes them again.
  Called from `RichInputMethodManager.refreshSubtypeCaches()`; `LatinIME.switchToSubtype(...)` reports our
  own switches back to Android. Off by default because HeliBoard avoids system subtypes on purpose (method_dummy.xml).
- `ToolbarUtils.kt` / `Defaults.kt`: Gboard-like toolbar: five keys (clipboard, emoji, text editing, settings,
  voice), shown in an empty box and hidden while suggestions show (auto show / auto hide on). Clipboard view
  toolbar: clear, select all, copy, paste, close.
- `SuggestionStripView.kt`: the toolbar fills its width (keys spread evenly); with the toolbar open, the button at
  its start is a grid that opens `latin/learning/ToolsPanel.kt` (ours, Gboard-like tiles over the keys), X closes it.
  `KeyboardWrapperView.kt` lays the panel out in one-handed mode; `LatinIME.onFinishInputViewInternal` closes it.
- `ClipboardHistoryView.kt`: clipboard toolbar keys share the full width.
- `LatinIME.setSuggestedWords`: in an empty text box the toolbar shows instead of a guess such as "I'm".
- `DictionaryInfoUtils.kt` / `DictionaryFactory.kt`: emoji dictionaries bundled in assets count as
  available (no "emoji dictionary required" popup) and load only when emoji suggestions are on.
  Sources: `docs/dictionaries.md`.
- `keyboard/app/build.gradle.kts`: plugin versions come from our root build, and the module
  depends on `:learning` and `:words`, and its extra build types fall back to our modules' debug/release.
- `latin/learning/QuickSave.kt` (new, ours): decides when to show the "+ word" quick-save button,
  finds the spelling fix, saves words and counts uses. Rules live in `learning/QuickSaveRules.kt`,
  storage in `words/SavedWordStore.kt`.
- `LatinIME.java` `setSuggestedWords(...)`: asks `QuickSave` for the word to offer before showing suggestions.
- `suggestions/SuggestionStripView.kt`: the quick-save button (shown at the end of the bar), and
  saved words drawn with a soft yellow background among the normal suggestions.
- `res/layout/suggestions_strip.xml`: the quick-save button view, between the suggestions and the pinned keys.
- `res/values/learning-keyboard.xml` (new, ours): strings and sizes for the learning features.
- `DictionaryFacilitator.java` / `DictionaryFacilitatorImpl.kt`: `getMainDictionaryFrequency(word)` and `isInUserDictionary(word)`.
- `latin/learning/Replacement.kt` and `latin/learning/BrainHost.kt` (new, ours): offer a saved word (or a
  spelling fix that leads to one) anywhere in the message, first to last. The decision is made on the
  phone by the brain in `learning/brain/` (built-in word library plus a small language model, both in
  `learning/src/main/assets/brain/`), away from the UI thread.
- `LatinIME.java`: asks `Replacement` for an offer next to `QuickSave`; `replaceWithSavedWord(...)` and
  `refreshSavedWordOffer()` (new methods of `SuggestionStripView.Listener`); a key press hides the
  explanation line.
- `SuggestionStripView.kt`: the explanation line after a swap or a save.
- `AndroidManifest.xml`, `proguard-rules.pro`: the model runtime (ONNX Runtime) needs Android 7; older
  phones get the keyboard without suggestions from saved words.
- `suggestions/SuggestionStripView.kt`: shows the offer in the first suggestion slot, in the saved-word color;
  `SuggestionStripLayoutHelper.java`: `centerPositionInStrip()`.

## Taking an upstream update

```bash
git subtree pull --prefix=keyboard https://github.com/HeliBorg/HeliBoard main --squash
```
Then build, fix any conflicts in the `learning-keyboard:` spots, and run the app on a phone.

## Where to hook in (Phase 1)

| What we need | Where in HeliBoard (`keyboard/app/src/main/java/helium314/keyboard/latin/`) |
|---|---|
| Get the current sentence while typing | `inputlogic/InputLogic.java` (text before the cursor, word being composed) |
| Add our saved word to the suggestions | `suggestions/Suggest.kt`, `getSuggestedWords(...)` |
| Show the soft highlight in the bar | `suggestions/SuggestionStripView.kt`, `setSuggestions(...)` |
| Know the user tapped our word (count a use) | `LatinIME.java`, `pickSuggestionManually(...)` |
| The keyboard service itself | `LatinIME.java` (`InputMethodService`) |

## Not changed yet (decide when the app name is chosen)

- App id is still `helium314.keyboard` (debug: `helium314.keyboard.debug`), so our debug build
  replaces a HeliBoard debug build on the same phone, but installs next to the normal HeliBoard.
  Rebranding means changing the app id, the provider authorities in
  `keyboard/app/src/*/res/values/clip_provider.xml` and `gesture_data.xml`, the app name and
  the icon (the icon is CC BY-SA 4.0, so we will make our own).
- The companion app (`app/`) is still a separate APK. Plan: turn it into a library that the
  keyboard includes, so users install one app.

## Licensing

- The whole app is GPL-3.0 (see `LICENSE`). Before the app is published, the full source code
  must be public, for example by making this repository public.
- `keyboard/LICENSE-Apache-2.0` (from AOSP) and `keyboard/LICENSE-CC-BY-SA-4.0` (HeliBoard icon)
  stay in place. Keep HeliBoard's copyright notices.
- The cloud word helper (`cloud/`) is a separate program and can stay private.
- Swipe typing needs a closed-source library the user adds themselves; we must not ship it.
