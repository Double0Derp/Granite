# Granite

https://granitelauncher.com

A faster Minecraft server that still runs Fabric mods, for Minecraft 26.4 and 1.21.11, and a launcher that plays with it and hosts a server for your friends.

| Folder | What it is |
|---|---|
| `granite/` | The Granite server jar (replaces `fabric-server-launch.jar`) and Granite Core, the Fabric mod with Granite's own fixes. One jar per Minecraft version. Gradle, built with Java 25. |
| `launcher/` | Granite Launcher for Windows, macOS and Linux. Electron. |
| `docs/` | The website at https://granitelauncher.com, served by GitHub Pages. |
| `brand/` | The granite block logo: `block.py` draws `block.svg` (large sizes) and `block-small.svg` (16 to 32 px). |
| `.github/workflows/release.yml` | Builds everything and publishes a release when you push a tag. |

## Publish

1. Push this folder to a new GitHub repository.
2. **Site:** in the repository's Settings, open Pages and choose "Deploy from a branch", branch `main`, folder `/docs`. The site is served at https://granitelauncher.com (set by `docs/CNAME`). Its download buttons read the newest release from GitHub's API, using the repository named in the `granite-repo` meta tag in `docs/index.html`, and pick the right file for the visitor's system.
3. **Release:** on GitHub, open Actions, choose "Build and release", click "Run workflow" and enter the version tag, for example `v0.4.0`. Pushing that tag (`git tag v0.4.0 && git push origin v0.4.0`) does the same. The workflow builds the jars and the launcher for every system, including the Windows installer, and publishes them as a pre-release with `SHA256SUMS.txt`. The website's download buttons pick up the new files by themselves.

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

`granite/versions/<version>.properties` says what differs between versions: the Java release, and whether the game is obfuscated (then Granite Core is built against Mojang's official names and remapped). Source files that must differ go in `granite/core/src/mc<version>/java/`, at the same path as the shared file they replace; `granite/core/src/mc<version>/exclude.txt` lists shared files that version doesn't use. `granite/server/bundle/mc<version>/` pins that version's mods. `granite/testmods/brainprobe` (built with `-Pprobe`) is a test-only mod that records every loaded villager's brain, for checking Granite against vanilla.

## Microsoft sign-in in the launcher

The launcher signs in with its own Azure app registration. Create one in the Azure portal (personal Microsoft accounts, public client flows on), then apply for Minecraft API access at https://aka.ms/mce-reviewappid. Until Mojang approves it, sign-in stops with "not approved". Enter the app ID in the launcher's Settings. Server hosting works without signing in.

## Licence

Third-party components keep their own licences: see `granite/server/bundle/mc<version>/THIRD-PARTY.md` and `launcher/resources/THIRD-PARTY.md`. Choose a licence for Granite's own code before publishing.

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
