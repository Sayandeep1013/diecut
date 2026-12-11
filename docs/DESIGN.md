# Diecut: the design

Diecut puts one thing on your home screen, cut out of paper: a photo, a clock, a
countdown, a note or your favourite apps. The app exists to get that thing onto
the home screen quickly and make it look right. Everything here serves that.

This replaces the "studio" design (cards with free-form pieces). Testing it showed
that free arranging made too many combinations that clashed, and that its
prompts led nowhere. Free arranging may come back later as one "Arrange" mode.

## Rules

1. **One thing per widget.** A widget is one [Kind]: photo, clock, countdown,
   note or apps. Small companions are options of that kind (a clock's date, a
   polaroid's caption), never separate pieces.
2. **Choose, don't build.** You start from a finished design (a starter), and
   looks are shapes chosen for each kind, each one designed and tested with
   that kind. Nothing is dragged, resized, turned or cut by hand.
3. **Every prompt is a button.** "Add a photo" on a widget or in the preview
   opens the photo picker; "Add apps" opens the app list; "Write a note" opens
   the keyboard. Nothing says "tap" and then does something else.
4. **Never empty.** Home's designs show sample photos, words and dates where
   yours will go. A new widget opens straight into the one thing it needs (the
   photo picker, the app list, the keyboard, the dates book).
5. **Three steps.** Pick a design → make it yours → add to home screen.
6. **Big choices first.** What changes what a widget *is* (hands or numbers)
   is a separate design on Home. The editor shows the 4 best looks and 7
   colours, with the rest one tap away under "More".
7. **Options only where they mean something.** An option that does nothing in
   the current state is hidden, not shown disabled (no font for hands, no
   "change photo" for one photo, no caption off a polaroid).
8. **Plain words.** No "piece", "card", "fill", "role", "ink". Sentence case.

## Screens

### Home (MainActivity)

- Title "Your people, your home screen, cut from paper." and the starters
  (`Starters.kt`) in two rows, one per audience: "For the people you love"
  (photo stamp, polaroid, photo stack, collage, birthday ticket, arch) and "For a home screen that
  looks good" (clock face, digital clock, ticket dock, note). A design is only
  offered at a size the launcher will really give it (a pinned widget lands at
  its picker entry's size), so the film strip is a look, not a starter. Each
  tile is the real renderer's widget over the wallpaper's colours, with
  sample content, exactly as it will be made.
- "On your home screen": the widgets already placed, as small renders. Tap one
  to edit it. Empty: "Nothing yet. Pick something above."
- "Birthdays and special days": opens the dates book (the countdown's source).
- A gear (top right) opens Settings: the reminder (on or off, and its time), help (adding,
  changing and removing widgets, stacks and slideshows, collages, a widget that
  stopped changing, with steps per phone maker), "Report a problem" (GitHub
  issues), "Share Diecut", updates ("Tell me about new versions", "Check for
  updates"), privacy, the font's licence and the version.

**Updates** (`Updates.kt`, `UpdateUi.kt`). Diecut isn't in a store yet, so it
asks GitHub for the latest release itself, at most every six hours, when Home
opens. A newer one is offered in a dialog: Install, Later (three days), "Skip
this version", "What's new". Install downloads the APK with a progress bar,
checks it is Diecut signed with the same key and a higher version code, and
opens Android's installer for the last tap. The first time, Android's "Install
unknown apps" page opens, and coming back carries on. A Play build must drop
this (and `REQUEST_INSTALL_PACKAGES`) for Play's own in-app updates, as
TomeVoice did.

Opening the app draws every widget again, which puts right any a battery saver
left behind.

Tapping a tile opens **Make it yours** on that design. Photo designs open the
photo picker at once, the dock the app list, the note the keyboard, and the
birthday ticket the dates book when there are no dates yet.

### Make it yours (EditorActivity)

From top to bottom:

1. **Bar**: back, the title ("Your photo"), and nothing else.
2. **Preview**: the widget, drawn by the real renderer at the widget's real
   size, over the phone's wallpaper colours. Tapping it does what tapping that
   part of the real widget's prompt would do (photo → picker, note → edit
   words, apps → app list, countdown → choose dates). A hint under it says so.
3. **What's on it** (per kind):
   - Photo: a strip of the chosen photos plus an "Add" tile. Tap a photo for
     "Show first" or "Remove". With 2 or more photos, "Change photo" right
     under it: Tap / Swipe / 5 sec / 30 sec / 1 min / Hourly / Daily, with a
     line saying what the choice does on the home screen.
   - Collage: the preview is a canvas instead (below), then its photos (tap one
     to pick it), "Add" and "From your widgets"; for the picked photo its look
     (Stamp / Polaroid / Frame) and "Remove"; "Shuffle the layout".
   - Apps: the chosen icons plus "Edit". At most 6.
   - Note: the words, tap to edit.
   - Countdown: "Counting down to: every date (3)" plus "Change".
   - Clock: nothing, the clock needs nothing.
4. **Look**: the kind's shapes, each rendered with the actual content.
5. **Colour**: palette swatches.
6. **Actions**: "More" (only if this kind has options now) and the primary
   button: "Add to home screen" for a new widget, "Save" for a placed one.

**More** is a bottom sheet with only the options that apply now:

| Kind | Options |
|---|---|
| Photo | Caption (only for the Polaroid look). |
| Clock | Hands / Numbers. Show the date, Font (only with Numbers). |
| Countdown | none (More is hidden) |
| Note | Font: Sans / Serif / Typewriter / Bold |
| Apps | One-colour icons. Show names. |
| Collage | none (More is hidden) |

A placed widget's changes are kept only when you press Save; going back with
changes asks "Discard changes?". A new widget is only created when the
launcher adds it.

**Adding to the home screen.** The launcher's "Add to home screen?" dialog
shows the person's own design. Then the app always says what happened:

- Added: "It's on your home screen", with "Go to my home screen" and "Make
  another".
- Back from the dialog without being added: "Not added yet. Your design is
  kept here", with "Try again" and "Place it myself".
- A launcher that can't add widgets for apps: three steps to place it by hand;
  the design waits as the first choice in that kind's set-up.

### Photo stacks and slideshows

"Swipe" shows the photos as a stack of cards (`StackView`); the ones behind
peek out above, and swiping up or down goes through them. The seconds and
minute choices are a slideshow (`AdapterViewFlipper` with a flip interval),
which the launcher turns while the widget is on screen: no alarms, no battery.
Both draw each photo as its own card (`PhotoCards`, a `RemoteViewsService`),
cut to the widget's look. Sideways swipes can't work: the launcher keeps them
for changing pages. Tapping a card opens the editor.

### Collage

One widget, up to six photos, each a little stamp, polaroid or framed print
laid on at a slant with a soft shadow, the wallpaper showing between them.
Widgets can't overlap on a home screen, so this is how photos overlap. On the
canvas: touch a card to lift it to the top, drag to move it, two fingers to
turn and resize it. A new collage opens "From your photo widgets" when there
are some (their photos become cards in their looks; the widgets stay until the
person removes them, and the sheet and the "added" screen say how), else the
photo picker. It's added at 4x2 and can be resized; the cards keep their places
as fractions of the widget.

### Dates

The dates book (birthdays, anniversaries, special days, with an optional
message): add one, pick a contact, import from contacts. Reached from Home and
from a countdown's "Change". A new date has no day until one is chosen ("Choose
the date"), so today is never saved by mistake. Before Android asks for
notifications, a dialog says what the reminder is ("A reminder on the day?").

## What a tap on a placed widget does

| Kind | Has content | Empty |
|---|---|---|
| Photo | 2+ photos and "Tap": next photo. "Swipe": swipe through; a tap on a card edits it. Otherwise: edit it. | edit it, photo picker open |
| Clock | open the alarms | (never empty) |
| Countdown | someone's day today: the celebration; otherwise edit it at its dates | edit it at its dates |
| Note | edit it, words open | edit it, words open |
| Apps | each icon opens its app; the rest of the card edits it | edit it, app list open |
| Collage | edit it (the canvas) | edit it, photo picker open |

The launcher's own "Edit" (reconfigure) opens Make it yours for that widget.

## Look and feel

Black and quiet, in the way of shadcn/ui: pure black background, near-black
surfaces with 1px zinc borders, grey secondary text, white primary buttons with
black text, small radii (10 to 16 dp), Geist type. No gradients, glass or
decoration in the app itself. The only colour on screen is the widgets, so
the paper shapes stand out.

| Token | Value | Use |
|---|---|---|
| background | #000000 | screens |
| card | #0A0A0B | tiles, sheets |
| muted | #141416 | segmented control track |
| border | #232326 | 1px outlines |
| border strong | #2E2E33 | hover, sheet edge |
| foreground | #FAFAFA | text, primary button |
| dim | #A1A1AA | secondary text |
| faint | #7C7C85 | hints, captions |

Selection is a white ring (looks, colours), the segmented control's raised
segment, or a switch. Motion only answers actions: sheets slide, the selected
look's ring fades in.

## Sizes

Six entries in the system widget picker, one per kind: Diecut photo, clock
and note (2x2), countdown, apps and collage (4x2). Each is resizable and redraws at the
size it is given, and each has a one-line description and its own preview (on
Android 15 and later drawn by the app from the kind's first design). Added
from the picker, the set-up offers that kind's designs; skipped, it becomes
the kind's first design.

Diecut 1.1's four size entries (small, wide, large, tall) are hidden from the
picker but kept, so widgets placed with them keep working.

## Interaction checks

Every combination below must hold before a build is handed over:

- Each kind × each of its looks × each colour renders inside the shape, legible,
  at Small, Wide, Large and Tall.
- Each prompt (preview and placed widget) leads to its action in one tap.
- Options appear and vanish with what they depend on (More rows above).
- A photo widget with 2+ photos in each Change photo mode, the stack swiped both
  ways and the slideshow turning, at Small and Wide.
- A collage with 1 and 6 cards; moving, turning, resizing; shuffle; gathering
  from photo widgets; removing a photo widget whose photo a collage still uses.
- Switching look keeps content; a photo widget with 1, 2 and 20 photos; apps with
  1 and 6; a note of one word and of 120 characters; a countdown with no dates,
  with dates, on the day.
- Save, discard, back, and the launcher's Edit all leave the widget as expected.
- Removing a widget deletes its photos; photos still in use are never deleted.
