package org.mod.shaders.core;

import java.nio.file.Path;
import java.util.Optional;

/**
 * Изоляция различий между шейдерными загрузчиками: Oculus (Forge 1.20.1), Iris (NeoForge/новые
 * версии). Вся логика мода работает только с этим интерфейсом и не знает про Minecraft.
 */
public interface IShaderManager {
    String name();

    /** Найден ли загрузчик и его API. */
    boolean isAvailable();

    /** Каталог shaderpacks загрузчика. */
    Path shaderpacksDir();

    boolean isShadersEnabled();

    void setShadersEnabled(boolean enabled) throws ShaderException;

    /** Имя выбранного пакета (папка или zip в shaderpacks). */
    Optional<String> selectedPack();

    /** Выбирает пакет в конфиге загрузчика (без перезагрузки). */
    void selectPack(String irisName) throws ShaderException;

    /** Перезагружает шейдеры. Только в render-потоке. */
    void reload() throws ShaderException;

    /**
     * Экран настроек опций пака самого загрузчика (там все слайдеры и переключатели пака).
     * Параметр и результат - net.minecraft.client.gui.screens.Screen; Object, чтобы core не
     * зависел от Minecraft.
     */
    Optional<Object> createSettingsScreen(Object parent);
}
