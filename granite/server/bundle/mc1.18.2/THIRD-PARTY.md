# Third-party software inside the Granite server jar

The following are bundled. Each keeps its own licence. All are unmodified copies, except the ones marked as Granite's: what changed in those is written down at their source.

| Component | Version | Licence | Source |
|---|---|---|---|
| Fabric Loader | 0.20.1 | Apache-2.0 | https://github.com/FabricMC/fabric-loader |
| Sponge Mixin (Fabric fork) | 0.17.5 | MIT | https://github.com/FabricMC/Mixin |
| ASM | 9.10.1 | BSD-3-Clause | https://asm.ow2.io |
| Fabric intermediary names | 1.18.2 | CC0-1.0 | https://github.com/FabricMC/intermediary |
| Lithium | mc1.18.2-0.10.3 | LGPL-3.0-only | https://github.com/caffeinemc/lithium-fabric |
| C2ME (one scheduler per dimension, by Granite) | 0.2.0+alpha.7.40.granite.1 | MIT | https://github.com/Double0Derp/Granite/tree/main/granite/backports |
| Starlight | 1.0.2+1.18.2 | LGPL-3.0-only | https://github.com/PaperMC/Starlight |
| VMP | 0.2.0+beta.3.126+1.18.2 | MIT | https://github.com/RelativityMC/VMP-fabric |
| FerriteCore | 4.2.1-fabric | MIT | https://github.com/malte0811/FerriteCore |
| Krypton | 0.1.9 | LGPL-3.0-only | https://github.com/astei/krypton |
| LazyDFU | 0.1.2 | MIT | https://github.com/astei/lazydfu |

The mods are shipped as separate jars and are extracted to `.granite/mods`. To use your own version of any of them, put it in `mods/`; Granite then skips its built-in copy.
