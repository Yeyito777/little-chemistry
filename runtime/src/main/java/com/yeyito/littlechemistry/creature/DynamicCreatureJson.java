package com.yeyito.littlechemistry.creature;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicVehicleSeat;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Catalog encoding of {@link DynamicCreatureSpec}, stored as the entity's optional {@code creature} object. */
public final class DynamicCreatureJson {
	private DynamicCreatureJson() {
	}

	public static JsonObject encode(DynamicCreatureSpec spec) {
		JsonObject encoded = new JsonObject();
		if (spec.style() != null) encoded.addProperty("style", spec.style().serializedName());
		if (!spec.immuneTo().isEmpty()) encoded.add("immuneTo", strings(spec.immuneTo()));
		if (spec.boss() != null) encoded.add("boss", encodeBoss(spec.boss()));
		if (spec.taming() != null) {
			JsonObject taming = new JsonObject();
			taming.add("items", items(spec.taming().items()));
			taming.addProperty("chance", spec.taming().chance());
			taming.addProperty("sits", spec.taming().sits());
			taming.addProperty("guards", spec.taming().guards());
			encoded.add("taming", taming);
		}
		if (spec.breeding() != null) {
			JsonObject breeding = new JsonObject();
			breeding.add("items", items(spec.breeding().items()));
			breeding.addProperty("babyScale", spec.breeding().babyScale());
			breeding.addProperty("growSeconds", spec.breeding().growSeconds());
			breeding.addProperty("cooldownSeconds", spec.breeding().cooldownSeconds());
			breeding.addProperty("litter", spec.breeding().litter());
			encoded.add("breeding", breeding);
		}
		if (spec.mount() != null) {
			DynamicMountSpec mount = spec.mount();
			JsonObject value = new JsonObject();
			value.addProperty("saddle", mount.saddle());
			value.addProperty("ownerOnly", mount.ownerOnly());
			JsonArray seats = new JsonArray();
			for (DynamicVehicleSeat seat : mount.seats()) {
				JsonArray point = new JsonArray();
				point.add(seat.x());
				point.add(seat.y());
				point.add(seat.z());
				seats.add(point);
			}
			value.add("seats", seats);
			value.addProperty("speed", mount.speed());
			value.addProperty("jump", mount.jump());
			value.addProperty("fly", mount.fly());
			value.addProperty("swim", mount.swim());
			value.addProperty("stamina", mount.stamina());
			value.addProperty("sprintMultiplier", mount.sprintMultiplier());
			encoded.add("mount", value);
		}
		return encoded;
	}

	public static DynamicCreatureSpec decode(JsonObject encoded) {
		DynamicMovementStyle style = encoded.has("style")
				? DynamicMovementStyle.parse(encoded.get("style").getAsString()) : null;
		List<String> immune = encoded.has("immuneTo") ? strings(encoded.getAsJsonArray("immuneTo")) : List.of();
		DynamicBossSpec boss = encoded.has("boss") ? decodeBoss(encoded.getAsJsonObject("boss")) : null;
		DynamicTamingSpec taming = null;
		if (encoded.has("taming")) {
			JsonObject value = encoded.getAsJsonObject("taming");
			taming = new DynamicTamingSpec(matchers(value.getAsJsonArray("items")), value.get("chance").getAsDouble(),
					value.get("sits").getAsBoolean(), value.get("guards").getAsBoolean());
		}
		DynamicBreedingSpec breeding = null;
		if (encoded.has("breeding")) {
			JsonObject value = encoded.getAsJsonObject("breeding");
			breeding = new DynamicBreedingSpec(matchers(value.getAsJsonArray("items")),
					value.get("babyScale").getAsDouble(), value.get("growSeconds").getAsInt(),
					value.get("cooldownSeconds").getAsInt(), value.get("litter").getAsInt());
		}
		DynamicMountSpec mount = null;
		if (encoded.has("mount")) {
			JsonObject value = encoded.getAsJsonObject("mount");
			List<DynamicVehicleSeat> seats = new ArrayList<>();
			for (JsonElement element : value.getAsJsonArray("seats")) {
				JsonArray point = element.getAsJsonArray();
				seats.add(new DynamicVehicleSeat(point.get(0).getAsDouble(), point.get(1).getAsDouble(),
						point.get(2).getAsDouble()));
			}
			mount = new DynamicMountSpec(value.get("saddle").getAsBoolean(), value.get("ownerOnly").getAsBoolean(), seats,
					value.get("speed").getAsDouble(), value.get("jump").getAsDouble(), value.get("fly").getAsBoolean(),
					value.get("swim").getAsBoolean(), value.get("stamina").getAsDouble(),
					value.get("sprintMultiplier").getAsDouble());
		}
		return new DynamicCreatureSpec(style, immune, boss, taming, breeding, mount);
	}

	private static JsonObject encodeBoss(DynamicBossSpec boss) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("color", boss.color());
		encoded.addProperty("overlay", boss.overlay());
		encoded.addProperty("darkenSky", boss.darkenSky());
		encoded.addProperty("fog", boss.fog());
		encoded.addProperty("arenaRadius", boss.arenaRadius());
		if (boss.music() != null) encoded.addProperty("music", boss.music());
		JsonArray phases = new JsonArray();
		for (DynamicBossPhase phase : boss.phases()) {
			JsonObject value = new JsonObject();
			value.addProperty("name", phase.name());
			value.addProperty("belowHealth", phase.belowHealth());
			if (phase.color() != null) value.addProperty("color", phase.color());
			value.addProperty("speedMultiplier", phase.speedMultiplier());
			value.addProperty("damageMultiplier", phase.damageMultiplier());
			value.addProperty("shieldSeconds", phase.shieldSeconds());
			if (phase.music() != null) value.addProperty("music", phase.music());
			if (phase.minions() != null) {
				JsonObject minions = new JsonObject();
				minions.addProperty("entity", phase.minions().entity().toString());
				minions.addProperty("count", phase.minions().count());
				minions.addProperty("everySeconds", phase.minions().everySeconds());
				minions.addProperty("maxAlive", phase.minions().maxAlive());
				value.add("minions", minions);
			}
			phases.add(value);
		}
		encoded.add("phases", phases);
		return encoded;
	}

	private static DynamicBossSpec decodeBoss(JsonObject encoded) {
		List<DynamicBossPhase> phases = new ArrayList<>();
		for (JsonElement element : encoded.getAsJsonArray("phases")) {
			JsonObject value = element.getAsJsonObject();
			DynamicMinions minions = null;
			if (value.has("minions")) {
				JsonObject m = value.getAsJsonObject("minions");
				minions = new DynamicMinions(Identifier.parse(m.get("entity").getAsString()), m.get("count").getAsInt(),
						m.get("everySeconds").getAsInt(), m.get("maxAlive").getAsInt());
			}
			phases.add(new DynamicBossPhase(value.get("name").getAsString(), value.get("belowHealth").getAsDouble(),
					optional(value, "color"), value.get("speedMultiplier").getAsDouble(),
					value.get("damageMultiplier").getAsDouble(), value.get("shieldSeconds").getAsInt(), minions,
					optional(value, "music")));
		}
		return new DynamicBossSpec(encoded.get("color").getAsString(), encoded.get("overlay").getAsString(),
				encoded.get("darkenSky").getAsBoolean(), encoded.get("fog").getAsBoolean(),
				encoded.get("arenaRadius").getAsDouble(), optional(encoded, "music"), phases);
	}

	private static @Nullable String optional(JsonObject object, String key) {
		return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : null;
	}

	private static JsonArray items(List<DynamicItemMatcher> matchers) {
		JsonArray array = new JsonArray();
		for (DynamicItemMatcher matcher : matchers) array.add(matcher.toString());
		return array;
	}

	private static List<DynamicItemMatcher> matchers(JsonArray array) {
		List<DynamicItemMatcher> matchers = new ArrayList<>();
		for (JsonElement element : array) matchers.add(DynamicItemMatcher.parse(element.getAsString()));
		return matchers;
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private static List<String> strings(JsonArray array) {
		List<String> values = new ArrayList<>();
		for (JsonElement element : array) values.add(element.getAsString());
		return values;
	}
}
