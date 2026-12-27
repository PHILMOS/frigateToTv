# frigateToTv

**English** · [Français](README.fr.md)

An Android TV app to watch your [Frigate](https://github.com/blakeblackshear/frigate) cameras on a television on
your local network. There is no limit on the number of cameras.

Independent project, not affiliated with Frigate, Inc.

[Guided tour](#guided-tour) · [Install](#install-the-apk-on-your-tv) · [Remote control](#using-the-remote) · [Troubleshooting](#troubleshooting)

![The camera grid, with the latest alerts at the top and the cameras below](docs/captures/mosaique.jpg)

> **The app's interface is in French only for now.** This page gives the French label next to its English meaning
> wherever you need it.

*The cameras on this page are fictional: they are drawings, displayed by the app's real screens.*

## Guided tour

### Camera grid

This is the start screen, shown above. The arrows select a camera and OK opens it in full screen. At the top, the app
counts the activity of the last 2 days and shows the 10 latest alerts. The ones you haven't watched yet are
labelled *Nouveau* (new). The *Alertes* button hides or shows this strip.

### One camera in full screen

![The Garden camera live, with its buttons and recent events](docs/captures/camera.jpg)

Left and right move from one camera to the next. OK opens the buttons: *Revoir* (replay), *Zoom*, *Ronde* (camera
tour) and sound. Down leads to this camera's recent events, and OK plays their recording.

### An alert comes in

![A banner announces a person at the gate](docs/captures/alerte.jpg)

While the app is open, a banner announces each new alert. OK opens the camera, Back closes the banner.

### Replay what happened

![The Entrance camera in replay, with the timeline of the day and the options](docs/captures/revoir.jpg)

*Revoir* goes back in time through the recordings. The timeline shows the day's alerts: down and up jump from one
to the next, left and right move by 30 seconds. Hold OK to change the speed, keep the video in Frigate, zoom or
mute the sound.

### All events

![Events from all cameras, with the filters](docs/captures/evenements.jpg)

The filters select the camera, the object and the day. The first one switches between events, alerts, unseen alerts
and kept videos.

### Several cameras at once

![Four live cameras on the same screen](docs/captures/multi-vue.jpg)

*Multi-vue* shows two or four live cameras. The others are on the next pages.

### Choose which cameras to show

![The list of cameras, with one shown first and one hidden](docs/captures/cameras.jpg)

In the settings, OK puts a camera first or hides it on this TV.

## Features

- Reads the list of cameras from Frigate, in the order set in Frigate.
- Shows them in a scrolling grid. Each visible tile refreshes about once per second.
- Opens a camera in full screen with live video (H.264 or H.265, with sound).
- Shows the activity count for the last 2 days and the 10 latest alerts, as videos, above the grid.
- Marks unseen alerts. Playing an alert marks it as reviewed, in Frigate too.
- Filters events and alerts by camera, object and day.
- Shows a camera's recent events when you open it, and plays their recording.
- Announces new alerts with a banner while the app is open.
- Lets you put cameras first, or hide them on this TV.
- Goes back in time on a camera through Frigate's recordings, with a timeline of the day's alerts.
- Plays recordings in slow motion or up to 8 times faster.
- Keeps a video in Frigate's *Export* page, safe from automatic deletion, and plays it back.
- Zooms in on part of the picture, live or in recordings.
- Cycles through the cameras in full screen, with a duration you choose.
- Starts on the grid, the multi-view, the camera tour or a single camera.
- Shows two or four live cameras together.
- Shows the latest alerts on the Android TV home screen (not on the Google TV one).
- Updates itself from within the app.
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

On first launch, the app asks for the address of Frigate (*Adresse de Frigate*). Enter the IP address of your server, for
example `192.168.1.10`, then choose *Se connecter* (connect). Port 5000 is added if you don't give one.

## Using the remote

| Screen | Key | Effect |
| --- | --- | --- |
| Address | OK | Connect |
| Grid | Arrows | Select a camera, scroll |
| Grid | OK | Open the camera in full screen |
| Grid | Up from the first row | Latest alerts, then the buttons *Alertes* (shows or hides their strip), *Événements* (events), *Multi-vue* (multi-view) and *Réglages* (settings) |
| Alerts | OK | Play the recording |
| New alert banner | OK, Back | Open the camera, close the banner |
| Full screen | Left, right | Previous, next camera |
| Full screen | Down | Go to the camera's events |
| Full screen | OK, up | Options: replay, zoom, tour, sound, quality |
| Full screen | Back | Return to the grid |
| Events | Left, right | Newer, older event |
| Events | OK | Play the recording |
| Options, events | Back | Return to live |
| Recording | Left, right | Back, forward 5 seconds |
| Replay | Left, right | Back, forward 30 seconds; hold the key to go faster |
| Replay | Down, up | Previous, next alert |
| Multi-view | Arrows, OK | Select a camera or another page, open it in full screen |
| Recording, replay | OK | Pause |
| Recording, replay | Hold OK, or Menu | Options: *Vitesse* (speed), *Garder* (keep), *Zoom*, sound |
| Zoom | Arrows, OK, Back | Move the picture, change the magnification (2 to 4 times), leave |
| Recording | Up | Sound |

## Settings

- ***Alertes en direct* (live alerts):** a banner appears while the app is open. The app checks Frigate every
  5 seconds. You can exclude cameras, objects and hours, and add a sound.
- ***Caméras affichées* (cameras shown):** normal, first or hidden. Nothing changes in Frigate.

The app does not use an accessibility service, because Google Play Protect blocks apps installed from outside the Play Store
that declare one. So it cannot react to a remote control key, or show anything on top of other apps.

## Frigate setup

- **Port 5000.** The app uses Frigate's unauthenticated access. This port must be published on the local
  network, for example with `- "5000:5000"` in `docker-compose.yml`. It gives full access to Frigate without a
  password: never expose it to the Internet.
- **go2rtc.** Live video requires the camera to be declared in `go2rtc.streams`. Otherwise, full screen
  shows still images, about two per second.
- **Several qualities.** Declare them in the camera's `live.streams` to choose between them in the options.
- **Events and alerts.** The app reads the ones from Frigate (0.14 or later). Video requires recording to be enabled
  in Frigate (`record`). Otherwise, the event's picture is shown. The activity count covers the alerts and detections
  of Frigate's *Review* page over 48 hours.
- Cameras that are disabled, or hidden from Frigate's dashboard, do not appear.

## Troubleshooting

Look for the message shown on the TV. The Frigate settings mentioned here are made in its configuration;
restart Frigate after changing them.

### Connecting to Frigate

| Problem | What to do |
| --- | --- |
| *Rien ne répond à…* (nothing answers at…) | Check that Frigate is running, that the TV is on the same network (not on a guest Wi-Fi), and that port 5000 is published in `docker-compose.yml`. From a phone on the same Wi-Fi, open `http://ADDRESS:5000`: if nothing appears, the problem is with Frigate or the network. |
| The app used to work and no longer finds Frigate | The server's IP address has probably changed. Correct it in *Réglages > Serveur Frigate* (settings, Frigate server), and reserve a fixed address for the server in your router. |
| *Frigate demande une connexion à cette adresse* (Frigate requires a login at this address) | You are using port 8971, which is password protected. Use port 5000. |
| *… répond, mais ce n'est pas l'API de Frigate* (… answers, but it is not the Frigate API) | Another device or service answers at this address. Check the IP address and the port. |
| *Cette adresse n'est pas valide* (this address is not valid) | Enter only the address, without spaces, for example `192.168.1.10`. |

### Cameras and live video

| Problem | What to do |
| --- | --- |
| A camera is missing | See whether it is hidden in *Réglages > Caméras affichées* (settings, cameras shown). If not, check in Frigate that it is enabled and present on the dashboard. |
| *Hors ligne* (offline) on a tile | Frigate no longer receives a picture from this camera. Check its power, its network and its address in Frigate. |
| *Images, caméra absente de go2rtc* (images, camera missing from go2rtc) | Declare the camera in `go2rtc.streams`, with the same name as in Frigate. If the names differ, link them with `live.streams`. |
| *Images, direct indisponible* (images, live unavailable) | The app retries on its own. If it lasts, open the camera in Frigate: if live doesn't work there either, fix the stream in go2rtc. If it does, choose another quality, or set the camera to H.264 without any "Smart" or "+" mode. |
| Live video stutters or is slow to start | Choose a lighter quality in the options, or connect the TV by cable. In the camera, set the I-frame interval to the number of frames per second. |
| No sound | Sound is off at first (*Son coupé*): turn it on in the options. If there is still none, the camera may not be sending AAC audio: add `#video=copy#audio=aac` to an `ffmpeg:` source in go2rtc. |
| In multi-view, some cameras show still images | The TV can't play that many videos at once. Switch to two cameras in *Réglages > Caméras en direct ensemble* (settings, live cameras together), and declare a light stream in `live.streams`. |

### Events, alerts and recordings

| Problem | What to do |
| --- | --- |
| *Image seule, sans enregistrement vidéo* (picture only, no video recording) | Frigate has not kept a video for this event. Enable `record` for this camera. |
| *Enregistrement indisponible* (recording unavailable) | The event may be too recent: try again a minute later. If it is old, Frigate may already have deleted it. Also check that the video plays in Frigate. |
| *Rien d'enregistré à cette heure* (nothing recorded at this time) | Frigate was not recording at that time, or has deleted the recording. To replay everything, set Frigate to continuous recording, and increase the retention period if your disk allows it. |
| *Événements indisponibles* (events unavailable) | Check that Frigate is version 0.14 or later, and that it responds. |
| No alert banner | The banner only appears while the app is open. In *Réglages > Alertes en direct* (settings, live alerts), check the cameras, the objects and the quiet hours. Also check that Frigate created an *alert* and not just a *detection*. |
| An alert watched on the TV stays unreviewed elsewhere | Since Frigate 0.16, each user has their own list. The TV is not logged in, so it has its own. |
| *Frigate n'a pas pu garder cette vidéo* (Frigate could not keep this video) | There is no recording left at that time, or Frigate does not respond. Check the free space on its disk. |
| A kept video stays *En cours* (in progress) | Frigate is preparing it. Wait, then reopen *Événements > Vidéos gardées* (events, kept videos). |
| Playback stutters at × 4 or × 8 | The TV can't keep up. Go back to × 2, or record a lighter stream in Frigate. |
| No sound when playing faster | This is intended above × 2. |

### Installing and updating

| Problem | What to do |
| --- | --- |
| Google Play Protect blocks the installation | Versions 1.2 and 1.3 declared an access that Google refuses. Install version 1.4 or later, which no longer needs it. |
| The TV refuses unknown apps | In its settings, allow unknown sources for the app that opens the APK, or for Frigate TV if you update from within the app. |
| *GitHub ne répond pas* (GitHub does not respond) | Updating requires the Internet. Check the TV's connection, then try again. |
| *L'installation a échoué* (installation failed), or a conflict with the installed version | Try again, and free some space on the TV if it is short. If the installed version was built with another key, uninstall it first: you will have to enter the address and the settings again. |
| A new version is not offered | The app checks every 6 hours. Open *Réglages > Version* (settings, version) to check right away. |

### What the app cannot do

| Limit | Instead |
| --- | --- |
| No alert on top of another app | Turn on *Réglages > Alertes en direct > Alertes sur l'accueil de la TV* (alerts on the TV home screen), or leave the app open. |
| No alert row on the Google TV home screen | Google TV does not show these rows: open the app. On Android TV, check that the *Alertes Frigate* channel is turned on in the home screen customisation. |
| No dedicated remote control key | An app such as *Button Mapper* can assign a key to Frigate TV. |

### Still not working

[Open an issue](https://github.com/PHILMOS/frigateToTv/issues) with the exact message, the app version (*Réglages >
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
`apk` branch: that is where the app looks for updates.

`tools/mock_frigate.py` simulates a Frigate server, to try the app without cameras.

To redo the screenshots on this page after changing a screen (requires Python and Pillow):

```sh
python3 tools/demo_scenes.py /tmp/scenes
SCENES=/tmp/scenes SCREENS="$PWD/docs/captures" ./gradlew :app:testDebugUnitTest --tests '*ReadmeScreens'
```

## License

[MIT](LICENSE)
