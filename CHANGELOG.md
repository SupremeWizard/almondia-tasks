# Changelog

All notable changes to HAdo will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.13.1] - 2026-12-29

### Fixed
- Checklists (Packing, Yard looks), checklist templates and the Mealie grocery list never show as tasks: not in the agenda or By list layouts, not in a new widget's lists, not in the list pickers for widgets, notifications and shared lists, and not in overdue notifications. They are found by their Home Assistant label (`checklist`, `checklist_template`) and the Mealie integration, read with the widget refresh and kept when a read fails. Before the labels are first read, and for a user who is not a Home Assistant admin, Mealie lists (`todo.mealie_*`) are still kept out

## [1.13.0] - 2026-12-28

### Added
- The Money widget says which account each check was written from, once Money sends it (0.47.0 and later). The day it clears or was written moves under the amount
- The app can also be built as an app bundle for a private Google Play test. Nothing changes in the app itself

## [1.12.0] - 2026-12-27

### Added
- The counters on top of the ToDo widget are filters: a tap on overdue, today or open shows only those items, and a second tap shows everything again. The one that is on is filled with a strong color
- A category button beside them opens the widget's lists to tick, any number at once; the counters then count only those categories
- A clear button, shown while anything is filtered, takes all filters off
- Filters belong to one widget and stay on through refreshes. On a narrow widget the counters show less, down to icon and number, so the whole row fits

### Changed
- A tap on the row of counters no longer opens the app; the title above it still does

## [1.11.0] - 2026-12-27

### Added
- Light, Dark or System is back where the look of a widget is set: the first row of the Look page on all three widgets. It stays one choice for the app and all its widgets, and is still under Appearance in the app's settings

### Changed
- The three widgets' settings have the same pages in the same order: Content, Look, Actions, Connection (People has no actions). ToDo's Lists and Filters are now Content, its server and refresh interval are under Connection; Money's Views and Home are now Content, its check buttons are under Actions
- Every Look page starts with the same three rows: theme, text size, background
- The ToDo widget's settings save as they change, as People's and Money's do. The Save and Cancel buttons are gone
- People and Money settings open on Content too, or on Connection when the widget has nothing to show yet or its token is refused

### Fixed
- A setting changed while the ToDo widget was reading its lists could be drawn over by the old one

## [1.10.2] - 2026-12-27

### Added
- "Leave alerts to Home Assistant", on by default, under Notifications: the app stays quiet about an item Home Assistant's own to-do reminders already alert this person about, so nothing comes twice. It goes by the reminder automations themselves: when they are off or not there, the app alerts as before

### Fixed
- Done or Remind later on one alert took every other alert away with it. Now only that one goes, and the header above the alerts keeps the right count

## [1.10.1] - 2026-12-26

### Fixed
- The app's list pages, the list a widget opens and the "Move to list" choice drew a clipboard for every list. They now show the icon the list has in Home Assistant, as the ToDo widget does. An icon picked in the app still wins on that phone

## [1.10.0] - 2026-12-26

### Added
- "Only my items", on by default: the app's list pages show the items a person added or that are for them, and say how many they leave out; the counts above a list leave them out too. Reminders for late items follow the same rule
- "Shared lists": lists whose items are everyone's. Deliveries is shared from the start; the choice also applies to a ToDo widget set to Me. Both settings are under Lists and items, and the settings search finds them

### Changed
- A tap on the People or Money widget opens the page in a window of this app, drawn by the phone's browser with its own sign-in, and Back returns to the home screen. Before, it opened the browser or the installed web app

### Fixed
- The app remembered who was signed in for good. After someone else signed in on the same phone, "Me" could still mean the person before. Every sign-in and sign-out now forgets it, it is asked again once a day, and it is no longer part of a phone backup

### Notes
- An item with no Created line counts as the first owner's, as in the Tasks & Reminders card. A list that can't hold notes has no place for a name, so its page in the app shows everything
- When the app can't match the signed-in Home Assistant user to a person, everything shows as before
- This is what the phone shows. Home Assistant itself still gives every signed-in person all lists

## [1.9.0] - 2026-12-26

### Changed
- The ToDo widget has the look of the People and Money widgets: the same backdrop and colors, each group (Overdue, Today, a list) on a card with an icon beside its heading, and each list's icon on a tile in the list's own color
- The header says when the lists were last read ("Updated Dec 26, 7:05 PM"), or "Can't update, from ..." when the last read failed and the lists shown are older. It appears after the first refresh on this version
- The counters (overdue, today, open) are on a row of their own, as pills with icons
- A due date is drawn without the picture calendar: a red pill when the item is late, a pill for a time of day, plain words for a day. An item under Today or Tomorrow no longer repeats that day on its row. In the by-list layout a list's heading says how many of its items are open
- Late items are marked by the red pill and the red Overdue heading; their rows no longer have a red wash

### Notes
- Every ToDo widget setting works as before: row order, compact mode, font size, both layouts, the hidden title, background opacity (now applied to the backdrop; the cards stay solid)

## [1.8.1] - 2026-12-26

### Added
- People widget settings, on two new pages. Content: which lines each person gets (what to ask, what you owe, mail they wait on, what to know, the private notes count), how many people, and how many lines per person; what is cut is counted on the widget ("3 more people in People"). Look: text size and background opacity
- Money widget settings, on two new pages and a fuller Look page. Views: which tabs the widget has, their order (drag, or the arrows), and the first tab. Home: its sections (Transfers to make, On the way, Checks, Coming up), how far ahead Coming up looks, and the two check buttons. Look: text size, background opacity, hide amounts
- All of these are found by the settings search and saved the moment they are changed. They are shared by every People or Money widget on the home screen

### Notes
- These settings only leave things out or reorder them on this phone. A tab that Money keeps from a person is not offered, and no setting brings it back

## [1.8.0] - 2026-12-26

### Changed
- Settings are no longer one long list. The app's settings open on a home with a search box, the three widgets (ToDo, People, Money) and the app's own sections (Appearance, Lists and items, Notifications, Servers and account, About); each section is a short page of its own
- The ToDo widget's settings are split into four pages with chips on top: Lists, Look, Filters, Actions. Every setting is still there. The People and Money widgets' settings use the same layout; Money has Connection and Look
- The widgets show their own logos in place of the plain crest: the crest on midnight with a check (ToDo), people (People) or dollar (Money) badge. The same logos stand for the widgets in the settings

### Added
- Search in the settings: by a setting's name, its description, or other words for it ("text size" finds Font Size). A result shows where the setting lives, and a tap opens that page with the setting marked for a moment. The settings home searches everything; a widget's own screen searches that widget
- The ToDo widget's settings can be opened from the app's settings; with several ToDo widgets on the home screen it asks which one

## [1.7.1] - 2026-12-26

### Added
- Money widget: Money can keep views from a person. When its answer names parts in a new list, `hidden`, the widget has no tabs for them, keeps nothing of them, and never opens on one, also when that tab was picked before. With a single view left there is no tab row at all. For a household member who should see Home and Cards but not Net worth and Portfolio. The list is described in docs/WIDGET-FEEDS.md; without it nothing changes

## [1.7.0] - 2026-12-26

### Changed
- People and Money widgets: a new look after the web apps. Rows sit in cards on a quiet background, each row starts with a small colored tile holding a line icon (a bank for a mortgage, a bolt for power, a cart for groceries, a card in its own color for each credit card), and headings and tabs carry icons. A name the widget has no picture for gets its first letter in a color of its own. The pictures are picked from the words of a name, since the feeds carry no categories
- Money widget, Home view, redesigned: the checking account in one card with a badge that says "Covered 45 days" or "Transfer needed", the lowest point beside the balance and marked with a dot on the graph; buttons for "Add a check", "Check photo" and how many things Money wants looked at; then checks not cashed, and what is coming up grouped by day with the balance after each payment
- Money widget, Cards view: a badge with the next due day, or "Past due"
- People widget: each person with their initial in a color of their own, the time as a badge, and an icon for what to ask, what you owe, mail to answer, what to know and private notes
- Money's tabs show the icon beside the word on a widget at least 372 dp wide and above it on a narrower one, so four tabs always fit
- ToDo widget: the refresh button uses the same line icon

### Added
- Money widget: "Check photo" opens Money on its step for a picture of a check, where Money fills the form from it. The app itself never sees the picture

## [1.6.4] - 2026-12-26

### Added
- Money widget, Home view: checks written and not cashed yet, with how many are out and their total, each check's payee, amount and the day it should clear, and "+ Add a check", which opens Money on its form for a new check. Shown once Money sends checks. The feed's new part is described in docs/WIDGET-FEEDS.md

### Changed
- The version is now a plain 1.6.4, and its release tag v1.6.4, without the "-almond5.1" ending. Obtainium could not compare the old form with the version Android reports, so it showed the version it believed it had installed (a "pseudo-version") even when the install had not gone through

## [1.6.3-almond5.1] - 2026-12-25

### Fixed
- Money widget, Cards view: a payment to a card is written as the amount paid in a quiet color, as Money sends it with a minus; 1.6.2 would have shown it as a negative amount in green

## [1.6.2-almond5.1] - 2026-12-25

### Added
- The refresh button of the ToDo, People and Money widgets turns into a spinning circle while the widget reads, and comes back when the read is over, also when it failed. A read the system never ran stops showing after 45 seconds
- Money widget: a Cards view beside Home, Net worth and Portfolio, with what is owed on the credit cards, this month's spending against last month to the same day, each card's balance, statement and due day, and the latest charges. Until Money sends it, the tab says that Money has no Cards view yet. The feed's new part is described in docs/WIDGET-FEEDS.md

## [1.6.1-almond5.1] - 2026-12-24

### Added
- Money widget: a Home view beside Net worth and Portfolio, with the checking balance, whether it is covered for the days ahead or needs a transfer, the lowest point, transfers to make and on the way, and what is coming up with the balance after each payment. It is the first view once Money sends it; until then the tab says that Money has no Home view yet. The feed's new part is described in docs/WIDGET-FEEDS.md

### Fixed
- A feed that answers "too many tries" is shown as not reachable for now, instead of "no widget feed at this address"

## [1.6.0-almond5.1] - 2026-12-24

### Changed
- The app is now Almond5, and its widget is ToDo. Same package and signing key, so it updates in place and keeps the sign-in, the widgets and their settings

### Added
- People widget: today's people in the order you meet them, each with what to know and what to ask, owe or answer. Tapping one opens that person in People
- Money widget with two views, Net worth (net, trend, assets, debts, breakdown) and Portfolio (value, today's change, total gain, positions). The eye hides the amounts
- Settings for both: address and a read-only widget token, kept encrypted on the phone. The feed each app has to provide is described in docs/WIDGET-FEEDS.md
- Saved sign-ins and widget tokens are left out of Android's backup and phone-to-phone copy

## [1.5.3-almond5.1] - 2026-12-23

### Fixed
- The widget showed "Can't show content" when its lists held about a hundred items or more. Android sends every row of a widget in one message of limited size, and each row carried a full copy of its item and of the list choices for every tappable part; 1.5.2 made three parts of a row tappable, so the message grew past the limit

### Changed
- A row carries only the item's id; the item is looked up when it is tapped
- With "checkbox only", the whole row opens the item and the checkbox completes it, instead of separate tap targets on the title, the High label and the due date
- The widget draws as many items as fit in one update (about 40 with "checkbox only", about 55 without, fewer with notes shown). The Agenda keeps what is due soonest plus a share of undated items; By list gives every list a fair share. A group that was cut ends with "+N more in the app", which opens the app. The counters in the header still count everything
- A safety net measures each update before it is sent and redraws with fewer rows if it is still too large

## [1.5.2-almond5.1] - 2026-12-23

### Changed
- Widget rows start with the checkbox, then the list's icon, then the High label, then the title; the due date stays on the right
- The High label moved from the line under the title into the row itself, right after the list's icon

### Added
- Widget setting Row elements: put the checkbox, category icon, High label, title and due date in any order, with arrows or by dragging. A sample row shows the result, and Reset order brings back the default

### Removed
- The gray category dot under each title in the Agenda layout

## [1.5.1-almond5.1] - 2026-12-16

### Added
- Widget header counters: overdue (only when something is late), due today, and open, following the widget's own filters. With the title hidden they sit on the left of the top bar; with the title shown, under it. Tapping them opens the app

## [1.5.0-almond5.1] - 2026-12-16

### Changed
- App renamed Almond5 Todo, with the Shaked Crest as its icon, widget logo and themed (monochrome) icon. Same package, so it updates in place
- Widget restyled in Material You: system corner radius, theme colors, medium-weight title, cleaner rows and round checkboxes
- Every widget row shows its list's icon
- Add is a fixed "+" in the widget header instead of the last row of the list
- Tapping an item, or "+", opens a structured editor (title, list, type, priority, due date and time, assignee, repeat, notes, other details) instead of the raw text. Home Assistant can still be chosen per widget in Open items in
- App settings and widget settings restyled to modern Android settings: collapsing title, grouped cards, switches and choice dialogs

### Added
- Theme setting: Dark, Light or Follow system setting, for the app and the widget
- Widget setting Show description (off by default) shows an item's notes under its title

### Removed
- Links to the upstream author's site, privacy page and donations in Settings and on the home screen

## [1.4.1-almondia.1] - 2026-12-08

### Added
- Agenda layout: one merged list across all to-do lists, grouped Overdue, Today, Tomorrow, This week, Later, No date, sorted by due, priority and age
- Tasks & Reminders fields on every row: priority, type (reminder, alarm, repeat), assignee initials and category color
- Widget filters: assigned to anyone, me (same rule as the card's Mine view) or a person; task types; Deliveries and Shopping hidden by default
- Tapping an item opens it in Home Assistant's Tasks & Reminders page (Companion app); the title opens the page
- Completing an item uses `almondia_policy.task_action` when available, so repeating items roll forward
- Quick add writes the Tasks & Reminders header (Priority, Added, Assigned, Type); editing keeps existing headers

### Changed
- App renamed Almondia Tasks (`com.almond5.tasks`), installs alongside HAdo
- Overdue notifications are off by default (Home Assistant already sends them)
- Releases are signed APKs on GitHub for Obtainium; Google Play publishing removed

## [1.4.1] - 2026-11-20

### Fixed
- The widget updates right away again: changes made in the app now show on the widget, and ticking an item on the widget redraws it even when the system holds back background work (reported on HyperOS)
- Hiding or showing a list in Settings no longer switches the home screen to the neighbouring list

### Added
- Hide lists you don't need on this phone: Settings > List Icons > Hide. Hidden lists are kept per server and drop out of the home screen tabs; a `hado://list/<entity_id>` link still opens them (thanks @chelming)
- Reorder lists with the drag handle in Settings > List Icons; the order is shared with the home screen tabs (thanks @chelming)
- Home Assistant blueprint that notifies you when you arrive at a zone with open items on a matching list; tapping the notification opens the list in HAdo. Import it from the README (thanks @chelming)

## [1.4.0] - 2026-10-16

### Added
- Quick add from the widget: tap + next to a list name to add items in a small card above the keyboard, without opening the app
- The quick add card stays open for the next item and offers Today, Tomorrow or a date when the list supports due dates
- Add items by voice: tap the mic in the quick add card; the recognized text is filled in for you to check
- Optional mic button on the widget: Widget settings > Voice button
- Hide the list name on a widget that shows only one list: Widget settings > Hide list name
- Deep link `hado://list/<entity_id>` (e.g. `hado://list/todo.shopping`) opens HAdo on that list, handy for Home Assistant notification buttons (thanks @chelming)

### Changed
- Tapping a list name on the widget still opens the full list; the new + opens quick add

## [1.3.0] - 2026-10-08

### Added
- Sign in to several Home Assistant servers, for example home and a holiday flat: Settings > Servers > Add server
- Each widget shows the lists of one server; pick the server in the widget settings
- Give each widget its own title instead of "HAdo"
- Switch servers from the top bar of the app when more than one server is signed in
- Rename a server, or sign out of one server and keep the others
- A widget whose server was signed out says so and points to the widget settings

### Changed
- Overdue reminders check all signed-in servers; the reminder list selection is stored per server

### Fixed
- The app keeps the Home Assistant refresh token after a token refresh, so the sign-in no longer runs out

## [1.2.0] - 2026-09-15

### Fixed
- Due times follow the Android 24-hour setting, so they show AM/PM when 24-hour format is off

### Added
- Move an item to another list: long-press an item, tap "Move to list" and pick the target list
- Moving keeps the title, description, due date and done status when the target list supports them
- Before you move, the list picker warns when a target list would drop the description, the time, the due date or the done status
- If Home Assistant cannot remove the item from the old list, the item stays in both lists and nothing is lost

## [1.1.7] - 2026-08-28

### Added
- The widget refresh interval is now a slider from 1 to 60 minutes, instead of five fixed choices
- Below 5 minutes the slider warns that refreshing that often drains the battery and that Android may still delay refreshes while the screen is off

### Changed
- Widgets previously set to 1, 2 or 4 hours now refresh every 60 minutes, the new maximum

### Fixed
- Overdue reminders no longer fail when notification permission has been denied

## [1.1.6] - 2026-08-23

### Changed
- Updated the app to target Android 16 (API 36) to meet Google Play's target API level requirement
- Upgraded the build toolchain to Android Gradle Plugin 8.9.3 and Gradle 8.11.1

## [1.1.5] - 2026-08-21

### Fixed
- Dragging items to reorder them no longer jumps or lands in the wrong place, including lists with wrapped titles or due dates
- Adding an item from the widget's list view no longer scrolls the input field out of sight, so you can keep typing the next one
- Failed changes are no longer silent: if Home Assistant cannot be reached, adding, completing, or deleting an item is undone and an error message appears
- Settings and item updates always reach the widget they belong to when more than one widget is placed

### Changed
- "Checkbox only" now says which surface it applies to, since the app and each widget have their own setting

## [1.1.4] - 2026-06-22

### Added
- New item position: choose whether added items land at the top or bottom of a list, matching the Home Assistant web UI
- Checkbox-only mode in the app: only the checkbox marks an item done, while tapping a row opens its details
- Auto-hide completed items: keep the completed section collapsed when you open a list
- Widget item details now open as a popup over your home screen instead of opening the app, with in-place editing of title, description, and due date
- Completed translations for the new settings across every supported language

### Changed
- Adding an item to the top of a list no longer issues a redundant reorder request when Home Assistant already placed it first

## [1.1.3] - 2026-05-15

### Added
- Drag-to-reorder lists in the main app: long-press any list chip to pick it up and drag left or right to change the order; order is persisted across sessions
- Drag-to-reorder lists in widget settings: long-press the drag handle (⠿) on any list row to pick it up and drag to a new position; widget renders lists in the saved order

## [1.1.2] - 2026-05-08

### Added
- Optional due and overdue item notifications with per-list filtering, configurable lead time, repeat cadence, and quick actions for Later and Done
- In-app language picker with Android per-app locale support for all supported HAdo languages
- Completed translation coverage for the latest notification, language, and MDI icon strings across every supported locale

### Changed
- Home overview header now uses a tighter compact layout with clearer done and overdue status pills
- The add-item editor no longer applies top-bar padding when launched without the top app bar, keeping full-screen widget launches properly aligned

### Fixed
- Logging out now cancels scheduled reminder work, and signing in or switching to Local Mode reschedules it cleanly
- Notification list filters now self-heal when available to-do lists change, preventing stale saved selections from breaking reminder settings

## [1.1.1] - 2026-05-01

### Fixed
- Due date off-by-one error: The date picker now correctly handles UTC/Local time conversions so selected dates no longer shift by a day in certain timezones
- Login "www. error" toast: Replaced raw network exception messages (like "www.host: Unable to resolve host") with user-friendly descriptions and added URL validation to catch malformed addresses early


## [1.1.0] - 2026-04-24

### Added
- New list icon picker with direct typed `mdi:*` search, live preview, inline suggestions, and native MDI defaults; compatible emoji and MDI choices can sync upstream while custom images remain local-only
- Pull-to-refresh on every list editor: swipe down to force a fresh fetch from Home Assistant (or local store in local mode)
- Scroll animation fix: items no longer appear to reorder or shuffle when scrolling fast through a list — enter animations now only play for truly new items

### Changed
- The inline add row now stays above active items, and newly added items are inserted at the top in both the app editor and widget editor
- Newly added Home Assistant items are now moved to the top immediately after creation, so the refreshed persisted order matches the optimistic UI order
- Rapid check/uncheck taps on the same item are now debounced (350 ms) and coalesced — only the settled state is sent to Home Assistant, eliminating out-of-order API races
- Toggling an item now reverts its optimistic state if the Home Assistant API call fails, instead of leaving the item in a wrong state
- The widget editor now shows the list icon and list name directly in the top app bar, freeing more vertical space for items and the add row
- List icons now use a shared fixed-size preview across the editor, home overview, app settings, and widget settings so emoji and custom image icons stay visually aligned

### Fixed
- Expired or revoked Home Assistant sessions now clear saved auth state and return cleanly to the login screen instead of bouncing between screens in a 401 loop
- Tapping a list chip in the home editor now moves the horizontal pager to that list again; chip taps and swipes stay in sync
- Newly added items now animate existing rows downward instead of snapping when the optimistic temporary row is replaced by the confirmed item
- The Local Mode button on the login screen now uses a readable high-contrast style instead of a barely visible outline treatment
- Custom list images are now center-cropped before being stored and render as proper circular icons instead of malformed stretched thumbnails
- Non-admin Home Assistant accounts now fall back cleanly to local-only custom icons and show a note instead of attempting admin-only entity icon updates
- Reopening the list icon picker now shows the active MDI or emoji selection again, inline icon suggestions no longer dismiss the keyboard, and restoring the default icon now returns to the native `mdi:clipboard-list` list icon

### Security
- Updated Glance widget library from 1.1.0 to 1.1.1 to address CVE-2024-7254 (protobuf vulnerability in transitive dependencies `glance-appwidget-proto` and `glance-appwidget-external-protobuf`)

## [1.0.5] - 2026-04-23

### Added
- The currently open list now refreshes in the background about every 5 seconds while the home screen is visible, so changes from other users show up much faster
- New opt-in widget setting “Focus add field on open”: tapping a list title on the widget can now automatically focus the new-item input and open the keyboard
- Main app header now includes a purple heart support action that opens an optional external support dialog for Buy Me a Coffee and PayPal
- Widget settings now end with a `"💜 Support"` section that links to the same optional external support pages

### Changed
- Home list loading now uses a per-list cache and deduplicated item requests instead of letting each embedded page fetch on its own

### Fixed
- Swiping between lists no longer triggers duplicate `todo.get_items` bursts that could hit Home Assistant 429 rate limits
- Short `Retry-After` rate-limit responses are now retried once while the existing cached list stays visible
- Swiping between home lists now auto-scrolls the selected list chip into view so the active list stays visible

## [1.0.4] - 2026-04-22

### Added
- Widget settings now include a global switch to show or hide list title icons

### Changed
- Widget settings redraw immediately from cached widget state while a background refresh still updates live Home Assistant data

### Fixed
- Widget loading placeholder now uses a centered, rounded card style instead of a bright white overlay
- Widget list headers now fall back to the default list icon when custom icon data is missing or stale

## [1.0.3] - 2026-04-21

### Added
- Inline home list editing with drag-to-reorder, long-press item details, shared editor behavior, and horizontal swiping between lists
- Home overview now shows resolved list icons, and the editor reclaims vertical space while typing by hiding the overview strip
- Per-widget item height control and a dedicated widget loading placeholder during startup
- Extended translations for the new app and widget UI copy across all supported locales

### Changed
- Refreshed the app UI across login, home, settings, and Material 3 theme tokens, shapes, and spacing
- Widget refresh interval is now configured per widget instance instead of globally, and widget schedules are created and cancelled per widget
- Widget title area now opens the app directly while the refresh action stays refresh-only

### Fixed
- While adding items inline, the active field stays visible after Enter and a second Back after closing the keyboard restores the full layout instead of exiting the app
- Widget toggles are now optimistic across widget instances, show a pending state while syncing, and revert cleanly if Home Assistant update fails
- Build support and warning cleanup for `compileSdk 35`, including AGP 8.7.3, Gradle 8.9, deprecated UI API cleanup, and preserved debug symbols for `libdatastore_shared_counter.so`

## [1.0.2] - 2026-04-15

### Changed
- Widget settings: back gesture/button now saves changes instead of discarding them

### Added
- Full i18n support for 10 languages: English, German, Spanish, French, Portuguese (Brazil), Dutch, Russian, Japanese, Korean, Chinese (Simplified)

## [1.0.1] - 2026-04-13

### Fixed
- Release build: added ProGuard keep rules for widget data classes (`WidgetListData`, `WidgetSettings`, `RefreshTokenResponse`) that R8 was obfuscating, breaking Gson serialization
- Release build: extracted local `SimpleState` classes to shared model package covered by existing keep rules, fixing HA API state parsing
- Release build: added `@SerializedName` field preservation rule for R8 full mode (default in AGP 8.5+)
- Release build: added `android:usesCleartextTraffic="true"` to allow HTTP connections to local Home Assistant instances
- Added ProGuard keep rules for LocalTodoStore inner classes and Gson TypeToken

## [1.0.0] - 2026-04-09

### Added
- Material3 home screen with multi-list management
- Glance 1.1.0 home screen widget with multi-list support
- OAuth2 authentication with Home Assistant
- Long-Lived Access Token authentication fallback
- To-do item creation, editing, completion, and deletion
- Drag-to-reorder items (via WebSocket)
- Item descriptions with Markdown support (Markwon)
- Due date and due time support with date/time pickers
- Overdue item highlighting
- Dynamic relative due dates (Today, Tomorrow, In 3d, etc.)
- Full-screen list editor (Google Keep-inspired design)
- Item detail dialog (long-press) with description and due date
- Customizable widget appearance (font size, background opacity, compact mode)
- Per-list icon customization (emoji, image, or disabled)
- Show/hide widget title setting
- Checkbox-only interaction mode for widget
- Show/hide completed items in widget
- Configurable refresh interval (15m / 30m / 1h / 2h / 4h)
- Proactive OAuth token refresh (prevents 401 errors)
- Dark and light theme support (follows system)
- Adaptive launcher icon with monochrome support
