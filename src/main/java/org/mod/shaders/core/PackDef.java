package org.mod.shaders.core;

import java.util.List;

/**
 * Описание шейдерпака в каталоге мода.
 *
 * @param id         короткий id: совпадает с именем zip в packs/ (solas.zip) и с ключом локализации
 *                   nova_shaders.pack.&lt;id&gt;
 * @param folderName имя папки в shaderpacks, куда распаковывается встроенный пакет
 * @param hints      подстроки (в нижнем регистре) для поиска пакета, который игрок положил в
 *                   shaderpacks сам, если в моде он не встроен
 */
public record PackDef(String id, String folderName, List<String> hints) {
}
