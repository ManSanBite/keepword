# Bundled dictionaries

Files in `keyboard/app/src/main/assets/dicts/` that we added on top of HeliBoard's own.
All come from HeliBoard's dictionary repository, https://codeberg.org/Helium314/aosp-dictionaries
(fetched 2026-12-15).

| File | What | Source and license (from that repository's README) |
|---|---|---|
| `emoji_en.dict` | English emoji suggestions | Unicode CLDR annotations (Unicode License v3) and Signal emoji data (AGPL-3.0) |
| `emoji_ar.dict` | Arabic emoji suggestions | Unicode CLDR annotations (Unicode License v3) and Signal emoji data (AGPL-3.0) |
| `main_ar.dict` | Arabic word suggestions and corrections | AOSP Arabic dictionary (`wordlists/main_ar.source` in that repository) |

The app is GPL-3.0, which can be combined with AGPL-3.0 and Unicode-licensed data. Keep this
file when the dictionaries are updated, and update the date.
