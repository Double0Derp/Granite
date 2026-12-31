package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.granite.core.LoadContext;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;

/** Marks an entity as being read from saved data that carries a brain. */
@Mixin(EntityType.class)
public abstract class EntityTypeMixin {
    @WrapMethod(method = "create(Lnet/minecraft/nbt/CompoundTag;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;")
    private static Optional<Entity> granite$markLoad(CompoundTag input, Level level, Operation<Optional<Entity>> op) {
        boolean old = LoadContext.set(input.contains("Brain"));
        try {
            return op.call(input, level);
        } finally {
            LoadContext.set(old);
        }
    }
}
