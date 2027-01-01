# JellyTV

An Android TV app for your own **Jellyfin** server, and **Jellyseerr** if you use it for requests. Made for a TV remote: ring, OK and Back are all you need.

<p align="center">
  <img src="docs/home-contract.jpg" width="49%" alt="Home in the Contract theme">
  <img src="docs/home-haruki.jpg" width="49%" alt="Home in the Haruki theme">
</p>
<p align="center">
  <img src="docs/home-neutral.jpg" width="49%" alt="Home in the Neutral theme">
  <img src="docs/profiles.jpg" width="49%" alt="Choosing who is watching">
</p>

<p align="center"><sub>Shown with a demo library of made-up titles and artwork.</sub></p>

It has no server of its own and sends nothing to anyone else. It talks to your Jellyfin and Jellyseerr, loads posters from TMDB, opens trailers on YouTube, and once a day asks GitHub whether there is a newer version. You can switch that off in Settings, About.

## Install it

You need a TV or box with Google TV or Android TV (Android 8 or newer). Download the newest `JellyTV-….apk` from [Releases](https://github.com/ReD9541/JellyTV/releases/latest) and rename it to `JellyTV.apk`.

**From a computer**

1. On the TV, open Settings, System, About, and press OK on **Android TV OS build** seven times.
2. In Settings, System, Developer options, turn on **Wireless debugging** and choose **Pair device with pairing code**.
3. On the computer, with [Android platform-tools](https://developer.android.com/tools/releases/platform-tools) installed, use the addresses and code the TV shows. The pairing address and the connecting address have different ports.

```bash
adb pair TV_ADDRESS:PAIRING_PORT
adb connect TV_ADDRESS:PORT
adb install -r JellyTV.apk
```

**Without a computer:** install *Send files to TV* on your phone and the TV, send `JellyTV.apk` across, and open it with a file manager. Allow that app to install unknown apps when asked.

## Updates

From version 1.3.0 the app updates itself: open Settings, About, and choose **Check for updates**. The first time, Android asks you to allow installs from JellyTV.

## First start

1. **Your server.** If it shows under "On your network", press OK on it. If not, type its address, such as `http://192.168.1.50:8096`. Servers in Docker often don't show up by themselves.
2. **Jellyseerr** is optional. Without it, the Discover and Requests tabs stay hidden. Use the address that opens it in a browser, which may be a name such as `https://requests.example.com`. If you add it after signing in, go to Settings, Network, and choose **Sign in to Jellyseerr**.
3. **Sign in** with your Jellyfin password once, then choose a 4-digit PIN for this TV.

To watch away from home, add a second address that works from outside, such as your own domain or a VPN address, after the home one with a space between them.

## Make it yours

Everything is in Settings, on the TV:

| Section | What you can change |
|---|---|
| Server | **Name and icon.** They start as your server's own name and its initials. Pick another name, one of 20 icons, or a picture from the web |
| Display | Three themes (Contract, dark violet; Haruki, cherry blossom; Neutral, quiet greys; the last two by day and night), UI scale, animations |
| Navigation | Which tabs to show |
| Playback | Local and remote quality, intro skipping, autoplay next episode, seek interval |
| Music | Quality, crossfade, even volume, autoplay, private session, playing from other devices, songs to leave out |
| Audio & subtitles | Audio and subtitle language, subtitle size and background |

The server's own name is set in Jellyfin: Dashboard, General, Server name.

**Deleting:** the Delete button only shows for accounts that Jellyfin allows to delete media. Change that in Jellyfin: Dashboard, Users, the user, Allow media deletion.

## The remote

| Press | Browsing | Watching |
|---|---|---|
| ◀ ▶ | Move | Skip back or forward |
| ▲ | Up, then the tabs | Show the controls |
| ▼ | Down | Subtitles and audio |
| OK | Open or play | Pause, or skip the intro |
| Hold OK | More options | Speed |
| Back | Back, then the tabs, then Home | Leave the video |

To put your queue or a playlist in another order, hold OK on a song, choose **Move**, press ▲ or ▼, then OK.

## Build your own copy (optional)

You don't need this to use the app. It's for building your own name, icon or address into it.

1. Get JellyTV and its music player, [KikuEngine](https://github.com/ReD9541/KikuEngine), into the same folder:

```bash
git clone https://github.com/ReD9541/JellyTV.git
git clone https://github.com/ReD9541/KikuEngine.git
```

   Then open the JellyTV folder in Android Studio and let it finish loading.
2. Fill in `branding/branding.properties` and add pictures as `branding/PICTURES.txt` explains.
3. Build it:

```bash
./gradlew assembleRelease
```

The app is then in `app/build/outputs/apk/release/app-release.apk`. If it refuses to install over the ready-made one, uninstall that first: each computer signs with its own key.

The code is Kotlin with Jetpack Compose and Media3. Themes are in `ui/Theme.kt`, the icons in `ui/Brand.kt`. Sound that a TV can't play itself is decoded by [Jellyfin's FFmpeg build for Media3](https://github.com/jellyfin/jellyfin-androidx-media), which is under GPL-3.0, so the finished app is too. The fonts Cinzel, Rajdhani and Share Tech Mono are under the SIL Open Font License.

JellyTV isn't made by or connected to the Jellyfin project.

## Versions

Changes are in [CHANGELOG.md](CHANGELOG.md). Finished builds are under [Releases](https://github.com/ReD9541/JellyTV/releases).
