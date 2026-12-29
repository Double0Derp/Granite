# Mods Granite builds itself

These mods have no official build for the Minecraft versions listed, so Granite carries its own.

| Jar | Made from | Licence | What changed |
|---|---|---|---|
| `c2me-fabric-mc1.16.5-0.2.0+alpha.5.granite.1.jar` | [C2ME](https://github.com/RelativityMC/C2ME-fabric), branch `backport/ver/1.16.5` (never released), commit d4ffccf | MIT | Finished the port; at least 2 worker threads; threaded world generation on; no-tick view distance and the patches for other mods left out |
| `phosphor-legacy-ornithe-mc1.12-0.1.5+granite.1.jar` | [Phosphor Legacy](https://github.com/Grayray75/phosphor-legacy) 0.1.5, commit 7353210 | LGPL-3.0-only | Converted from Legacy Fabric's names to Ornithe's; two client-only spots replaced; client mixin left out |

Sources and build scripts: `c2me-1.16/` (`./gradlew build`, needs Java 25) and `phosphor-legacy-1.12/` (`python3 build.py`).
