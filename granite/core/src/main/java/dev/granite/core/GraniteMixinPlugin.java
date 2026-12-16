package dev.granite.core;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/** Lets each optimization be switched off from config/granite-core.properties. */
public final class GraniteMixinPlugin implements IMixinConfigPlugin {
    @Override public void onLoad(String mixinPackage) { }
    @Override public String getRefMapperConfig() { return null; }
    @Override public boolean shouldApplyMixin(String target, String mixin) {
        if (mixin.endsWith("PlayerChunkSenderMixin")) return GraniteConfig.FAST_CHUNK_SEND;
        if (mixin.endsWith("ChunkGeneratorStructureStateMixin")) return GraniteConfig.STRUCTURE_RING_CACHE;
        if (mixin.endsWith("SimpleRegionStorageMixin") || mixin.endsWith("SerializableChunkDataMixin")) return GraniteConfig.SKIP_UNCHANGED_SAVES;
        if (mixin.endsWith("EntityTypeMixin") || mixin.endsWith("LivingEntityMixin") || mixin.endsWith("VillagerMixin")) return GraniteConfig.FAST_VILLAGER_LOAD;
        if (mixin.endsWith("ForceLoadCommandMixin") || mixin.endsWith("ServerLevelForceMixin")) return GraniteConfig.BATCH_FORCELOAD;
        return true;
    }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) { }
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String t, ClassNode c, String m, IMixinInfo i) { }
    @Override public void postApply(String t, ClassNode c, String m, IMixinInfo i) { }
}
