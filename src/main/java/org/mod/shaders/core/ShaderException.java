package org.mod.shaders.core;

/** Ошибка при работе с шейдерным загрузчиком (Oculus/Iris). Никогда не должна ронять игру. */
public class ShaderException extends Exception {
    public ShaderException(String message) {
        super(message);
    }

    public ShaderException(String message, Throwable cause) {
        super(message, cause);
    }
}
