# Granite

https://granitelauncher.com

A faster Minecraft server that still runs Fabric mods, for Minecraft 1.20 to 26.4.1 (terrain and biomes in Rust up to 26.2), 1.16 to 1.16.5, 1.12 to 1.12.2 and every server from Alpha 0.1.0 to 1.3.2. A launcher that plays with it is in `launcher/`, on hold for now.

| Folder | What it is |
|---|---|
| `granite/native/` | Granite's Rust library, used by every version with `rust=true` in `granite/versions/`. `build.sh` builds it for Linux, Windows and macOS. |
| `granite/` | The Granite server jar (replaces `fabric-server-launch.jar`) and Granite Core, the Fabric mod with Granite's own fixes. One jar per Minecraft version. Gradle, built with Java 25. |
| `launcher/` | Granite Launcher for Windows, macOS and Linux. Electron. On hold, and not offered on the website. |
| `docs/` | The website at https://granitelauncher.com, served by GitHub Pages. |
| `brand/` | The granite block logo: `block.py` draws `block.svg` (large sizes) and `block-small.svg` (16 to 32 px). |
| `.github/workflows/publish.yml` | Publishes a release with the tested jars from `docs/downloads`, by hand from the Actions tab. |
| `.github/workflows/release.yml` | Builds everything from source, the launcher too. |

## Publish

1. Push this folder to a new GitHub repository.
2. **Site:** in the repository's Settings, open Pages and choose "Deploy from a branch", branch `main`, folder `/docs`. The site is served at https://granitelauncher.com (set by `docs/CNAME`). The jars are not kept in the repository: every download link on the site goes to a file on the GitHub release, and the checksum link to the release's `SHA256SUMS.txt`.
3. **Release:** build and test the jars locally, then publish them from the `granite/` folder with `gh release create v0.4.4 <jars> SHA256SUMS.txt --title "Granite 0.4.4"`. Name each jar after its Minecraft version only (`granite-1.21.1.jar`, `granite-core-1.21.1.jar`, `granite-beta-1.7.3.jar`), as the site expects. "Build from source (with launcher)" in Actions can also build and publish the 1.16 and newer jars and the launcher, renamed the same way, but it doesn't build the Alpha to 1.3.2 jars, because some of them need your own original server jars: add those with `gh release upload`, and upload a `SHA256SUMS.txt` that covers every file (`gh release upload --clobber`). "Publish release" in Actions only works while jars are committed in `docs/downloads/`, which was the case up to the move to releases.
4. **Point the site at the release:** once the release is published, run `python3 granite/scripts/build_site.py` and commit `docs/index.html`. It reads the release's files and their sizes from GitHub, stops if a jar is missing, and fills in the version picker, the download table, the checksum link and the speed tables (from `granite/bench/published.json`). Don't merge a site change that links to a release before that release is published, or the download buttons will lead nowhere.

## Build locally

```sh
# Granite for Minecraft 26.4 (building needs Java 25, for every version)
python3 granite/scripts/fetch_bundle.py --mc 26.4 --launcher launcher/resources/mods
cd granite && ./gradlew build -Pmc=26.4        # jar in granite/server/build/mc26.4/libs/

# Granite for Minecraft 1.21.11 (the jar itself runs on Java 21 or newer)
python3 granite/scripts/fetch_bundle.py --mc 1.21.11
cd granite && ./gradlew build -Pmc=1.21.11     # jar in granite/server/build/mc1.21.11/libs/

# Launcher (needs Node 22; uses the 26.4 jar)
cp granite/server/build/mc26.4/libs/granite-*.jar launcher/resources/server/granite-server.jar
cp granite/core/build/mc26.4/libs/granite-core-*.jar launcher/resources/mods/
cd launcher && npm ci && npm test && npm start
```

`fetch_bundle.py` downloads the third-party jars Granite ships (Fabric Loader, Mixin, ASM and the speed mods) from their official sources and checks them against the hashes pinned in `granite/server/bundle/mc<version>/bundle.json`.

### Adding a Minecraft version

`granite/versions/<version>.properties` says what differs between versions: the Java release, the bundled mods, and whether the game is obfuscated (then Granite Core is built against Mojang's official names and remapped). Folders in `granite/core/src/` are named after the versions they serve, such as `1.20-1.21.5`; each version compiles every folder it falls in, and the narrower one wins. `scripts/pin_bundle.py` pins the mods, and `scripts/build_site.py` points the website at a published release.

## Microsoft sign-in in the launcher

The launcher signs in with its own Azure app registration. Create one in the Azure portal (personal Microsoft accounts, public client flows on), then apply for Minecraft API access at https://aka.ms/mce-reviewappid. Until Mojang approves it, sign-in stops with "not approved". Enter the app ID in the launcher's Settings. Server hosting works without signing in.

## Licence

Third-party components keep their own licences: see `granite/server/bundle/mc<version>/THIRD-PARTY.md` and `launcher/resources/THIRD-PARTY.md`. Choose a licence for Granite's own code before publishing.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
