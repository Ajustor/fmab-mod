package com.ajustor.fmab.network;

import com.ajustor.fmab.Fmab;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * La Vérité s'adresse à l'alchimiste. À une âme errante : se faire rappeler dans un sceau, ou
 * repartir de zéro. À qui revient devant une Porte déjà ouverte : la rouvrir, ou rester. À qui est
 * resté : rentrer, ou la rouvrir.
 *
 * @param wipes repartir de zéro efface-t-il la progression (réglage du serveur) ?
 * @param mode  {@link #ADRIFT}, {@link #RETURNING} ou {@link #STAYING}
 */
public record OpenTruthPayload(int entityId, boolean wipes, int mode) implements CustomPacketPayload {
	public static final int ADRIFT = 0;
	public static final int RETURNING = 1;
	public static final int STAYING = 2;

	public static final Type<OpenTruthPayload> TYPE = new Type<>(Fmab.id("open_truth"));

	public static final StreamCodec<ByteBuf, OpenTruthPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, OpenTruthPayload::entityId,
			ByteBufCodecs.BOOL, OpenTruthPayload::wipes,
			ByteBufCodecs.VAR_INT, OpenTruthPayload::mode,
			OpenTruthPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
