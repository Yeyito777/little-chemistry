package com.yeyito.littlechemistry.modifier;

/** A host's code for a rule's {@code behavior} action (key), for what the rule vocabulary cannot say. Server thread. */
@FunctionalInterface
public interface ModifierHandler {
	void run(ModifierContext context, String key);
}
