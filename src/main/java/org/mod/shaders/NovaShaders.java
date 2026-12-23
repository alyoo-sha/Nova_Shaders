package org.mod.shaders;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

/**
 * Точка входа Forge. Мод клиентский: на выделенном сервере ничего не делает
 * (клиентский код вынесен в ClientBootstrap и не загружается на сервере).
 *
 * Шейдерпаки (Solas, Reverie, Bliss) лежат в ресурсах мода и распаковываются в shaderpacks;
 * управление ими идёт только через UI на Nova Core (NovaShadersScreen) и API загрузчика
 * Oculus (см. client/OculusShaderManager). Mixin не используется.
 */
@Mod(NovaShaders.MOD_ID)
public class NovaShaders {
    public static final String MOD_ID = "nova_shaders";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static IEventBus modEventBus;

    public NovaShaders(FMLJavaModLoadingContext context) {
        modEventBus = context.getModEventBus();

        if (FMLEnvironment.dist == Dist.CLIENT) {
            ClientBootstrap.init();
        }
    }

    public static ResourceLocation parse(String path) {
        return ResourceLocation.parse(path);
    }

    @Contract("_ -> new")
    public static @NotNull ResourceLocation makeId(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static ResourceLocation makeId(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }
}
