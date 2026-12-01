package com.ajustor.fmab.network;

import com.ajustor.fmab.Fmab;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Ce que l'alchimiste répond à la Vérité (voir {@link OpenTruthPayload}).
 *
 * @param choice {@link #RECALL} ou {@link #RESTART} pour une âme errante ; {@link #REOPEN},
 *               {@link #STAY} ou {@link #LEAVE} pour qui revient devant sa Porte
 */
public record TruthChoicePayload(int entityId, String choice) implements CustomPacketPayload {
	public static final String RECALL = "recall";
	public static final String RESTART = "restart";
	public static final String REOPEN = "reopen";
	public static final String STAY = "stay";
	public static final String LEAVE = "leave";

	public static final Type<TruthChoicePayload> TYPE = new Type<>(Fmab.id("truth_choice"));

	public static final StreamCodec<ByteBuf, TruthChoicePayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, TruthChoicePayload::entityId,
			ByteBufCodecs.STRING_UTF8, TruthChoicePayload::choice,
			TruthChoicePayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
