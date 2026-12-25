package dev.granite.core;

import net.minecraft.world.entity.ai.Brain;

/** A villager's saved brain, held back during loading until refreshBrain builds the real one from it. */
public interface PendingBrain {
    Brain.Packed granite$takePending();
    void granite$setPending(Brain.Packed packed);
}
