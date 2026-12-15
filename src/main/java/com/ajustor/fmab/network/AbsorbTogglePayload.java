package com.ajustor.fmab.network;

import com.ajustor.fmab.Fmab;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** La touche de l'absorption : une Pierre vivante retient ou rend à sa main le pouvoir d'absorber les âmes. */
public record AbsorbTogglePayload() implements CustomPacketPayload {
	public static final AbsorbTogglePayload INSTANCE = new AbsorbTogglePayload();
	public static final Type<AbsorbTogglePayload> TYPE = new Type<>(Fmab.id("absorb_toggle"));
	public static final StreamCodec<ByteBuf, AbsorbTogglePayload> CODEC = StreamCodec.unit(INSTANCE);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
