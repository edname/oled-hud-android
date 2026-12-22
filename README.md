# OLED HUD — turn your old Android phone into a car head-up display

**English** · [Lietuviškai](README.lt.md)

> **Don't throw away your old Android — especially one with an OLED screen.**
> Put it on the dashboard, plug it in, and it becomes a HUD: speed, speed limit, turn arrows and lanes.

OLED HUD is a small, free and open-source companion app for [OsmAnd](https://osmand.net). OsmAnd does the maps and
the routing; OLED HUD shows only what you need while driving, big and on a truly black background. On an OLED screen
black pixels are off, so at night there is no glowing rectangle, just the numbers.

No account, no ads, no tracking, no servers. Nothing leaves your own phones.

<p>
<img src="docs/img/1-route.png" width="400" alt="Speed 50, limit 50, next turn slight right in 600 m, lanes">
<img src="docs/img/3-near.png" width="400" alt="The turn arrow is yellow when the turn is close">
<img src="docs/img/2-speed.png" width="400" alt="Without a route: large speed and the speed limit sign">
<img src="docs/img/5-windshield.png" width="400" alt="Windshield mode: the picture is flipped so that the reflection reads correctly">
</p>

*Screenshots from an emulator with a simulated drive and a real OsmAnd map and route.*

> **Early version.** Our own build with the same code runs on a Samsung Galaxy S8 (Android 9). On its first real drives
> GPS speed and the speed limits worked, and the drive showed a bug that hid OsmAnd turns. It is fixed in 0.7, checked
> with the recording of that drive but not on the road yet. Always follow the road signs, not the HUD.

## Download

Both APKs are on the [releases page](https://github.com/edname/oled-hud-android/releases/latest):

| File | Where to install |
|---|---|
| `oled-hud-<version>.apk` | The old phone: this is the HUD |
| `oled-hud-link-<version>.apk` | Your main phone, only for experiments with turns from Waze |

To get updates, add `https://github.com/edname/oled-hud-android` to [Obtainium](https://obtainium.imranr.dev). There are
two APKs, so set the APK filter to `oled-hud-\d` on the old phone and `oled-hud-link` on the main one.

## What it shows

- **Speed** from GPS. Works without OsmAnd, without a map and without a connection.
- **Speed limit** from the map that OsmAnd has downloaded. The speed turns red when you are over the limit.
- **Next turn** from the OsmAnd route: arrow, distance, street, lanes, roundabout exit, and the turn after it if it
  follows at once. The arrow turns yellow when it is time to get ready.
- **An honest warning**: if the distances stop changing while you drive, the turns are hidden instead of showing old ones.

Made for a phone that lives in the car:

- **Two modes**: look at the screen directly, or lay the phone flat and look at its **reflection in the windshield**.
  The app switches by itself when you lay the phone down.
- **Opens by itself** when power appears (ignition on). Stays lit until you lock the phone, or goes dark when power is
  lost, if you turn that on.
- Separate brightness for day and night, size, position and colour for each mode.
- The picture moves slightly every minute to protect the OLED from burn-in.

## What you need

- An old Android phone with GPS, **Android 8 or newer**. OLED is best; an LCD works, but its black glows at night.
- [OsmAnd](https://osmand.net) on the same phone, for limits and turns. **OsmAnd~ from
  [F-Droid](https://f-droid.org/packages/net.osmand.plus/)** has no limit on map downloads; the free Google Play
  version allows only a few.
- A holder, or a non-slip mat for windshield mode, and a charger that is powered by the ignition.

| Phone | Speed | Turns | Speed limit |
|---|:---:|:---:|:---:|
| Android 8–10 | yes | yes | yes |
| Android 11 and newer | yes | yes | probably not: Android blocks reading the OsmAnd map folder (not tested) |

## Setup

1. **Install OsmAnd** and download the maps of the places you drive in. For a trip, download every region on the way.
2. **Install OLED HUD** and open it. Allow location (for speed) and files (for reading the OsmAnd map).
3. **Allow turns.** Do this once, with the HUD opened at least once before:
   - *OsmAnd 5.4 and older:* OsmAnd → Menu → Plugins → **OLED HUD** → enable.
   - *OsmAnd 5.5 and newer:* press and hold the HUD → **Allow seeing the route** → turn on **My location** → **Allow**.
4. **Keep it running.** Press and hold → **Allow running in the background**. On Android 10 and newer also
   **Allow opening by itself**.
5. In phone settings, turn off the lock screen if you want the HUD to appear without unlocking.

## Everyday use

1. Start the car. The phone gets power and the HUD opens.
2. Want turns? Set the destination in OsmAnd, start navigation, then open OLED HUD. OsmAnd keeps guiding in the background.
3. No route? You still get the speed and the speed limit, for example next to Waze or Google Maps on another screen.

| Gesture | What it does |
|---|---|
| Swipe up / down | Brightness |
| Press and hold | Settings |
| Lay the phone flat | Windshield mode |
| Raise the phone | Screen mode |

**Windshield mode:** lay the phone flat on the dashboard, screen up, close to the glass. If the reflection is upside
down, turn on **Phone lies the other way round**. It works best in the dark; in bright sunlight a phone reflection is
hard to see, so use screen mode. A normal windshield can show a faint double image; a HUD reflector film helps.

## Turns from Waze (experimental)

Waze runs on your main phone, also through Android Auto. **OLED HUD Link** on that phone reads the Waze notification and
sends the next turn to the HUD over the hotspot of the main phone.

> **Does not work with Android Auto on its own.** We tried it in a real car: the connection between the phones works, but
> while Android Auto shows Waze, its notification only says "Running. Tap to open." Right after Android
> Auto disconnected, Waze posted one with the distance and a picture of the arrow, which the app does not understand yet.

If the car head unit itself can run your own program, that program can send the turns to OLED HUD Link, which passes them
on to the HUD. The messages are described in [How it works](docs/how-it-works.md#turns-from-the-main-phone).

1. Main phone: turn on the hotspot. Old phone: connect to it.
2. Old phone: press and hold the HUD → **Show Waze turns**.
3. Main phone: install and open OLED HUD Link. It should say **HUD: found**. Try **Send a test turn to the HUD**.
   A notification **Passing turns to the HUD** stays visible: without it Android cuts off the connection when the screen
   goes off. **Stop** in it ends this until you open the app again.
4. Main phone: **Allow reading notifications** → turn on OLED HUD Link. Android gives this access for all apps at once;
   the app keeps only Waze and drops the rest unread ([the code](link/src/main/java/io/github/edname/oledhud/link/WazeListener.kt)).

Android or Google Play Protect may refuse to install or to give notification access to an app from outside a store,
because this access can be abused. That protection is useful; do not turn it off for this app.

While Waze navigates, its turns replace those of OsmAnd. Lanes are not available from Waze.

## If something is missing

| You see | What to do |
|---|---|
| "Searching for GPS" | Go outside. The first fix on a phone that was off for long can take several minutes |
| No speed limit | Is the map of this region in OsmAnd? Many roads have no limit in OpenStreetMap; then nothing is shown |
| Grey thin sign | The limit is not in the map, it is a guess (only in Lithuania) |
| "Turns need permission in OsmAnd" | See step 3 of the setup |
| "OsmAnd lost the position" | Open OsmAnd and check that it may use location. In OsmAnd, try another location source |
| "Waze distance does not change" | Is Waze still navigating on the main phone? |
| "Phone is getting hot" | Move it out of the sun or lower the brightness |

## Limits you should know about

- Limits are for **cars**. Vans, trucks and trailers often have lower ones: the sign on the HUD can be too high for you.
- Speed is in km/h and distance in metres; miles are not supported yet.
- OsmAnd does not know about traffic jams.
- A single map file larger than 2 GB is not supported.
- The rules in the code for winter limits apply only to the map of Lithuania.

## Privacy

Location stays on the phone. The HUD reads the map files of OsmAnd and asks OsmAnd for the next turn. It uses the network
only if you turn on **Show Waze turns**: then it says hello to the phone that shares its hotspot and receives turns.

OLED HUD Link reads only the Waze notification, stores nothing, and sends the turn (arrow, distance, street) only to a
phone in the local network that asks for it. The messages are not encrypted; the hotspot password protects them.

## Build it yourself

JDK 17 or newer and the Android SDK are enough:

```sh
./gradlew testDebugUnitTest assembleDebug
```

The HUD is in `app`, the app for the main phone in `link`. Both are plain Kotlin without any libraries. How it works: [docs/how-it-works.md](docs/how-it-works.md).

## Ideas

- Miles and feet
- Limits for vans and trailers

Tried it on an old phone? Open an issue and tell the model, the Android version and what worked. That is the most
useful help right now.

## Safety

Set everything up while parked. Mount the phone so that it cannot fly off or block your view or an airbag, and check
the rules of your country. The driver is responsible, not the app.

## Licence

[GPL-3.0](LICENSE). Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors. An independent
project, not affiliated with or endorsed by OsmAnd, Google or Waze.
