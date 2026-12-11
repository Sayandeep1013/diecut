# Diecut

**Home-screen widgets cut to any shape.**

Android widgets are almost always rounded rectangles. Diecut makes widgets of your own
things (a photo, a clock, the apps you use most, the birthdays you don't want to miss)
in shapes a launcher never offers: a postage stamp with real perforations, a film strip,
a ticket, a polaroid, an arch. Where a shape cuts in, the wallpaper shows through.

A die cut is the printer's word for cutting paper into a shape.

![Diecut widgets on a home screen](docs/images/hero.png)

## What you can make

Open Diecut and pick a finished design. It opens on exactly that design and asks only for
what it needs (your photos, your apps, a few words, your dates). Change its shape and
colour if you like, tap **Add to home screen**, and Diecut tells you when it's there.

**For the people you love**

- **Photo stamp, polaroid, arch.** One photo, or up to twenty that take turns.
- **Photo stack.** Your photos as a pile of cards: swipe up or down on the widget to go
  through them.
- **Slideshow.** Any photo widget can turn to the next photo every 5 seconds, 30 seconds
  or minute. The launcher turns the pages while the widget is on screen, so it costs no
  battery. Or a new photo on a tap, every hour, or every day.
- **Collage.** Up to six photos laid on one widget at a slant, like prints on a table:
  stamps, polaroids and framed prints overlapping. Arrange them with your fingers (drag,
  turn, resize, bring to the top), or tap Shuffle. Photo widgets you already have can be
  gathered into one.
- **Birthday ticket.** Days to birthdays, anniversaries and any day that matters. On the
  day, confetti falls across it and a tap opens a little celebration. A reminder comes
  on the day, at the time you choose.

**For a home screen that looks good**

- **Clock face and digital clock.** The system keeps them ticking, so they cost no battery.
- **Ticket dock.** Up to six favourite apps, a tap away, in colour or one colour.
- **Note.** A few words to keep in sight.

## Shapes and colours

![Stamp, polaroid, frame, circle, squircle, ticket, scallop and arch](docs/images/shapes.png)

Stamp, film strip, polaroid, frame, circle, squircle, ticket, scallop and arch, in nine
colours (paper, cream, kraft, ink, post red, navy, sage, blush, mustard) or two taken from
your wallpaper. Where a shape cuts in, the wallpaper shows through.

## Install

Diecut needs Android 12 or later. Download `diecut-v….apk` from the
[latest release](../../releases/latest) and open it on your phone (allow your browser
or file manager to install apps when asked). Each release installs over the last one
without losing your widgets.

After that, Diecut tells you when a new version is out and updates itself: tap
**Install**, and Android asks you to confirm (the first time, it also asks you to let
Diecut install its updates). **Settings → Updates** checks now, or turns this off.

Help with adding widgets, widgets that stop changing (battery savers), stacks and
collages is in the app, under **Settings**.

## Privacy

Diecut has no account and no server. The photos you choose are copied into the app on
your phone and never uploaded. Birthdays are read from your contacts only when you ask,
and only names and dates are kept. The one thing Diecut sends: every few hours it asks
GitHub whether a newer version is out, with nothing about you in the request (Settings →
Updates turns it off). Uninstalling Diecut deletes everything it kept.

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

- **Photo stacks and slideshows**: a `StackView` or `AdapterViewFlipper` whose cards
  (one photo each, cut to the shape) come from a `RemoteViewsService`, so the launcher
  does the swiping and the turning.
- **Collages**: one bitmap again, each card drawn like a photo widget of its own and
  laid on at its slant with a soft shadow. Widgets can't overlap on a home screen, so
  the overlapping happens inside one.

The editor's live preview uses the same drawing code as the widget. The code is
Kotlin, with Jetpack Compose for the app's screens.

Each widget is drawn once for every size the launcher shows it at (upright, on its
side, on a folding phone's other screen), so a circle never turns into an oval.

**A new phone.** Android's backup brings back each widget's settings and your dates,
and the widgets keep them under their new ids. Moving phone to phone directly
(device transfer) brings the photos too; the cloud backup leaves them out, since it
is capped at 25 MB and the photos are still in your gallery. A widget whose photo
didn't come back asks for one again.

## Building

The APK is built by [GitHub Actions](.github/workflows/build.yml) on every pull
request and push to `main`; no local Android toolchain is needed. Builds of work in
progress are on the [Actions](../../actions/workflows/build.yml) page as the
`diecut-apk` artifact; `diecut-debug-apk` is an unshrunk build signed with the same key,
and `diecut-mapping` turns a release build's crash traces back into names. Each build makes an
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
