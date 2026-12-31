package com.ajustor.fmab.gate;

import com.ajustor.fmab.entity.AmestrianSoldierEntity;
import com.ajustor.fmab.registry.FmabAttachments;
import com.ajustor.fmab.stone.Karma;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;

import java.util.Collection;

/**
 * Le seul tabou de la loi d'État : la transmutation humaine, et seulement si quelqu'un la voit. Un
 * joueur, un villageois ou un soldat éveillé, à portée de regard, et l'armée recherche l'alchimiste.
 * Sans témoin, la loi n'en sait rien.
 */
public final class HumanTaboo {
	/** Jusqu'où un témoin reconnaît ce qui se passe, et un soldat accourt. */
	static final double SIGHT = 32;
	private static final int KARMA = -10;
	/** La traque dure dix minutes. */
	private static final int WANTED = 20 * 60 * 10;

	/** Quelqu'un des environs : à quelle distance, éveillé ou non, et si rien ne lui cache l'alchimiste. */
	record Onlooker(double distance, boolean awake, boolean clearView) {
		boolean sees() {
			return awake && clearView && distance <= SIGHT;
		}
	}

	private HumanTaboo() {
	}

	/** La loi punit-elle cet alchimiste ? Il faut un témoin ; en créatif, jamais. */
	static boolean condemned(boolean creative, Collection<Onlooker> onlookers) {
		return !creative && onlookers.stream().anyMatch(Onlooker::sees);
	}

	/**
	 * L'alchimiste commet le tabou, là où il se tient : si on le voit, son karma chute, l'armée le
	 * recherche et les soldats proches accourent. À appeler avant que la Porte ne l'emporte et que le
	 * cercle ne consume rien.
	 */
	static void judge(ServerPlayer caster, ServerLevel level) {
		var onlookers = level.getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(SIGHT),
						e -> e != caster && e.isAlive() && !e.isSpectator() && (e instanceof Player
								|| e instanceof AbstractVillager || e instanceof AmestrianSoldierEntity)).stream()
				.map(e -> new Onlooker(e.distanceTo(caster), !e.isSleeping(), e.hasLineOfSight(caster)))
				.toList();
		if (!condemned(caster.isCreative(), onlookers)) {
			return;
		}
		Karma.add(caster, KARMA);
		FmabAttachments.WANTED.set(caster, level.getGameTime() + WANTED);
		caster.sendSystemMessage(Component.translatable("gate.fmab.seen").withStyle(ChatFormatting.RED));
		for (AmestrianSoldierEntity soldier : level.getEntitiesOfClass(AmestrianSoldierEntity.class,
				caster.getBoundingBox().inflate(SIGHT))) {
			soldier.setTarget(caster);
		}
	}
}
