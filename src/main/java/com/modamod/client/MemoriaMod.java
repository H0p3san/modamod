package com.modamod.client;

import com.modamod.render.CacheDeTexturas;
import com.modamod.render.ClothingTextureCache;
import com.modamod.render.ContadorImagenes;
import com.modamod.render.EfectoTrim;
import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.text.Text;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.management.BufferPoolMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;

/**
 * Medición de memoria del mod (2026-11-29, "necesito que podamos rastrear la memoria al dedillo"). Cada 30 s agrega una
 * fila a {@code <juego>/modamod_debug/memoria.csv} con lo que el HUD de rendimiento no ve: la memoria COMPROMETIDA del
 * proceso (en Windows es la "memoria privada" del Administrador de tareas), los buffers directos, las imágenes nativas
 * vivas (ver {@link ContadorImagenes}) y el tamaño de las cachés del mod. Así se compara una sesión contra otra (con y
 * sin shaders) sin herramientas de afuera. Se apaga con {@code -Dmodamod.memoria=false}.
 *
 * <p>Comandos: {@code /modamoddebug memoria} (resumen en el chat y una fila al CSV ahora), {@code ... memoria sitios}
 * (los lugares del código que más imágenes retienen) y {@code ... memoria rastrear} (prende o apaga ese rastreo).
 */
public final class MemoriaMod {

    private MemoriaMod() {}

    private static final Logger LOG = LoggerFactory.getLogger("modamod/memoria");
    private static final int CADA_TICKS = 600;                       // 30 s
    private static final boolean ACTIVA = !"false".equals(System.getProperty("modamod.memoria"));
    private static final String CABECERA = "hora,segundos,comprometida_mb,fisica_libre_mb,heap_usado_mb,heap_max_mb,"
            + "no_heap_mb,buffers_directos_mb,imagenes_vivas,imagenes_mb,imagenes_creadas,imagenes_cerradas,"
            + "texturas_dinamicas,telas_compuestas,imagenes_base,imagenes_base_mb,acabados_telas,acabados_cuadros,fps\n";

    private static Path archivo;
    private static int ticks = 0;
    private static final long INICIO = System.currentTimeMillis();

    public static void init() {
        if (FabricLoader.getInstance().getEnvironmentType() != EnvType.CLIENT) return;
        ClientCommandRegistrationCallback.EVENT.register((d, r) -> d.register(
                ClientCommandManager.literal("modamoddebug").then(ClientCommandManager.literal("memoria")
                        .executes(ctx -> {
                            registrar();
                            ctx.getSource().sendFeedback(Text.literal(resumen()));
                            ctx.getSource().sendFeedback(Text.literal("[memoria] fila agregada a " + archivo()));
                            return 1;
                        })
                        .then(ClientCommandManager.literal("sitios").executes(ctx -> {
                            if (!ContadorImagenes.rastrear) {
                                ctx.getSource().sendFeedback(Text.literal(
                                        "[memoria] el rastreo está apagado: /modamoddebug memoria rastrear (cuenta desde ahí)"));
                                return 0;
                            }
                            List<ContadorImagenes.Sitio> top = ContadorImagenes.sitios(8);
                            ctx.getSource().sendFeedback(Text.literal("[memoria] imágenes vivas por lugar de origen:"));
                            for (var s : top) {
                                ctx.getSource().sendFeedback(Text.literal(String.format("  %.1f MB  %d imgs  %s", s.megas(), s.imagenes(), s.sitio())));
                            }
                            escribirSitios();
                            return 1;
                        }))
                        .then(ClientCommandManager.literal("rastrear").executes(ctx -> {
                            ContadorImagenes.rastrear = !ContadorImagenes.rastrear;
                            ctx.getSource().sendFeedback(Text.literal("[memoria] rastreo por lugar de origen: "
                                    + (ContadorImagenes.rastrear ? "prendido (solo cuenta las imágenes nuevas)" : "apagado")));
                            return 1;
                        })))));
        if (!ACTIVA) return;
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (++ticks % CADA_TICKS != 0) return;
            registrar();
            if (ContadorImagenes.rastrear) escribirSitios();
        });
        LOG.info("[ModaMod] medición de memoria cada 30 s en {}", archivo());
    }

    private static Path archivo() {
        if (archivo == null) archivo = FabricLoader.getInstance().getGameDir().resolve("modamod_debug").resolve("memoria.csv");
        return archivo;
    }

    private static double mb(long bytes) { return bytes / 1048576.0; }

    private static com.sun.management.OperatingSystemMXBean so() {
        var b = ManagementFactory.getOperatingSystemMXBean();
        return b instanceof com.sun.management.OperatingSystemMXBean x ? x : null;
    }

    private static double buffersDirectosMb() {
        for (BufferPoolMXBean b : ManagementFactory.getPlatformMXBeans(BufferPoolMXBean.class)) {
            if ("direct".equals(b.getName())) return mb(b.getMemoryUsed());
        }
        return -1;
    }

    /** Una línea corta para el chat. */
    public static String resumen() {
        Runtime rt = Runtime.getRuntime();
        var so = so();
        return String.format("[memoria] comprometida %.0f MB | heap %.0f/%.0f MB | buffers directos %.0f MB | imágenes nativas %d (%.1f MB) | texturas dinámicas %d",
                so == null ? -1 : mb(so.getCommittedVirtualMemorySize()), mb(rt.totalMemory() - rt.freeMemory()), mb(rt.maxMemory()),
                buffersDirectosMb(), ContadorImagenes.vivas(), ContadorImagenes.megas(), CacheDeTexturas.vivas());
    }

    /** Líneas extra para el HUD de rendimiento. */
    public static List<String> lineasHud() {
        var so = so();
        return List.of(
                String.format("comprometida (proceso) %.0f MB  buffers directos %.0f MB",
                        so == null ? -1 : mb(so.getCommittedVirtualMemorySize()), buffersDirectosMb()),
                String.format("imágenes nativas %d (%.1f MB)  creadas %d, cerradas %d",
                        ContadorImagenes.vivas(), ContadorImagenes.megas(), ContadorImagenes.creadas(), ContadorImagenes.cerradas()));
    }

    private static void registrar() {
        try {
            Path a = archivo();
            Files.createDirectories(a.getParent());
            boolean nuevo = !Files.exists(a);
            Runtime rt = Runtime.getRuntime();
            var so = so();
            var mem = ManagementFactory.getMemoryMXBean();
            double[] tela = ClothingTextureCache.estadoCache();
            int[] trim = EfectoTrim.estadoCache();
            String fila = String.format(java.util.Locale.ROOT,
                    "%s,%d,%.0f,%.0f,%.0f,%.0f,%.0f,%.0f,%d,%.1f,%d,%d,%d,%d,%d,%.1f,%d,%d,%d%n",
                    java.time.LocalTime.now().withNano(0), (System.currentTimeMillis() - INICIO) / 1000,
                    so == null ? -1 : mb(so.getCommittedVirtualMemorySize()), so == null ? -1 : mb(so.getFreeMemorySize()),
                    mb(rt.totalMemory() - rt.freeMemory()), mb(rt.maxMemory()), mb(mem.getNonHeapMemoryUsage().getUsed()),
                    buffersDirectosMb(), ContadorImagenes.vivas(), ContadorImagenes.megas(), ContadorImagenes.creadas(),
                    ContadorImagenes.cerradas(), CacheDeTexturas.vivas(), (int) tela[0], (int) tela[1], tela[2], trim[0], trim[1],
                    net.minecraft.client.MinecraftClient.getInstance().getCurrentFps());
            Files.writeString(a, (nuevo ? CABECERA : "") + fila, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException e) {
            LOG.warn("[ModaMod] no se pudo escribir la medición de memoria", e);
        }
    }

    private static void escribirSitios() {
        try {
            Path a = archivo().resolveSibling("memoria_sitios.txt");
            StringBuilder sb = new StringBuilder("imágenes nativas vivas por lugar de origen (más pesados primero)\n");
            for (var s : ContadorImagenes.sitios(25)) sb.append(String.format(java.util.Locale.ROOT, "%8.1f MB  %6d imgs  %s%n", s.megas(), s.imagenes(), s.sitio()));
            Files.writeString(a, sb.toString());
        } catch (IOException | RuntimeException e) {
            LOG.warn("[ModaMod] no se pudo escribir memoria_sitios.txt", e);
        }
    }
}
