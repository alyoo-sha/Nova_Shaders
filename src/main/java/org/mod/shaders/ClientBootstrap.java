package org.mod.shaders;

import com.mojang.brigadier.Command;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.OptionsScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;
import org.mod.shaders.client.GpuProbe;
import org.mod.shaders.client.NovaShadersConfig;
import org.mod.shaders.client.NovaShadersScreen;
import org.mod.shaders.client.ShadersRuntime;
import org.mod.shaders.core.ShaderController;
import org.mod.shaders.core.ShaderController.PackState;

/**
 * Клиентская часть: конфиг, запуск (распаковка паков, автовыбор), первый запуск с проверкой
 * железа, способы открыть UI. Загружается только на клиенте.
 */
final class ClientBootstrap {
    private static final KeyMapping OPEN_KEY = new KeyMapping("key.nova_shaders.open",
            GLFW.GLFW_KEY_UNKNOWN, "key.categories.nova_shaders");

    /** Конфиг загрузчика изменён при запуске: перезагрузить шейдеры после входа в мир. */
    private static boolean reloadPending;
    private static Component pendingMessage;

    private ClientBootstrap() {}

    static void init() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, NovaShadersConfig.SPEC);
        NovaShaders.modEventBus.addListener(ClientBootstrap::onClientSetup);
        NovaShaders.modEventBus.addListener(ClientBootstrap::onRegisterKeys);
        MinecraftForge.EVENT_BUS.addListener(ClientBootstrap::onLogin);
        MinecraftForge.EVENT_BUS.addListener(ClientBootstrap::onTick);
        MinecraftForge.EVENT_BUS.addListener(ClientBootstrap::onScreenInit);
        MinecraftForge.EVENT_BUS.addListener(ClientBootstrap::onCommands);
    }

    // ------------------------------------------------------------------ запуск

    private static void onClientSetup(FMLClientSetupEvent e) {
        e.enqueueWork(() -> {
            try {
                ShaderController ctl = ShadersRuntime.controller();
                ctl.refresh();
                boolean changed = firstRunCheck(ctl);
                changed |= ctl.startup(NovaShadersConfig.SELECTED_PACK.get(), NovaShadersConfig.ACTIVATE_ON_STARTUP.get());
                reloadPending = changed && ctl.loaderAvailable();
                if (!ctl.loaderAvailable() && pendingMessage == null) {
                    pendingMessage = Component.translatable("nova_shaders.msg.no_loader_hint");
                }
            } catch (Throwable t) { // мод никогда не должен ронять запуск игры
                NovaShaders.LOGGER.error("Nova Shaders startup failed, continuing without shaders", t);
            }
        });
    }

    /**
     * Первый запуск: слабая видеокарта (мало VRAM или встроенная графика) -> самый лёгкий пак и
     * его самый низкий профиль, плюс сообщение в чате. @return true, если записан профиль.
     */
    private static boolean firstRunCheck(ShaderController ctl) {
        if (NovaShadersConfig.FIRST_RUN_DONE.get()) return false;
        boolean wrote = false;
        GpuProbe.Info info = GpuProbe.probe(NovaShadersConfig.WEAK_VRAM_MB.get());
        NovaShaders.LOGGER.info("Nova Shaders GPU probe: {}", info);
        if (info.weak()) {
            PackState p = ctl.pick("solas"); // каталог начинается с самого лёгкого пака
            if (p != null) {
                NovaShadersConfig.SELECTED_PACK.set(p.def().id());
                String lowest = p.profiles().containsKey("LOW") ? "LOW"
                        : p.profiles().keySet().stream().findFirst().orElse(null);
                if (lowest != null) wrote = ctl.writeProfileQuietly(p.def().id(), lowest);
            }
            pendingMessage = Component.translatable("nova_shaders.msg.first_run_weak", info.renderer());
        } else {
            pendingMessage = Component.translatable("nova_shaders.msg.first_run_ok", info.renderer());
        }
        NovaShadersConfig.FIRST_RUN_DONE.set(true);
        NovaShadersConfig.SPEC.save();
        return wrote;
    }

    private static void onLogin(ClientPlayerNetworkEvent.LoggingIn e) {
        Minecraft mc = Minecraft.getInstance();
        if (pendingMessage != null) {
            mc.gui.getChat().addMessage(pendingMessage);
            pendingMessage = null;
        }
        if (reloadPending) {
            reloadPending = false;
            mc.execute(() -> ShadersRuntime.controller().reload());
        }
    }

    // ------------------------------------------------------------------ как открыть UI

    private static void open(Screen parent) {
        Minecraft.getInstance().setScreen(new NovaShadersScreen(parent));
    }

    private static void onRegisterKeys(RegisterKeyMappingsEvent e) {
        e.register(OPEN_KEY);
    }

    private static void onTick(TickEvent.ClientTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        while (OPEN_KEY.consumeClick()) {
            if (mc.screen == null) open(null);
        }
    }

    /** Кнопка в левом верхнем углу меню паузы и настроек. */
    private static void onScreenInit(ScreenEvent.Init.Post e) {
        Screen s = e.getScreen();
        if (!(s instanceof PauseScreen) && !(s instanceof OptionsScreen)) return;
        e.addListener(Button.builder(Component.translatable("nova_shaders.button.open"), b -> open(s))
                .bounds(6, 6, 110, 20).build());
    }

    private static void onCommands(RegisterClientCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("novashaders").executes(c -> {
            // экран чата закрывается сразу после команды, поэтому открываем на следующем тике
            Minecraft.getInstance().tell(() -> open(null));
            return Command.SINGLE_SUCCESS;
        }));
    }
}
