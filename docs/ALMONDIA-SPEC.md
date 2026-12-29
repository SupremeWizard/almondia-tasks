# Almondia Tasks: Android widget for Tasks & Reminders (fork of HAdo)

Status: v1 implemented Dec 8 2026 (branch almondia). Decisions made during build are listed at the end. Designer/reviewer: Opus. Implementer: Sonnet.

## Goal
A home-screen widget on Amit's Galaxy Z Fold 8 that shows his Home Assistant Tasks & Reminders (all Local To-do
lists) the way the Tasks & Reminders card does: one merged agenda, sorted by urgency, with priority, type, assignee
and category color, and checkboxes that complete items through the same logic as the card.

## Base
- Upstream: https://github.com/IT-BAER/hado (Apache-2.0, Kotlin, Jetpack Glance widget, Hilt, Retrofit, HA OAuth
  login, multi-server, multi-list widget, overdue notifications, quick add, voice add). minSdk 33, targetSdk 36.
- Fork: public GitHub fork in Amit's account, renamed **Almondia Tasks**. Public is fine: the app holds no secrets
  (HA sign-in happens at runtime) and Obtainium updates work without a token. Keep LICENSE, add NOTICE crediting
  HAdo, keep upstream as a remote so upstream fixes can be merged.
- `applicationId` `com.almond5.tasks` (installs alongside upstream HAdo, never clashes with its Play signature).
  App name "Almondia Tasks". Kotlin package stays `com.baer.hado` to keep upstream merges cheap.

## Data contract (read from HA, never changed by this app)
- Every Local To-do list is a category. Default agenda excludes `todo.deliveries` and `todo.shopping`.
- Description = header lines `Key: value` (no blank line inside), one blank line, then notes. Keys used:
  `Priority` (High|Medium|Low, default Medium), `Added` (YYYY-MM-DD), `Assigned` (`person.<id>` or `claude`),
  `Created` (`person.<id>` or `claude`; missing = legacy creator person.amit), `For` (`person.<id>`),
  `Type` (Task|Reminder|Alarm; missing = Task, except an item with a due time and no Type = Reminder),
  `Repeat`, `Ring`, `Color` (#hex), `Icon` (mdi:name), `Image` (url), `Song`, `Snoozed`, `Session` (url).
  Unknown keys are kept verbatim. A description whose first line is not `Key: value` has no header: it is all notes.
- Category colors: `input_text.reminders_category_colors`, JSON keyed by object id without `todo.`.
- Item deep link: `/personal-reminders/reminders#edit=<entity_id>:<uid>` (card opens that item's edit panel).
- Completing: call `almondia_policy.task_action` {entity_id, uid, action: done}. It rolls repeating items forward
  instead of completing them and logs the action. Fall back to `todo.update_item status=completed` only if the
  service does not exist (upstream HA users). Un-checking a completed item uses `todo.update_item needs_action`.

## Features
F1. **Meta parser** (`AlmondiaMeta.parse(description)` -> headers map in order + notes; `compose(headers, notes)`
    rebuilds byte-identical text when unchanged). Pure Kotlin, fully unit tested.
F2. **Item row**: five elements in a per-widget order (widget settings > Row elements; default: checkbox, list
    icon, red "High" label for high priority, title, trailing due text). Subtitle = first line of notes (never a
    header line). Line under the title (only when there is something to show): type icon (bell for Reminder, alarm
    clock for Alarm, repeat icon when Repeat), dimmed "Low" for low priority, assignee initials chip when Assigned
    is not the widget's own person (e.g. "OJ" for person.ophir, "C" for claude). No category dot (removed in
    1.5.2). Item `Color` header tints the checkbox when set.
F3. **Agenda layout** (new per-widget setting `layout = BY_LIST | AGENDA`, default AGENDA for new widgets):
    one flat list of open items from the selected lists, grouped under Overdue, Today, Tomorrow, This week, Later,
    No date. Sort within: due ascending (date-only items sort as end of that day), then Priority High > Medium >
    Low, then Added ascending, then title. Completed items hidden in agenda. BY_LIST keeps upstream behavior plus F2.
F4. **Filters** (per widget): Assigned = Anyone | Me | a specific `person.*` (person list read from `/api/states`
    domain person); "Me" = the person entity whose `user_id` matches the signed-in HA user. The Me filter uses the
    card's "Mine" rule: created by me (missing Created = person.amit), assigned to me, or For me. New widgets
    default to Me; a specific person is strict (Assigned only). Types = any of
    Task/Reminder/Alarm (default all). Lists = upstream list picker (default all except Deliveries and Shopping). Task lists only: checklists (label `checklist`), templates (label `checklist_template`) and Mealie to-do lists are never offered, selected or shown as tasks, even by an older selection or the empty "all" selection; see `almondia/ListKinds.kt`.
F5. **Tap targets**: title bar opens Tasks & Reminders; item tap opens that item's edit panel in the HA Companion app
    via `homeassistant://navigate/personal-reminders/reminders#edit=<entity>:<uid>`; if the Companion app is not
    installed, open the item in the in-app editor. Setting "Open items in: Tasks & Reminders | Almondia Tasks".
    Widget mode is checkbox-only by default (row tap opens, checkbox completes).
F6. **Writes keep the header**: the in-app editor and item detail show parsed fields and edit notes only;
    recombine with F1 so headers survive. Quick add (widget + and voice) writes a header:
    `Priority: Medium`, `Added: <today>`, `Created: <my person>`, `Assigned: <my person>`, `Type: Task`, in the
    card's header order (defaults editable in settings).
F7. **Notifications**: upstream overdue notifications default OFF (HA already sends actionable ones).
F8. **Refresh**: keep upstream WorkManager refresh (default 15 min) + manual refresh + refresh after any write.
F9. **Branding**: name, launcher label, widget title "Tasks", About screen credits HAdo and links upstream.

## Build and delivery
- `ci.yml` (push, PR): assembleDebug, testDebugUnitTest, lintDebug; uploads the debug APK as an artifact;
  emulator smoke test (reactivecircus/android-emulator-runner, API 34): install, launch MainActivity, no crash,
  widget provider registered (`dumpsys appwidget`).
- `release.yml` (tag `v*`): signed release APK attached to a GitHub Release with CHANGELOG notes. Google Play
  steps removed. Signing key created for this fork; stored as repo secrets; a backup copy must go to Amit's
  password manager (losing it means reinstalling to update).
- Phone: install Obtainium once, add the repo URL, install. Updates appear in Obtainium.

## Acceptance tests
Unit (CI, must pass):
1. Parser round-trip on all 33 live open items (fixtures exported from HA, notes text redacted to lorem): compose(parse(x)) == x.
2. Parser: no-header description -> all notes; header without notes; unknown keys preserved in order; CRLF input.
3. Type inference: missing Type + due time -> Reminder; missing Type + date only -> Task.
4. Agenda sort and grouping on a fixed clock (America/Los_Angeles), incl. date-only vs datetime same day,
   overdue, undated, priority ties, Added ties.
5. Filters: Me / person / types / list exclusions.
6. Quick-add header for today's date; deep link builder escapes uid.
7. Completion path: uses task_action when service exists, falls back otherwise (mock API).
CI: 8. ci.yml green; emulator smoke test green; release APK signed (apksigner verify).
Live (Claude, against real HA, before hand-off): 9. Debug build's API calls replayed from JVM test harness against
HA: lists, items, colors, persons read correctly; create a test item via quick-add code path, verify header in HA,
complete via task_action, verify, delete. Leaves no residue.
On phone (Amit, ~5 min, last step): 10. Widget on cover screen and inner screen renders agenda, colors, chips;
checkbox completes an item (and it disappears from the card); tapping an item opens its edit panel in Companion;
title opens Tasks & Reminders; works on cellular (external URL).

## Out of scope (v1)
Snooze from the widget (Glance has no long-press; possible later as a row action button), alarms ringing, editing
Ring/Repeat in-app, iOS.

## Decisions made during the build (Dec 8 2026)
- "This week" = today+2 to today+6 (rolling); "Later" starts at today+7. A datetime due earlier today is Overdue.
- The agenda's + adds to the first selected list (an agenda has no single list).
- Saved widgets from before this version keep upstream behavior (By list, Anyone, open in app); new widgets get
  Agenda, Me, open in Tasks & Reminders, checkbox-only.
- Deep links launch with Glance actionStartActivity decided at compose time (Android 14+ background launch limits).
- Release signing: keystore committed encrypted at signing/release.jks.enc (AES-256-CBC, PBKDF2 200k); the single
  repo secret RELEASE_KEYSTORE_PASSPHRASE decrypts it and is the store and key password. Back it up in Vaultwarden.
- Contract test 9 (Dec 8 2026 02:29): an item written exactly as quick add writes it, completed through
  almondia_policy.task_action, read back with headers intact, then removed. Card `#edit=` deep link confirmed in
  reminders-table-card-v6.js (decodeURIComponent of `<entity>:<uid>`). All 5 persons have a user_id.
