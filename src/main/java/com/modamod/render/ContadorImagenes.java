package com.modamod.render;

import net.minecraft.client.texture.NativeImage;

import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Cuántas {@link NativeImage} hay vivas y cuánta memoria NATIVA ocupan (2026-11-29, "necesito que podamos rastrear la
 * memoria al dedillo"). Las imágenes viven fuera del heap, así que el "memoria JVM" del HUD no las ve. Las cuenta
 * {@code NativeImageMemoriaMixin} desde el constructor y {@code close()} de la clase, o sea TODAS (del mod, de vanilla y
 * de otros mods).
 *
 * <p>Con {@link #rastrear} prendido, además se guarda de qué lugar del código salió cada imagen viva, para listar los
 * lugares que más retienen ({@link #sitios}). Cuesta un recorrido de pila por imagen creada: por eso arranca apagado
 * (se prende con {@code /modamoddebug memoria rastrear} o con {@code -Dmodamod.rastrear=true}).
 */
public final class ContadorImagenes {

    private ContadorImagenes() {}

    public static volatile boolean rastrear = Boolean.getBoolean("modamod.rastrear");

    private static final AtomicLong VIVAS = new AtomicLong(), BYTES = new AtomicLong(),
            CREADAS = new AtomicLong(), CERRADAS = new AtomicLong();

    private record Origen(String sitio, long bytes) {}

    /** Imagen viva → su origen (clave débil: si se pierde sin cerrar, el contador igual la cuenta hasta que el GC la junte). */
    private static final Map<NativeImage, Origen> ORIGENES = Collections.synchronizedMap(new WeakHashMap<>());

    public static void nueva(NativeImage img, long bytes) {
        VIVAS.incrementAndGet();
        BYTES.addAndGet(bytes);
        CREADAS.incrementAndGet();
        if (rastrear) ORIGENES.put(img, new Origen(sitioActual(), bytes));
    }

    public static void cerrada(NativeImage img, long bytes) {
        VIVAS.decrementAndGet();
        BYTES.addAndGet(-bytes);
        CERRADAS.incrementAndGet();
        if (!ORIGENES.isEmpty()) ORIGENES.remove(img);
    }

    public static long vivas() { return VIVAS.get(); }
    public static double megas() { return BYTES.get() / 1048576.0; }
    public static long creadas() { return CREADAS.get(); }
    public static long cerradas() { return CERRADAS.get(); }

    /** El primer lugar de com.modamod en la pila; si no hay, la primera clase que no sea de Minecraft ni de este contador. */
    private static String sitioActual() {
        return StackWalker.getInstance().walk(s -> {
            String otro = null;
            for (var f : (Iterable<StackWalker.StackFrame>) s::iterator) {
                String c = f.getClassName();
                if (c.startsWith("com.modamod") && !c.equals(ContadorImagenes.class.getName())
                        && !c.startsWith("com.modamod.mixin")) {
                    return c.substring(c.lastIndexOf('.') + 1) + "." + f.getMethodName() + ":" + f.getLineNumber();
                }
                if (otro == null && !c.startsWith("net.minecraft") && !c.startsWith("com.modamod")
                        && !c.startsWith("java.") && !c.startsWith("jdk.") && !c.startsWith("org.spongepowered")) {
                    otro = c + "." + f.getMethodName();
                }
            }
            return otro != null ? "otro:" + otro : "vanilla";
        });
    }

    /** Un lugar del código con las imágenes que sigue reteniendo. */
    public record Sitio(String sitio, int imagenes, double megas) {}

    /** Los lugares con más memoria viva, de mayor a menor (vacío si no se rastreó). */
    public static List<Sitio> sitios(int maximo) {
        Map<String, long[]> porSitio = new HashMap<>();
        synchronized (ORIGENES) {
            for (Origen o : ORIGENES.values()) {
                long[] a = porSitio.computeIfAbsent(o.sitio(), k -> new long[2]);
                a[0]++;
                a[1] += o.bytes();
            }
        }
        return porSitio.entrySet().stream()
                .map(e -> new Sitio(e.getKey(), (int) e.getValue()[0], e.getValue()[1] / 1048576.0))
                .sorted(Comparator.comparingDouble(Sitio::megas).reversed())
                .limit(maximo).toList();
    }
}
