package dev.granite.core.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.granite.core.LoadContext;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;

/** Marks an entity as being read from saved data that carries a brain (1.21.11 and 26.1 signatures). */
@Mixin(EntityType.class)
public abstract class EntityTypeMixin {
    @WrapMethod(method = "create(Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;)Ljava/util/Optional;")
    private static Optional<Entity> granite$markLoad(ValueInput input, Level level, EntitySpawnReason reason, Operation<Optional<Entity>> op) {
        boolean old = LoadContext.set(input.child("Brain").isPresent());
        try {
            return op.call(input, level, reason);
        } finally {
            LoadContext.set(old);
        }
    }

    @WrapMethod(method = "create(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;)Ljava/util/Optional;")
    private static Optional<Entity> granite$markLoadTyped(EntityType<?> type, ValueInput input, Level level, EntitySpawnReason reason, Operation<Optional<Entity>> op) {
        boolean old = LoadContext.set(input.child("Brain").isPresent());
        try {
            return op.call(type, input, level, reason);
        } finally {
            LoadContext.set(old);
        }
    }
}
