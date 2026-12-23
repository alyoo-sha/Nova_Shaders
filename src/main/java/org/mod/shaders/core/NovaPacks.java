package org.mod.shaders.core;

import java.util.List;

/**
 * Каталог шейдерпаков мода. Порядок = порядок кнопок в UI и приоритет при автовыборе
 * (первым идёт самый лёгкий пак).
 *
 * Чтобы добавить четвёртый пак: положите packs/&lt;id&gt;.zip, добавьте строку сюда и ключ
 * nova_shaders.pack.&lt;id&gt; в lang-файлы.
 */
public final class NovaPacks {
    public static final List<PackDef> ALL = List.of(
            new PackDef("solas", "NovaShaders-Solas", List.of("solas")),
            new PackDef("reverie", "NovaShaders-Reverie", List.of("reverie")),
            new PackDef("bliss", "NovaShaders-Bliss", List.of("bliss")));

    private NovaPacks() {}
}
