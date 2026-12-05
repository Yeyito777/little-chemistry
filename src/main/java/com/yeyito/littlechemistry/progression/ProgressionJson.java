package com.yeyito.littlechemistry.progression;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;

/** Catalog JSON of a {@link DynamicProgressionSpec}: the records' own fields (Gson record support). */
public final class ProgressionJson {
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	private ProgressionJson() {
	}

	public static JsonObject encode(DynamicProgressionSpec spec) {
		return GSON.toJsonTree(spec).getAsJsonObject();
	}

	public static DynamicProgressionSpec decode(JsonObject json) {
		DynamicProgressionSpec spec = GSON.fromJson(json, DynamicProgressionSpec.class);
		return spec == null || spec.isEmpty() ? null : spec;
	}
}
