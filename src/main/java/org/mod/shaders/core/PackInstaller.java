package org.mod.shaders.core;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Доставка шейдерпаков туда, где их видит Oculus/Iris (папка shaderpacks).
 *
 * Встроенные паки лежат в ресурсах мода: nova_shaders/packs/&lt;id&gt;/... плюс список файлов
 * nova_shaders/packs/&lt;id&gt;.manifest (его генерирует Gradle-задача bundleShaderpacks из
 * packs/&lt;id&gt;.zip). Загрузчик не умеет читать пакеты из jar, поэтому пакет распаковывается в
 * shaderpacks/&lt;folderName&gt;. Повторная распаковка - только при смене версии мода или состава пака.
 */
public final class PackInstaller {
    public static final String ROOT = "nova_shaders/packs/";
    private static final String STAMP = ".nova_shaders_stamp";

    private final ClassLoader cl;
    private final String modVersion;

    public PackInstaller(ClassLoader cl, String modVersion) {
        this.cl = cl;
        this.modVersion = modVersion;
    }

    public boolean isBundled(String id) {
        return cl.getResource(ROOT + id + ".manifest") != null;
    }

    /** Распаковывает встроенный пак и возвращает путь к его папке. */
    public Path extract(PackDef def, Path shaderpacksDir) throws IOException {
        List<String> files = readManifest(def.id());
        String stamp = modVersion + ":" + files.size() + ":" + String.join("\n", files).hashCode();
        Path dir = shaderpacksDir.resolve(def.folderName()).normalize();
        if (!dir.startsWith(shaderpacksDir.normalize()) || dir.equals(shaderpacksDir.normalize())) {
            throw new IOException("Bad pack folder: " + def.folderName());
        }
        Path stampFile = dir.resolve(STAMP);
        if (Files.exists(stampFile) && Files.readString(stampFile, StandardCharsets.UTF_8).equals(stamp)
                && Files.isDirectory(dir.resolve("shaders"))) {
            return dir;
        }
        if (Files.isDirectory(dir)) deleteRecursively(dir); // устаревшая копия (удаляем только свою папку)
        for (String rel : files) {
            Path target = dir.resolve(rel).normalize();
            if (!target.startsWith(dir)) continue; // защита от ../ в манифесте
            try (InputStream in = cl.getResourceAsStream(ROOT + def.id() + "/" + rel)) {
                if (in == null) throw new IOException("Missing resource: " + ROOT + def.id() + "/" + rel);
                Files.createDirectories(target.getParent());
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        Files.writeString(stampFile, stamp, StandardCharsets.UTF_8);
        return dir;
    }

    /**
     * Ищет в shaderpacks пак, который игрок положил сам (папка или zip), по подстрокам из hints.
     * Собственную распакованную папку мода пропускает.
     */
    public Optional<Path> findExternal(PackDef def, Path shaderpacksDir) {
        if (!Files.isDirectory(shaderpacksDir)) return Optional.empty();
        try (Stream<Path> s = Files.list(shaderpacksDir)) {
            return s.filter(p -> !p.getFileName().toString().equals(def.folderName()))
                    .filter(p -> matches(p, def.hints()))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .findFirst();
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private static boolean matches(Path p, List<String> hints) {
        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
        boolean zip = Files.isRegularFile(p) && n.endsWith(".zip");
        boolean dir = Files.isDirectory(p) && (Files.isDirectory(p.resolve("shaders")));
        if (!zip && !dir) return false;
        for (String h : hints) if (n.contains(h)) return true;
        return false;
    }

    /** Строки shaders/shaders.properties пака (папка или zip); пусто, если файла нет. */
    public List<String> readProperties(Path pack) {
        try {
            if (Files.isDirectory(pack)) {
                Path f = pack.resolve("shaders").resolve("shaders.properties");
                return Files.exists(f) ? Files.readAllLines(f, StandardCharsets.ISO_8859_1) : List.of();
            }
            try (ZipFile zf = new ZipFile(pack.toFile())) {
                ZipEntry best = null;
                var en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry e = en.nextElement();
                    String n = e.getName();
                    if (n.equals("shaders/shaders.properties")
                            || (n.endsWith("/shaders/shaders.properties") && best == null)) {
                        best = e;
                        if (n.equals("shaders/shaders.properties")) break;
                    }
                }
                if (best == null) return List.of();
                try (BufferedReader r = new BufferedReader(
                        new InputStreamReader(zf.getInputStream(best), StandardCharsets.ISO_8859_1))) {
                    List<String> lines = new ArrayList<>();
                    String l;
                    while ((l = r.readLine()) != null) lines.add(l);
                    return lines;
                }
            }
        } catch (IOException e) {
            return List.of();
        }
    }

    private List<String> readManifest(String id) throws IOException {
        List<String> files = new ArrayList<>();
        try (InputStream in = cl.getResourceAsStream(ROOT + id + ".manifest")) {
            if (in == null) throw new IOException("Pack '" + id + "' is not bundled");
            try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String l;
                while ((l = r.readLine()) != null) {
                    l = l.trim();
                    if (!l.isEmpty()) files.add(l);
                }
            }
        }
        return files;
    }

    private static void deleteRecursively(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : (Iterable<Path>) s.sorted(Comparator.reverseOrder())::iterator) Files.delete(p);
        }
    }
}
