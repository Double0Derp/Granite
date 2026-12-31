# Third-party software inside the Granite server jar

The following are bundled. Each keeps its own licence. All are unmodified copies, except the ones marked as Granite's: what changed in those is written down at their source.

| Component | Version | Licence | Source |
|---|---|---|---|
| Fabric Loader | 0.20.1 | Apache-2.0 | https://github.com/FabricMC/fabric-loader |
| Sponge Mixin (Fabric fork) | 0.17.5 | MIT | https://github.com/FabricMC/Mixin |
| ASM | 9.10.1 | BSD-3-Clause | https://asm.ow2.io |
| Fabric intermediary names | 1.19.4 | CC0-1.0 | https://github.com/FabricMC/intermediary |
| Lithium | mc1.19.4-0.11.1 | LGPL-3.0-only | https://github.com/caffeinemc/lithium-fabric |
| C2ME | 0.2.0+alpha.10.66+1.19.4 | LGPL-3.0-only | https://github.com/RelativityMC/C2ME-fabric |
| Starlight | 1.1.1+1.19 | LGPL-3.0-only | https://github.com/PaperMC/Starlight |
| VMP | 0.2.0+beta.7.73+1.19.4 | MIT | https://github.com/RelativityMC/VMP-fabric |
| FerriteCore | 5.2.0-fabric | MIT | https://github.com/malte0811/FerriteCore |
| Krypton | 0.2.2 | LGPL-3.0-only | https://github.com/astei/krypton |

The mods are shipped as separate jars and are extracted to `.granite/mods`. To use your own version of any of them, put it in `mods/`; Granite then skips its built-in copy.
