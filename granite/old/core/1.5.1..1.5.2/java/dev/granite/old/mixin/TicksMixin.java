package dev.granite.old.mixin;

import dev.granite.old.Options;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.TreeSet;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.server.world.ScheduledTick;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Saving a chunk searches every waiting block tick of the world. When several chunks are saved in a row, sort the ticks by chunk once.
 * From 1.5 on a chunk is also saved with the ticks up to two blocks before its west and north edge, as they can change blocks in it. */
@Mixin(ServerWorld.class)
abstract class TicksMixin {
    @Shadow private TreeSet scheduledTicksInOrder;
    @Shadow private ArrayList scheduledTicksThisTick;
    @Unique private static final boolean granite$ON = Options.on("save-ticks");
    @Unique private HashMap<Long, ArrayList<ScheduledTick>> granite$byChunk;  // same order as the original search finds them
    @Unique private int granite$size = -1;

    @Inject(method = {"scheduleTick", "loadScheduledTick"}, at = @At("HEAD"))
    private void granite$added(CallbackInfo ci) { granite$byChunk = null; granite$size = -1; }
    @Inject(method = "doScheduledTicks", at = {@At("HEAD"), @At("RETURN")})
    private void granite$ran(CallbackInfoReturnable<Boolean> cir) { granite$byChunk = null; granite$size = -1; }

    @Inject(method = "getScheduledTicks", at = @At("HEAD"), cancellable = true)
    private void granite$find(WorldChunk chunk, boolean remove, CallbackInfoReturnable<List> cir) {
        // (ticks running at this moment are in a second list: rare, left to the original)
        if (!granite$ON || remove || !scheduledTicksThisTick.isEmpty()) { granite$byChunk = null; granite$size = -1; return; }
        int size = scheduledTicksInOrder.size();
        if (granite$size != size) { granite$byChunk = null; granite$size = size; return; }  // the first chunk is searched the original way
        if (granite$byChunk == null) {
            granite$byChunk = new HashMap<Long, ArrayList<ScheduledTick>>();
            for (Object o : scheduledTicksInOrder) {
                ScheduledTick t = (ScheduledTick) o; int cx = t.x >> 4, cz = t.z >> 4;
                int ex = (t.x & 15) >= 14 ? cx + 1 : cx, ez = (t.z & 15) >= 14 ? cz + 1 : cz;
                for (int x = cx; x <= ex; x++) for (int z = cz; z <= ez; z++) {
                    Long key = ChunkPos.toLong(x, z); ArrayList<ScheduledTick> list = granite$byChunk.get(key);
                    if (list == null) granite$byChunk.put(key, list = new ArrayList<ScheduledTick>());
                    list.add(t);
                }
            }
        }
        ArrayList<ScheduledTick> found = granite$byChunk.get(ChunkPos.toLong(chunk.chunkX, chunk.chunkZ));
        cir.setReturnValue(found == null ? null : new ArrayList<ScheduledTick>(found));
    }
}
