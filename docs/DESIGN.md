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
2. **Choose, don't build.** Looks are shapes chosen for each kind, each one
   designed and tested with that kind. Nothing is dragged, resized, turned or
   cut by hand.
3. **Every prompt is a button.** "Add a photo" on a widget or in the preview
   opens the photo picker; "Add apps" opens the app list; "Write a note" opens
   the keyboard. Nothing says "tap" and then does something else.
4. **Never empty.** A new widget starts as a finished design (a clock, a
   countdown of your dates) or opens straight into the one thing it needs (the
   photo picker, the app list).
5. **Three steps.** What to show → make it yours → add to home screen.
6. **Options only where they mean something.** An option that does nothing in
   the current state is hidden, not shown disabled (no font for hands, no
   "change photo" for one photo, no caption off a polaroid).
7. **Plain words.** No "piece", "card", "fill", "role", "ink". Sentence case.

## Screens

### Home (MainActivity)

- Title "What should your home screen show?" and five tiles, one per kind,
  each a real rendered widget of that kind.
- "On your home screen": the widgets already placed, as small renders. Tap one
  to edit it. Empty: "Nothing yet. Pick something above."
- "Birthdays and special days": opens the dates book (the countdown's source).

Tapping a tile opens **Make it yours** for a new widget of that kind. Photo
opens the photo picker at once, and Apps opens the app list at once.

### Make it yours (EditorActivity)

From top to bottom:

1. **Bar**: back, the title ("Your photo"), and nothing else.
2. **Preview**: the widget, drawn by the real renderer at the widget's real
   size, over the phone's wallpaper colours. Tapping it does what tapping that
   part of the real widget's prompt would do (photo → picker, note → edit
   words, apps → app list, countdown → choose dates). A hint under it says so.
3. **What's on it** (per kind):
   - Photo: a strip of the chosen photos plus an "Add" tile. Tap a photo for
     "Show first" or "Remove".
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
| Photo | Change photo: On tap / Hourly / Daily (only with 2+ photos). Caption (only for the Polaroid look). |
| Clock | Hands / Numbers. Show the date, Font (only with Numbers). |
| Countdown | none (More is hidden) |
| Note | Font: Sans / Serif / Typewriter / Bold |
| Apps | One-colour icons. Show names. |

A placed widget's changes are kept only when you press Save; going back with
changes asks "Discard changes?". A new widget is only created when the
launcher adds it.

### Dates

The dates book (birthdays, anniversaries, special days, with an optional
message): add one, pick a contact, import from contacts. Reached from Home and
from a countdown's "Change".

## What a tap on a placed widget does

| Kind | Has content | Empty |
|---|---|---|
| Photo | 2+ photos and "On tap": next photo. Otherwise: edit it. | edit it, photo picker open |
| Clock | open the alarms | (never empty) |
| Countdown | someone's day today: the celebration; otherwise edit it at its dates | edit it at its dates |
| Note | edit it, words open | edit it, words open |
| Apps | each icon opens its app; the rest of the card edits it | edit it, app list open |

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
| faint | #71717A | hints, captions |

Selection is a white ring (looks, colours), the segmented control's raised
segment, or a switch. Motion only answers actions: sheets slide, the selected
look's ring fades in.

## Sizes

Four entries in the system widget picker (Small 2x2, Wide 4x2, Large 4x4, Tall
2x4), each with a preview drawn by the app. Any kind fits any size, and the
widget redraws at the size it is given. The app adds a new widget at its kind's
usual size (photo, clock and note small; countdown and apps wide).

## Interaction checks

Every combination below must hold before a build is handed over:

- Each kind × each of its looks × each colour renders inside the shape, legible,
  at Small, Wide, Large and Tall.
- Each prompt (preview and placed widget) leads to its action in one tap.
- Options appear and vanish with what they depend on (More rows above).
- Switching look keeps content; a photo widget with 1, 2 and 20 photos; apps with
  1 and 6; a note of one word and of 120 characters; a countdown with no dates,
  with dates, on the day.
- Save, discard, back, and the launcher's Edit all leave the widget as expected.
- Removing a widget deletes its photos; photos still in use are never deleted.
