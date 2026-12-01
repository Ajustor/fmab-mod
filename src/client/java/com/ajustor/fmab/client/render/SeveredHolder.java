package com.ajustor.fmab.client.render;

import com.ajustor.fmab.gate.BodyPart;

import java.util.Set;

/** L'état de rendu d'un être retient les membres qu'une lame lui a tranchés. */
public interface SeveredHolder {
	Set<BodyPart> fmab$severed();

	void fmab$setSevered(Set<BodyPart> severed);
}
