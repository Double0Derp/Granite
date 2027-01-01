# Mods Granite builds itself

These mods have no working build for the Minecraft versions listed, so Granite carries its own.

| Jar | For | Made from | Licence | What changed |
|---|---|---|---|---|
| `c2me-fabric-mc1.16.5-0.2.0+alpha.5.granite.2.jar` | 1.16.2 to 1.16.5 | [C2ME](https://github.com/RelativityMC/C2ME-fabric), branch `backport/ver/1.16.5` (never released), commit d4ffccf | MIT | See below |
| `c2me-fabric-mc1.16.1-0.2.0+alpha.5.granite.2.jar` | 1.16 and 1.16.1 | the same source | MIT | See below; also without the End biome cache, the global biome cache and one patch for broken mods |
| `c2me-fabric-mc1.18.1` to `mc1.19.3`, `….granite.1.jar` | 1.18.1 to 1.19.3 | [C2ME](https://modrinth.com/mod/c2me-fabric)'s releases for these versions | MIT | A scheduler for each dimension instead of one for all. With one, a chunk of the Nether and a chunk of the End could wait for each other and hang the server |
| `krypton-mc1.16-0.1.2+granite.1.jar` | 1.16 to 1.16.3 | [Krypton](https://github.com/astei/krypton) 0.1.2 | MIT | Encryption is switched on where these versions do it; the release only knows how 1.16.4 does, and keeps players out. Client part left out |
| `lithium-fabric-mc1.16-0.5.1+granite.1.jar` | 1.16 | [Lithium](https://github.com/CaffeineMC/lithium-fabric/tree/mc1.16.1-0.5.1) 0.5.1 for 1.16.1 | LGPL-3.0-only | Only the Minecraft version it asks for |
| `phosphor-legacy-ornithe-mc1.12-0.1.5+granite.1.jar` | 1.12 to 1.12.2 | [Phosphor Legacy](https://github.com/Grayray75/phosphor-legacy) 0.1.5, commit 7353210 | LGPL-3.0-only | Converted from Legacy Fabric's names to Ornithe's; two client-only spots replaced; client mixin left out |

## What changed in C2ME

- The port is finished: at least 2 worker threads, and threaded world generation is on. The no-tick view distance and the patches for other mods are left out.
- It runs on Java 8.
- Chunk futures are safe on Java 8 (`SharedFuture`). Java 8's `CompletableFuture.cleanStack` can cut off waiting followers when two threads work on the same future. The chunk is then never finished and the server hangs. About one start in four did before this.
- Chunk locks are taken all at once (`ChunkLocks`) and always given back, also when generating a chunk fails.
- Waiting for neighbour chunks uses one counter in place of a chain of up to 289 futures.

## Building

All need Java 25 except the last two.

- `c2me-1.16/`: `./gradlew build`, and `./gradlew build -Pmc=1.16.1` for 1.16 and 1.16.1
- `c2me-1.18/`: `python3 build.py`
- `krypton-1.16/`: `python3 ../scripts/fetch_bundle.py --mc 1.16.5` first (for Velocity's native code), then `./gradlew build`
- `lithium-1.16.py`: `python3 lithium-1.16.py`
- `phosphor-legacy-1.12/`: `python3 build.py`
