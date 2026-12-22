# How it works

| File | What it does |
|---|---|
| `HudActivity.kt` | The screen: GPS, sensors, gestures, permissions |
| `HudView.kt`, `Arrows.kt` | Drawing; flips the picture for the windshield |
| `Logic.kt` | Brightness, tilt, day / night and sleep rules, no Android classes |
| `OsmAndLink.kt`, `Route.kt` | Next turn from OsmAnd |
| `Obf.kt`, `OsmMaps.kt`, `Limits.kt` | Speed limit from the OsmAnd map |
| `CarLink.kt` | Turns from the main phone |
| `Pictures.kt` | Draws turns that come as pictures |
| `PowerService.kt` | Opens the HUD when power appears |

The `link` module is the app for the main phone: `WazeListener.kt` reads the Waze notification, `WazeText.kt` finds the turn
in it, `Link.kt` sends it.

## Turns

OsmAnd has a public interface for other apps (AIDL). The HUD binds to `net.osmand.aidl.OsmandAidlServiceV2` and calls
`getAppInfo` every 0.7 s while a route is active. The reply holds `turnInfo`: type, distance, street, lanes, and the same
for the turn after it. Instead of the OsmAnd library there is one small call with its number (79), the same in OsmAnd 5.4
and 5.5.

If the car drives more than 150 m or 6 s without any change in the distances to the turn and the destination, the turns are
hidden. Without this check a paused OsmAnd would show the same distance forever. The reply also holds a
`lastKnownLocation`, but it freezes while OsmAnd is in the background even though the turns stay correct, so it is not used.

On a phone without Google Play Services OsmAnd gets no position in the background when its location source is Google Play
Services. Choosing the Android API in the OsmAnd settings fixes it (seen in an emulator).

## Turns from the main phone

The HUD sends the text `azhud` by UDP to port 47801 of its Wi-Fi gateway every 2 s. While the main phone shares its
hotspot, it is that gateway. OLED HUD Link answers to the sender, once a second while Waze navigates:

```json
{"v":1,"src":"waze","on":true,"turn":"RNDB","exit":3,"m":420,"road":"Main St"}
```

`turn` uses the OsmAnd codes from `Route.kt`; `"on":false` ends the navigation; any other `src` makes the HUD show TEST.
Without a message for 5 s the HUD goes back to OsmAnd. The same check of unchanged distances applies here.

The turn can also be a picture, for example cut out of the car screen. `arrow`, `dist` and the optional `street` are base64
images (WebP or PNG, at most 512×512, white on black); `still` is the number of seconds the map has not moved, so that
the HUD can hide a frozen picture while driving:

```json
{"v":1,"src":"waze","on":true,"still":0,"arrow":"UklGR…","dist":"UklGR…","street":"UklGR…"}
```

`alertIcon` shows a warning, such as a camera or police, with or without a turn. The icon keeps its colours and has no
text: Waze says aloud what it means.

During wireless Android Auto the main phone is in the Wi-Fi of the car and the HUD is in the hotspot of the main phone,
so the car cannot reach the HUD. A program in the car sends either kind of message to port 47801 of the main phone, and
OLED HUD Link passes it on unchanged. It has to be at most 20 000 bytes.

Newer Android versions close the network for apps in the background. Without a foreground service the messages of a real
drive came through for about 5 s and were then lost for 20-50 s, and nothing at all came through a minute or two after the
screen went off. So OLED HUD Link runs as a foreground service (`connectedDevice`) with a visible notification.

To see what Waze really writes, say `azhud raw` instead: the answer then also holds the raw notification. If you send it
with a bug report, remove the street names first.

## Speed limit

`Obf.kt` reads the road part of `.obf` files straight from the OsmAnd folder; OsmAnd downloads and updates them. Only an
index of blocks is kept in memory, and only blocks near the car are read.

`RoadMatcher` picks the road by distance and direction and prefers the current road and those joined to it, so that a
parallel road or an overpass does not change the limit because of one bad GPS fix. `DriveSim` checks this on a real map:

```sh
HUD_OBF=/path/to/Lithuania_europe.obf ./gradlew testDebugUnitTest --tests '*DriveSim*'
```

On 113,291 simulated points in Lithuania the limit was right in 99.7 % of them with 3 m of GPS noise and 99.4 % with 8 m.
Real GPS in a city can be worse.
