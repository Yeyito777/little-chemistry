package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonArray;

import java.util.List;

/**
 * The small world context a judge reads with a request, gathered on the server thread: open goals worth knowing here,
 * and a catalog summary (existing generated content, one short line each, most relevant first).
 */
public record JudgeContext(List<Goal> goals, JsonArray catalog) {
	public JudgeContext {
		goals = goals == null ? List.of() : List.copyOf(goals);
		catalog = catalog == null ? new JsonArray() : catalog.deepCopy();
	}
}
