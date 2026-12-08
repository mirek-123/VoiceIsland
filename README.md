# Voice Island

<p align="center">
  <img src="docs/images/promo.gif" width="360" alt="Promo: the voice island opening for Xiao Ai and Gemini, the jelly pull, the widgets and the settings">
  <br>
  <a href="https://github.com/mirek-123/VoiceIsland/raw/main/docs/images/promo.mp4"><b>⬇ Download it as a video with sound</b></a>
</p>

An iOS 27-style voice island for Android. When your assistant opens (Xiao Ai, the Gemini overlay, or
any app you pick), a liquid-glass bubble grows out of the camera cutout. Light strands inside it react
to your voice and to the assistant's.

No root needed. Built and tested on a Redmi Note 12 Turbo with HyperOS 3.

<p>
  <img src="docs/images/main.png" width="30%" alt="Main settings page">
  <img src="docs/images/look.png" width="30%" alt="Look page">
  <img src="docs/images/glass.png" width="30%" alt="Glass page">
</p>
<p>
  <img src="docs/images/home.png" width="30%" alt="Liquid-glass widgets on the home screen">
  <img src="docs/images/widgets.png" width="30%" alt="Widgets page">
  <img src="docs/images/assistants.png" width="30%" alt="Assistants page">
</p>
<p>
  <img src="docs/images/editlook.png" width="30%" alt="Edit look page with every glass setting">
  <img src="docs/images/share.png" width="30%" alt="Sharing a look as a QR code">
  <img src="docs/images/setup.png" width="30%" alt="First-start setup guide with check marks">
</p>
<p>
  <img src="docs/images/update.png" width="30%" alt="Update sheet: a glass card with the new version, its size, what's new, Later and Update now">
  <img src="docs/images/updates.png" width="30%" alt="Advanced page with the Updates section: Automatic, Ask first or Off">
</p>

<p align="center">
  <img src="docs/images/bounce.gif" width="400" alt="Holding and flinging the bubble: it swells, stretches and wobbles back, with a rainbow edge">
</p>

## Features

- **Strands light:** a port of React Bits Strands, with 16 colour themes and adjustable shape, light and speed.
- **Liquid glass:** the bubble bends and blurs the wallpaper behind it in real time (needs Shizuku), and stretches like jelly when you pull it. Without Shizuku it is frosted glass over Android's own blur. Under Glass, **Behind the island** picks Liquid glass, Android blur (blur only, no Shizuku needed) or Off. Five glass kinds (Strands lens, 3D glass, ClearPDF Glass, iOS 27, which goes from Clear to Tinted, and Tab glass, the pressed blob of ClearPDF's sliding tab bar) with sliders for refraction, chromatic aberration, rim, vibrancy, brightness, edge depth and shadow, plus tint and rim colours. Each kind has its own options (Strands: Lens curve, Light inside the glass, Haze; 3D glass: Glass density, Thickness, Reflection; ClearPDF: Lens height, Depth effect, Highlight width; Tab glass: Lens strength, Inner shadow, Glow under). Presets (Default, Apple, Clear, Frosted, Dark, Vivid) set the whole look in one tap, including each kind's options; save, rename and delete your own. Light follows tilt, off by default, moves the island's light as you tilt the phone; its slider sets how far (up to 200 %).
- **Rainbow edge and bounce:** the chromatic aberration splits the colours wherever the glass bends the picture, as a soft rainbow fringe; **ClearPDF colour aberration** makes it wider, in vivid prism bands, as on ClearPDF's sliding tab blob, in every glass kind. **Bounce style** picks Original (the bubble stretches as you pull it and wobbles back) or ClearPDF (it also swells while you hold it and stretches the way you fling it); the Bounce slider sets how much it wobbles. **Open bounce** (off by default) makes it overshoot a little as it grows out of the camera, and **Finger glint** (off by default) puts a soft light under your finger while you drag it.
- **Edit and share looks:** **Edit look** has every glass setting on one page with a live preview, and saves or updates your presets. Any preset can be shared as a QR code, a link or a short code; scanning the QR with the camera, or **Import look…**, brings it into Voice Island.
- **Thinking animation:** while the assistant works out an answer, the strands dim and two comets circle the rim.
- **Assistants:** Xiao Ai, Gemini (its floating panel, not Google Search; tested on MIUI 14 when held on the power button), or any installed app.
- **Shapes and sound:** iPhone island or iPad/Mac-style orb, and an optional launch sound (four synthesised styles, the Siri chime, or your own file).
- **Home-screen widgets** in liquid glass that bends and blurs your real wallpaper (needs Shizuku; frosted glass without it, or when turned off), light or dark with your phone. Optional **Live** glass follows an animated or moving wallpaper 1–5 times a second while the widgets are on screen. Settings in their own **Widgets** page:
  - **Theme (2×2):** the island in your colours, with glass buttons that go through the themes.
  - **Orb (2×2):** a glass orb on your wallpaper that opens your assistant.
  - **Switch (2×1):** turns the island on or off; a slider sets how frosted it is.
  - **Animations:** changing the theme pops the new one in. A slow idle animation is available too, off by default.
- **Setup guide and error log:** a short guide on first start walks through the accessibility service, Shizuku and your assistant, with a check mark per step (open it again from Setup or Advanced). **Advanced → Error log** keeps the failures the app recovered from, with Copy and Share, to send with a bug report.
- **Automatic updates:** Voice Island looks for a new release on GitHub once a day and when you open it. A glass sheet shows the new version and what's new, with **Later** and **Update now**. Under **Advanced → Updates**, **Automatic** downloads updates while you're not using Voice Island, **Ask first** sends a notification, and **Off** never checks. Every download must be Voice Island, signed with the same key and newer before it installs. With Shizuku, updates install on their own. Without it, HyperOS's installer asks you to confirm each one.
- **Settings in the iOS 27 style:** liquid-glass switches and sliders you can grab and stretch, ClearPDF's glass tab bar, and predictive back with a blur. How the controls feel (lens, press size, stretch, speed, colour split, highlight) is adjustable under Glass.

## Requirements

- Android 13 or newer.
- **Accessibility service:** required. It is used only to notice which app owns the window on screen; no screen text is read or stored.
- **[Shizuku](https://shizuku.rikka.app/):** optional. It is needed for the live lens glass, the liquid-glass widgets and to hide HyperOS's own island while Xiao Ai is open. Without it, the bubble is frosted glass over Android's blur (or its own glass body when Android's blur is off, e.g. in battery saver), and the widgets are frosted glass.
- **Microphone:** optional. It makes the strands react to your voice. Audio never leaves the phone.

## Install

1. Download the APK from [Releases](../../releases) and install it.
2. Open Voice Island: the setup guide turns on the accessibility service (or do it under **Setup**). If Android greys the service out, open App info → ⋮ → *Allow restricted settings* first.
3. Optional: install Shizuku, start it, and tap **Set up** next to Shizuku.
4. On HyperOS / MIUI: set Voice Island to **Autostart** and **Battery saver → No restrictions**, so the system doesn't stop it.
5. Later versions come through **Advanced → Updates**; the first one asks once to let Voice Island install apps.

## Known limits

- **Gemini:** Gemini's own panel stays visible. The bubble appears above it at the top of the screen.
- **Other assistants:** Bixby and similar assistants work through **Assistants → Other apps**. Then the bubble shows whenever that app has a window on screen.
- **Hiding the system island:** this works only with Xiao Ai on HyperOS.

## Build

```sh
./gradlew :app:assembleRelease
```

The build needs JDK 17+ and the Android SDK (compileSdk 36). Builds are signed with the debug key
unless `app/siri-island.keystore` exists.

## Credits

See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md): React Bits Strands (MIT + Commons Clause),
Kyant0's AndroidLiquidGlass, Chethan616's ClearPDF, the Shizuku API, AndroidHiddenApiBypass and ZXing (Apache 2.0).

Voice Island is not affiliated with Apple, Xiaomi or Google. Siri and iOS are trademarks of Apple
Inc.; Xiao Ai is a trademark of Xiaomi; Gemini is a trademark of Google LLC.

## Licence

The code and the assets (promo, screenshots, icons, widget artwork, launch sounds) are all rights
reserved. You can read the code and build the app for yourself, but to reuse any of it, ask first by
opening an issue titled "Permission request". Details in [LICENSE.md](LICENSE.md).
