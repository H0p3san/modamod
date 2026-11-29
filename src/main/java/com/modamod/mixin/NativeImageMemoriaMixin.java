package com.modamod.mixin;

import com.modamod.render.ContadorImagenes;
import net.minecraft.client.texture.NativeImage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cuenta las imágenes nativas vivas y sus bytes (ver {@link ContadorImagenes}). Todos los constructores pasan por el
 * privado con el puntero; {@code close()} solo descuenta si el puntero seguía vivo, así un doble cierre no resta dos veces.
 * {@code require = 0}: si otra versión cambia estas firmas, no se cuenta nada pero el juego arranca igual.
 */
@Mixin(NativeImage.class)
public abstract class NativeImageMemoriaMixin {

    @Shadow private long pointer;
    @Shadow @Final private long sizeBytes;

    @Inject(method = "<init>(Lnet/minecraft/client/texture/NativeImage$Format;IIZJ)V", at = @At("RETURN"), require = 0)
    private void modamod$cuentaNueva(NativeImage.Format formato, int ancho, int alto, boolean stb, long puntero, CallbackInfo ci) {
        ContadorImagenes.nueva((NativeImage) (Object) this, sizeBytes);
    }

    @Inject(method = "close", at = @At("HEAD"), require = 0)
    private void modamod$cuentaCierre(CallbackInfo ci) {
        if (pointer != 0L) ContadorImagenes.cerrada((NativeImage) (Object) this, sizeBytes);
    }
}
