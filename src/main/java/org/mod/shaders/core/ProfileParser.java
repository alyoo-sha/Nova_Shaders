package org.mod.shaders.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Читает профили качества из shaders.properties самого пака (формат OptiFine/Iris):
 *
 * <pre>
 *   profile.LOW    = !BLOOM shadowMapResolution=1024 AO_MODE=1
 *   profile.MEDIUM = profile.LOW BLOOM          (ссылка на другой профиль)
 * </pre>
 *
 * Токен: {@code !ОПЦИЯ} = false, {@code ОПЦИЯ} = true, {@code ОПЦИЯ=значение}. Ссылки на другие
 * профили раскрываются. В результат попадают только профили КАЧЕСТВА (см. {@link #QUALITY}):
 * служебные вроде Bliss "SHADER_VERSION_LABEL" в UI не нужны.
 * Строки внутри #ifdef-блоков читаются безусловно (директивы препроцессора не вычисляются).
 */
public final class ProfileParser {
    /** Известные имена профилей качества от слабого к сильному. */
    public static final List<String> QUALITY = List.of(
            "POTATO", "TOASTER", "LOWEST", "LOW", "MEDIUM", "HIGH", "ULTRA", "EXTREME", "INSANE");

    private static final Pattern PROFILE_LINE = Pattern.compile("^profile\\.([A-Za-z0-9_]+)\\s*=\\s*(.*)$");

    private ProfileParser() {}

    /** @return имя профиля (в верхнем регистре) -> полный набор значений опций; порядок = QUALITY */
    public static Map<String, Map<String, String>> parse(List<String> rawLines) {
        Map<String, List<String>> raw = new LinkedHashMap<>();
        for (String line : joinContinuations(rawLines)) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("#")) continue;
            Matcher m = PROFILE_LINE.matcher(t);
            if (m.matches()) {
                String body = m.group(2).trim();
                raw.put(m.group(1).toUpperCase(Locale.ROOT),
                        body.isEmpty() ? List.of() : List.of(body.split("\\s+")));
            }
        }
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        for (String name : QUALITY) {
            if (raw.containsKey(name)) out.put(name, resolve(name, raw, new ArrayList<>()));
        }
        return Collections.unmodifiableMap(out);
    }

    private static Map<String, String> resolve(String name, Map<String, List<String>> raw, List<String> stack) {
        Map<String, String> values = new LinkedHashMap<>();
        if (stack.contains(name)) return values; // защита от циклов
        stack.add(name);
        for (String token : raw.getOrDefault(name, List.of())) {
            if (token.regionMatches(true, 0, "profile.", 0, 8)) {
                String ref = token.substring(8).toUpperCase(Locale.ROOT);
                if (raw.containsKey(ref)) values.putAll(resolve(ref, raw, stack));
            } else if (token.startsWith("!")) {
                values.put(token.substring(1), "false");
            } else if (token.indexOf('=') > 0) {
                int i = token.indexOf('=');
                values.put(token.substring(0, i), token.substring(i + 1));
            } else {
                values.put(token, "true");
            }
        }
        stack.remove(stack.size() - 1);
        return values;
    }

    /** Склеивает строки, оканчивающиеся на обратный слэш. */
    static List<String> joinContinuations(List<String> lines) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = null;
        for (String l : lines) {
            String s = l.stripTrailing();
            boolean cont = s.endsWith("\\");
            if (cont) s = s.substring(0, s.length() - 1);
            if (cur == null) cur = new StringBuilder(s); else cur.append(' ').append(s.strip());
            if (!cont) {
                out.add(cur.toString());
                cur = null;
            }
        }
        if (cur != null) out.add(cur.toString());
        return out;
    }
}
