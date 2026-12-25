# Third-party software inside the Granite server jar

Unmodified copies of the following are bundled. Each keeps its own licence.

| Component | Version | Licence | Source |
|---|---|---|---|
| Fabric Loader | 0.20.1 | Apache-2.0 | https://github.com/FabricMC/fabric-loader |
| Sponge Mixin (Fabric fork) | 0.17.5 | MIT | https://github.com/FabricMC/Mixin |
| ASM | 9.10.1 | BSD-3-Clause | https://asm.ow2.io |
| Fabric intermediary names | 1.21.1 | CC0-1.0 | https://github.com/FabricMC/intermediary |
| Lithium | mc1.21.1-0.15.4-fabric | LGPL-3.0-only | https://github.com/caffeinemc/lithium-fabric |
| C2ME | 0.4.0-alpha.0.30+1.21.1 | LGPL-3.0-only | https://github.com/RelativityMC/C2ME-fabric |
| ScalableLux | 0.3.0-alpha.0.7+1.21.1 | LGPL-3.0-only | https://github.com/RelativityMC/ScalableLux |
| VMP | 0.2.0+beta.7.173+1.21.1 | MIT | https://github.com/RelativityMC/VMP-fabric |
| FerriteCore | 7.0.3-fabric | MIT | https://github.com/malte0811/FerriteCore |
| Krypton | 0.2.8 | LGPL-3.0-only | https://github.com/astei/krypton |

The mods are shipped as separate, unmodified jars and are extracted to `.granite/mods`. To use your own version of any of them, put it in `mods/`; Granite then skips its built-in copy.
