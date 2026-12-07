package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Canonical persisted/synchronized form of a {@link DynamicRig}; defaults are omitted so encodings stay compact. */
public final class DynamicRigJson {
	private DynamicRigJson() {
	}

	public static JsonObject encode(DynamicRig rig) {
		JsonObject encoded = new JsonObject();
		JsonArray bones = new JsonArray();
		for (DynamicRigBone bone : rig.bones()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", bone.id());
			if (bone.parent() != null) value.addProperty("parent", bone.parent());
			value.add("pivot", vector(bone.pivotX(), bone.pivotY(), bone.pivotZ()));
			if (bone.rotationX() != 0 || bone.rotationY() != 0 || bone.rotationZ() != 0) {
				value.add("rotation", vector(bone.rotationX(), bone.rotationY(), bone.rotationZ()));
			}
			JsonArray cubes = new JsonArray();
			for (DynamicRigCube cube : bone.cubes()) cubes.add(encodeCube(cube));
			value.add("cubes", cubes);
			bones.add(value);
		}
		encoded.add("bones", bones);
		if (!rig.animations().isEmpty()) {
			JsonArray animations = new JsonArray();
			for (DynamicRigAnimation animation : rig.animations()) {
				JsonObject value = new JsonObject();
				value.addProperty("bone", animation.bone());
				value.addProperty("target", animation.target().serializedName());
				if (animation.x() != null) value.addProperty("x", animation.x());
				if (animation.y() != null) value.addProperty("y", animation.y());
				if (animation.z() != null) value.addProperty("z", animation.z());
				animations.add(value);
			}
			encoded.add("animations", animations);
		}
		if (!rig.states().isEmpty()) {
			JsonArray states = new JsonArray();
			rig.states().forEach(states::add);
			encoded.add("states", states);
		}
		return encoded;
	}

	public static DynamicRig decode(JsonObject encoded) {
		List<DynamicRigBone> bones = new ArrayList<>();
		JsonArray encodedBones = array(encoded, "bones");
		if (encodedBones.size() > DynamicRig.MAX_BONES) throw new IllegalArgumentException("Too many rig bones");
		for (JsonElement element : encodedBones) {
			JsonObject value = element.getAsJsonObject();
			float[] pivot = vector(value, "pivot", 0);
			float[] rotation = vector(value, "rotation", 0);
			List<DynamicRigCube> cubes = new ArrayList<>();
			for (JsonElement cube : array(value, "cubes")) cubes.add(decodeCube(cube.getAsJsonObject()));
			bones.add(new DynamicRigBone(value.get("id").getAsString(),
					value.has("parent") && !value.get("parent").isJsonNull() ? value.get("parent").getAsString() : null,
					pivot[0], pivot[1], pivot[2], rotation[0], rotation[1], rotation[2], cubes));
		}
		List<DynamicRigAnimation> animations = new ArrayList<>();
		if (encoded.has("animations")) {
			for (JsonElement element : array(encoded, "animations")) {
				JsonObject value = element.getAsJsonObject();
				animations.add(new DynamicRigAnimation(value.get("bone").getAsString(),
						DynamicRigAnimation.Target.parse(value.get("target").getAsString()),
						string(value, "x"), string(value, "y"), string(value, "z")));
			}
		}
		List<String> states = new ArrayList<>();
		if (encoded.has("states")) for (JsonElement element : array(encoded, "states")) states.add(element.getAsString());
		return new DynamicRig(bones, animations, states);
	}

	private static JsonObject encodeCube(DynamicRigCube cube) {
		JsonObject value = new JsonObject();
		value.add("origin", vector(cube.x(), cube.y(), cube.z()));
		value.add("size", vector(cube.width(), cube.height(), cube.depth()));
		JsonArray uv = new JsonArray();
		uv.add(cube.u());
		uv.add(cube.v());
		value.add("uv", uv);
		if (cube.inflate() != 0) value.addProperty("inflate", cube.inflate());
		if (cube.mirror()) value.addProperty("mirror", true);
		if (!cube.faceUvs().isEmpty()) {
			JsonObject faces = new JsonObject();
			for (var entry : cube.faceUvs().entrySet()) {
				DynamicRigFaceUv face = entry.getValue();
				faces.add(entry.getKey().serializedName(), vector(face.u0(), face.v0(), face.u1(), face.v1()));
			}
			value.add("faces", faces);
		}
		return value;
	}

	private static DynamicRigCube decodeCube(JsonObject value) {
		float[] origin = vector(value, "origin", -1);
		float[] size = vector(value, "size", -1);
		JsonArray uv = array(value, "uv");
		if (uv.size() != 2) throw new IllegalArgumentException("Cube uv must be [u, v]");
		Map<DynamicRigFace, DynamicRigFaceUv> faces = new EnumMap<>(DynamicRigFace.class);
		if (value.has("faces")) {
			for (var entry : value.getAsJsonObject("faces").entrySet()) {
				JsonArray rect = entry.getValue().getAsJsonArray();
				if (rect.size() != 4) throw new IllegalArgumentException("Face UV must be [u0, v0, u1, v1]");
				faces.put(DynamicRigFace.parse(entry.getKey()), new DynamicRigFaceUv(rect.get(0).getAsFloat(),
						rect.get(1).getAsFloat(), rect.get(2).getAsFloat(), rect.get(3).getAsFloat()));
			}
		}
		return new DynamicRigCube(origin[0], origin[1], origin[2], size[0], size[1], size[2],
				uv.get(0).getAsInt(), uv.get(1).getAsInt(),
				value.has("inflate") ? value.get("inflate").getAsFloat() : 0,
				value.has("mirror") && value.get("mirror").getAsBoolean(), faces);
	}

	private static JsonArray vector(float... values) {
		JsonArray encoded = new JsonArray();
		for (float value : values) encoded.add(value);
		return encoded;
	}

	/** Reads a 3-vector; {@code fallback} >= 0 makes it optional. */
	private static float[] vector(JsonObject value, String key, float fallback) {
		if (!value.has(key)) {
			if (fallback < 0) throw new IllegalArgumentException("Rig data is missing '" + key + "'");
			return new float[] {fallback, fallback, fallback};
		}
		JsonArray encoded = value.getAsJsonArray(key);
		if (encoded.size() != 3) throw new IllegalArgumentException("Rig '" + key + "' must have three numbers");
		return new float[] {encoded.get(0).getAsFloat(), encoded.get(1).getAsFloat(), encoded.get(2).getAsFloat()};
	}

	private static JsonArray array(JsonObject value, String key) {
		if (!value.has(key) || !value.get(key).isJsonArray()) {
			throw new IllegalArgumentException("Rig data is missing array '" + key + "'");
		}
		return value.getAsJsonArray(key);
	}

	private static String string(JsonObject value, String key) {
		return value.has(key) && !value.get(key).isJsonNull() ? value.get(key).getAsString() : null;
	}
}
