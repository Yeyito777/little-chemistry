package com.yeyito.littlechemistry.player;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlayerForm;

/**
 * A form currently on a player: its definition, and the game time it came on (a grant's start, or when this side first
 * saw the triggering equipment), which drives {@code form_time}.
 */
public record ActiveForm(DynamicContentDefinition definition, DynamicPlayerForm form, long since, boolean granted) {
	public String name() {
		return definition.name();
	}
}
