<img src="icon_512.png" width="112" align="right" alt="Molette icon">

# Molette: your soundbar's real volume, on your TV

[![ko-fi](https://ko-fi.com/img/githubbutton_sm.svg)](https://ko-fi.com/tcsevens)

Many TVs only show a "+" or a "−" when the sound goes through HDMI ARC, and a TV box's own bar often stays stuck at maximum. Molette asks the soundbar itself and shows the real level, from 0 to 100, over whatever you're watching.

It's made for Sonos soundbars and Android TV / Google TV boxes. No account, no cloud, no ads.

![The volume bar over a film](docs/bar.png)

## Features

- **The real volume**, even when it's changed by another remote or the Sonos app.
- **Ten bar styles**, with or without the number, in nine places on the screen.
- **Night Sound and Speech Enhancement** over a film: hold OK while the bar is on screen, then use left, right and OK. A small ring shows which ones are on.
- **Audio stream**: a small notification for what the soundbar gets, such as Dolby Atmos, 5.1, DTS, multichannel PCM or stereo, and its logo in the bar. It shows for every video, or only when it changes. Each one can be turned off. Sonos only, with UPnP on.
- **Volume limit**: lowers the Sonos's maximum and spreads the whole bar over the volumes you really use. It's saved in the Sonos, applies to everything it plays, and stays if you uninstall the app. Setting it needs UPnP, which is on by default in the Sonos app.
- **Remote buttons**: give mute, sleep, a sound mode or opening an app to a button you don't use. If your box passes volume keys on to apps, Molette also sends them to the soundbar, 1 to 10 steps per press.
- **English and French.**

| | |
|---|---|
| ![Night Sound and Speech Enhancement over a film](docs/panel.png) | ![Home screen](docs/home.png) |
| ![Bar styles](docs/styles.png) | ![Volume limit](docs/limit.png) |

## How it works

```
Remote ──▶ TV or box ──▶ Sonos soundbar
                              │  "volume is now 34"
                              ▼
                     Molette, on the box ──▶ bar over the film
```

1. **Finding the soundbar.** Molette looks for a Sonos on your home network (SSDP and mDNS). You can also pick it from a list or type its IP address.
2. **Listening.** It subscribes to the soundbar's volume announcements, so the bar appears however the volume was changed. Nothing leaves your network.
3. **Drawing.** An Android accessibility service draws the bar over other apps. The same service can receive the remote's keys.
4. **Talking back.** Volume, mute, sound modes and the volume limit are sent straight to the soundbar.

Molette speaks UPnP first. If UPnP is turned off in the Sonos app, it switches to Sonos's local websocket by itself, for everything but setting the volume limit and showing the sound format.

The Sonos doesn't announce the sound format, so Molette asks for it every few seconds while the box is awake. It also looks as soon as an app on the box starts to play something. The notification comes a second or two later.

## What you need

- **An Android TV or Google TV box** with Android 8 or later, on the same network as the soundbar.
- **A remote that controls the soundbar itself.** You can set it up in the Sonos app, in the room's TV settings. To check: the volume in the Sonos app has to move when you press + or −. If the remote only changes the box's own volume, you'll see the box's bar instead of Molette's.

## Compatibility

| Speaker | Status |
|---|---|
| Sonos Beam (Gen 2) | Tried, on a Xiaomi TV Box S (3rd Gen) with Android 14 |
| Other Sonos connected to a TV: Arc, Ray, Playbar, Playbase, Amp… | Should work: same protocol, not tried yet |
| Other brands with UPnP `RenderingControl` | Experimental, never tried on a real device. Pick it in **Speaker > Search** |

Good to know:

- **Volume keys.** On some setups the remote talks straight to the TV, and its volume keys never reach the box. The bar still shows the right volume, but "Volume per press" has no effect on the remote.
- **Without UPnP.** The volume, mute and sound modes work on a Beam with UPnP turned off. The volume limit is shown but grayed out, as the Sonos only lets UPnP change it. Turn UPnP on in the Sonos app to set it: it stays when you turn UPnP off again. The sound format needs UPnP all the time.
- **Sound modes** are only on Sonos home theater speakers. On others they're grayed out.
- **Power button.** Android never passes the real one on to apps. Another button can put the box to sleep (Android 9 or later), which turns the TV off if HDMI-CEC is set up for it.
- **Holding OK.** A short press on OK still goes to the app you're watching. Before Android 13, that app also gets the long one.

## Install

1. **Download** the APK from the [latest release](https://github.com/tcsevens/Molette/releases/latest).
2. **Put it on the box.** The easy way is a file manager with network transfer, such as **File Manager +** from the Play Store:
   - On the box, open File Manager + and choose **Access from network**. It shows an address.
   - On a computer on the same network, open that address in the file explorer and copy the APK into the `Download` folder.

   You can also download the APK straight on the box with a web browser, or use a USB stick.
3. **Install it.** In the file manager, open the APK and choose **Install**. The first time, Android asks you to allow the file manager to install apps.
4. **Open Molette.** It shows how to turn on its accessibility service, then opens the right settings.

To update, install the new APK over the old one. Your settings stay.

Coming from 1.0.1 or earlier: uninstall the old Molette first. The app has a new package name, `app.molette.tv`, so Android sees it as another app, and two of them would show two bars.

<details>
<summary>Android refuses to turn the accessibility service on ("Restricted setting")</summary>

Android 13 and later can block this for apps installed from a file. From a computer with [ADB](https://developer.android.com/tools/adb), with debugging turned on in the box's developer options:

```bash
adb connect BOX_ADDRESS:5555
adb shell appops set app.molette.tv ACCESS_RESTRICTED_SETTINGS allow
```

Then turn the service on again.

</details>

## Privacy

- The accessibility service draws the bar and receives keys. It can't read what's on the screen.
- Only the volume keys and the buttons you choose are used and logged. OK, the arrows and Back are used only while the bar or its sound mode panel is on screen, and aren't logged.
- Nothing is sent over the Internet.
- The log contains local IP addresses. It can be read on your network only while its QR code is on screen, and it's only emailed if you send it yourself.

## Something wrong?

Open **About and support > Log**, scan the QR code with your phone, then [open an issue](https://github.com/tcsevens/Molette/issues) or send the log by email from that page. An issue is public: remove anything you'd rather keep to yourself.

## Build

Plain Java, no Gradle, no dependencies. On Ubuntu:

```bash
sudo apt install default-jdk aapt apksigner zipalign dalvik-exchange libandroid-23-java
./build.sh
```

The tests run before the build. The first run makes `signing.jks`, your signing key: keep it, and don't publish it. An APK signed with another key can't update the one from Releases.

Want to change something, add a brand or take the project further? [CONTRIBUTING.md](CONTRIBUTING.md) is the map of the code.

## Support

Molette is free. If it's useful to you, you can [buy me a coffee on Ko-fi](https://ko-fi.com/tcsevens). A star, an idea or a bug report helps too.

## Credits

Inspired by [Look Hear](https://github.com/Fofer/look-hear). Built on code from [Pochette](https://github.com/tcsevens/Pochette), my other app. QR codes use [Project Nayuki's method](https://www.nayuki.io/page/qr-code-generator-library) (MIT).

## License

[MIT](LICENSE): use it in anything you like, as long as you keep the copyright notice and the license text. If you reuse it, I'd love to hear about it, and a link back would be appreciated. That's a request, not a condition.

An independent project, not affiliated with or endorsed by Sonos. Sonos is a trademark of Sonos, Inc., Dolby and Dolby Atmos of Dolby Laboratories, and DTS of DTS, Inc. Their logos only name the sound that your soundbar gets. They come from [Simple Icons](https://simpleicons.org) (CC0) and [Custom Brand Icons](https://github.com/elax46/custom-brand-icons) (MIT).
