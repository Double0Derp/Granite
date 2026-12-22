package dev.granite.probe.mixin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityType.class)
abstract class EntityTypeProbe {
    @Inject(method = "create(Lnet/minecraft/world/level/storage/ValueInput;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/EntitySpawnReason;)Ljava/util/Optional;",
            at = @At("RETURN"))
    private static void probe$record(ValueInput input, Level level, EntitySpawnReason reason, CallbackInfoReturnable<Optional<Entity>> cir) {
        cir.getReturnValue().ifPresent(e -> {
            if (e instanceof Villager v && !level.isClientSide()) write(v);
        });
    }

    private static String sorted(java.util.Collection<?> c) {
        return c.stream().map(String::valueOf).sorted().collect(Collectors.joining(",", "[", "]"));
    }

    private static void write(Villager v) {
        BrainAccess b = (BrainAccess) (Object) v.getBrain();
        StringBuilder s = new StringBuilder();
        s.append(v.getUUID()).append(" baby=").append(v.isBaby()).append(" data=").append(v.getVillagerData());
        Map<String, String> mem = new TreeMap<>();
        b.probe$memories().forEach((k, val) -> mem.put(String.valueOf(k), val.map(x -> x.getValue() + "@" + x.getTimeToLive()).orElse("-")));
        s.append(" memories=").append(mem);
        s.append(" sensors=").append(sorted(b.probe$sensors().keySet()));
        List<String> beh = new ArrayList<>();
        b.probe$behaviors().forEach((prio, byActivity) -> byActivity.forEach((act, set) ->
            beh.add(prio + ":" + act + "=" + set.stream().map(BehaviorControl::debugString).sorted().collect(Collectors.joining("|")))));
        beh.sort(null);
        s.append(" behaviors=").append(beh);
        s.append(" schedule=").append(b.probe$schedule());
        Map<String, String> req = new TreeMap<>();
        b.probe$requirements().forEach((a, set) -> req.put(String.valueOf(a), sorted(set)));
        s.append(" requirements=").append(req);
        Map<String, String> er = new TreeMap<>();
        b.probe$erase().forEach((a, set) -> er.put(String.valueOf(a), sorted(set)));
        s.append(" erase=").append(er);
        s.append(" core=").append(sorted(b.probe$core())).append(" active=").append(sorted(b.probe$active()))
         .append(" default=").append(b.probe$default()).append(" lastSchedule=").append(b.probe$lastScheduleUpdate());
        synchronized (EntityTypeProbe.class) {
            try {
                Files.writeString(Path.of("brainprobe.txt"), s.append('\n').toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException ex) {
                throw new RuntimeException(ex);
            }
        }
    }
}
