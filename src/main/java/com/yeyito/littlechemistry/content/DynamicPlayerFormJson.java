package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Canonical persisted/synchronized form of a {@link DynamicPlayerForm} (catalog format 30); defaults are omitted. */
public final class DynamicPlayerFormJson {
	private DynamicPlayerFormJson() {
	}

	public static JsonObject encode(DynamicPlayerForm form) {
		JsonObject encoded = new JsonObject();
		JsonArray triggers = new JsonArray();
		for (DynamicPlayerTrigger trigger : DynamicPlayerTrigger.values()) {
			if (form.triggers().contains(trigger)) triggers.add(trigger.serializedName());
		}
		encoded.add("triggers", triggers);
		if (form.pose() != null) encoded.add("pose", encodePose(form.pose()));
		if (form.addOns() != null) {
			encoded.add("addOns", DynamicRigJson.encode(form.addOns()));
			encoded.add("addOnSkin", DynamicContentJson.encodeBlockTexture(form.addOnSkin()));
		}
		if (!form.glowingBones().isEmpty()) encoded.add("glowingBones", strings(form.glowingBones()));
		if (form.shape() != null) {
			JsonObject shape = new JsonObject();
			if (form.shape().entity() != null) shape.addProperty("entity", form.shape().entity());
			if (form.shape().model() != null) shape.add("model", DynamicContentJson.encodeEntityModel(form.shape().model()));
			if (form.shape().width() != 0) shape.addProperty("width", form.shape().width());
			if (form.shape().height() != 0) shape.addProperty("height", form.shape().height());
			if (form.shape().eyeHeight() != 0) shape.addProperty("eyeHeight", form.shape().eyeHeight());
			encoded.add("shape", shape);
		}
		if (form.scale() != 1) encoded.addProperty("scale", form.scale());
		if (form.glide()) encoded.addProperty("glide", true);
		if (form.fly()) encoded.addProperty("fly", true);
		if (form.flySpeed() != 0) encoded.addProperty("flySpeed", form.flySpeed());
		if (!form.attributes().isEmpty()) {
			JsonArray attributes = new JsonArray();
			for (DynamicPlayerForm.Attribute attribute : form.attributes()) {
				JsonObject value = new JsonObject();
				value.addProperty("attribute", attribute.attribute());
				value.addProperty("operation", attribute.operation().serializedName());
				value.addProperty("amount", attribute.amount());
				attributes.add(value);
			}
			encoded.add("attributes", attributes);
		}
		return encoded;
	}

	public static DynamicPlayerForm decode(JsonObject encoded) {
		Set<DynamicPlayerTrigger> triggers = EnumSet.noneOf(DynamicPlayerTrigger.class);
		for (JsonElement trigger : encoded.getAsJsonArray("triggers")) {
			triggers.add(DynamicPlayerTrigger.parse(trigger.getAsString()));
		}
		DynamicPlayerPose pose = encoded.has("pose") ? decodePose(encoded.getAsJsonObject("pose")) : null;
		DynamicRig addOns = encoded.has("addOns") ? DynamicRigJson.decode(encoded.getAsJsonObject("addOns")) : null;
		DynamicBlockTexture skin = encoded.has("addOnSkin")
				? DynamicContentJson.decodeBlockTexture(encoded.getAsJsonObject("addOnSkin")) : null;
		DynamicPlayerShape shape = null;
		if (encoded.has("shape")) {
			JsonObject value = encoded.getAsJsonObject("shape");
			shape = new DynamicPlayerShape(
					value.has("entity") ? value.get("entity").getAsString() : null,
					value.has("model") ? DynamicContentJson.decodeCompatibleEntityModel(value.getAsJsonObject("model")) : null,
					number(value, "width", 0), number(value, "height", 0), number(value, "eyeHeight", 0));
		}
		List<DynamicPlayerForm.Attribute> attributes = new ArrayList<>();
		if (encoded.has("attributes")) {
			JsonArray values = encoded.getAsJsonArray("attributes");
			if (values.size() > DynamicPlayerForm.MAX_ATTRIBUTES) throw new IllegalArgumentException("Too many attributes");
			for (JsonElement element : values) {
				JsonObject value = element.getAsJsonObject();
				attributes.add(new DynamicPlayerForm.Attribute(value.get("attribute").getAsString(),
						DynamicPlayerForm.Operation.parse(value.get("operation").getAsString()),
						value.get("amount").getAsDouble()));
			}
		}
		return new DynamicPlayerForm(triggers, pose, addOns, skin,
				encoded.has("glowingBones") ? stringList(encoded.getAsJsonArray("glowingBones")) : List.of(), shape,
				number(encoded, "scale", 1), encoded.has("glide") && encoded.get("glide").getAsBoolean(),
				encoded.has("fly") && encoded.get("fly").getAsBoolean(), number(encoded, "flySpeed", 0), attributes);
	}

	private static JsonObject encodePose(DynamicPlayerPose pose) {
		JsonObject encoded = new JsonObject();
		JsonArray channels = new JsonArray();
		for (DynamicRigAnimation channel : pose.channels()) {
			JsonObject value = new JsonObject();
			value.addProperty("part", channel.bone());
			value.addProperty("target", channel.target().serializedName());
			if (channel.x() != null) value.addProperty("x", channel.x());
			if (channel.y() != null) value.addProperty("y", channel.y());
			if (channel.z() != null) value.addProperty("z", channel.z());
			channels.add(value);
		}
		encoded.add("channels", channels);
		if (!pose.overrides().isEmpty()) encoded.add("overrides", strings(pose.overrides()));
		if (pose.blend() != null) encoded.addProperty("blend", pose.blend());
		if (!pose.states().isEmpty()) encoded.add("states", strings(pose.states()));
		if (pose.firstPersonArms() != DynamicPlayerPose.FirstPersonArms.VANILLA) {
			encoded.addProperty("firstPersonArms", pose.firstPersonArms().serializedName());
		}
		return encoded;
	}

	private static DynamicPlayerPose decodePose(JsonObject encoded) {
		List<DynamicRigAnimation> channels = new ArrayList<>();
		JsonArray values = encoded.getAsJsonArray("channels");
		if (values.size() > DynamicPlayerPose.MAX_CHANNELS) throw new IllegalArgumentException("Too many pose channels");
		for (JsonElement element : values) {
			JsonObject value = element.getAsJsonObject();
			channels.add(new DynamicRigAnimation(value.get("part").getAsString(),
					DynamicRigAnimation.Target.parse(value.get("target").getAsString()), text(value, "x"), text(value, "y"),
					text(value, "z")));
		}
		return new DynamicPlayerPose(channels,
				encoded.has("overrides") ? stringList(encoded.getAsJsonArray("overrides")) : List.of(),
				text(encoded, "blend"),
				encoded.has("states") ? stringList(encoded.getAsJsonArray("states")) : List.of(),
				encoded.has("firstPersonArms")
						? DynamicPlayerPose.FirstPersonArms.parse(encoded.get("firstPersonArms").getAsString())
						: DynamicPlayerPose.FirstPersonArms.VANILLA);
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private static List<String> stringList(JsonArray array) {
		if (array.size() > 64) throw new IllegalArgumentException("Too many names");
		List<String> values = new ArrayList<>(array.size());
		for (JsonElement element : array) values.add(element.getAsString());
		return values;
	}

	private static String text(JsonObject object, String key) {
		return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
	}

	private static float number(JsonObject object, String key, float fallback) {
		return object.has(key) ? object.get(key).getAsFloat() : fallback;
	}
}
