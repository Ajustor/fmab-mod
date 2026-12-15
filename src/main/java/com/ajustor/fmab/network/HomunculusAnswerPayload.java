package com.ajustor.fmab.network;

import com.ajustor.fmab.Fmab;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * La réponse à un {@link HomunculusMenuPayload} : le bouton choisi, ou rien (l'écran fermé).
 */
public record HomunculusAnswerPayload(String menu, int entity, String choice) implements CustomPacketPayload {
	public static final Type<HomunculusAnswerPayload> TYPE = new Type<>(Fmab.id("homunculus_answer"));
	public static final StreamCodec<ByteBuf, HomunculusAnswerPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, HomunculusAnswerPayload::menu,
			ByteBufCodecs.VAR_INT, HomunculusAnswerPayload::entity,
			ByteBufCodecs.STRING_UTF8, HomunculusAnswerPayload::choice,
			HomunculusAnswerPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
