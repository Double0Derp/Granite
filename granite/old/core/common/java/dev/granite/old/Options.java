package dev.granite.old;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Properties;

/** config/granite-core.properties: every optimization can be switched off. Unknown keys are added as true. */
public final class Options {
    private static final Path FILE = Paths.get("config", "granite-core.properties");
    private static final Properties P = new Properties();
    static {
        if (Files.exists(FILE)) try (InputStream in = Files.newInputStream(FILE)) { P.load(in); } catch (Exception ignored) { }
    }
    public static synchronized boolean on(String key) {
        String v = P.getProperty(key);
        if (v == null) {
            P.setProperty(key, v = "true");
            try {
                Files.createDirectories(FILE.getParent());
                try (OutputStream out = Files.newOutputStream(FILE)) { P.store(out, "Granite Core: set one to false to switch it off, then restart."); }
            } catch (Exception ignored) { }
        }
        return Boolean.parseBoolean(v.trim());
    }
    private Options() { }
}
