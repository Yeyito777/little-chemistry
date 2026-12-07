package com.yeyito.littlechemistry.content;

import com.google.gson.JsonObject;

/** The block world rules as recipe snapshots describe a generated ingredient to the model. */
public final class DynamicBlockRulesDescription {
	private DynamicBlockRulesDescription() {
	}

	public static void describe(JsonObject result, DynamicBlockProperties block) {
		DynamicBlockRules.encodeInto(result, block.rules());
	}
}
