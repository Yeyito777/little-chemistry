package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent;

/** The generation backend. Exocortex runs it; there is one model, kept as a type for the network protocol. */
public enum GenerationModel {
	OPUS("opus", ExocortexAgent.MODEL, ExocortexAgent.MODEL_DISPLAY_NAME);

	private final String serializedName;
	private final String modelId;
	private final String displayName;

	GenerationModel(String serializedName, String modelId, String displayName) {
		this.serializedName = serializedName;
		this.modelId = modelId;
		this.displayName = displayName;
	}

	public String serializedName() {
		return serializedName;
	}

	public String modelId() {
		return modelId;
	}

	public String displayName() {
		return displayName;
	}

	public static GenerationModel parse(String value) {
		for (GenerationModel model : values()) {
			if (model.serializedName.equals(value)) return model;
		}
		throw new IllegalArgumentException("Unknown generation model: " + value);
	}
}
