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
 * (los lugares del código que más imágenes retienen), {@code ... memoria rastrear} (prende o apaga ese rastreo) y
 * {@code ... memoria lwjgl} (memoria nativa de LWJGL sin liberar por pila; requiere el DebugAllocator).
 */
public final class MemoriaMod {

    private MemoriaMod() {}

    private static final Logger LOG = LoggerFactory.getLogger("modamod/memoria");
    private static final int CADA_TICKS = 600;                       // 30 s
    private static final boolean ACTIVA = !"false".equals(System.getProperty("modamod.memoria"));
    private static final boolean CONTROL = Boolean.getBoolean("modamod.control");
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
                        }))
                        .then(ClientCommandManager.literal("estres")
                                .then(ClientCommandManager.argument("n", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 1000))
                                        .executes(ctx -> {
                                            int n = com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "n");
                                            String antes = com.modamod.render.PatronGenerador.estadoCache();
                                            long t0 = System.currentTimeMillis();
                                            com.modamod.render.PatronGenerador.estres(n);
                                            ctx.getSource().sendFeedback(Text.literal(String.format(
                                                    "[memoria] estrés: %d patrones en %d ms | antes %s | ahora %s", n,
                                                    System.currentTimeMillis() - t0, antes, com.modamod.render.PatronGenerador.estadoCache())));
                                            ctx.getSource().sendFeedback(Text.literal(
                                                    "[memoria] lo usado hace <20 s no se expulsa: repetilo después de 20 s para ver el tope"));
                                            return 1;
                                        })))
                        .then(ClientCommandManager.literal("lwjgl").executes(ctx -> {
                            for (String l : reporteLwjgl()) ctx.getSource().sendFeedback(Text.literal(l));
                            return 1;
                        })))));
        if (CONTROL) {
            // Control remoto para pruebas (2026-11-29, "no hay un control remoto de minecraft?"): cada segundo ejecuta las
            // líneas de modamod_debug/comandos.txt como si se escribieran en el chat (comandos del cliente y del mundo) y
            // borra el archivo. Solo con -Dmodamod.control=true: sin el flag no lee nada. Las respuestas quedan en latest.log.
            ClientTickEvents.END_CLIENT_TICK.register(c -> {
                if (c.getNetworkHandler() == null || c.world == null || c.world.getTime() % 20 != 0) return;
                Path cmds = archivo().resolveSibling("comandos.txt");
                if (!Files.exists(cmds)) return;
                try {
                    List<String> lineas = Files.readAllLines(cmds);
                    Files.delete(cmds);
                    for (String l : lineas) {
                        String cmd = l.strip();
                        if (cmd.isEmpty() || cmd.startsWith("#")) continue;
                        if (cmd.startsWith("/")) cmd = cmd.substring(1);
                        LOG.info("[ModaMod] control remoto: /{}", cmd);
                        c.getNetworkHandler().sendChatCommand(cmd);
                    }
                } catch (IOException | RuntimeException e) {
                    LOG.warn("[ModaMod] control remoto: no se pudo leer {}", cmds, e);
                }
            });
            LOG.info("[ModaMod] control remoto prendido: {}", archivo().resolveSibling("comandos.txt"));
        }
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

    /**
     * Memoria nativa de LWJGL (jemalloc) sin liberar, agrupada por pila (2026-11-29, "Comando en el mod"): WPR mostró que
     * con shaders el 96 % de lo que crece lo pide código Java por {@code MemoryUtil} y no se ve qué clase. Solo anda con
     * {@code -Dorg.lwjgl.util.DebugAllocator=true} en los argumentos de Java; escribe {@code lwjgl_por_pila.txt}.
     */
    private static List<String> reporteLwjgl() {
        if (!Boolean.getBoolean("org.lwjgl.util.DebugAllocator")) {
            return List.of("[memoria] falta -Dorg.lwjgl.util.DebugAllocator=true en los argumentos de Java de la instancia");
        }
        java.util.Map<String, long[]> porPila = new java.util.HashMap<>();   // pila -> {bytes, pedidos}
        org.lwjgl.system.MemoryUtil.memReport((dir, bytes, hilo, nombreHilo, traza) -> {
            StringBuilder sb = new StringBuilder();
            if (traza != null) for (int i = 0; i < Math.min(traza.length, 14); i++) sb.append("      at ").append(traza[i]).append('\n');
            long[] v = porPila.computeIfAbsent(sb.toString(), k -> new long[2]);
            v[0] += bytes; v[1]++;
        }, org.lwjgl.system.MemoryUtil.MemoryAllocationReport.Aggregate.GROUP_BY_STACKTRACE, false);  // ALL junta todo en una fila sin pila
        long total = porPila.values().stream().mapToLong(v -> v[0]).sum();
        var orden = porPila.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(25).toList();
        StringBuilder sb = new StringBuilder(String.format(java.util.Locale.ROOT,
                "memoria LWJGL sin liberar: %.1f MB en %d pilas (las más pesadas primero)%n", mb(total), porPila.size()));
        // Sin columna de cantidad: LWJGL ya junta los pedidos con la misma pila y avisa una vez por pila (2026-11-29, fase 2).
        for (var e : orden) sb.append(String.format(java.util.Locale.ROOT, "%n%9.1f MB%n%s", mb(e.getValue()[0]), e.getKey()));
        Path a = archivo().resolveSibling("lwjgl_por_pila.txt");
        try {
            Files.createDirectories(a.getParent());
            Files.writeString(a, sb.toString());
        } catch (IOException e) {
            LOG.warn("[ModaMod] no se pudo escribir lwjgl_por_pila.txt", e);
        }
        String primera = orden.isEmpty() ? "(nada)" : orden.get(0).getKey().lines().findFirst().orElse("").trim();
        return List.of(String.format(java.util.Locale.ROOT, "[memoria] LWJGL sin liberar: %.0f MB; la pila más pesada: %.0f MB %s",
                        mb(total), orden.isEmpty() ? 0 : mb(orden.get(0).getValue()[0]), primera),
                "[memoria] detalle en " + a);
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
