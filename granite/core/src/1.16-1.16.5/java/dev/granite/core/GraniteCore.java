package dev.granite.core;

import net.fabricmc.api.ModInitializer;
import org.apache.logging.log4j.LogManager;

public final class GraniteCore implements ModInitializer {
    @Override
    public void onInitialize() { LogManager.getLogger("Granite").info("Granite Core active"); }
}
