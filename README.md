# Diecut

**Home-screen widgets cut to any shape.**

Android widgets are almost always rounded rectangles. Diecut makes widgets of your own
things (a photo, a clock, the apps you use most, the birthdays you don't want to miss)
in shapes a launcher never offers: a postage stamp with real perforations, a film strip,
a ticket, a polaroid, an arch. Where a shape cuts in, the wallpaper shows through.

A die cut is the printer's word for cutting paper into a shape.

![Diecut widgets on a home screen](docs/images/hero.png)

## The widgets

A widget is a **design**: a card cut to a shape, with pieces on it (a photo, a clock, a
date, a countdown, your apps, a few words). Pick one of the ready-made designs, in sets
such as Post office, Darkroom and Café, or make your own.

The widget list has four sizes: **small** (2×2), **wide** (4×2), **large** (4×4) and
**tall** (2×4). Add one from there and choose its design, or pick a design in the app's
gallery and it is added to the home screen ready made.

The editor starts from a layout for the widget's size. Then each piece can be dragged,
pinched to size, twisted, cut to a shape of its own (a photo in a circle on a stamp),
swapped for another kind, or removed, and new pieces added. Pieces catch on the card's
middle and margins. Fonts, colours and alignment are in the Style step, and every change
can be undone.

### Photo
One picture, or up to ten that take turns: on a tap, or every half hour, hour, six
hours or day. Photos come through the system Photo Picker, so Diecut never asks to see
your gallery. In a film strip, each frame shows the next photo along.

### Clock
Live clocks in four digital styles, or analogue with hands drawn to match the shape.
The system keeps them ticking, so they cost no battery.

![Clocks in a circle, a squircle, a scallop and a stamp](docs/images/clocks.png)

### Apps
Up to eight apps, each a tap away. The shape grows with every app, like a dock, until
it fills the widget. Resize the widget yourself and it fills the size you set instead.
Icons can be shown in full colour or in one colour, like themed icons.

![A ticket growing with its apps, a film strip and monochrome icons](docs/images/apps.png)

### Dates
A countdown to birthdays, anniversaries and any day that matters: "3 days to go". One
widget can follow every date, or just the ones you pick. Dates on the same day are
named together. On the day it says so, confetti falls across the widget, the message
you saved ("ask about the new job") is there to remind you, and a tap opens a
celebration with a way to send your wishes. Dates are added by hand, picked one contact
at a time (no permission needed), or imported from all your contacts, and a reminder
arrives at nine in the morning.

![A dates widget counting down, and on the day](docs/images/dates.png)

## Shapes

![Stamp, polaroid, frame, circle, squircle, ticket, scallop and arch](docs/images/shapes.png)

Stamp, film strip, polaroid, frame, circle, squircle, ticket, scallop and arch, in nine
colours (paper, cream, kraft, ink, post red, navy, sage, blush, mustard) or two taken from
your wallpaper (Material You).

## Install

Diecut needs Android 12 or later. Download `diecut-v….apk` from the
[latest release](../../releases/latest) and open it on your phone (allow your browser
or file manager to install apps when asked). Each release installs over the last one
without losing your widgets. Builds of work in progress are on the
[Actions](../../actions/workflows/build.yml) page, as the `diecut-apk` artifact. For
debugging there is also `diecut-debug-apk`, which installs beside the real app as
"Diecut (debug)", and `diecut-mapping`, which turns a release build's crash traces back
into names.

## How it works

A widget's face is **one bitmap**, drawn on a `Canvas` and shown in an `ImageView`. The
shape is a `Path`, and its cut-outs are holes made with `Path.op(…, DIFFERENCE)` on an
`ARGB_8888` bitmap, so the launcher shows the transparency as it is and the wallpaper
comes through. What a bitmap can't do is laid over it in the `RemoteViews`:

- **Clocks and dates**: each is a small layout of its own (a `TextClock` in its font, or an
  `AnalogClock` whose hands are bitmaps drawn to match), added over the face and moved
  onto the place drawn for it. A font has to be named in a layout to reach the launcher,
  so there is one small layout per font.
- **Taps**: invisible buttons moved over each drawn icon with `setViewLayoutMargin`
  (Android 12+), so taps land where things are drawn.
- **Confetti**: an animated vector in a `ProgressBar`, which the launcher keeps playing.

The editor's live preview uses the same drawing code as the widget. The code is
Kotlin, with Jetpack Compose for the app's screens. The typewriter font is
[Courier Prime](licenses/CourierPrime-OFL.txt), under the SIL Open Font License.

Each widget is drawn once for every size the launcher shows it at (upright, on its
side, on a folding phone's other screen), so a circle never turns into an oval.

**Privacy.** Diecut has no internet access. Photos are copied into the app's own
storage; contacts are read only when you import dates, and only on your phone.

**A new phone.** Android's backup brings back each widget's settings and your dates,
and the widgets keep them under their new ids. Moving phone to phone directly
(device transfer) brings the photos too; the cloud backup leaves them out, since it
is capped at 25 MB and the photos are still in your gallery. A widget whose photo
didn't come back asks for one again.

## Building

The APK is built by [GitHub Actions](.github/workflows/build.yml) on every pull
request and push to `main`; no local Android toolchain is needed. Each build makes an
APK (to install) and an App Bundle (`.aab`, what Google Play takes), as the
`diecut-apk` and `diecut-aab` artifacts. Pushing a `v*` tag attaches both to a
release. The release key comes from the `DIECUT_KEYSTORE_B64` and
`DIECUT_KEYSTORE_PASSWORD` secrets, so each build installs over the last.

Versions: the version code is the workflow's run number, so it only goes up. If the
numbering ever starts again (a renamed workflow, a new repository), set the
`DIECUT_VERSION_OFFSET` repository variable to above the last code. A `v1.2.0` tag
builds version name `1.2.0`; other builds are named `1.0.0-dev.<run>`.

`tools/art.py` draws the launcher icon, the widget picker previews and the confetti;
`tools/showcase.py` draws the pictures in this README.

## Not yet

- **Reshaping other apps' widgets.** It can be done (host the other widget out of
  sight, snapshot it and cut the snapshot), but taps become one tap, lists don't
  scroll, nothing animates and keeping it current costs battery. Maybe later, as
  "Frame another widget (beta)".
- More shapes: torn paper, speech bubble, hexagon, gift tag.

## Where this came from

The postage-stamp widget in [TomeVoice](https://github.com/Sayandeep1013/TomeVoice)
(the "Now reading (stamp)" widget, added in 1.0.6) proved the technique on a Nothing
Phone.
