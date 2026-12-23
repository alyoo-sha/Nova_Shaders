package org.mod.shaders.client;

import net.minecraftforge.fml.ModContainer;
import net.minecraftforge.fml.ModList;
import org.mod.shaders.NovaShaders;
import org.mod.shaders.core.NovaPacks;
import org.mod.shaders.core.PackInstaller;
import org.mod.shaders.core.ShaderController;

/** Единственный ShaderController клиента (ленивая инициализация). */
public final class ShadersRuntime {
    private static ShaderController controller;

    private ShadersRuntime() {}

    public static synchronized ShaderController controller() {
        if (controller == null) {
            String version = ModList.get().getModContainerById(NovaShaders.MOD_ID)
                    .map(ModContainer::getModInfo).map(i -> i.getVersion().toString()).orElse("0");
            controller = new ShaderController(new OculusShaderManager(),
                    new PackInstaller(ShadersRuntime.class.getClassLoader(), version),
                    NovaPacks.ALL, NovaShaders.LOGGER::warn);
        }
        return controller;
    }
}
