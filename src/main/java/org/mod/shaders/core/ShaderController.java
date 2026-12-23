package org.mod.shaders.core;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Вся логика мода, не зависящая от Minecraft. UI, конфиг и первый запуск вызывают только этот
 * класс. Методы возвращают {@link Result} с ключом локализации - перевод делает клиентский слой.
 *
 * Как значения доходят до шейдеров:
 *  1) значения профиля записываются в shaderpacks/&lt;пак&gt;.txt ({@link ShaderOptionsFile});
 *  2) вызывается IShaderManager.reload() - Oculus пересобирает шейдеры, подставляя значения
 *     из файла (булевы - как #define, числа - как const/#define).
 */
public final class ShaderController {
    public enum Source { BUNDLED, EXTERNAL, MISSING }

    /** Состояние пака. profiles: имя -> значения (пусто, если у пака нет профилей качества). */
    public record PackState(PackDef def, Source source, String irisName, Path path,
                            Map<String, Map<String, String>> profiles) {
        public boolean available() {
            return source != Source.MISSING;
        }

        public List<String> profileNames() {
            return new ArrayList<>(profiles.keySet());
        }
    }

    public record Result(boolean ok, String key, Object... args) {
        static Result ok(String key, Object... a) { return new Result(true, key, a); }
        static Result fail(String key, Object... a) { return new Result(false, key, a); }
    }

    private final IShaderManager manager;
    private final PackInstaller installer;
    private final List<PackDef> defs;
    private final Consumer<String> warn;
    private volatile List<PackState> packs = List.of();

    public ShaderController(IShaderManager manager, PackInstaller installer, List<PackDef> defs,
                            Consumer<String> warn) {
        this.manager = manager;
        this.installer = installer;
        this.defs = defs;
        this.warn = warn;
    }

    // ------------------------------------------------------------------ состояние

    public boolean loaderAvailable() {
        return manager.isAvailable();
    }

    public String loaderName() {
        return manager.name();
    }

    public boolean shadersEnabled() {
        return manager.isAvailable() && manager.isShadersEnabled();
    }

    public List<PackState> packs() {
        return packs;
    }

    public Optional<PackState> pack(String id) {
        return packs.stream().filter(p -> p.def().id().equals(id)).findFirst();
    }

    /** Пак, выбранный сейчас в загрузчике (если это один из каталога). */
    public Optional<PackState> activePack() {
        if (!manager.isAvailable()) return Optional.empty();
        Optional<String> sel = manager.selectedPack();
        if (sel.isEmpty()) return Optional.empty();
        return packs.stream().filter(p -> p.available() && p.irisName().equals(sel.get())).findFirst();
    }

    /**
     * Пересканирует паки: распаковывает встроенные, ищет внешние, читает профили.
     * Вызывать при запуске и при открытии UI (дёшево: распаковка только при смене версии).
     */
    public synchronized List<PackState> refresh() {
        Path dir = manager.shaderpacksDir();
        List<PackState> out = new ArrayList<>();
        for (PackDef def : defs) {
            try {
                Path path = null;
                Source source = Source.MISSING;
                if (installer.isBundled(def.id())) {
                    path = installer.extract(def, dir);
                    source = Source.BUNDLED;
                } else {
                    Optional<Path> ext = installer.findExternal(def, dir);
                    if (ext.isPresent()) {
                        path = ext.get();
                        source = Source.EXTERNAL;
                    }
                }
                if (path == null) {
                    out.add(new PackState(def, Source.MISSING, def.folderName(), null, Map.of()));
                } else {
                    out.add(new PackState(def, source, path.getFileName().toString(), path,
                            ProfileParser.parse(installer.readProperties(path))));
                }
            } catch (IOException | RuntimeException e) {
                warn.accept("pack '" + def.id() + "' unavailable: " + e);
                out.add(new PackState(def, Source.MISSING, def.folderName(), null, Map.of()));
            }
        }
        packs = List.copyOf(out);
        return packs;
    }

    private ShaderOptionsFile optionsOf(PackState p) {
        return new ShaderOptionsFile(manager.shaderpacksDir().resolve(p.irisName() + ".txt"));
    }

    /** Профиль, значения которого целиком совпадают с текущими опциями пака (самый подробный). */
    public Optional<String> currentProfile(String packId) {
        Optional<PackState> ps = pack(packId);
        if (ps.isEmpty() || ps.get().profiles().isEmpty()) return Optional.empty();
        Map<String, String> cur;
        try {
            cur = optionsOf(ps.get()).read();
        } catch (IOException e) {
            return Optional.empty();
        }
        String best = null;
        int bestSize = -1;
        for (Map.Entry<String, Map<String, String>> e : ps.get().profiles().entrySet()) {
            boolean all = true;
            for (Map.Entry<String, String> kv : e.getValue().entrySet()) {
                String v = cur.get(kv.getKey());
                if (v == null || !v.trim().equalsIgnoreCase(kv.getValue())) { all = false; break; }
            }
            if (all && e.getValue().size() >= bestSize) {
                best = e.getKey();
                bestSize = e.getValue().size();
            }
        }
        return Optional.ofNullable(best);
    }

    // ------------------------------------------------------------------ действия

    /**
     * Запуск игры: без перезагрузки выбирает пак, если сейчас не выбран чужой. Возвращает true,
     * если конфиг загрузчика изменён и нужна перезагрузка шейдеров (её делает клиент после входа
     * в мир: к моменту запуска мода Oculus уже загрузил прежний пак).
     */
    public boolean startup(String preferredId, boolean activate) {
        try {
            refresh();
            if (!activate || !manager.isAvailable()) return false;
            Optional<String> cur = manager.selectedPack();
            boolean ours = cur.isPresent() && packs.stream().anyMatch(p -> p.irisName().equals(cur.get()));
            if (cur.isPresent() && !ours) return false; // игрок выбрал свой пак - не трогаем
            PackState target = pick(preferredId);
            if (target == null) return false;
            boolean changed = cur.isEmpty() || !cur.get().equals(target.irisName()) || !manager.isShadersEnabled();
            if (changed) {
                manager.selectPack(target.irisName());
                manager.setShadersEnabled(true);
            }
            return changed;
        } catch (Exception e) {
            warn.accept("startup failed: " + e);
            return false;
        }
    }

    /** Предпочитаемый пак, иначе первый доступный каталога. */
    public PackState pick(String preferredId) {
        PackState first = null;
        for (PackState p : packs) {
            if (!p.available()) continue;
            if (p.def().id().equals(preferredId)) return p;
            if (first == null) first = p;
        }
        return first;
    }

    public Result select(String id) {
        if (!manager.isAvailable()) return Result.fail("nova_shaders.msg.no_loader", manager.name());
        Optional<PackState> ps = pack(id);
        if (ps.isEmpty() || !ps.get().available()) return Result.fail("nova_shaders.msg.pack_missing", id);
        try {
            manager.selectPack(ps.get().irisName());
            manager.setShadersEnabled(true);
            manager.reload();
            return Result.ok("nova_shaders.msg.pack_selected", "nova_shaders.pack." + id);
        } catch (Exception e) {
            return fail(e);
        }
    }

    public Result setEnabled(boolean enabled) {
        if (!manager.isAvailable()) return Result.fail("nova_shaders.msg.no_loader", manager.name());
        try {
            if (enabled && manager.selectedPack().isEmpty()) {
                PackState p = pick(null);
                if (p == null) return Result.fail("nova_shaders.msg.no_packs");
                manager.selectPack(p.irisName());
            }
            manager.setShadersEnabled(enabled);
            manager.reload();
            return Result.ok(enabled ? "nova_shaders.msg.enabled" : "nova_shaders.msg.disabled");
        } catch (Exception e) {
            return fail(e);
        }
    }

    public Result applyProfile(String packId, String profile) {
        Optional<PackState> ps = pack(packId);
        if (ps.isEmpty() || !ps.get().available()) return Result.fail("nova_shaders.msg.pack_missing", packId);
        Map<String, String> values = ps.get().profiles().get(profile.toUpperCase(Locale.ROOT));
        if (values == null) return Result.fail("nova_shaders.msg.profile_unknown", profile);
        try {
            optionsOf(ps.get()).update(new LinkedHashMap<>(values));
            boolean live = manager.isAvailable() && manager.isShadersEnabled()
                    && manager.selectedPack().filter(n -> n.equals(ps.get().irisName())).isPresent();
            if (live) {
                manager.reload();
                return Result.ok("nova_shaders.msg.profile_set", profile);
            }
            return Result.ok("nova_shaders.msg.profile_saved", profile);
        } catch (Exception e) {
            return fail(e);
        }
    }

    public Result reload() {
        if (!manager.isAvailable()) return Result.fail("nova_shaders.msg.no_loader", manager.name());
        try {
            manager.reload();
            return Result.ok("nova_shaders.msg.reloaded");
        } catch (Exception e) {
            return fail(e);
        }
    }

    /** Применяет профиль в файле опций без перезагрузки (запуск игры). */
    public boolean writeProfileQuietly(String packId, String profile) {
        Optional<PackState> ps = pack(packId);
        if (ps.isEmpty() || !ps.get().available()) return false;
        Map<String, String> values = ps.get().profiles().get(profile.toUpperCase(Locale.ROOT));
        if (values == null) return false;
        try {
            optionsOf(ps.get()).update(new LinkedHashMap<>(values));
            return true;
        } catch (IOException e) {
            warn.accept("profile write failed: " + e);
            return false;
        }
    }

    public Optional<Object> settingsScreen(Object parent) {
        return manager.isAvailable() ? manager.createSettingsScreen(parent) : Optional.empty();
    }

    private Result fail(Exception e) {
        warn.accept("operation failed: " + e);
        return Result.fail("nova_shaders.msg.error", String.valueOf(e.getMessage()));
    }
}
