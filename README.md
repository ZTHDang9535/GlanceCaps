<p align="center">
  <img src="docs/icon.png" width="120" alt="GlanceCaps icon" />
</p>

<h1 align="center">GlanceCaps</h1>
<p align="center"><em>Everything important, at a glance.</em></p>

<p align="center">
  <img src="https://img.shields.io/github/v/release/ZTHDang9535/GlanceCaps?style=flat-square&label=version&color=blue" alt="Version" />
  <img src="https://img.shields.io/badge/language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/github/stars/ZTHDang9535/GlanceCaps?style=flat-square" alt="Stars" />
  <img src="https://img.shields.io/github/forks/ZTHDang9535/GlanceCaps?style=flat-square" alt="Forks" />
  <img src="https://img.shields.io/github/downloads/ZTHDang9535/GlanceCaps/total?style=flat-square&color=brightgreen" alt="Downloads" />
</p>

<p align="center">
  <a href="https://rookieenough.github.io/Orion-Data/app/?id=glancecaps">
    <img src="https://raw.githubusercontent.com/RookieEnough/Orion-Store/refs/heads/main/assets/orion-badge.png" alt="Get it on Orion Store" />
  </a>
</p>

## What it's for

GlanceCaps puts useful information right on your screen, so you can check it without opening a single app. It's designed to feel like part of the system, not a bolt-on.

It's built for Xiaomi phones on **HyperOS 3.3 and above**, using Xiaomi's HyperIsland. On other Android devices, it falls back to Android 16 Live Update notifications. They look plainer, but they do the same job.

## Modules

| Module | What it does |
|---|---|
| **Charging** | Shows charging power, battery percentage and time until full |
| **Temperature** | Battery temperature, and can merge into the charging island |
| **Steps** | Step count with goal progress and plenty of styling options |
| **Connectivity** | Wi-Fi, Bluetooth and Airplane mode changes, similar to DND or Silent mode |
| **Matchday** | Live scores for a match you pick, from a short list of leagues |
| **Weather** | Current conditions, temperature and weather alerts for your city |
| **Calls** | Turns any calling app into a Mi Dialer-style island |
| **Pinned Island** | A permanent island, like on iOS, for custom home screen setups. It includes **Lock screen island** and **Privacy indicators** sub-modules |
| **RAM** | Shows how much memory your device is using |
| **Music Lyrics** | Shows lyrics while music plays, pulled from several sources |
| **Notifications** | Mirrors chat and app notifications to the island, with an optional icon-only mode, plus a Downloads island |

### Pinned Island sub-modules

- **Pinned island:** the always-on island, with text, icons, colours and outline options.
- **Lock screen island:** a lock icon on the lock screen that turns into an unlocked icon when you unlock. With Face scan, the face shakes its head and tucks into the camera, then pops back up on unlock.
- **Privacy indicators:** a green dot when an app uses the camera and a yellow dot for the microphone. You can choose the side, colours and size.

## Screenshots

<p align="center">
  <img src="docs/screenshots/modules.jpg" width="220" alt="Modules" />
  <img src="docs/screenshots/charging-page.jpg" width="220" alt="Charging page" />
  <img src="docs/screenshots/settings.jpg" width="220" alt="Settings" />
  <img src="docs/screenshots/about.jpg" width="220" alt="About" />
</p>

<p align="center">
  <img src="docs/screenshots/pinned-island.jpg" width="220" alt="Pinned Island" />
  <img src="docs/screenshots/lock-screen-island.jpg" width="220" alt="Lock screen island" />
  <img src="docs/screenshots/privacy-indicators.jpg" width="220" alt="Privacy indicators" />
  <img src="docs/screenshots/mirror-notifications.jpg" width="220" alt="Mirror notifications" />
</p>

<p align="center">
  <img src="docs/screenshots/steps-page.jpg" width="220" alt="Steps" />
  <img src="docs/screenshots/weather-page.jpg" width="220" alt="Weather" />
  <img src="docs/screenshots/calls-page.jpg" width="220" alt="Calls" />
  <img src="docs/screenshots/downloads-page.jpg" width="220" alt="Downloads" />
</p>

<p align="center">
  <img src="docs/screenshots/island-charging-fast.png" width="420" alt="Charging island" />
  <img src="docs/screenshots/island-steps-expanded.png" width="420" alt="Steps island expanded" />
</p>

<p align="center">
  <img src="docs/screenshots/island-weather.png" width="420" alt="Weather island" />
  <img src="docs/screenshots/island-weather-expanded.png" width="420" alt="Weather island expanded" />
</p>

## Installation

1. Download the APK from the [Releases](../../releases) page.
2. Install it. If your phone asks, allow installs from your browser or file manager.
3. Open GlanceCaps and go to **Settings → Status**. It lists anything that still needs permission.
4. On Xiaomi phones, allow the island permission and turn on **autostart**. Without it, HyperOS will close the service in the background.
5. Turn on the modules you want from the **Modules** tab. Some ask for permissions the first time, such as activity recognition for steps or location for weather.

## OS support

| Android OS | Status |
|---|---|
| HyperOS 3.3+ | Supported. Recommended for the full native experience |
| ColorOS 16 | Supported via Android Live Updates. Officially tested |
| OneUI 8 | Not supported natively (use Custom Island instead)|
| PixelUI 16 | Not supported natively (use Custom Island instead)|
| XOS, HiOS, OriginOS, Android 15 and below | Not supported natively (use Custom Island instead)|

## Settings notes

- **Appearance:** choose Miuix or Material You, and turn on the HyperOS 4 style for glass tabs, top bars and menus. Glass needs **Advanced textures** on and Android 13 or newer.
- **Accessibility service:** the lock screen unlock indicator (in Face scan mode), and privacy dots on phones without Super Island, need the accessibility service.

## API keys

Most sources work without a key. A few need one:

- **AccuWeather, OpenWeatherMap, WeatherAPI.com:** paste your own key in the field under the weather source picker.
- **API-Football (Matchday):** paste your own free key from api-football.com.

Keys are saved on your device and only sent to the service they belong to. Nothing else gets them.

## Limitations

- **Island padding on HyperOS:** Xiaomi's padding rules are hard to predict. If the island looks off, adjust the padding in each module's settings.
- **Some sources may fail:** free data sources can change or go down without warning. If a weather or match source shows nothing, try another from the dropdown.
- **Matchday coverage** varies by league and source. API-Football is the most complete.
- **Weather alerts** use global feeds, so some local warnings may not show up.
- **Location for privacy dots:** Android doesn't let apps see which app is using location, so only the camera and microphone are supported.

## Credits

**Icons**
- [Material Symbols](https://github.com/google/material-design-icons) by Google, Apache 2.0
- [Material Design Icons](https://github.com/Templarian/MaterialDesign) by Pictogrammers, Apache 2.0
- [Simple Icons](https://simpleicons.org) for the Reddit, TikTok, YouTube and Discord logos, CC0

**UI and effects**
- [Miuix](https://github.com/compose-miuix-ui/miuix) for the HyperOS 4 style components, Apache 2.0
- [Haze](https://github.com/chrisbanes/haze) by Chris Banes, Apache 2.0, for blur effects
- [Jetpack Compose](https://developer.android.com/jetpack/compose), Material 3 and AndroidX, Apache 2.0
- [kotlinx.coroutines](https://github.com/Kotlin/kotlinx.coroutines), Apache 2.0
- [Health Connect client](https://developer.android.com/health-and-fitness/health-connect), Apache 2.0

**Data sources**
- [Open-Meteo](https://open-meteo.com), [MET Norway](https://api.met.no), [wttr.in](https://wttr.in)
- [GDACS](https://www.gdacs.org), [USGS Earthquake Hazards](https://earthquake.usgs.gov), [US National Weather Service](https://www.weather.gov)
- [API-Football](https://www.api-football.com), [TheSportsDB](https://www.thesportsdb.com), [ESPN](https://www.espn.com) and [SofaScore](https://www.sofascore.com) endpoints for match data

**Reference**
- [HyperIsland-ToolKit](https://github.com/D4vidDf/HyperIsland-ToolKit) by D4vidDf, Apache 2.0. Huge thanks for the groundwork.
- [HyperBridge](https://github.com/D4vidDf/HyperBridge) by D4vidDf, for the approach to hiding islands from the notification shade.

**Special thanks** to everyone who tested early builds and reported what broke. You found the bugs I couldn't see from here.

## Contributors

<table>
  <tr>
    <td align="center">
      <a href="https://discord.com/users/613210299440431105">
        <img src="app/src/main/assets/contributor_613210299440431105.png" width="64" alt="Benyamin" /><br />
        <sub><b>Benyamin</b></sub>
      </a><br />
      <sub>Spanish translation</sub>
    </td>
  </tr>
</table>

## Support

If GlanceCaps is useful and you'd like to buy me a coffee, you can donate through MoMo or a Vietnamese bank using the QR codes below, or just join the Discord server. Both are optional, and thank you either way.

<p align="center">
  <a href="https://discord.gg/yMnYcrz2mY">
    <img src="https://img.shields.io/badge/Discord-Join%20the%20server-5865F2?style=for-the-badge&logo=discord&logoColor=white" alt="Join the Discord server" />
  </a>
</p>

<p align="center">
  <img src="docs/donate/momo.jpg" width="240" alt="MoMo QR" />
  <img src="docs/donate/vib.jpg" width="240" alt="VIB VietQR" />
</p>
