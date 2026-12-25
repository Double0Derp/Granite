package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.granite.core.ForceLoadBatch;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.ForceLoadCommand;
import net.minecraft.server.level.ColumnPos;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ForceLoadCommand.class)
abstract class ForceLoadCommandMixin {
    @WrapMethod(method = "changeForceLoad")
    private static int granite$batch(CommandSourceStack source, ColumnPos from, ColumnPos to, boolean add, Operation<Integer> original) {
        List<ForceLoadBatch.Pending> pending = ForceLoadBatch.begin();
        int result;
        try {
            result = original.call(source, from, to, add);
        } finally {
            ForceLoadBatch.end();
        }
        // All tickets are in; the first wait schedules every chunk at once, the rest are mostly done by then.
        for (ForceLoadBatch.Pending p : pending) p.level().getChunk(p.x(), p.z());
        return result;
    }
}
