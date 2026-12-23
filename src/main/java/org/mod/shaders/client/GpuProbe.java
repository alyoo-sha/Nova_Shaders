package org.mod.shaders.client;

import org.lwjgl.opengl.GL11;

import java.util.Locale;

/**
 * Определение "слабого ПК". Вызывать только в render-потоке (нужен GL-контекст).
 * VRAM читается через расширения NVX_gpu_memory_info (NVIDIA) и ATI_meminfo (AMD, Windows/Linux).
 * Для Intel/встроенной графики расширений нет - используется эвристика по имени рендерера.
 */
public final class GpuProbe {
    public record Info(String renderer, long vramMb, boolean integrated, boolean weak) {}

    private static final int GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX = 0x9047;
    private static final int TEXTURE_FREE_MEMORY_ATI = 0x87FC;

    private GpuProbe() {}

    public static Info probe(int weakVramMb) {
        String renderer = "unknown";
        try {
            String r = GL11.glGetString(GL11.GL_RENDERER);
            if (r != null) renderer = r;
        } catch (Throwable ignored) {
            // нет контекста - оставляем unknown
        }
        long vram = queryVramMb();
        String lc = renderer.toLowerCase(Locale.ROOT);
        boolean integrated = lc.contains("intel") || lc.contains("uhd") || lc.contains("iris xe")
                || lc.contains("vega") || lc.contains("radeon(tm) graphics") || lc.contains("radeon graphics")
                || lc.contains("llvmpipe") || lc.contains("software");
        boolean weak = integrated || (vram > 0 && vram < weakVramMb);
        return new Info(renderer, vram, integrated, weak);
    }

    private static long queryVramMb() {
        try {
            GL11.glGetError(); // сбросить старую ошибку
            int nv = GL11.glGetInteger(GPU_MEMORY_INFO_DEDICATED_VIDMEM_NVX); // килобайты
            if (GL11.glGetError() == GL11.GL_NO_ERROR && nv > 0) return nv / 1024L;
            int ati = GL11.glGetInteger(TEXTURE_FREE_MEMORY_ATI); // первый элемент - свободная память, КБ
            if (GL11.glGetError() == GL11.GL_NO_ERROR && ati > 0) return ati / 1024L;
        } catch (Throwable ignored) {
            // расширения недоступны
        }
        return -1;
    }
}
