package org.mod.shaders.client;

import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
import org.mod.shaders.core.IShaderManager;
import org.mod.shaders.core.ShaderException;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Optional;

/**
 * IShaderManager поверх Oculus (порт Iris для Forge 1.20.1).
 *
 * Публичный API Iris (IrisApi v0) не умеет выбирать пакет и перезагружать шейдеры, поэтому
 * используются внутренние классы через РЕФЛЕКСИЮ (compile-зависимости от Oculus нет - мод
 * собирается и запускается без него):
 *
 *   Iris.getIrisConfig()                -> IrisConfig
 *   IrisConfig.areShadersEnabled() / setShadersEnabled(boolean)
 *   IrisConfig.getShaderPackName()      -> Optional&lt;String&gt;
 *   IrisConfig.setShaderPackName(String)
 *   IrisConfig.save()
 *   Iris.reload()                       (только в render-потоке)
 *   Iris.getShaderpacksDirectory()      -> Path
 *   IrisApi.getInstance().openMainIrisScreenObj(parent) -> экран опций пака
 *
 * Пакеты: net.coderbot.iris (Oculus 1.20.1) и net.irisshaders.iris (Iris 1.7+ / NeoForge);
 * пробуются оба. Если сигнатуры не совпали, isAvailable() = false: мод работает в режиме
 * "без загрузчика" и ничего не роняет.
 */
public final class OculusShaderManager implements IShaderManager {
    private static final String[] BASES = {"net.coderbot.iris", "net.irisshaders.iris"};

    private Class<?> iris;
    private String base;
    private boolean resolved;

    private synchronized boolean resolve() {
        if (resolved) return iris != null;
        resolved = true;
        if (!ModList.get().isLoaded("oculus") && !ModList.get().isLoaded("iris")) return false;
        for (String b : BASES) {
            try {
                Class<?> c = Class.forName(b + ".Iris");
                c.getMethod("getIrisConfig");
                c.getMethod("reload");
                iris = c;
                base = b;
                return true;
            } catch (Throwable ignored) {
                // пробуем следующий вариант
            }
        }
        return false;
    }

    @Override
    public String name() {
        return "Oculus/Iris";
    }

    @Override
    public boolean isAvailable() {
        return resolve();
    }

    private Object config() throws ShaderException {
        if (!resolve()) throw new ShaderException("Oculus/Iris not available");
        try {
            return iris.getMethod("getIrisConfig").invoke(null);
        } catch (Throwable t) {
            throw new ShaderException("Iris config unavailable: " + t, t);
        }
    }

    private static Object call(Object target, String method, Class<?>[] types, Object... args) throws ShaderException {
        try {
            Method m = target.getClass().getMethod(method, types);
            return m.invoke(target, args);
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            throw new ShaderException(method + " failed: " + c, c);
        }
    }

    @Override
    public Path shaderpacksDir() {
        if (resolve()) {
            try {
                Object p = iris.getMethod("getShaderpacksDirectory").invoke(null);
                if (p instanceof Path path) return path;
            } catch (Throwable ignored) {
                // запасной путь ниже
            }
        }
        return FMLPaths.GAMEDIR.get().resolve("shaderpacks");
    }

    @Override
    public boolean isShadersEnabled() {
        try {
            return (Boolean) call(config(), "areShadersEnabled", new Class<?>[0]);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void setShadersEnabled(boolean enabled) throws ShaderException {
        Object cfg = config();
        call(cfg, "setShadersEnabled", new Class<?>[]{boolean.class}, enabled);
        call(cfg, "save", new Class<?>[0]);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<String> selectedPack() {
        try {
            Object o = call(config(), "getShaderPackName", new Class<?>[0]);
            return o instanceof Optional<?> opt ? (Optional<String>) opt : Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    @Override
    public void selectPack(String irisName) throws ShaderException {
        Object cfg = config();
        call(cfg, "setShaderPackName", new Class<?>[]{String.class}, irisName);
        call(cfg, "save", new Class<?>[0]);
    }

    @Override
    public void reload() throws ShaderException {
        if (!resolve()) throw new ShaderException("Oculus/Iris not available");
        try {
            iris.getMethod("reload").invoke(null);
        } catch (Throwable t) {
            Throwable c = t.getCause() != null ? t.getCause() : t;
            throw new ShaderException("Iris.reload failed: " + c, c);
        }
    }

    @Override
    public Optional<Object> createSettingsScreen(Object parent) {
        if (!resolve()) return Optional.empty();
        try {
            Class<?> api = Class.forName(base + ".api.v0.IrisApi");
            Object inst = api.getMethod("getInstance").invoke(null);
            return Optional.ofNullable(api.getMethod("openMainIrisScreenObj", Object.class).invoke(inst, parent));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }
}
