package org.mod.shaders.client;

import net.minecraftforge.common.ForgeConfigSpec;

/** Клиентский конфиг: config/nova_shaders-client.toml. */
public final class NovaShadersConfig {
    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.ConfigValue<String> SELECTED_PACK;
    public static final ForgeConfigSpec.BooleanValue ACTIVATE_ON_STARTUP;
    public static final ForgeConfigSpec.IntValue WEAK_VRAM_MB;
    public static final ForgeConfigSpec.BooleanValue FIRST_RUN_DONE;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();
        SELECTED_PACK = b.comment("Preferred shader pack id: solas, reverie, bliss (empty = first available)",
                        "Предпочитаемый пак: solas, reverie, bliss (пусто = первый доступный)")
                .define("selectedPack", "");
        ACTIVATE_ON_STARTUP = b.comment("Select and enable the pack at startup (never overrides a pack you picked yourself)",
                        "Включать пак при запуске (чужой выбранный пак не перезаписывается)")
                .define("activateOnStartup", true);
        WEAK_VRAM_MB = b.comment("GPUs with less VRAM than this (MB) count as weak on first run",
                        "Видеокарты с меньшим объёмом VRAM (МБ) считаются слабыми при первом запуске")
                .defineInRange("weakVramMb", 2048, 256, 65536);
        FIRST_RUN_DONE = b.comment("Internal: first-run hardware check was performed",
                        "Служебный флаг: проверка железа при первом запуске выполнена")
                .define("firstRunDone", false);
        SPEC = b.build();
    }

    private NovaShadersConfig() {}
}
