package dev.granite.core;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GraniteCore implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("Granite");

    @Override
    public void onInitialize() {
        LOG.info("Granite Core active (initial chunk send rate: {} chunks/tick)",
            GraniteConfig.enabled("fast-initial-chunk-send") ? GraniteConfig.INITIAL_CHUNKS_PER_TICK : "vanilla");
    }
}
