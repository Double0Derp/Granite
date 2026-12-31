package dev.granite.core;

import net.fabricmc.api.ModInitializer;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.LogManager;

public final class GraniteCore implements ModInitializer {
    public static final Logger LOG = LogManager.getLogger("Granite");

    @Override
    public void onInitialize() {
        LOG.info("Granite Core active (initial chunk send rate: {} chunks/tick)",
            GraniteConfig.enabled("fast-initial-chunk-send") ? GraniteConfig.INITIAL_CHUNKS_PER_TICK : "vanilla");
    }
}
