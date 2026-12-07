package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * One named state of a plain block ({@link DynamicPlainBlock}): on/off/broken, open/shut, clean/dirty... Anything left
 * unset is the block's own (light level, emissive look, collision, hardness, sound). The state's art is the model's
 * textures with the usual state suffix: a face texture {@code panel} shows {@code panel_<state>} when the model has
 * one, else {@code panel}. A state may also replace the model's cuboid elements (custom shape only), e.g. a fallen
 * ceiling panel.
 *
 * @param light block light 0-15, or -1 for the block's {@code lightLevel}
 * @param emissive full-bright look, or null for the block's {@code visuallyEmissive}
 * @param hardness mining hardness, -1 unbreakable, NaN for the block's
 * @param material sound (and nothing else) of this state, or null for the block's
 * @param elements cuboids drawn (and colliding) in this state instead of the model's, or null
 */
public record DynamicPlainState(String name, int light, @Nullable Boolean emissive, Collision collision, float hardness,
		@Nullable DynamicMaterial material, @Nullable DynamicPlainFlicker flicker,
		@Nullable List<DynamicBlockModelElement> elements) {
	private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]{0,23}");
	public static final float INHERIT_HARDNESS = Float.NaN;

	/** What bodies bump into in this state. */
	public enum Collision {
		/** The block's own shape (its model's cuboids for custom shapes). */
		MODEL,
		/** Nothing: walk through it (still targetable and mineable). */
		NONE,
		/** A full cube whatever the model looks like (an invisible wall). */
		FULL;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Collision parse(String value) {
			for (Collision collision : values()) if (collision.serializedName().equals(value)) return collision;
			throw new IllegalArgumentException("Unknown plain block collision '" + value + "' (model, none, full)");
		}
	}

	public DynamicPlainState {
		if (collision == null) collision = Collision.MODEL;
		if (elements != null) elements = List.copyOf(elements);
		if (name == null || !NAME.matcher(name).matches()) {
			ValidationProblems.report("Plain block state names are 1-24 lowercase letters, digits, or _ starting with a letter "
					+ "(e.g. on, off, broken), got '" + name + "'");
		}
		if (light < -1 || light > 15) {
			ValidationProblems.report("Plain block state '" + name + "' light must be 0-15 (or -1 for the block's), got " + light);
		}
		if (!Float.isNaN(hardness) && hardness != -1.0F && !(hardness >= 0.0F && hardness <= 100.0F)) {
			ValidationProblems.report("Plain block state '" + name + "' hardness must be 0-100, or -1 for unbreakable, got "
					+ hardness);
		}
		if (elements != null && (elements.isEmpty() || elements.size() > DynamicBlockModel.MAX_ELEMENTS)) {
			ValidationProblems.report("Plain block state '" + name + "' elements must be 1-" + DynamicBlockModel.MAX_ELEMENTS
					+ " cuboids");
		}
	}

	/** A state that is the block itself until changed with the {@code with...} methods. */
	public static DynamicPlainState of(String name) {
		return new DynamicPlainState(name, -1, null, Collision.MODEL, INHERIT_HARDNESS, null, null, null);
	}

	public DynamicPlainState light(int level) {
		return new DynamicPlainState(name, level, emissive, collision, hardness, material, flicker, elements);
	}

	/** Draws full-bright (a lit lamp's panel), independent of the light it casts. */
	public DynamicPlainState emissive(boolean value) {
		return new DynamicPlainState(name, light, value, collision, hardness, material, flicker, elements);
	}

	public DynamicPlainState collision(Collision value) {
		return new DynamicPlainState(name, light, emissive, value, hardness, material, flicker, elements);
	}

	public DynamicPlainState noCollision() {
		return collision(Collision.NONE);
	}

	public DynamicPlainState hardness(float value) {
		return new DynamicPlainState(name, light, emissive, collision, value, material, flicker, elements);
	}

	/** Players cannot break it in this state (creative players still can). */
	public DynamicPlainState unbreakable() {
		return hardness(-1.0F);
	}

	public DynamicPlainState sound(DynamicMaterial value) {
		return new DynamicPlainState(name, light, emissive, collision, hardness, value, flicker, elements);
	}

	public DynamicPlainState flicker(DynamicPlainFlicker value) {
		return new DynamicPlainState(name, light, emissive, collision, hardness, material, value, elements);
	}

	/** Cuboids drawn in this state instead of the model's (shape custom; textures from the model). */
	public DynamicPlainState elements(List<DynamicBlockModelElement> value) {
		return new DynamicPlainState(name, light, emissive, collision, hardness, material, flicker, value);
	}

	public int lightFor(DynamicBlockProperties block) {
		return light >= 0 ? light : block.lightLevel();
	}

	public boolean emissiveFor(DynamicBlockProperties block) {
		return emissive != null ? emissive : block.visuallyEmissive();
	}

	public float hardnessFor(DynamicBlockProperties block) {
		return Float.isNaN(hardness) ? block.hardness() : hardness;
	}

	public DynamicMaterial materialFor(DynamicBlockProperties block) {
		return material != null ? material : block.material();
	}

	JsonObject encode() {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("name", name);
		if (light >= 0) encoded.addProperty("light", light);
		if (emissive != null) encoded.addProperty("emissive", emissive);
		if (collision != Collision.MODEL) encoded.addProperty("collision", collision.serializedName());
		if (!Float.isNaN(hardness)) encoded.addProperty("hardness", hardness);
		if (material != null) encoded.addProperty("sound", material.getSerializedName());
		if (flicker != null) encoded.add("flicker", flicker.encode());
		if (elements != null) {
			JsonArray array = new JsonArray();
			for (DynamicBlockModelElement element : elements) array.add(DynamicContentJson.encodeBlockModelElement(element));
			encoded.add("elements", array);
		}
		return encoded;
	}

	static DynamicPlainState decode(JsonObject encoded) {
		List<DynamicBlockModelElement> elements = null;
		if (encoded.get("elements") instanceof JsonArray array) {
			elements = new ArrayList<>();
			for (JsonElement element : array) elements.add(DynamicContentJson.decodeBlockModelElement(element.getAsJsonObject()));
		}
		return new DynamicPlainState(encoded.get("name").getAsString(),
				encoded.has("light") ? encoded.get("light").getAsInt() : -1,
				encoded.has("emissive") ? encoded.get("emissive").getAsBoolean() : null,
				encoded.has("collision") ? Collision.parse(encoded.get("collision").getAsString()) : Collision.MODEL,
				encoded.has("hardness") ? encoded.get("hardness").getAsFloat() : INHERIT_HARDNESS,
				encoded.has("sound") ? DynamicMaterial.parse(encoded.get("sound").getAsString()) : null,
				encoded.get("flicker") instanceof JsonObject flicker ? DynamicPlainFlicker.decode(flicker) : null,
				elements);
	}
}
