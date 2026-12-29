# Third-party software inside the Granite server jar

The following are bundled. Each keeps its own licence. All are unmodified copies, except the ones marked as Granite's: what changed in those is written down at their source.

| Component | Version | Licence | Source |
|---|---|---|---|
| Fabric Loader | 0.20.1 | Apache-2.0 | https://github.com/FabricMC/fabric-loader |
| Sponge Mixin (Fabric fork) | 0.17.5 | MIT | https://github.com/FabricMC/Mixin |
| ASM | 9.10.1 | BSD-3-Clause | https://asm.ow2.io |
| Fabric intermediary names | 1.16 | CC0-1.0 | https://github.com/FabricMC/intermediary |
| Lithium (allowed on 1.16 by Granite) | mc1.16-0.5.1+granite.1 | LGPL-3.0-only | https://github.com/Double0Derp/Granite/tree/main/granite/backports |
| C2ME (Granite's own build) | 0.2.0+alpha.5.granite.2 | MIT | https://github.com/Double0Derp/Granite/tree/main/granite/backports/c2me-1.16 |
| Phosphor | mc1.16.1-0.6.0 | LGPL-3.0-only | https://github.com/CaffeineMC/phosphor-fabric/tree/mc1.16.1-v0.6.0 |
| Krypton (Granite's own build) | 0.1.2+granite.1 | MIT | https://github.com/Double0Derp/Granite/tree/main/granite/backports/krypton-1.16 |
| LazyDFU | 0.1.2 | MIT | https://github.com/astei/lazydfu |

The mods are shipped as separate jars and are extracted to `.granite/mods`. To use your own version of any of them, put it in `mods/`; Granite then skips its built-in copy.
