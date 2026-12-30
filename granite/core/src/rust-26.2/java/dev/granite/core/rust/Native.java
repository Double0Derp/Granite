package dev.granite.core.rust;

import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;

/** Granite's Rust library (granite/native). Where it can't be loaded, everything stays in Java. */
public final class Native {
    private static final int ABI = 1;
    static final MethodHandle SLAB, TREE, BIOME;

    static {
        MethodHandle slab = null, tree = null, biome = null;
        String platform = platform();
        try {
            SymbolLookup library = SymbolLookup.libraryLookup(unpack(platform), Arena.global());
            Linker linker = Linker.nativeLinker();
            int abi = (int) linker.downcallHandle(library.findOrThrow("granite_abi"), FunctionDescriptor.of(ValueLayout.JAVA_INT)).invokeExact();
            if (abi != ABI) throw new IllegalStateException("library has version " + abi + ", expected " + ABI);
            var p = ValueLayout.ADDRESS;
            slab = linker.downcallHandle(library.findOrThrow("granite_slab"), FunctionDescriptor.of(ValueLayout.JAVA_INT, p, p, p, p, p, p, p, p, p, p));
            var i = ValueLayout.JAVA_INT;
            tree = linker.downcallHandle(library.findOrThrow("granite_biome_tree"), FunctionDescriptor.of(ValueLayout.JAVA_LONG, p, ValueLayout.JAVA_LONG, i, i));
            // Takes well under a microsecond and never calls back, so Java may skip its thread bookkeeping.
            biome = linker.downcallHandle(library.findOrThrow("granite_biome"), FunctionDescriptor.of(i, ValueLayout.JAVA_LONG, i, i, i, i, i, i, i), Linker.Option.critical(false));
            System.out.println("[Granite] Rust world generation is on (" + platform + ").");
        } catch (Throwable t) {
            System.out.println("[Granite] Rust world generation is off, using Java: " + t.getMessage());
        }
        SLAB = slab;
        TREE = tree;
        BIOME = biome;
    }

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
        Path file = dir.resolve(Integer.toHexString(java.util.Arrays.hashCode(bytes)) + "-" + name);
        if (!Files.exists(file) || !java.util.Arrays.equals(Files.readAllBytes(file), bytes)) {
            Path tmp = Files.createTempFile(dir, "native", ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
        return file;
    }

    static MemorySegment allocate(ValueLayout layout, long count) {
        return Arena.ofAuto().allocate(layout.byteSize() * Math.max(1, count), 64);
    }
}
