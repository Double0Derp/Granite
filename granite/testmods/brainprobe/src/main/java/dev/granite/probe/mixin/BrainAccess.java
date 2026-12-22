package dev.granite.probe.mixin;

import com.mojang.datafixers.util.Pair;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.memory.ExpirableValue;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.sensing.SensorType;
import net.minecraft.world.entity.schedule.Activity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Brain.class)
public interface BrainAccess {
    @Accessor("memories") Map<MemoryModuleType<?>, Optional<? extends ExpirableValue<?>>> probe$memories();
    @Accessor("sensors") Map<SensorType<?>, ?> probe$sensors();
    @Accessor("availableBehaviorsByPriority") Map<Integer, Map<Activity, Set<BehaviorControl<?>>>> probe$behaviors();
    @Accessor("schedule") EnvironmentAttribute<Activity> probe$schedule();
    @Accessor("activityRequirements") Map<Activity, Set<Pair<MemoryModuleType<?>, MemoryStatus>>> probe$requirements();
    @Accessor("activityMemoriesToEraseWhenStopped") Map<Activity, Set<MemoryModuleType<?>>> probe$erase();
    @Accessor("coreActivities") Set<Activity> probe$core();
    @Accessor("activeActivities") Set<Activity> probe$active();
    @Accessor("defaultActivity") Activity probe$default();
    @Accessor("lastScheduleUpdate") long probe$lastScheduleUpdate();
}
