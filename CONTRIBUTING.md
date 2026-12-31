# Working on Molette

You're welcome to fork it, send a pull request or take it further. This page is the map. Building is explained in the [README](README.md#build).

## The parts

```
VolumeService ── the accessibility service: puts the parts together
 ├─ SpeakerControl ── keeps the speaker connected, knows its state, sends commands ──▶ speaker/
 ├─ Keys ──────────── decides what the remote's keys do
 └─ Overlay ───────── draws the bar, the panel and the badge over the film ─────────▶ overlay/

MainActivity ── the settings: the dial on the left, a page on the right ────────────▶ settings/
```

All of it is in `src/app/molette/tv/`:

| Where | What |
|---|---|
| `speaker/` | Finding speakers and talking to them. No Android here, apart from `Mdns`, so it can be tested on a computer. |
| `overlay/` | What's drawn over the film: the nine bars (`Bar`), the round for the sound modes (`Ring`), the panel, the badge, the notification for the sound format (`FormatNote`, `Logo`), and where they go (`Spot`). |
| `settings/` | One class per page, all made from `Page`. `Navigator` goes from one to another, and `Ui` makes the common pieces. |
| The folder itself | The two entry points above, and what everyone uses: `Prefs` (saved settings), `Buttons`, `Journal` (the log), `Look` (colors and fonts), `Lang`. `Playback` notices when a video starts. |
| `stubs/`, at the root | The parts of a newer Android that the app uses, only for the compiler. |

## Good to know

- **Two threads.** The speaker is only talked to on `SpeakerControl`'s own thread. Everything else, screens and state, is on Android's main one.
- **UPnP first.** `Speakers.open` tries UPnP, and falls back to Sonos's local API if it's turned off. `UpnpSpeaker` and `LocalSpeaker` are the two kinds of `Speaker`.
- **No lambdas in the app.** The tool that makes the APK, `dx`, is older than they are. Tests can use them.
- **Names that can't change.** `VolumeService` and its package, or Android turns the service off on an update. The names in `Prefs` and `Buttons.KEYS`, or people lose their settings.
- **No dependencies**, and no Internet access beyond the home network. Please keep it that way.

## How to…

- **Add a brand:** another `Speaker`, opened from `Speakers.open`.
- **Add a bar style:** a constant, a size and a `case` in `Bar`, and its name in the `styles` list of both `strings.xml`.
- **Add a language:** a `res/values-xx/strings.xml`, its code in `Lang.ALL`, and its name in the `languages` list of the others.
- **Add a settings page:** a class made from `Page`, and a `link` to it from its parent.

## Tests

`./build.sh` runs them first, and stops if one fails. They talk to pretend speakers: `FakeUpnp` and `FakeLocal`. The screens have no tests here, so try them on a TV box.
