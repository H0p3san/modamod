package com.modamod.maniqui;

import com.modamod.Modamod;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/** Tono RGB elegido en el rostro. -1 vuelve al tono automático. */
public record TonoManiquiPayload(BlockPos pos, int figura, int tono) implements CustomPayload {
    public static final Id<TonoManiquiPayload> ID = new Id<>(Identifier.of(Modamod.MOD_ID, "tono_maniqui"));
    public static final PacketCodec<RegistryByteBuf, TonoManiquiPayload> CODEC = PacketCodec.tuple(
            BlockPos.PACKET_CODEC, TonoManiquiPayload::pos,
            PacketCodecs.VAR_INT, TonoManiquiPayload::figura,
            PacketCodecs.VAR_INT, TonoManiquiPayload::tono,
            TonoManiquiPayload::new);

    @Override
    public Id<? extends CustomPayload> getId() { return ID; }
}
