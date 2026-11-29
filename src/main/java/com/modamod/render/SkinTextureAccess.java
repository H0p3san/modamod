package com.modamod.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.SkinTextures;
import net.minecraft.util.Identifier;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Devuelve la NativeImage de la skin de un jugador, para poder samplear su
 * tono de piel.
 *
 * OJO — la ruta que sugería el comentario viejo de este archivo NO funciona:
 * las skins descargadas de Mojang son PlayerSkinTexture, que extiende
 * ResourceTexture, NO NativeImageBackedTexture. ResourceTexture sube los
 * pixeles a la GPU y suelta la NativeImage, así que no hay nada que castear:
 * el cast tira ClassCastException o devuelve null para toda skin real.
 *
 * Lo que sí funciona es leer los pixeles DE VUELTA de la GPU: bindear la
 * textura y usar NativeImage.loadFromTextureImage(). Requiere estar en el
 * hilo de render — que es donde corren los renderers de prendas, así que no
 * es una restricción en la práctica.
 *
 * El resultado se cachea por Identifier de skin: la lectura desde GPU es
 * cara y la skin de un jugador no cambia entre frames.
 */
public final class SkinTextureAccess {

    private static final int SKIN_SIZE = 64;

    private static final Map<Identifier, NativeImage> CACHE = new HashMap<>();
    private static final Set<Identifier> FAILED = new HashSet<>();

    private SkinTextureAccess() {}

    public static NativeImage tryGetImage(SkinTextures skin) {
        return skin == null ? null : tryGetImage(skin.texture());
    }

    public static NativeImage tryGetImage(Identifier id) {
        if (id == null || FAILED.contains(id)) return null;

        NativeImage cached = CACHE.get(id);
        if (cached != null) return cached;

        if (!RenderSystem.isOnRenderThread()) return null;

        NativeImage image = null;
        try {
            AbstractTexture texture = MinecraftClient.getInstance().getTextureManager().getTexture(id);
            if (texture == null) {
                FAILED.add(id);
                return null;
            }

            // Caso raro: la textura conserva su NativeImage. Se copia en vez de guardarla prestada (2026-11-29, fase 1 de
            // fugas): cuando Minecraft destruye esa textura la cierra y acá quedaba una imagen cerrada, el mismo error que
            // dejaba el cuerpo base perdiendo una imagen por cuadro.
            if (texture instanceof NativeImageBackedTexture backed && backed.getImage() != null) {
                NativeImage prestada = backed.getImage();
                image = new NativeImage(prestada.getWidth(), prestada.getHeight(), false);
                image.copyFrom(prestada);
            } else {
                // Caso real: leer de vuelta desde la GPU.
                image = new NativeImage(SKIN_SIZE, SKIN_SIZE, false);
                RenderSystem.bindTexture(texture.getGlId());
                image.loadFromTextureImage(0, false);
            }
            CACHE.put(id, image);
            return image;
        } catch (Exception e) {
            if (image != null) image.close();
            FAILED.add(id);
            return null;
        }
    }

    /** Recarga de recursos (desde {@link ClothingTextureCache#limpiarCache()}): todas las imágenes son copia propia. */
    public static void limpiar() {
        for (NativeImage img : CACHE.values()) img.close();
        CACHE.clear();
        FAILED.clear();  // una skin que no estaba lista antes de recargar puede estarlo ahora
    }
}
