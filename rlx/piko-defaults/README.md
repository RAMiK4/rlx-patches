# RLX default settings of Piko's Instagram and X

The settings RLX gives Piko's Instagram and X patches, exported from the apps: Instagram with Piko 3.13.0
(RLX 2.9.6), X with Piko 3.12.0 (RLX 2.6.6).

Applied by `RlxDefaults` of each app (`extensions/instagram/src/main/java/app/rlx/`,
`extensions/newx/src/main/java/app/rlx/`), called first in the `Application.onCreate` of the app (a hook in
Piko's settings patch of the app), with `app.rlx.extension.piko.RlxDefaultSettings`. They hold the settings of
the export that differ from Piko's defaults. Each is applied once, on the first start of a build that has it,
and only if the setting is not saved yet: what the user changed is kept. Raise `VERSION` there when the
defaults change. A default RLX gives up goes to `REPLACED`: a setting that still has it goes back to
Piko's default once (X: *Disable blur effects*, on until RLX 2.7.6; Instagram: *Loop story* and *Mark
stories as seen after interacting*, on until RLX 2.9.1). Because they are in the patches, they apply to every
app patched with RLX Patches, in Morphe Manager too.

- **Instagram** (Piko settings `piko_settings`): also Instagram's own dark theme
  (`dark_mode_toggle_setting` = 2 in its default preferences), the profile action bar without the Threads
  button, and no welcome dialog of Piko. Not taken from the export: the download folder (Android asks for it
  on the first download), the package name of the external downloader and *Hide suggested content* (off in
  the export, Piko's default on is kept). *Start videos with sound* is off, also in the file. After *Reset
  Piko settings*, the next start applies the RLX defaults again.
- **Instagram, recommended flags** (`piko_recommended_flags_v3`, `FLAG_DEFAULTS`): the flags changed in the
  export, only those in Piko's list for the Instagram version (`docs/mappings/recommended_flags.json`; Piko
  ignores other flags). A flag that is saved is kept, also as *Default*, which Piko saves when the list
  of flags is opened. `RlxDefaultsTest` fails when a sync renames or drops one of these flags.
- **X** (Morphe's `morphe_prefs`): not taken from the export: the download folders, the topic catalog (data
  of the account) and the side menu items named by resource ids (`RESOURCE_STRING_7F14…`), which change
  with the X version. *Settings → Backup and restore → Reset to RLX defaults* clears every X setting of
  Piko, applies the RLX defaults again and restarts the app.

- [`instagram.xml`](instagram.xml): Instagram, in the format of Piko's Instagram backup (the
  settings XML). Left out of the export: the state the app keeps for itself (`*_migrated`,
  `*_initialized`, `*_synchronized`, `first_time_piko`, `rlx_defaults_version`), the download time of the
  recommended flags and the flags on *Default*, the stories marked as seen (`marked_story_keys_v2`,
  account data), and the settings no patch reads any more (`glass_navigation_bar_*`).
- [`x.json`](x.json): X, in the format of Piko's X backup.

Notes:

- `newx.content.hidden_drawer_items` partly names drawer items by resource id
  (`RESOURCE_STRING_7F14…`); those ids can change with the X version.
- The download folders are the shared `Download/Instagram`, `Pictures/Twitter` and
  `Download/Twitter` folders; Android asks for access to a folder the first time it is used.
