# Diecut 2: the paper widget studio

Agreed in the session of 2026-12-06. This is what we build next, in the order of
"Build order" at the end. The idea stays the same: every widget is real paper,
cut, and where it is cut the wallpaper shows through. What changes is that you
can now compose a widget yourself, from ready-made designs or from a blank card.

Diecut is **not** a general widget builder like KWGT. Every result still looks like
Diecut: freedom inside one strong look.

## 1. The model

A **design** is a **card** with **pieces** on it.

**Card**: four independent choices.

| Choice | Values (first set) |
|---|---|
| Silhouette | rectangle, circle, squircle, arch, ticket, tag (with eyelet), heart, cloud, vinyl, cassette, envelope, Material shapes |
| Edge | clean, perforated (stamp), pinked (scallop), torn, zig-zag (receipt) |
| Finish | flat, shadow (lifted paper), sticker (white die-cut border), paper texture |
| Palette | the nine paper colours, the two wallpaper colours, each with a night twin |

Today's shapes become named presets of these (Stamp = rectangle + perforated +
flat). The presets stay in one enum, so some can be locked.

**Piece**: a paper element placed on the card.

- Where it is: a box in fractions of the card's safe area (x, y, w, h from 0 to 1)
  and a rotation, so a design fits any size of its class.
- Its own cut: any silhouette, so a photo can be a circle on a stamp card.
- Its style: font, size, colour role (paper, ink, accent) and alignment.
- Its kind and the kind's settings.

| Piece | Shows | Tap |
|---|---|---|
| Text | a line or a note, in any font | opens the editor |
| Photo | one photo, or up to ten taking turns | next photo |
| Clock | digital (TextClock) or analogue (AnalogClock), any time zone | opens alarms |
| Date | today's date in a chosen format | opens the calendar |
| Countdown | days to a date from the dates book, or to a trip | opens the dates |
| Apps | up to eight apps | opens the app |
| Punch card | a card of holes; each tap punches one; resets daily, weekly or monthly | punch |
| Year in holes | a hole per day of the year, month or countdown; days gone are punched | opens the editor |
| Calendar page | a tear-off page: the day's number, and any dates from the book | opens the calendar |
| Moon | tonight's phase | opens the editor |
| Weather | now and the next hours or days | opens the forecast in the app |
| Music | what is playing, with album art | play/pause, next |
| News | the latest headline from your feeds | opens the article |
| On this day | a photo taken on this date in an earlier year | next memory |

**Design and content are separate.** The design (card, layout, styles) can be
shared. The content (your photos, apps, text, punches, feeds, city) belongs to the
widget and is never shared.

```
Design    { id, name, set, classes, card, layouts: Map<SizeClass, List<Piece>>, lock }
Widget    { widgetId, design (copied in, so editing never changes another widget), content }
Content   { per piece id: photos, apps, text, punched, feed urls, place, ... }
```

Today's Photo, Clock, Apps and Dates widgets become built-in designs with one piece
each.

## 2. Sizes and the widget picker

The picker shows four entries, one per **size class**:

| Entry | Cells | Preview |
|---|---|---|
| Diecut Small | 2 × 2 | a stamp photo |
| Diecut Wide | 4 × 2 | a ticket with a clock and weather |
| Diecut Large | 4 × 4 | a polaroid with a countdown |
| Diecut Tall | 2 × 4 | a film strip |

Adding one opens the gallery filtered to that class. A design lists the classes it
supports and has one layout per class. Resizing a widget into another class keeps
the design if it supports that class, and asks to pick another if not.

The old Photo, Clock, Apps and Dates entries are removed. Only the developer's phone
has them; those widgets are added again once after the update.

On Android 15 and later each entry also gets a generated preview
(`setWidgetPreview`), drawn by the real renderer in the person's wallpaper colours.

## 3. The app

Three tabs.

- **Gallery**: Sets (Post office, Darkroom, Café, Nothing, Weekend, …), By piece
  (Weather, Music, Photo, …), and Mine (designs you made or imported). Each design
  shows at the size class it is browsed for. Locked designs carry a small lock.
- **On your home screen**: every placed widget as a live contact sheet. Tap one to
  edit it. "Apply a set" restyles all of them in one go.
- **Dates**: the dates book, as now.

The first launch opens the Gallery at the Sets. Picking a design pins it to the home
screen ready made; where a launcher can't pin, the guide from the blocker fixes
explains how to add it.

## 4. The editor: layouts and free nudge

```
┌──────────────────────────────┐
│   live preview on a backdrop │  ← fixed at the top
│   from the wallpaper colours │     light / dark / checkerboard
├──────────────────────────────┤
│ Layout · Card · Pieces · Style│ ← steps as tabs
│ …controls for the step…       │
└──────────────────────────────┘
```

- **Layout**: start from a layout for the size class ("photo left, clock right",
  "big date", "four apps", …) or a blank card.
- **Card**: silhouette, edge, finish, palette.
- **Pieces**: tap a piece in the preview to select it. Drag to move, pinch to resize,
  two-finger turn to rotate. A sheet shows its cut, its kind ("Swap for…") and its
  content (photos, apps, text, city). "+ Piece" adds one. Pieces snap to the card's
  centre lines and to each other's edges.
- **Style**: font, colour roles, the night twin.
- Undo and redo; "Save as my design"; **Share**.

The preview uses the same renderer as the widget, so what you see is what lands.
The backdrop can't be the wallpaper itself (Android 13 and later don't give it to
apps); it is a gradient from `WallpaperManager.getWallpaperColors()`.

**Sharing.** Share writes a `.diecut` file: a zip of `design.json` and any fonts or
textures it uses. Photos become placeholders. Opening a `.diecut` file (an intent
filter on the file type and on `content://` shares) imports it into Mine.

## 5. How a widget is drawn

The technique stays: one bitmap for everything static, with live things laid over
it in the RemoteViews.

1. The card is drawn: silhouette, edge holes, finish, palette.
2. Each static piece is drawn in order, clipped to its own cut.
3. Live pieces reserve their box in the bitmap and get a view laid over it:
   - each clock is a small nested RemoteViews (one tiny layout per font, holding a
     `TextClock` or `AnalogClock`), added with `addView` into an overlay container
     and moved into place with `setViewLayoutMargin`/`Width`/`Height`;
   - each tap target is one of a pool of invisible buttons, placed the same way.
4. One face per launcher size, sharing the bitmap budget (from the blocker fixes).

Fonts are font resources in `res/font`, referenced from the per-font clock layouts.
Static text is drawn with the same fonts on the canvas. All fonts are under the OFL.

## 6. Where the data comes from

One `Source` per kind of data: it knows how to refresh, keeps its last result on the
phone, and says how often it needs refreshing. A single WorkManager job refreshes
only the sources that some placed widget uses, then redraws those widgets.

| Source | Where from | How often | Notes |
|---|---|---|---|
| Weather | MET Norway Locationforecast 2.0 (`api.met.no`) | every hour, honouring its `Expires` header | Free, commercial use allowed, under CC BY 4.0: the app credits "Weather data from MET Norway". Requests carry `User-Agent: Diecut/<version> github.com/Sayandeep1013/diecut` and coordinates to 4 decimals. The place comes from a city search (Android's `Geocoder`, no permission) or "use my location" (coarse location, asked only then). Weather symbols are drawn as paper cut-outs of our own. |
| News | RSS and Atom feeds | every two hours | A starter list of publisher feeds, each checked before launch to make sure its feed may be shown this way, plus "add any feed". Headline, source and time only; no article text or images. Parsed with `XmlPullParser`; no library. |
| Music | `NotificationListenerService` → `MediaSessionManager.getActiveSessions` | on change, at most every 2 s | Only media sessions are read; notification contents are ignored and nothing is stored. Album art is downsampled to the piece's size. Taps go through `MediaController.TransportControls`. |
| On this day | `MediaStore` with `READ_MEDIA_IMAGES` (and partial access, `READ_MEDIA_VISUAL_USER_SELECTED`, on Android 14+) | at midnight (the existing alarm) | Photos taken on today's month and day in earlier years. Needs Play's photo-permission declaration, which may be refused; the fallback is "memories from photos you picked" with the Photo Picker. |
| Moon, year, countdown, punch card, world clocks | worked out on the phone | at midnight, or on a tap | No permissions. |

Every permission is asked when the piece that needs it is first added, after a
plain screen saying what it is for. A piece whose permission is refused shows what
it needs and opens the right setting on a tap.

## 7. Money

- **AdMob**: a banner at the bottom of the Gallery, and rewarded ads to unlock a
  locked design for good. No interstitials, no app-open ads, and never an ad on a
  widget or in the editor. Google's consent form (UMP) is shown where the law asks
  for it (EEA, UK, Switzerland). Test ad units until release.
- **Pro**: one Play Billing purchase that removes the ads and unlocks every design,
  shape, finish and font. Checked with `queryPurchasesAsync` on each launch. With
  Pro, no ad SDK request is made at all.
- Unlocks are kept on the phone and are part of the backup.

What is free and what is locked is decided per design and per shape in one place,
so it can be changed without touching the drawing code.

## 8. Privacy

The README's "Diecut has no internet access" stops being true. It is replaced by a
privacy page (also linked from the app and, later, the Play listing):

- goes online: ads (AdMob, with its own data use), weather (only the coordinates of
  the place you chose) and news (only the feeds you follow);
- never leaves the phone: photos, contacts, dates, what you listen to, your designs.

## 9. Build order

Each phase ends with a pull request, built by CI and seen working on the phone.

**A. Foundation**
- The design, piece and content model, its JSON, and moving today's four widgets to
  built-in designs.
- The renderer for cards and pieces, the overlay container with nested clocks, the
  tap pool.
- Four size-class entries in the picker, with previews.
- Gallery and the "On your home screen" tab.
- The editor: layouts, card, piece selection, drag, resize, rotate, swap, style.
- First, a spike on the phone: nested RemoteViews clocks moved with margins, and a
  font resource in a widget layout, on the Nothing launcher.

**B. Offline pieces and craft**
- Text, punch card, year in holes, moon, world clocks, calendar page.
- New silhouettes, the edges and the finishes; night twins for the palettes.
- `.diecut` sharing and import.
- The first ten sets.

**C. Online and permission pieces**
- Weather, news, music, on this day; the `Source` job; the permission screens.
- The privacy page.

**D. Money**
- AdMob with consent, rewarded unlocks, Pro.

## Still open

- Which designs and shapes are free and which are locked (decided at phase D).
- The price of Pro.
- Where the privacy page is hosted (GitHub Pages from this repo is the obvious
  place).
