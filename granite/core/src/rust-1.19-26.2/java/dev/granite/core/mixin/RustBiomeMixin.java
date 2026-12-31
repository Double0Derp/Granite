package dev.granite.core.mixin;

import dev.granite.core.rust.BiomeTree;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.world.level.biome.Climate;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Finds the closest biome in Rust. */
@Mixin(targets = "net.minecraft.world.level.biome.Climate$RTree")
public class RustBiomeMixin {
    @Unique private static final boolean granite$VERIFY = Boolean.getBoolean("granite.rust.verify");
    @Unique private static final LongAdder granite$CHECKED = new LongAdder(), granite$WRONG = new LongAdder();
    @Unique private BiomeTree granite$tree;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void granite$copy(@Coerce Object root, CallbackInfo ci) { this.granite$tree = BiomeTree.create(root); }

    @WrapMethod(method = "search")
    private Object granite$search(Climate.TargetPoint target, @Coerce Object metric, Operation<Object> original) {
        BiomeTree tree = this.granite$tree;
        Object found = tree == null ? null : tree.search(target);
        if (found == null) return original.call(target, metric);
        if (granite$VERIFY) {
            granite$CHECKED.increment();
            if (original.call(target, metric) != found) granite$WRONG.increment();
            if (granite$CHECKED.sum() % 1_000_000 == 0) System.out.println("[Granite] Verified " + granite$CHECKED.sum() + " biomes, " + granite$WRONG.sum() + " different");
        }
        return found;
    }
}
