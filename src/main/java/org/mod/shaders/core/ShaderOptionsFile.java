package org.mod.shaders.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Файл значений опций пака: shaderpacks/&lt;имя пака&gt;.txt (key=value). Именно его читают
 * Iris/Oculus при загрузке пакета, поэтому запись сюда = смена #define в шейдерах.
 * Для папки "NovaShaders-Solas" файл называется "NovaShaders-Solas.txt", для zip -
 * "Name.zip.txt". Чужие строки и комментарии сохраняются, запись атомарная.
 */
public final class ShaderOptionsFile {
    private final Path file;

    public ShaderOptionsFile(Path file) {
        this.file = file;
    }

    public Path path() {
        return file;
    }

    public Map<String, String> read() throws IOException {
        Map<String, String> m = new LinkedHashMap<>();
        if (!Files.exists(file)) return m;
        for (String l : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String t = l.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            int i = t.indexOf('=');
            if (i > 0) m.put(t.substring(0, i).trim(), t.substring(i + 1).trim());
        }
        return m;
    }

    public void update(Map<String, String> changes) throws IOException {
        List<String> out = new ArrayList<>();
        Map<String, String> pending = new LinkedHashMap<>(changes);
        if (Files.exists(file)) {
            for (String l : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String t = l.trim();
                int i = t.indexOf('=');
                if (!t.isEmpty() && !t.startsWith("#") && i > 0) {
                    String key = t.substring(0, i).trim();
                    if (pending.containsKey(key)) {
                        out.add(key + "=" + pending.remove(key));
                        continue;
                    }
                }
                out.add(l);
            }
        }
        pending.forEach((k, v) -> out.add(k + "=" + v));
        Files.createDirectories(file.toAbsolutePath().getParent());
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.write(tmp, out, StandardCharsets.UTF_8);
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
