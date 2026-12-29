# Third-party software inside the Granite server jar

Unmodified copies of the following are bundled. Each keeps its own licence.

| Component | Version | Licence | Source |
|---|---|---|---|
| Fabric Loader | 0.20.1 | Apache-2.0 | https://github.com/FabricMC/fabric-loader |
| Sponge Mixin (Fabric fork) | 0.17.5 | MIT | https://github.com/FabricMC/Mixin |
| ASM | 9.10.1 | BSD-3-Clause | https://asm.ow2.io |
| Fabric intermediary names | 1.16.1 | CC0-1.0 | https://github.com/FabricMC/intermediary |
| Lithium | mc1.16.1-0.5.1 | LGPL-3.0-only | https://github.com/CaffeineMC/lithium-fabric/tree/mc1.16.1-0.5.1 |
| Phosphor | mc1.16.1-0.6.0 | LGPL-3.0-only | https://github.com/CaffeineMC/phosphor-fabric/tree/mc1.16.1-v0.6.0 |
| LazyDFU | 0.1.2 | MIT | https://github.com/astei/lazydfu |

The mods are shipped as separate, unmodified jars and are extracted to `.granite/mods`. To use your own version of any of them, put it in `mods/`; Granite then skips its built-in copy.
