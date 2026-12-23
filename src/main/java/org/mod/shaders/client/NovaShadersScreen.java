package org.mod.shaders.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import org.mod.nova_core.ui.api.ButtonWidget;
import org.mod.nova_core.ui.api.Checkbox;
import org.mod.nova_core.ui.api.HStack;
import org.mod.nova_core.ui.api.Panel;
import org.mod.nova_core.ui.api.TextWidget;
import org.mod.nova_core.ui.api.VStack;
import org.mod.nova_core.ui.component.Widget;
import org.mod.nova_core.ui.graphics.UiText;
import org.mod.nova_core.ui.layout.Alignment;
import org.mod.nova_core.ui.layout.Insets;
import org.mod.nova_core.ui.layout.SizeMode;
import org.mod.nova_core.ui.minecraft.NovaTexts;
import org.mod.nova_core.ui.minecraft.UIScreen;
import org.mod.nova_core.ui.state.Signal;
import org.mod.nova_core.ui.state.Subscription;
import org.mod.nova_core.ui.style.ButtonStyle;
import org.mod.nova_core.ui.style.Styles;
import org.mod.nova_core.ui.theme.ThemeManager;
import org.mod.shaders.core.ShaderController;
import org.mod.shaders.core.ShaderController.PackState;
import org.mod.shaders.core.ShaderController.Result;

import java.util.Optional;

/**
 * Экран управления шейдерами на Nova Core: включение, выбор пака, профиль качества,
 * перезагрузка и переход к экрану опций пака (Oculus). Открывается кнопкой в меню паузы /
 * настроек, клавишей (по умолчанию не назначена) или командой /novashaders.
 *
 * Состояние экрана (сигналы) живёт в полях: build() вызывается заново при ресайзе и после
 * каждого действия, а значения должны сохраняться. Действия выполняются через defer(): они
 * могут надолго занять render-поток (перезагрузка шейдеров) и пересоздают виджеты.
 */
public final class NovaShadersScreen extends UIScreen {
    private static final int PANEL_W = 330;
    private static final int PANEL_H = 226;
    private static final int PAD = 14;
    private static final int MUTED = 0xFFC8D2E6;
    private static final int DIM = 0xFF8C96AA;

    private final Screen parent;
    private final ShaderController ctl = ShadersRuntime.controller();

    private final Signal<Boolean> enabled = Signal.of(ctl.shadersEnabled());
    private final Signal<UiText> status = Signal.of(UiText.literal(""));
    private final Subscription enabledSub;

    public NovaShadersScreen(Screen parent) {
        super(Component.translatable("nova_shaders.screen.title"));
        this.parent = parent;
        this.enabledSub = enabled.subscribe(on -> defer(() -> onEnabledToggled(on)));
    }

    // ------------------------------------------------------------------ lifecycle

    @Override
    protected void init() {
        ctl.refresh(); // дёшево: распаковка только при смене версии мода
        super.init();
    }

    @Override
    public void removed() {
        enabledSub.cancel();
        super.removed();
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void build(Widget root) {
        int h = Math.min(PANEL_H, root.getHeight() - 8);
        Panel panel = new Panel((root.getWidth() - PANEL_W) / 2, (root.getHeight() - h) / 2, PANEL_W, h);

        VStack stack = new VStack(0, 0, 0, 0);
        stack.setSizeMode(SizeMode.FILL, SizeMode.FILL);
        stack.setPadding(Insets.all(PAD)).setGap(5).setAlignment(Alignment.STRETCH);

        Optional<PackState> active = ctl.activePack();
        PackState shown = active.orElseGet(() -> ctl.pick(NovaShadersConfig.SELECTED_PACK.get()));

        stack.add(new TextWidget(0, 0, 0, 12, NovaTexts.bold(NovaTexts.tr("nova_shaders.screen.title")))
                .setAlignment(Alignment.CENTER));

        Checkbox on = new Checkbox(0, 0, NovaTexts.tr("nova_shaders.ui.enabled"), enabled);
        on.setActive(ctl.loaderAvailable());
        stack.add(on);

        stack.add(label("nova_shaders.ui.pack"));
        stack.add(packRow(active.orElse(null)));
        stack.add(new TextWidget(0, 0, 0, 10, packInfo(shown)).setColor(DIM).setEllipsize(true));

        stack.add(label("nova_shaders.ui.profile"));
        stack.add(profileRow(shown));

        Widget spacer = new Widget(0, 0, 0, 0);
        spacer.setWeight(1f);
        stack.add(spacer);

        TextWidget statusLine = new TextWidget(0, 0, 0, 10, UiText.literal("")).setColor(0xFFE6D58C)
                .setAlignment(Alignment.CENTER).setEllipsize(true);
        statusLine.bindText(status);
        stack.add(statusLine);
        stack.add(bottomRow(shown));
        stack.add(new TextWidget(0, 0, 0, 10, NovaTexts.tr("nova_shaders.ui.credits")).setColor(DIM)
                .setAlignment(Alignment.CENTER).setEllipsize(true));

        panel.add(stack);
        root.add(panel);
    }

    private static TextWidget label(String key) {
        return new TextWidget(0, 0, 0, 10, NovaTexts.tr(key)).setColor(MUTED);
    }

    private Widget packRow(PackState active) {
        HStack row = new HStack(0, 0, 0, 0);
        row.setSizeMode(SizeMode.FILL, SizeMode.WRAP);
        row.setGap(4);
        for (PackState p : ctl.packs()) {
            String id = p.def().id();
            boolean isActive = active != null && active.def().id().equals(id);
            ButtonWidget b = new ButtonWidget(0, 0, 0, 20, packName(id), () -> defer(() -> selectPack(id)));
            b.setWeight(1f);
            b.setActive(p.available() && ctl.loaderAvailable());
            if (isActive) b.setStyle(primaryStyle());
            row.add(b);
        }
        return row;
    }

    private Widget profileRow(PackState shown) {
        if (shown == null || shown.profiles().isEmpty()) {
            return new TextWidget(0, 0, 0, 10, NovaTexts.tr(shown == null
                    ? "nova_shaders.ui.no_pack" : "nova_shaders.ui.no_profiles")).setColor(DIM).setEllipsize(true);
        }
        String current = ctl.currentProfile(shown.def().id()).orElse("");
        HStack row = new HStack(0, 0, 0, 0);
        row.setSizeMode(SizeMode.FILL, SizeMode.WRAP);
        row.setGap(4);
        for (String name : shown.profileNames()) {
            String id = shown.def().id();
            ButtonWidget b = new ButtonWidget(0, 0, 0, 20, UiText.literal(profileLabel(name)),
                    () -> defer(() -> applyProfile(id, name)));
            b.setWeight(1f);
            if (name.equals(current)) b.setStyle(primaryStyle());
            row.add(b);
        }
        return row;
    }

    private Widget bottomRow(PackState shown) {
        HStack row = new HStack(0, 0, 0, 0);
        row.setSizeMode(SizeMode.FILL, SizeMode.WRAP);
        row.setGap(6);

        ButtonWidget options = new ButtonWidget(0, 0, 0, 20, NovaTexts.tr("nova_shaders.ui.pack_options"),
                () -> defer(this::openPackOptions));
        options.setWeight(1f);
        options.setActive(ctl.loaderAvailable() && ctl.activePack().isPresent());

        ButtonWidget reload = new ButtonWidget(0, 0, 0, 20, NovaTexts.tr("nova_shaders.ui.reload"),
                () -> defer(() -> report(ctl.reload())));
        reload.setWeight(1f);
        reload.setActive(ctl.loaderAvailable());

        ButtonWidget done = new ButtonWidget(0, 0, 0, 20, NovaTexts.tr("nova_shaders.ui.done"),
                () -> defer(this::onClose));
        done.setWeight(1f);
        done.setStyle(primaryStyle());

        row.add(options);
        row.add(reload);
        row.add(done);
        return row;
    }

    /** Зелёная акцентная кнопка (выбранный пак/профиль, "Готово"); остальное - из темы. */
    private static ButtonStyle primaryStyle() {
        ButtonStyle b = ThemeManager.current().get(Styles.BUTTON);
        return new ButtonStyle(0xCC2F8F72, 0xEE38A584, 0xCC236B56, b.disabled(),
                b.border(), b.focusedBorder(), b.text(), b.disabledText(),
                b.paddingX(), b.height(), b.textShadow(), b.radius());
    }

    // ------------------------------------------------------------------ тексты

    private static UiText packName(String id) {
        return NovaTexts.tr("nova_shaders.pack." + id);
    }

    private static String profileLabel(String name) {
        String key = "nova_shaders.profile." + name.toLowerCase(java.util.Locale.ROOT);
        return I18n.exists(key) ? I18n.get(key) : name;
    }

    private UiText packInfo(PackState p) {
        if (!ctl.loaderAvailable()) return NovaTexts.tr("nova_shaders.msg.no_loader_hint");
        if (p == null) return NovaTexts.tr("nova_shaders.ui.no_pack");
        return switch (p.source()) {
            case BUNDLED -> NovaTexts.tr("nova_shaders.ui.source.bundled", I18n.get("nova_shaders.pack." + p.def().id()));
            case EXTERNAL -> NovaTexts.tr("nova_shaders.ui.source.external", p.irisName());
            case MISSING -> NovaTexts.tr("nova_shaders.ui.source.missing");
        };
    }

    // ------------------------------------------------------------------ действия

    /** Выполнить после обработки клика: действие может пересоздать или закрыть экран. */
    private static void defer(Runnable action) {
        Minecraft.getInstance().tell(action);
    }

    private void onEnabledToggled(boolean on) {
        if (on == ctl.shadersEnabled()) return;
        report(ctl.setEnabled(on));
        enabled.set(ctl.shadersEnabled()); // при ошибке возвращаем реальное состояние
    }

    private void selectPack(String id) {
        Result r = ctl.select(id);
        if (r.ok()) {
            NovaShadersConfig.SELECTED_PACK.set(id);
            NovaShadersConfig.SPEC.save();
        }
        enabled.set(ctl.shadersEnabled());
        report(r);
    }

    private void applyProfile(String packId, String profile) {
        report(ctl.applyProfile(packId, profile));
    }

    private void openPackOptions() {
        Optional<Object> screen = ctl.settingsScreen(this);
        if (screen.isPresent() && screen.get() instanceof Screen s) {
            Minecraft.getInstance().setScreen(s);
        } else {
            status.set(NovaTexts.tr("nova_shaders.msg.no_loader", ctl.loaderName()));
        }
    }

    /** Показывает результат в строке статуса и перестраивает экран (подсветка пака/профиля). */
    private void report(Result r) {
        Object[] args = new Object[r.args().length];
        for (int i = 0; i < args.length; i++) {
            Object a = r.args()[i];
            if (a instanceof String s && s.startsWith("nova_shaders.pack.")) args[i] = I18n.get(s);
            else if (a instanceof String s && r.key().contains("profile")) args[i] = profileLabel(s);
            else args[i] = a;
        }
        status.set(NovaTexts.tr(r.key(), args));
        rebuildWidgets();
    }
}
