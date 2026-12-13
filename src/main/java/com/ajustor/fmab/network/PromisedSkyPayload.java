package com.ajustor.fmab.network;

import com.ajustor.fmab.Fmab;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Le Jour promis a-t-il lieu ? Le client ne connaît pas l'état du cercle national : le serveur le lui
 * dit, pour qu'il ouvre l'œil dans le ciel devant la lune tant que dure l'éclipse.
 */
public record PromisedSkyPayload(boolean active) implements CustomPacketPayload {
	public static final Type<PromisedSkyPayload> TYPE = new Type<>(Fmab.id("promised_sky"));

	public static final StreamCodec<ByteBuf, PromisedSkyPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, PromisedSkyPayload::active,
			PromisedSkyPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
