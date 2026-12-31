package dev.granite.core.rust;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Locale;

/** Granite's Rust library (granite/native), called through JNI so that it works on every Java. Where it can't be loaded, everything stays in Java. */
public final class Native {
    private static final int ABI = 2;
    public static final boolean AVAILABLE;

    static {
        String platform = platform();
        boolean ok = false;
        try {
            System.load(unpack(platform).toString());
            if (abi() != ABI) throw new IllegalStateException("library has version " + abi() + ", expected " + ABI);
            ok = true;
            System.out.println("[Granite] Rust world generation is on (" + platform + ").");
        } catch (Throwable t) {
            System.out.println("[Granite] Rust world generation is off, using Java: " + t.getMessage());
        }
        AVAILABLE = ok;
    }

    private static native int abi();
    static native long address(ByteBuffer direct);
    static native int slab(long head, long code, long consts, long noise, long beard, long kernel, long density, long toggle, long ridged, long masks);
    static native long biomeTree(long data, long length, int branches, int leaves);
    static native int biome(long tree, int a, int b, int c, int d, int e, int f, int last);

    private Native() { }

    private static String platform() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT), arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);
        String cpu = switch (arch) {
            case "amd64", "x86_64" -> "x86_64";
            case "aarch64", "arm64" -> "aarch64";
            default -> arch;
        };
        return (os.contains("win") ? "windows" : os.contains("mac") ? "macos" : os.contains("linux") ? "linux" : os) + "-" + cpu;
    }

    /** Libraries can only be loaded from a real file. */
    private static Path unpack(String platform) throws Exception {
        String name = "granite_native-" + platform + (platform.startsWith("windows") ? ".dll" : platform.startsWith("macos") ? ".dylib" : ".so");
        byte[] bytes;
        try (InputStream in = Native.class.getResourceAsStream("/natives/" + name)) {
            if (in == null) throw new IllegalStateException("there is no build for " + platform);
            bytes = in.readAllBytes();
        }
        Path dir = Path.of(".granite", "natives").toAbsolutePath();
        Files.createDirectories(dir);
        // The name holds the content's hash: another Granite version never overwrites a library that is in use.
        Path file = dir.resolve(Integer.toHexString(Arrays.hashCode(bytes)) + "-" + name);
        if (!Files.exists(file) || !Arrays.equals(Files.readAllBytes(file), bytes)) {
            Path tmp = Files.createTempFile(dir, "native", ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
        return file;
    }
}
