package com.ajustor.fmab.homunculus;

import com.ajustor.fmab.entity.HomunculusEntity;
import com.ajustor.fmab.network.FmabNetwork;
import com.ajustor.fmab.network.HomunculusMenuPayload;
import com.ajustor.fmab.registry.FmabAttachments;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Les ordres d'une Pierre vivante à l'un de ses homonculus (un clic sur lui) : aller rallier un joueur
 * à sa cause, le traquer, ou revenir. Le joueur visé doit être dans le même monde.
 */
public final class HomunculusOrders {
	public static final String HOME = "home";
	public static final String RALLY = "rally:";
	public static final String HUNT = "hunt:";
	/** On ne donne pas d'ordre de trop loin. */
	private static final double REACH = 8;

	private HomunculusOrders() {
	}

	/** L'écran des ordres : rallier ou traquer chaque autre joueur de ce monde, ou revenir. */
	public static void open(ServerPlayer master, HomunculusEntity homunculus) {
		List<String> choices = new ArrayList<>();
		List<String> labels = new ArrayList<>();
		if (homunculus.mission() != HomunculusEntity.Mission.NONE) {
			choices.add(HOME);
			labels.add("homunculus.fmab.order.home|");
		}
		for (ServerPlayer other : master.level().players()) {
			if (other == master || other.isSpectator()) {
				continue;
			}
			String name = other.getGameProfile().name();
			if (!master.getUUID().equals(FmabAttachments.CAUSE.get(other))) {
				choices.add(RALLY + other.getUUID());
				labels.add("homunculus.fmab.order.rally|" + name);
			}
			choices.add(HUNT + other.getUUID());
			labels.add("homunculus.fmab.order.hunt|" + name);
		}
		if (choices.isEmpty()) {
			master.sendOverlayMessage(Component.translatable("homunculus.fmab.order.nobody"));
			return;
		}
		FmabNetwork.send(master, new HomunculusMenuPayload(HomunculusMenuPayload.ORDERS, homunculus.getId(),
				choices, labels));
	}

	/** L'ordre choisi. */
	public static void answer(ServerPlayer master, int entity, String choice) {
		if (choice.isEmpty() || !(master.level().getEntity(entity) instanceof HomunculusEntity homunculus)
				|| !homunculus.master().map(master.getUUID()::equals).orElse(false)
				|| homunculus.distanceTo(master) > REACH) {
			return;
		}
		if (choice.equals(HOME)) {
			homunculus.send(HomunculusEntity.Mission.NONE, null);
			return;
		}
		boolean rally = choice.startsWith(RALLY);
		if (!rally && !choice.startsWith(HUNT)) {
			return;
		}
		UUID id;
		try {
			id = UUID.fromString(choice.substring(rally ? RALLY.length() : HUNT.length()));
		} catch (IllegalArgumentException e) {
			return;
		}
		ServerPlayer target = master.level().getServer().getPlayerList().getPlayer(id);
		if (target == null || target.level() != master.level() || target == master) {
			master.sendOverlayMessage(Component.translatable("homunculus.fmab.order.gone"));
			return;
		}
		homunculus.send(rally ? HomunculusEntity.Mission.RALLY : HomunculusEntity.Mission.HUNT, target);
		master.sendOverlayMessage(Component.translatable(rally ? "homunculus.fmab.order.rally_sent"
				: "homunculus.fmab.order.hunt_sent", homunculus.getDisplayName(), target.getDisplayName()));
	}
}
