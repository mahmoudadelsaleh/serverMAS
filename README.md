# Mahmoud Library Sharing (MAS Server)

An Android app that turns the phone into a small library server on the local network.
Add files or share whole folders from internal storage or the SD card, and anyone on
the same Wi-Fi or hotspot opens `http://<phone-ip>:9999` to watch, view and download them.
Nothing is copied: files are served from where they already live.

## What it does

- **Library**: add single files, or share a folder tree through the system picker (SAF).
  The share keeps its read grant across restarts, so the folder stays available.
- **Static sites**: share a folder that holds a web project and it opens as a normal site at
  `/site/<share>/` — index.html or index.htm as the default document, relative CSS/JS/fonts/
  images resolving normally, correct MIME types, SPA deep links falling back to index.html,
  and no directory listing inside a site (a folder without an index shows the file list).
  Range requests still work, so video in the site seeks normally.
- **Website**: Arabic RTL site, phone first, grouped into sections, with search, file type,
  size and date, an in-page video player, an image viewer with zoom, and a download
  button for every file. Sections are whatever he names; files with no section group
  themselves by type (برامج، صور، فيديوهات، مستندات، ملفات أخرى) and sections can be
  renamed and reordered from the phone.
- **Live**: the phone screen shows who is connected right now, and the site updates by
  itself when the library changes.
- **Accounts**: users with passwords, admin and normal roles, per-file access, a maximum
  number of visitors, and a way to remove someone from the phone.
- **Privacy**: visitors never see a real path, a real file name, a shared folder's real
  name or the SAF tree. Files are addressed by opaque ids, and the site shows only the
  names the teacher approved. Real renaming through SAF is available separately.
- **QR**: a real QR code (ZXing, with error correction) that any scanner can read.
- **IPTV**: an M3U playlist and Xtream Codes endpoints, so the videos open in TiviMate,
  IPTV Smarters or a browser. Auth is username and password as query parameters or HTTP
  Basic, and a playlist only contains what that account may see. Group titles are his own
  section names, so an IPTV app shows the library the way he arranged it.

## Stack

Kotlin, one module, no Compose and no XML layouts. A small hand-written HTTP server on a
`ServerSocket` with Range support, `org.json` for persistence in `filesDir/store.json`,
ZXing for QR codes. Built by GitHub Actions on every push (`Build MAS Server APK`).

## Layout

```
app/src/main/java/com/mas/server/
  MainActivity.kt   phone screen: status, connected visitors, library, accounts, settings
  Ui.kt             view helpers and a diffing list so refreshes do not rebuild rows
  ServerService.kt  foreground service that keeps the server alive
  HttpServer.kt     routes, sessions, access checks, Range streaming
  Portal.kt         the website (HTML, CSS, JS, JSON endpoints)
  Store.kt          durable JSON store for config, users, shares
  Models.kt         data classes and formatting
  Documents.kt      SAF folder reading and renaming
  Tokens.kt         opaque ids for entries inside a shared folder and for stream URLs
  Iptv.kt           M3U playlist and Xtream Codes responses
  Net.kt            picks the real local address (Wi-Fi or hotspot, not cellular)
  Qr.kt             QR bitmaps
```

## Endpoints

| Route | Purpose |
| --- | --- |
| `GET /` | the site (login page when a session is required) |
| `POST /login`, `GET /guest`, `GET /logout` | sessions |
| `GET /api/site` | the library the visitor may see |
| `GET /api/browse?s=&t=` | one folder inside a shared tree |
| `GET /api/version` | polled by the page so it updates by itself |
| `GET /media/{id}` | a file, with Range support and `?dl=1` to download |
| `GET /d?s=&t=` | a file inside a shared folder |
| `GET /playlist.m3u?username=&password=` | M3U playlist (videos only) |
| `GET /get.php?username=&password=&type=m3u_plus` | the same playlist, Xtream style |
| `GET /player_api.php?username=&password=&action=` | Xtream user info, categories, streams |
| `GET /play/{token}` | an opaque stream URL handed out by the playlist |
| `GET /movie/{user}/{pass}/{id}.{ext}` | the conventional Xtream stream path |

HTTP only. FTP and RTSP were removed: they were stubs that did nothing.

## Build

Open in Android Studio, or push and take the debug APK from the Actions run.
The app needs Android 7.0 (API 24) or newer.
