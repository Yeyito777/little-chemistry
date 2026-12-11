package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.modifier.ModifierContext;

/**
 * Escape hatch for invented modifiers and effects: a rule action {@code behavior} with {@code key} calls this on the
 * content that owns the modifier or effect, for what the rule vocabulary cannot say. {@code context.id()} says which
 * modifier or effect, {@code context.trigger()} when. Server thread.
 */
public interface ModifierBehavior extends DynamicBehavior {
	void modifierAction(ModifierContext context, String key);
}
