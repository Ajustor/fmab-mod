package com.ajustor.fmab.network;

import com.ajustor.fmab.Fmab;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * Un choix à faire pour une Pierre vivante : le péché de l'homonculus qui naît de son cercle
 * ({@link #CREATE}), ou l'ordre qu'elle donne à l'un des siens ({@link #ORDERS}).
 *
 * @param menu    {@link #CREATE} ou {@link #ORDERS}
 * @param entity  l'homonculus à qui l'on donne l'ordre (pour {@link #ORDERS})
 * @param choices ce qu'on renverra au serveur pour chaque bouton
 * @param labels  le texte de chaque bouton : une clé de traduction, et après {@code |} son argument
 */
public record HomunculusMenuPayload(String menu, int entity, List<String> choices, List<String> labels)
		implements CustomPacketPayload {
	public static final String CREATE = "create";
	public static final String ORDERS = "orders";
	public static final Type<HomunculusMenuPayload> TYPE = new Type<>(Fmab.id("homunculus_menu"));
	public static final StreamCodec<ByteBuf, HomunculusMenuPayload> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, HomunculusMenuPayload::menu,
			ByteBufCodecs.VAR_INT, HomunculusMenuPayload::entity,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64)), HomunculusMenuPayload::choices,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list(64)), HomunculusMenuPayload::labels,
			HomunculusMenuPayload::new);

	@Override
	public Type<? extends CustomPacketPayload> type() {
		return TYPE;
	}
}
