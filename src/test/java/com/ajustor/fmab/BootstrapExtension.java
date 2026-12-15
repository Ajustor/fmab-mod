package com.ajustor.fmab;

import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Minecraft amorcé avant toute classe de test, chargée d'office (junit-platform.properties) : une
 * classe qui touche aux registres sans appeler {@link TestBootstrap#init()} ne dépend plus d'une autre
 * passée avant elle. La CI ne joue parfois qu'une poignée de tests : l'ordre n'y sauve plus personne.
 */
public final class BootstrapExtension implements BeforeAllCallback {
	@Override
	public void beforeAll(ExtensionContext context) {
		TestBootstrap.init();
	}
}
