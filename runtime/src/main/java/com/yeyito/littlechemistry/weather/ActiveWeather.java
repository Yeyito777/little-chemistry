package com.yeyito.littlechemistry.weather;

import com.google.gson.JsonObject;
import net.minecraft.network.FriendlyByteBuf;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * One running weather event: which content and event, in which dimension, from which game tick to which (end -1 runs
 * until stopped), and either everywhere ({@code zone == null}) or in a local zone. Times are the server's game time,
 * which every client also knows, so fades need no further packets.
 */
public record ActiveWeather(long uid, String content, String event, String dimension, long start, long end,
		int fadeTicks, @Nullable Zone zone, boolean natural) {
	/**
	 * A local weather zone: a cylinder of {@code radius} blocks around a point, or around an entity that carries it
	 * ({@code entity}, with its network id {@code entityId} for clients; -1 when not loaded).
	 */
	public record Zone(double x, double y, double z, float radius, @Nullable UUID entity, int entityId) {
		public Zone {
			if (!Float.isFinite(radius) || radius < 4 || radius > 256) radius = Math.clamp(Float.isFinite(radius) ? radius : 32, 4, 256);
		}

		public Zone at(double nx, double ny, double nz, int id) {
			return new Zone(nx, ny, nz, radius, entity, id);
		}

		/** 1 inside, fading to 0 over {@code edge} blocks past the radius (horizontal distance). */
		public double weight(double px, double pz, double edge) {
			double dx = px - x;
			double dz = pz - z;
			double distance = Math.sqrt(dx * dx + dz * dz);
			if (distance <= radius) return 1;
			if (distance >= radius + edge) return 0;
			double t = 1 - (distance - radius) / edge;
			return t * t * (3 - 2 * t);
		}

		public boolean contains(double px, double pz) {
			double dx = px - x;
			double dz = pz - z;
			return dx * dx + dz * dz <= (double) radius * radius;
		}
	}

	public boolean infinite() {
		return end < 0;
	}

	/** Envelope 0..1 at {@code time} (fade in after start, fade out before end). */
	public float intensity(double time) {
		double since = time - start;
		if (since < 0) return 0;
		double in = fadeTicks <= 0 ? 1 : Math.min(1, since / fadeTicks);
		double out = 1;
		if (end >= 0) {
			double left = end - time;
			if (left <= 0) return 0;
			out = fadeTicks <= 0 ? 1 : Math.min(1, left / fadeTicks);
		}
		double v = Math.min(in, out);
		return (float) (v * v * (3 - 2 * v));
	}

	public ActiveWeather withEnd(long value) {
		return new ActiveWeather(uid, content, event, dimension, start, value, fadeTicks, zone, natural);
	}

	public ActiveWeather withZone(@Nullable Zone value) {
		return new ActiveWeather(uid, content, event, dimension, start, end, fadeTicks, value, natural);
	}

	public void write(FriendlyByteBuf buffer) {
		buffer.writeVarLong(uid);
		buffer.writeUtf(content, 64);
		buffer.writeUtf(event, 32);
		buffer.writeUtf(dimension, 128);
		buffer.writeLong(start);
		buffer.writeLong(end);
		buffer.writeVarInt(fadeTicks);
		buffer.writeBoolean(zone != null);
		if (zone != null) {
			buffer.writeDouble(zone.x());
			buffer.writeDouble(zone.y());
			buffer.writeDouble(zone.z());
			buffer.writeFloat(zone.radius());
			buffer.writeVarInt(zone.entityId() + 1);
		}
		buffer.writeBoolean(natural);
	}

	public static ActiveWeather read(FriendlyByteBuf buffer) {
		long uid = buffer.readVarLong();
		String content = buffer.readUtf(64);
		String event = buffer.readUtf(32);
		String dimension = buffer.readUtf(128);
		long start = buffer.readLong();
		long end = buffer.readLong();
		int fade = buffer.readVarInt();
		Zone zone = null;
		if (buffer.readBoolean()) {
			zone = new Zone(buffer.readDouble(), buffer.readDouble(), buffer.readDouble(), buffer.readFloat(), null,
					buffer.readVarInt() - 1);
		}
		return new ActiveWeather(uid, content, event, dimension, start, end, fade, zone, buffer.readBoolean());
	}

	public JsonObject toJson() {
		JsonObject value = new JsonObject();
		value.addProperty("uid", uid);
		value.addProperty("content", content);
		value.addProperty("event", event);
		value.addProperty("dimension", dimension);
		value.addProperty("start", start);
		value.addProperty("end", end);
		value.addProperty("fadeTicks", fadeTicks);
		value.addProperty("natural", natural);
		if (zone != null) {
			JsonObject z = new JsonObject();
			z.addProperty("x", zone.x());
			z.addProperty("y", zone.y());
			z.addProperty("z", zone.z());
			z.addProperty("radius", zone.radius());
			if (zone.entity() != null) z.addProperty("entity", zone.entity().toString());
			value.add("zone", z);
		}
		return value;
	}

	public static ActiveWeather fromJson(JsonObject value) {
		Zone zone = null;
		if (value.has("zone")) {
			JsonObject z = value.getAsJsonObject("zone");
			zone = new Zone(z.get("x").getAsDouble(), z.get("y").getAsDouble(), z.get("z").getAsDouble(),
					z.get("radius").getAsFloat(), z.has("entity") ? UUID.fromString(z.get("entity").getAsString()) : null, -1);
		}
		return new ActiveWeather(value.get("uid").getAsLong(), value.get("content").getAsString(),
				value.get("event").getAsString(), value.get("dimension").getAsString(), value.get("start").getAsLong(),
				value.get("end").getAsLong(), value.get("fadeTicks").getAsInt(), zone,
				value.has("natural") && value.get("natural").getAsBoolean());
	}
}
