<img src="docs/icon.svg" alt="" width="96">

# frigateToTv

**English** · [Français](README.fr.md)

An Android TV app to watch your [Frigate](https://github.com/blakeblackshear/frigate) cameras on a television on
your local network. There is no limit on the number of cameras.

Independent project, not affiliated with Frigate, Inc.

[Guided tour](#guided-tour) · [Install](#install-the-apk-on-your-tv) · [Remote control](#using-the-remote) · [Troubleshooting](#troubleshooting)

![The camera grid, with the latest alerts at the top and the cameras below](docs/captures/en/mosaique.jpg)

The app is available in English, French, German, Spanish, Italian and Dutch. It follows the language of your TV, and you can choose another one in
the settings.

*The cameras on this page are fictional: their pictures are made from freely licensed photos
([credits](docs/captures/CREDITS.md)), displayed by the app's real screens.*

## Guided tour

### Camera grid

This is the start screen, shown above. The arrows select a camera and OK opens it in full screen. At the top, the app
counts the activity of the last 2 days and shows the 10 latest alerts. The ones you haven't watched yet are
labelled *New*.

### The menu on the left

![The menu open over the camera grid](docs/captures/en/menu.jpg)

A thin column of icons always stays visible on the left of the grid. The left arrow, from the first camera of a row, opens it
with the names. Right or Back closes it, and you return to the camera you were on.

The menu leads to the events, the day summary, the multi-view, the tour, the system status and the settings. *Hide alerts*
removes the strip at the top, to leave more room for the cameras. Two golden buttons only appear when needed:

- *3 new alerts* plays all the unseen alerts of these 2 days in a row, starting with the oldest;
- *Update* tells you that a new version of the app is available.

### One camera in full screen

![The Garden camera live, with its buttons and recent events](docs/captures/en/camera.jpg)

Left and right move from one camera to the next. OK opens the buttons: *Replay*, *Zoom*, *Tour* (cycles through
the cameras), sound, *Mark* and *Controls*. Down leads to this camera's recent events, and OK plays their recording.

*Mark* keeps what is happening now: Frigate creates an alert that starts a few seconds earlier and lasts 60 seconds. You
find it among the alerts as *Marked moment*, and Frigate keeps it as long as the others. To keep it for good, open it,
hold OK and choose *Keep*.

*Controls* turns detection or recording off and on for this camera. This changes Frigate itself, for everyone. While
something is off, the tile of the camera says so in the grid.

### An alert comes in

![A banner announces a person at the gate](docs/captures/en/alerte.jpg)

While the app is open, a banner announces each new alert. OK opens the camera, Back closes the banner.
There is no banner and no sound during the camera tour.

The alert can also open its camera by itself: choose for how long in *Settings > Live alerts > Open the camera in full
screen*. The previous screen then comes back. Press an arrow or OK to stay on the camera, or Back to leave it right away.
If you have just used the remote, or are watching a recording, you only get the banner.

### Replay what happened

![The Front door camera in replay, with the timeline of the day and the options](docs/captures/en/revoir.jpg)

*Replay* goes back in time through the recordings. The hours scroll under the playback time, with the motion as bars and
the alerts in yellow, and the line below shows the whole day.

![The timeline in replay, with a small preview picture above it](docs/captures/en/frise.jpg)

Left and right move along the timeline, with a preview of what the camera saw. Hold the key to go faster: the timeline
then shows 4 hours instead of one. Down and up jump from one alert to the next. Hold OK to change the speed, keep the
video in Frigate, zoom or mute the sound.

### All events

![Events from all cameras, with the filters](docs/captures/en/evenements.jpg)

The filters select the camera, the object and the day. The first one switches between events, alerts, unseen alerts
and kept videos.

### Day summary

![The alerts of a day, by camera and by hour, with the pictures of the selected hour](docs/captures/en/resume.jpg)

*Day summary*, in the menu or in *Events*, counts the alerts of each camera, hour by hour: the brighter the cell, the more there
were. Up and down change the camera, left and right go from one hour to the next, and the pictures appear below. OK leads
to them, then OK plays the recording. The button at the top right changes the day, up to 14 days back.

### Several cameras at once

![Nine live cameras on the same screen](docs/captures/en/multi-vue.jpg)

*Multi-view* shows 2, 4, 6 or 9 live cameras, as you choose in *Settings > Live cameras together*. The others are on the
next pages.

### Sort and hide the cameras

![The list of cameras, with one being moved and one hidden](docs/captures/en/cameras.jpg)

In *Settings > Camera order and display*, OK picks up a camera, up and down move it, and OK puts it down. Left and right
hide it on this TV or show it again. The order applies to the grid, the multi-view, full screen and the camera tour.

### Check the system

![The system status, with one camera offline, the recording disk and the load of Frigate](docs/captures/en/etat-systeme.jpg)

*System status*, in the menu or in the settings, shows which cameras are offline, the space left for recordings, and how busy the Frigate server is.
OK on a camera opens it. *Restart Frigate*, at the top right, asks you to confirm first: live video and recording stop for about a minute.

### Protect the app with a PIN code

![The PIN code screen, with its on-screen keypad](docs/captures/en/code-pin.jpg)

The code is optional: create it in *Settings > PIN code*. The app then asks for it each time it opens, before showing
any picture. Enter it with the arrows and OK, or with the number keys of the remote.

## Features

- Reads the list of cameras from Frigate, in the order set in Frigate.
- Shows them in a scrolling grid. Each visible tile refreshes about once per second.
- Opens a camera in full screen with live video (H.264 or H.265, with sound).
- Sums up a day: the alerts by camera and by hour, with their pictures.
- Shows the activity count for the last 2 days and the 10 latest alerts, as videos, above the grid.
- Marks unseen alerts. Playing an alert marks it as reviewed, in Frigate too.
- Plays all the unseen alerts of the last 2 days one after another.
- Filters events and alerts by camera, object and day.
- Shows a camera's recent events when you open it, and plays their recording.
- Announces new alerts with a banner while the app is open, or opens the camera in full screen for a moment.
- Shows the state of the system: cameras offline, disk space and load of Frigate.
- Turns the detection or the recording of a camera off and on, marks what is happening now, and restarts Frigate.
- Lets you sort the cameras, or hide them on this TV.
- Goes back in time on a camera through Frigate's recordings, with a scrolling timeline of the alerts and the motion, and a preview picture while you move.
- Plays recordings in slow motion or up to 8 times faster.
- Keeps a video in Frigate's *Export* page, safe from automatic deletion, and plays it back.
- Zooms in on part of the picture, live or in recordings.
- Cycles through the cameras in full screen, with a duration you choose.
- Starts on the grid, the multi-view, the camera tour or a single camera.
- Shows up to nine live cameras together.
- Shows the latest alerts on the Android TV home screen (not on the Google TV one).
- Can ask for a PIN code when it opens.
- Updates itself from within the app, and lists what changed in each version you missed.
- Falls back to still images when live video is unavailable, and reconnects on its own.

The grid uses images, not video, because a TV can only decode a few videos at once. That is what lets you display as
many cameras as you like.

## Install the APK on your TV

You need Android TV 6 or later. Download the latest version:
[tv.apk](https://github.com/PHILMOS/frigateToTv/raw/apk/tv.apk).

The easiest way is the *Downloader* app from the TV's Play Store: enter the address
`github.com/philmos/frigatetotv/raw/apk/tv.apk`, then allow Downloader to install unknown apps.

With a USB stick:

1. Copy the APK to the stick, or send it with an app such as *Send Files to TV*.
2. On the TV, open it with a file manager.
3. Allow that file manager to install unknown apps when the TV asks.

With a computer and `adb`: turn on network debugging in the TV's developer options, then run
`adb connect TV_ADDRESS` and `adb install tv.apk`.

On first launch, the app asks for the address of Frigate. Enter the IP address of your server, for
example `192.168.1.10`, then choose *Connect*. Port 5000 is added if you don't give one.

The user name and the password are optional. If your Frigate asks for them, enter them on the same screen: the app
then uses port 8971. See [Frigate with a password](#frigate-with-a-password).

![The connection screen, with the address and the optional user name and password](docs/captures/en/connexion.jpg)

## Using the remote

| Screen | Key | Effect |
| --- | --- | --- |
| Address | OK | Connect |
| Grid | Arrows | Select a camera, scroll |
| Grid | OK | Open the camera in full screen |
| Grid | Up from the first row | Latest alerts |
| Grid, alerts | Left from the first picture | Open the menu |
| Menu | Up, down, OK | Select, open. Up from the first button leads to the last one, *Settings* |
| Menu | Right, Back | Close the menu |
| Alerts | OK | Play the recording |
| New alert banner | OK, Back | Open the camera, close the banner |
| Camera opened by an alert | Arrows or OK, Back | Stay on the camera, return to the previous screen |
| Full screen | Left, right | Previous, next camera |
| Full screen | Down | Go to the camera's events |
| Full screen | OK, up | Options: replay, mark, zoom, tour, sound, quality, controls |
| Full screen | Back | Return to the grid |
| Events | Left, right | Newer, older event |
| Events | OK | Play the recording |
| Day summary | Arrows | Select a camera, an hour |
| Day summary | OK | Go to the pictures, then play the recording |
| Day summary | Back | Return from the pictures to the table, then to the events |
| Options, events | Back | Return to live |
| Recording | Left, right | Back, forward 5 seconds |
| Replay | Left, right | Back, forward 30 seconds; hold the key to go faster |
| Replay | Down, up | Previous, next alert |
| Multi-view | Arrows, OK | Select a camera or another page, open it in full screen |
| Recording, replay | OK | Pause |
| Recording, replay | Hold OK, or Menu | Options: speed, keep, zoom, sound |
| PIN code | Arrows and OK, or number keys | Enter the code |
| Zoom | Arrows, OK, Back | Move the picture, change the magnification (2 to 4 times), leave |
| Recording | Up | Sound |
| Unseen alerts in a row | Down, up | Previous, next alert; the sound is in the options |

## Settings

- **Live alerts:** a banner appears while the app is open. The app checks Frigate every
  5 seconds. You can exclude cameras, objects and hours, and add a sound. The alert can also open its camera in full
  screen for 15, 30 or 60 seconds: this is off by default.
- **Camera order and display:** sort the cameras, or hide some. Nothing changes in Frigate.
- **PIN code:** off by default. With a code, the app asks for its 4 digits each time it opens, before showing any
  picture. The alerts disappear from the TV home screen, which anyone can see. The code only protects this app: if
  port 5000 is published, Frigate itself stays open on your network.
- **Frigate server:** the address and, if Frigate asks for them, the user name and the password.
- **System status:** the cameras, the disk and the load of Frigate, updated every 15 seconds. Cameras hidden on this TV are
  left out.
- **Language:** the same as the TV, or one of the six languages of the app. On a TV set to any other language, the app is
  in English.

The app does not use an accessibility service, because Google Play Protect blocks apps installed from outside the Play Store
that declare one. So it cannot react to a remote control key, or show anything on top of other apps.

## Frigate setup

- **Port 8971, with a password, or port 5000, without one.** The one you use must be published on the local network,
  for example with `- "8971:8971"` or `- "5000:5000"` in `docker-compose.yml`. Port 5000 gives full access to Frigate
  without a password: never expose it to the Internet.
- **go2rtc.** Live video requires the camera to be declared in `go2rtc.streams`. Otherwise, full screen
  shows still images, about two per second.
- **Several qualities.** Declare them in the camera's `live.streams` to choose between them in the options.
- **Events and alerts.** The app reads the ones from Frigate (0.14 or later). Video requires recording to be enabled
  in Frigate (`record`). Otherwise, the event's picture is shown. The activity count covers the alerts and detections
  of Frigate's *Review* page over 48 hours.
- Cameras that are disabled, or hidden from Frigate's dashboard, do not appear.

### Frigate with a password

1. Open *Settings > Frigate server*, or the first screen of the app.
2. Enter the address, the user name and the password of a Frigate user. A *viewer* account is enough to watch the
   cameras, and safer for a TV everyone uses. *Mark*, *Controls* and *Restart Frigate* need an *admin* account.
3. The first time, the app shows the fingerprint of Frigate's certificate and asks you to accept it. Frigate creates
   this certificate itself, so no TV knows it in advance. The app then accepts only that one, and your password is
   sent only once you have accepted.

If nothing else uses port 5000, you can stop publishing it: Frigate then asks everyone for a password.

The password is kept on the TV, encrypted when the TV allows it, and left out of backups. Frigate's own certificate
requires Android 10 or later. If you turned off TLS in Frigate, enter `http://192.168.1.10:8971`: the password then
travels unencrypted on your network.

## Troubleshooting

Look for the message shown on the TV. The Frigate settings mentioned here are made in its configuration;
restart Frigate after changing them.

### Connecting to Frigate

| Problem | What to do |
| --- | --- |
| *Nothing answers at…* | Check that Frigate is running, that the TV is on the same network (not on a guest Wi-Fi), and that port 5000, or 8971 with a password, is published in `docker-compose.yml`. From a phone on the same Wi-Fi, open `http://ADDRESS:5000` or `https://ADDRESS:8971`: if nothing appears, the problem is with Frigate or the network. |
| The app used to work and no longer finds Frigate | The server's IP address has probably changed. Correct it in *Settings > Frigate server*, and reserve a fixed address for the server in your router. |
| *Frigate requires a login at this address* | Enter the user name and the password of a Frigate user in *Settings > Frigate server*. |
| *Frigate refused the login* | Check the user name and the password by signing in to Frigate from a phone. After several failures, wait a minute: Frigate may block attempts for a while. |
| *The certificate of Frigate is new or has changed* | This is normal after reinstalling or updating Frigate. Open *Settings > Frigate server*, choose *Connect* and accept the new one. If you have changed nothing in Frigate, check first which device has this address. |
| *No secure connection at this address* | TLS is off in Frigate: enter the address with `http://` in front, as the message shows. Before Android 10, the TV cannot open Frigate's secure connection. |
| *… answers with an error. Frigate may be starting up* | Wait a minute: the app tries again by itself. If the message stays, look at the Frigate logs. |
| *… answers, but it is not the Frigate API* | Another device or service answers at this address. Check the IP address and the port. |
| *This address is not valid* | Enter only the address, without spaces, for example `192.168.1.10`. |

### Cameras and live video

| Problem | What to do |
| --- | --- |
| A camera is missing | See whether it is hidden in *Settings > Camera order and display*. If not, check in Frigate that it is enabled and present on the dashboard. |
| *Offline* on a tile | Frigate no longer receives a picture from this camera. Check its power, its network and its address in Frigate. |
| The recording disk is almost full in *System status* | This is normal: Frigate deletes the oldest recordings when it runs out of space. To use less, lower the retention periods in Frigate. |
| *Frigate did not give its status* | Frigate may be starting up or busy: the app asks again every 15 seconds. |
| *Detection off* or *Recording off* on a tile | Someone turned it off, here or in Frigate, or it is off in the configuration. Open the camera, then *Controls*. |
| *Frigate did not confirm the change*, or *did not accept the restart* | If the app signs in to Frigate, use an *admin* account. |
| A switch is back as before after a restart | Before version 0.18, Frigate goes back to its configuration each time it starts. |
| Frigate does not come back after *Restart Frigate* | Docker must start it again: add `restart: unless-stopped` in `docker-compose.yml`, then run `docker compose up -d` on the server. |
| *Images, camera missing from go2rtc* | Declare the camera in `go2rtc.streams`, with the same name as in Frigate. If the names differ, link them with `live.streams`. |
| *Images, live video unavailable* | The app retries on its own. If it lasts, open the camera in Frigate: if live doesn't work there either, fix the stream in go2rtc. If it does, choose another quality, or set the camera to H.264 without any "Smart" or "+" mode. |
| Live video stutters or is slow to start | Choose a lighter quality in the options, or connect the TV by cable. In the camera, set the I-frame interval to the number of frames per second. |
| No sound | Sound is off at first: turn it on in the options. If there is still none, the camera may not be sending AAC audio: add `#video=copy#audio=aac` to an `ffmpeg:` source in go2rtc. |
| In multi-view, some cameras show still images | The TV can't play that many videos at once. Show fewer cameras in *Settings > Live cameras together*, and declare a light stream in `live.streams`. |

### Events, alerts and recordings

| Problem | What to do |
| --- | --- |
| *Picture only, no video recording* | Frigate has not kept a video for this event. Enable `record` for this camera. |
| *Recording unavailable* | The event may be too recent: try again a minute later. If it is old, Frigate may already have deleted it. Also check that the video plays in Frigate. |
| *Nothing recorded at this time* | Frigate was not recording at that time, or has deleted the recording. To replay everything, set Frigate to continuous recording, and increase the retention period if your disk allows it. |
| No preview picture or no motion bars in *Replay* | Frigate has none for that time: recording was off, or the data was deleted. Replay still works without them. |
| *Events unavailable* | Check that Frigate is version 0.14 or later, and that it responds. |
| *No alert that day* in the day summary, or some visits are missing | The summary counts Frigate's *alerts*, not mere *detections*. Choose what creates an alert in Frigate, with `review.alerts.labels`. Alerts are deleted along with their recordings. |
| Forgotten PIN code | In the TV settings, clear the data of Frigate TV. You will have to enter the address and the settings again. |
| The camera does not open on an alert | Turn it on in *Settings > Live alerts > Open the camera in full screen*. It opens from the grid, the multi-view or another camera, not during the camera tour, a recording or the settings, nor within 5 seconds of using the remote. |
| No alert banner | The banner only appears while the app is open, and not during the camera tour. In *Settings > Live alerts*, check the cameras, the objects and the quiet hours. Also check that Frigate created an *alert* and not just a *detection*. |
| An alert watched on the TV stays unreviewed elsewhere | Since Frigate 0.16, each user has their own list. Without a password, the TV has its own. To share yours, sign the TV in with your own Frigate user. |
| A marked moment has no video, or does not appear in the alerts | Recording and alerts must be enabled for this camera in Frigate (`record`, `review.alerts`). Wait until the 60 seconds are over. |
| *Frigate could not keep this video* | There is no recording left at that time, or Frigate does not respond. Check the free space on its disk. |
| A kept video stays *In progress* | Frigate is preparing it. Wait, then reopen *Events > Kept videos*. |
| Playback stutters at × 4 or × 8 | The TV can't keep up. Go back to × 2, or record a lighter stream in Frigate. |
| No sound when playing faster | This is intended above × 2. |

### Installing and updating

| Problem | What to do |
| --- | --- |
| Google Play Protect blocks the installation | Versions 1.2 and 1.3 declared an access that Google refuses. Install version 1.4 or later, which no longer needs it. |
| The TV refuses unknown apps | In its settings, allow unknown sources for the app that opens the APK, or for Frigate TV if you update from within the app. |
| *GitHub does not respond* | Updating requires the Internet. Check the TV's connection, then try again. |
| *Installation failed*, or a conflict with the installed version | Try again, and free some space on the TV if it is short. If the installed version was built with another key, uninstall it first: you will have to enter the address and the settings again. |
| The app is in the wrong language | Open *Settings*, the last icon of the menu on the left of the grid, then the row that contains *Language*. *Settings* is called *Réglages* in French, *Einstellungen* in German, *Ajustes* in Spanish, *Impostazioni* in Italian and *Instellingen* in Dutch. |
| A translation sounds wrong | German, Spanish, Italian and Dutch have not been reviewed by native speakers yet. [Open an issue](https://github.com/PHILMOS/frigateToTv/issues) with the screen and the text you suggest. |
| A new version is not offered | The app checks every 6 hours. Open *Settings > Version* to check right away. |

### What the app cannot do

| Limit | Instead |
| --- | --- |
| No alert on top of another app | Turn on *Settings > Live alerts > Alerts on the TV home screen*, or leave the app open. |
| No alert row on the home screen with a PIN code | This is intended: the home screen can be seen without the code. |
| No alert row on the Google TV home screen | Google TV does not show these rows: open the app. On Android TV, check that the *Frigate alerts* channel is turned on in the home screen customisation. |
| No dedicated remote control key | An app such as *Button Mapper* can assign a key to Frigate TV. |

### Still not working

[Open an issue](https://github.com/PHILMOS/frigateToTv/issues) with the exact message, the app version (*Settings >
Version*), the Frigate version and the TV model. That page is public: do not post passwords or pictures from your
cameras.

## Building

You need JDK 17 or later and the Android SDK 35.

```sh
./gradlew :core:test :app:testDebugUnitTest :app:assembleRelease
```

The APK is in `app/build/outputs/apk/release/`. Without `keystore.properties`, it is signed with your computer's
debug key. Android refuses an update signed with a different key from the installed version.

To publish a version, increase `versionCode` and `versionName`, then replace `tv.apk` and `version.json` on the
`apk` branch: that is where the app looks for updates. In `version.json`, write `notes` in English and move the
previous version to the top of `history`: the app shows them before updating.

`tools/mock_frigate.py` simulates a Frigate server, to try the app without cameras.

To redo the screenshots on this page after changing a screen (requires Python, NumPy and OpenCV):

```sh
python3 tools/demo_scenes.py /tmp/scenes
SCENES=/tmp/scenes SCREENS="$PWD/docs/captures" ./gradlew :app:testDebugUnitTest --rerun --tests '*ReadmeScreens'
```

## License

[MIT](LICENSE)
