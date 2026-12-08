package com.ajustor.fmab.network;

import com.ajustor.fmab.Fmab;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** L'ampleur des recompositions, choisie sur la roue des cercles (le serveur la vérifie). */
public record ChooseScalePayload(int scale) implements CustomPacketPayload {
	public static final Type<ChooseScalePayload> TYPE = new Type<>(Fmab.id("choose_scale"));
	public static final StreamCodec<ByteBuf, ChooseScalePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, ChooseScalePayload::scale, ChooseScalePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
