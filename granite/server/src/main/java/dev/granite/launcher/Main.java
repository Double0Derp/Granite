package dev.granite.launcher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Granite server jar. One jar, one JVM: Fabric Loader, the Granite Core mod and the performance mods are all
 * inside it, and Fabric's KnotServer is started in this same process, exactly like fabric-server-launch.jar.
 * The only thing fetched from the network is Mojang's own server.jar (it cannot be redistributed).
 *
 * Compiled for Java 8, so every Granite jar can at least start and say which Java it needs.
 */
@SuppressWarnings("unchecked")
public final class Main {
    /** Written by the build into granite/build.properties: one jar per Minecraft version. */
    static final Properties BUILD = buildInfo();
    static final String VERSION = BUILD.getProperty("version");
    static final String MC = BUILD.getProperty("minecraft");
    static final int JAVA = Integer.parseInt(BUILD.getProperty("java"));
    static final int RUNNING_JAVA = runningJava();
    static final Path HOME = Paths.get(".granite");

    /** Built-in mod id | user mod id pairs that crash together without declaring it. */
    static final Set<String> KNOWN_CLASHES = new HashSet<>(Arrays.asList(
        "vmp|moonrise", "c2me|moonrise", "scalablelux|moonrise", "scalablelux|starlight", "starlight|phosphor", "phosphor|starlight"));

    public static void main(String[] args) throws Exception {
        if (RUNNING_JAVA < JAVA) {
            System.err.println("[Granite] Minecraft " + MC + " needs Java " + JAVA + " or newer. You are running Java " + RUNNING_JAVA + ".");
            System.exit(1);
        }
        List<String[]> index = readIndex();
        Properties cfg = loadConfig(index);

        Path serverJar = Paths.get(fabricLauncherProps().getProperty("serverJar", "server.jar"));
        ensureVanillaServer(serverJar);

        Set<String> userModIds = scanModIds(Paths.get("mods"));
        Set<String> userBreaks = scanRelations(Paths.get("mods"));
        List<Path> addMods = new ArrayList<>();
        List<String> tooOldFor = new ArrayList<>();
        for (String[] mod : index) {
            String key = mod[0], entry = mod[2];
            String name = entry.substring(entry.lastIndexOf('/') + 1);
            if (!bool(cfg, "mod." + key, Boolean.parseBoolean(mod[1]))) continue;
            Path out = extract(entry, HOME.resolve("mods").resolve(name));
            int needs = neededJava(out);
            if (RUNNING_JAVA < needs) {
                tooOldFor.add(key + " (Java " + needs + ")");
                continue;
            }
            Set<String> ids = scanModIds(out);
            Set<String> same = new HashSet<>(ids);
            same.retainAll(userModIds);
            if (!same.isEmpty()) { log(name + " is already in mods/, using your copy."); continue; }
            Set<String> clash = new HashSet<>(ids);
            clash.retainAll(userBreaks);
            Set<String> theirs = scanRelations(out);
            theirs.retainAll(userModIds);
            for (String id : ids) for (String user : userModIds) if (KNOWN_CLASHES.contains(id + "|" + user)) theirs.add(user);
            if (!clash.isEmpty() || !theirs.isEmpty()) {
                log("Leaving out built-in " + key + ": it doesn't work together with " + (theirs.isEmpty() ? "a mod in mods/" : String.join(", ", theirs)) + ".");
                continue;
            }
            addMods.add(out);
        }
        pruneStale(HOME.resolve("mods"), addMods);
        if (!tooOldFor.isEmpty()) {
            log("Running on Java " + RUNNING_JAVA + " without these built-in mods, which need a newer Java: " + String.join(", ", tooOldFor) + ".");
        }

        writeC2meDefaults(addMods);
        System.setProperty("fabric.gameJarPath", serverJar.toAbsolutePath().toString());
        if (!addMods.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (Path p : addMods) {
                if (b.length() > 0) b.append(java.io.File.pathSeparator);
                b.append(p.toAbsolutePath());
            }
            System.setProperty("fabric.addMods", b.toString());
        }
        System.setProperty("granite.version", VERSION);
        log("Granite " + VERSION + " starting Minecraft " + MC + " (" + addMods.size() + " built-in mods)");

        try {
            Class<?> knot = Class.forName("net.fabricmc.loader.impl.launch.knot.KnotServer");
            Method main = knot.getMethod("main", String[].class);
            main.invoke(null, (Object) args);
        } catch (InvocationTargetException e) {
            Throwable t = e.getCause();
            if (t instanceof Exception) throw (Exception) t;
            if (t instanceof Error) throw (Error) t;
            throw e;
        }
    }

    // ---------------------------------------------------------------- config

    private static Properties loadConfig(List<String[]> index) throws IOException {
        Path file = Paths.get("granite.properties");
        Properties p = new Properties();
        if (Files.exists(file)) {
            try (Reader r = Files.newBufferedReader(file)) { p.load(r); }
        }
        // Add any built-in mod this file doesn't mention yet (new file, or a newer Granite with more mods).
        StringBuilder add = new StringBuilder();
        for (String[] mod : index) {
            if (!p.containsKey("mod." + mod[0])) add.append("mod.").append(mod[0]).append('=').append(mod[1]).append('\n');
        }
        if (add.length() > 0) {
            String head = Files.exists(file) ? "" : "# Granite settings.\n"
                + "# Built-in mods: set one to false to leave it out. A mod with the same id in mods/ always replaces the built-in copy.\n";
            writeString(file, (Files.exists(file) ? readString(file) : "") + head + add);
            try (Reader r = Files.newBufferedReader(file)) { p = new Properties(); p.load(r); }
        }
        return p;
    }

    private static Properties fabricLauncherProps() {
        Properties p = new Properties();
        Path f = Paths.get("fabric-server-launcher.properties");
        if (Files.exists(f)) {
            try (Reader r = Files.newBufferedReader(f)) { p.load(r); } catch (IOException ignored) { }
        }
        return p;
    }

    private static boolean bool(Properties p, String k, boolean def) {
        String v = p.getProperty(k);
        return v == null ? def : Boolean.parseBoolean(v.trim());
    }

    // ---------------------------------------------------------------- vanilla

    private static void ensureVanillaServer(Path jar) throws Exception {
        Files.createDirectories(HOME);
        String own = BUILD.getProperty("serverSha1");
        if (own != null) { checkOwnServer(jar, own); return; }
        Path cache = HOME.resolve("minecraft-" + MC + ".json");
        Map<String, Object> version;
        // Fast path: server.jar already matches the hash saved from Mojang's version info, no network needed.
        if (Files.exists(cache) && Files.exists(jar)) {
            try {
                Map<String, Object> saved = Json.obj(Json.parse(readString(cache)));
                String sha = (String) Json.obj(Json.obj(saved.get("downloads")).get("server")).get("sha1");
                Path stamp = HOME.resolve("server-jar.ok");
                String key = sha + " " + Files.size(jar) + " " + Files.getLastModifiedTime(jar).toMillis();
                if (Files.exists(stamp) && readString(stamp).equals(key)) return;
                if (sha.equalsIgnoreCase(hash(jar, "SHA-1"))) { writeString(stamp, key); return; }
            } catch (Exception ignored) { }
        }
        try {
            Map<String, Object> manifest = Json.obj(Json.parse(getString("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json")));
            String url = null;
            for (Object o : Json.arr(manifest.get("versions"))) {
                Map<String, Object> v = Json.obj(o);
                if (MC.equals(v.get("id"))) url = (String) v.get("url");
            }
            if (url == null) throw new IllegalStateException("Minecraft version " + MC + " does not exist");
            String text = getString(url);
            writeString(cache, text);
            version = Json.obj(Json.parse(text));
        } catch (IOException e) {
            if (!Files.exists(cache) && Files.exists(jar)) {
                log("Offline, using existing " + jar + " without verifying it.");
                return;
            }
            if (!Files.exists(cache)) throw new IOException("Can't reach Mojang to download the server jar and none is saved yet", e);
            log("Offline, checking " + jar + " against saved version info.");
            version = Json.obj(Json.parse(readString(cache)));
        }
        Map<String, Object> server = Json.obj(Json.obj(version.get("downloads")).get("server"));
        String sha1 = (String) server.get("sha1");
        if (Files.exists(jar) && sha1.equalsIgnoreCase(hash(jar, "SHA-1"))) return;
        if (Files.exists(jar)) log(jar + " is not the Minecraft " + MC + " server, replacing it.");
        log("Downloading the Minecraft " + MC + " server from Mojang...");
        download((String) server.get("url"), jar, sha1);
    }

    /** Mojang no longer offers downloads of its oldest servers, so for those the owner brings the file. */
    private static void checkOwnServer(Path jar, String sha1) throws IOException {
        if (Files.exists(jar) && sha1.equalsIgnoreCase(hash(jar, "SHA-1"))) return;
        // Any file name will do: look for the right jar next to Granite and copy it into place.
        if (!Files.exists(jar)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(Paths.get(""), "*.jar")) {
                for (Path p : ds) {
                    if (Files.size(p) > 3_000_000 || !sha1.equalsIgnoreCase(hash(p, "SHA-1"))) continue; // these servers are all under 2 MB
                    Files.copy(p, jar);
                    log("Found the Minecraft " + MC + " server in " + p + ", saved it as " + jar + ".");
                    return;
                }
            }
        }
        System.err.println(Files.exists(jar)
            ? "[Granite] " + jar + " is not the original Minecraft " + MC + " server."
            : "[Granite] There is no " + jar + " here.");
        System.err.println("[Granite] Mojang doesn't offer the Minecraft " + MC + " server for download any more, so Granite can't fetch it.");
        System.err.println("[Granite] Put your own unmodified copy in this folder, under any name. Its SHA-1 is " + sha1 + ".");
        System.exit(1);
    }

    // ---------------------------------------------------------------- built-in mods

    private static List<String[]> readIndex() throws IOException {
        try (InputStream in = Main.class.getResourceAsStream("/granite/mods.index")) {
            if (in == null) throw new IOException("This Granite jar is missing its mod list");
            List<String[]> out = new ArrayList<>();
            for (String line : new String(readAll(in), StandardCharsets.UTF_8).split("\\R")) {
                if (!line.trim().isEmpty()) out.add(line.trim().split(" ", 3));
            }
            return out;
        }
    }

    /** Writes a bundled mod to .granite/mods unless an identical copy is already there. */
    private static String selfStamp;

    /** Identifies this exact Granite jar, so bundled mods are only re-checked after an update. */
    private static String selfStamp() {
        if (selfStamp == null) {
            try {
                Path self = Paths.get(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI());
                selfStamp = VERSION + " " + Files.size(self) + " " + Files.getLastModifiedTime(self).toMillis();
            } catch (Exception e) {
                selfStamp = VERSION + " " + System.nanoTime();
            }
        }
        return selfStamp;
    }

    private static Path extract(String resource, Path out) throws IOException {
        Files.createDirectories(out.getParent());
        Path stamp = out.resolveSibling(out.getFileName() + ".stamp");
        if (Files.exists(out) && Files.exists(stamp) && readString(stamp).equals(selfStamp())) return out;
        try (InputStream in = Main.class.getResourceAsStream("/" + resource)) {
            if (in == null) throw new IOException("Missing from this jar: " + resource);
            byte[] data = readAll(in);
            if (!(Files.exists(out) && Files.size(out) == data.length && hashBytes(data).equals(hash(out, "SHA-256")))) {
                Path tmp = out.resolveSibling(out.getFileName() + ".tmp");
                Files.write(tmp, data);
                Files.move(tmp, out, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        writeString(stamp, selfStamp());
        return out;
    }

    /** Removes mod jars left behind by an older Granite so two versions never load together. */
    private static void pruneStale(Path dir, List<Path> keep) {
        Set<Path> keepAbs = new HashSet<>();
        for (Path p : keep) keepAbs.add(p.toAbsolutePath());
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(dir, "*.jar")) {
            for (Path p : ds) {
                if (!keepAbs.contains(p.toAbsolutePath())) {
                    Files.deleteIfExists(p);
                    Files.deleteIfExists(p.resolveSibling(p.getFileName() + ".stamp"));
                }
            }
        } catch (IOException ignored) { }
    }

    /** Mod ids that a jar (or every jar in a folder) says it breaks or conflicts with. */
    private static Set<String> scanRelations(Path path) {
        Set<String> ids = new HashSet<>();
        if (Files.isDirectory(path)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(path, "*.jar")) {
                for (Path p : ds) ids.addAll(scanRelations(p));
            } catch (IOException ignored) { }
            return ids;
        }
        if (!Files.isRegularFile(path)) return ids;
        try (ZipFile zip = new ZipFile(path.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) return ids;
            try (InputStream in = zip.getInputStream(entry)) {
                Map<String, Object> json = Json.obj(Json.parse(new String(readAll(in), StandardCharsets.UTF_8)));
                for (String k : new String[] {"breaks", "conflicts"}) {
                    Object o = json.get(k);
                    if (o instanceof Map) ids.addAll(((Map<String, Object>) o).keySet());
                }
            }
        } catch (Exception ignored) { }
        return ids;
    }

    private static Set<String> scanModIds(Path path) {
        Set<String> ids = new HashSet<>();
        if (Files.isDirectory(path)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(path, "*.jar")) {
                for (Path p : ds) ids.addAll(scanModIds(p));
            } catch (IOException ignored) { }
            return ids;
        }
        if (!Files.isRegularFile(path)) return ids;
        try (ZipFile zip = new ZipFile(path.toFile())) {
            ZipEntry entry = zip.getEntry("fabric.mod.json");
            if (entry == null) return ids;
            try (InputStream in = zip.getInputStream(entry)) {
                Object id = Json.obj(Json.parse(new String(readAll(in), StandardCharsets.UTF_8))).get("id");
                if (id != null) ids.add(id.toString());
            }
        } catch (Exception ignored) { }
        return ids;
    }

    /**
     * C2ME picks one worker thread on small hosts (2 to 4 vCPUs without SMT), which measurably slows loading and
     * generation there. On a first start, Granite sets C2ME's default to C2ME's own formula but never below 2.
     * An existing config/c2me.toml is never touched.
     */
    /** Mid-tick chunk tasks: measured ~20% faster loading of an entity-heavy world (see README). 1 ms. */
    static final String MID_TICK = "1000000";

    /**
     * Granite's C2ME defaults: at least 2 worker threads (C2ME picks 1 on 2-core hosts) and chunk tasks run
     * during the tick as well as between ticks. Written into a new config; in an existing one, only options
     * still at "default" are changed, so anything a server owner set stays as it is.
     */
    private static void writeC2meDefaults(List<Path> addMods) {
        boolean c2me = false;
        for (Path p : addMods) if (p.getFileName().toString().startsWith("c2me")) c2me = true;
        try {
            Files.createDirectories(Paths.get("config")); // FerriteCore for 1.17 doesn't make this folder itself
        } catch (IOException e) {
            log("Could not create the config folder: " + e.getMessage());
        }
        Path file = Paths.get("config", "c2me.toml");
        if (!c2me || "builtin".equals(BUILD.getProperty("c2meThreads"))) return;
        try {
            if (!Files.exists(file)) {
                Files.createDirectories(file.getParent());
                writeString(file, "version = " + BUILD.getProperty("c2meConfig", "3") + "\n"
                    + c2meThreadSetting()
                    + "[generalOptimizations]\n"
                    + "midTickChunkTasksInterval = " + MID_TICK + "\n"
                    + ("default".equals(BUILD.getProperty("c2meWorldgen")) ? "" : "[threadedWorldGen]\nenabled = " + BUILD.getProperty("c2meWorldgen") + "\n"));
                return;
            }
            String text = readString(file);
            String updated = text.replaceAll("(?m)^(\\s*midTickChunkTasksInterval\\s*=\\s*)\"default\"", "$1" + MID_TICK);
            if (!updated.equals(text)) {
                writeString(file, updated);
                log("Turned on C2ME mid-tick chunk tasks in config/c2me.toml (was at its default)");
            }
        } catch (IOException e) {
            log("Could not write config/c2me.toml: " + e.getMessage());
        }
    }

    /** C2ME before 1.19.2 takes a plain number. It is only written where C2ME itself would choose a single thread. */
    private static String c2meThreadSetting() {
        if (!"number".equals(BUILD.getProperty("c2meThreads")))
            return "defaultGlobalExecutorParallelismExpression = \"" + c2meThreads() + "\"\n";
        return Runtime.getRuntime().availableProcessors() < 5 ? "globalExecutorParallelism = 2\n" : "";
    }

    /**
     * C2ME's own default thread count, but never below 2, so small machines still load chunks in parallel.
     * Older C2ME builds (26.1, 1.21.10) use other variables and a different default; they get theirs.
     */
    static String c2meThreads() {
        if ("legacy".equals(BUILD.getProperty("c2meThreads"))) {
            return "max(2, min(if(is_windows, (cpus / 1.6), (cpus / 1.3)) - if(is_client, 1, 0), ((mem_gb - (if(is_client, 1.0, 0.5))) / 0.6)))";
        }
        return "max(2, min(if(is_smt_probably_enabled, cores, max((cores * 0.75) - 1, cores - 4)) - if(is_client, 1, 0), ((mem_gb - (if(is_client, 1.0, 0.5))) * 3.0)))";
    }

    private static Properties buildInfo() {
        Properties p = new Properties();
        try (InputStream in = Main.class.getResourceAsStream("/granite/build.properties")) {
            if (in == null) throw new IllegalStateException("granite/build.properties is missing from the jar");
            p.load(in);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return p;
    }

    // ---------------------------------------------------------------- Java

    private static int runningJava() {
        String v = System.getProperty("java.specification.version", "8");
        try {
            return Integer.parseInt(v.startsWith("1.") ? v.substring(2) : v);
        } catch (NumberFormatException e) {
            return 8;
        }
    }

    /** The Java version a mod jar asks for in its fabric.mod.json, or 0. */
    private static int neededJava(Path jar) {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            try (InputStream in = zip.getInputStream(zip.getEntry("fabric.mod.json"))) {
                Object depends = Json.obj(Json.parse(new String(readAll(in), StandardCharsets.UTF_8))).get("depends");
                Object java = depends instanceof Map ? ((Map<String, Object>) depends).get("java") : null;
                Matcher m = Pattern.compile("^>=\\s*(\\d+)").matcher(String.valueOf(java));
                return m.find() ? Integer.parseInt(m.group(1)) : 0;
            }
        } catch (Exception e) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- IO helpers

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15_000);
        c.setReadTimeout(60_000);
        c.setRequestProperty("User-Agent", "granite/" + VERSION);
        if (c.getResponseCode() != 200) {
            c.disconnect();
            throw new IOException("HTTP " + c.getResponseCode() + " from " + url);
        }
        return c;
    }

    private static String getString(String url) throws IOException {
        try (InputStream in = open(url).getInputStream()) {
            return new String(readAll(in), StandardCharsets.UTF_8);
        }
    }

    private static void download(String url, Path target, String sha1) throws IOException {
        if (target.getParent() != null) Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".part");
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                try (InputStream in = open(url).getInputStream()) { Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING); }
                if (!sha1.equalsIgnoreCase(hash(tmp, "SHA-1"))) throw new IOException("Checksum mismatch for " + url);
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                return;
            } catch (IOException e) {
                last = e;
            }
        }
        Files.deleteIfExists(tmp);
        throw last;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private static String readString(Path p) throws IOException { return new String(Files.readAllBytes(p), StandardCharsets.UTF_8); }

    private static void writeString(Path p, String s) throws IOException { Files.write(p, s.getBytes(StandardCharsets.UTF_8)); }

    static String hash(Path file, String algo) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance(algo);
            try (InputStream in = Files.newInputStream(file)) {
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = in.read(buf)) > 0) md.update(buf, 0, n);
            }
            return hex(md.digest());
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    private static String hashBytes(byte[] data) {
        try { return hex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static String hex(byte[] d) {
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    static void log(String msg) { System.out.println("[Granite] " + msg); }
}
