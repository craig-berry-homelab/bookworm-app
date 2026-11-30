<p align="center">
  <img src="docs/bookworm_logo.png" alt="Bookworm" width="160">
</p>

# Bookworm

Bookworm is the Android companion app for the [Bookworm web app](https://github.com/craig-berry-homelab/bookworm),
a self-hosted audiobook manager. It is a native client, not a WebView: it signs in like the
browser does and reads the web app's JSON endpoints.

- **Library** — every book with cover, author, series, narrator, length and status; filter
  (All / Owned / Wanted / Listening), sort, and search (every word must match the title, author,
  narrator or series).
- **Authors** — like the website's author list; an author page shows the bio and the Audible
  catalogue grouped by series, with missing titles dimmed (tap opens Audible).
- **Series** — completion per series, filter All / Incomplete / Complete; a series page lists every book in order.
- **Calendar** — the Release Calendar's watches: upcoming releases (next 365 days) or recently
  released (last 30), grouped by month, filterable by watch. Uses `GET /api/calendar`.
- **Audiobookshelf** — books linked to Audiobookshelf get a headphones button. If the
  Audiobookshelf app (`com.audiobookshelf.app`) is installed it opens that app (it has no deep link
  to one item, so the title is copied for its search); otherwise the item opens in the browser.
  Long-press the button on a book page to always use the browser.

## Server requirements

Needs a [Bookworm web app](https://github.com/craig-berry-homelab/bookworm) server with the mobile
API (branch `feature/mobile-api`): `GET /library/api/books` and `GET /authors/api/<name>/detail`.
Series use the existing `/series/api/...` endpoints.

## Build

`./build.sh` builds a signed release APK in Docker (`ghcr.io/cirruslabs/android-sdk:35`) into
`dist/`. Signing needs `keystore.properties` (not committed). Releases are published on Forgejo
for Obtainium.

Version 1.0.0 is the first public release under the Bookworm name (versionCode 7, so it
upgrades in place over the earlier private 1.2.x builds).

CI (`.github/workflows/build.yml`) builds an unsigned debug APK on every push and pull request.

Package `net.craigonline.bookworm`. Builds up to 1.1.0 used a different package name, so they
install as a separate app; uninstall them after moving to Bookworm.
