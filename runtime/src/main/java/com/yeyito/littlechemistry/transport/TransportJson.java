package com.yeyito.littlechemistry.transport;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicContentJson;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Catalog encoding of block connections and transport specs (format 30). */
public final class TransportJson {
	private TransportJson() {
	}

	public static JsonObject encodeConnections(DynamicBlockConnections connections) {
		JsonObject encoded = new JsonObject();
		encoded.add("connectTo", strings(connections.connectTo()));
		if (!connections.traits().isEmpty()) encoded.add("traits", strings(connections.traits()));
		encoded.addProperty("sides", connections.sides().name().toLowerCase(Locale.ROOT));
		encoded.add("arm", elements(connections.arm()));
		if (connections.armUp() != null) encoded.add("armUp", elements(connections.armUp()));
		if (connections.armDown() != null) encoded.add("armDown", elements(connections.armDown()));
		if (connections.straight() != null) encoded.add("straight", elements(connections.straight()));
		if (!connections.cap().isEmpty()) encoded.add("cap", elements(connections.cap()));
		if (connections.mergeFaces()) encoded.addProperty("mergeFaces", true);
		return encoded;
	}

	public static DynamicBlockConnections decodeConnections(JsonObject encoded) {
		return new DynamicBlockConnections(
				readStrings(encoded, "connectTo"),
				readStrings(encoded, "traits"),
				DynamicConnectionSides.valueOf(encoded.get("sides").getAsString().toUpperCase(Locale.ROOT)),
				readElements(encoded, "arm"),
				encoded.has("armUp") ? readElements(encoded, "armUp") : null,
				encoded.has("armDown") ? readElements(encoded, "armDown") : null,
				encoded.has("straight") ? readElements(encoded, "straight") : null,
				readElements(encoded, "cap"),
				encoded.has("mergeFaces") && encoded.get("mergeFaces").getAsBoolean());
	}

	public static JsonObject encodeTransport(DynamicTransportSpec spec) {
		JsonObject encoded = new JsonObject();
		if (spec.conduit() != null) {
			DynamicConduit conduit = spec.conduit();
			JsonObject value = new JsonObject();
			value.addProperty("medium", conduit.medium().serializedName());
			value.addProperty("kind", conduit.kind().name().toLowerCase(Locale.ROOT));
			value.addProperty("rate", conduit.rate());
			if (conduit.extract()) value.addProperty("extract", true);
			if (conduit.speed() > 0) value.addProperty("speed", conduit.speed());
			encoded.add("conduit", value);
		}
		if (spec.energy() != null) {
			JsonObject value = new JsonObject();
			value.addProperty("capacity", spec.energy().capacity());
			value.addProperty("maxInput", spec.energy().maxInput());
			value.addProperty("maxOutput", spec.energy().maxOutput());
			encoded.add("energy", value);
		}
		if (spec.tank() != null) {
			DynamicFluidTank tank = spec.tank();
			JsonObject value = new JsonObject();
			value.addProperty("capacityMb", tank.capacityMb());
			if (!tank.accepts().isEmpty()) value.add("accepts", strings(tank.accepts()));
			value.addProperty("showContents", tank.showContents());
			JsonArray box = new JsonArray();
			for (float coordinate : tank.contentsBox()) box.add(coordinate);
			value.add("contentsBox", box);
			encoded.add("tank", value);
		}
		JsonArray ports = new JsonArray();
		for (DynamicTransportPort port : spec.ports()) {
			JsonObject value = new JsonObject();
			value.addProperty("medium", port.medium().serializedName());
			value.addProperty("side", port.side().name().toLowerCase(Locale.ROOT));
			value.addProperty("mode", port.mode().name().toLowerCase(Locale.ROOT));
			ports.add(value);
		}
		encoded.add("ports", ports);
		return encoded;
	}

	public static DynamicTransportSpec decodeTransport(JsonObject encoded) {
		DynamicConduit conduit = null;
		if (encoded.has("conduit")) {
			JsonObject value = encoded.getAsJsonObject("conduit");
			conduit = new DynamicConduit(
					DynamicTransportMedium.parse(value.get("medium").getAsString()),
					DynamicConduitKind.valueOf(value.get("kind").getAsString().toUpperCase(Locale.ROOT)),
					value.get("rate").getAsInt(),
					value.has("extract") && value.get("extract").getAsBoolean(),
					value.has("speed") ? value.get("speed").getAsFloat() : 0);
		}
		DynamicEnergyBuffer energy = null;
		if (encoded.has("energy")) {
			JsonObject value = encoded.getAsJsonObject("energy");
			energy = new DynamicEnergyBuffer(value.get("capacity").getAsLong(), value.get("maxInput").getAsLong(),
					value.get("maxOutput").getAsLong());
		}
		DynamicFluidTank tank = null;
		if (encoded.has("tank")) {
			JsonObject value = encoded.getAsJsonObject("tank");
			JsonArray box = value.getAsJsonArray("contentsBox");
			float[] coordinates = new float[box.size()];
			for (int index = 0; index < coordinates.length; index++) coordinates[index] = box.get(index).getAsFloat();
			tank = new DynamicFluidTank(value.get("capacityMb").getAsLong(), readStrings(value, "accepts"),
					value.get("showContents").getAsBoolean(), coordinates);
		}
		List<DynamicTransportPort> ports = new ArrayList<>();
		if (encoded.has("ports")) {
			for (JsonElement element : encoded.getAsJsonArray("ports")) {
				JsonObject value = element.getAsJsonObject();
				ports.add(new DynamicTransportPort(
						DynamicTransportMedium.parse(value.get("medium").getAsString()),
						DynamicPortSide.valueOf(value.get("side").getAsString().toUpperCase(Locale.ROOT)),
						DynamicPortMode.valueOf(value.get("mode").getAsString().toUpperCase(Locale.ROOT))));
			}
		}
		return new DynamicTransportSpec(conduit, energy, tank, ports);
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private static List<String> readStrings(JsonObject encoded, String key) {
		List<String> values = new ArrayList<>();
		if (encoded.has(key)) for (JsonElement element : encoded.getAsJsonArray(key)) values.add(element.getAsString());
		return values;
	}

	private static JsonArray elements(List<DynamicBlockModelElement> elements) {
		JsonArray array = new JsonArray();
		for (DynamicBlockModelElement element : elements) array.add(DynamicContentJson.encodeBlockModelElement(element));
		return array;
	}

	private static List<DynamicBlockModelElement> readElements(JsonObject encoded, String key) {
		List<DynamicBlockModelElement> elements = new ArrayList<>();
		if (encoded.has(key)) {
			for (JsonElement element : encoded.getAsJsonArray(key)) {
				elements.add(DynamicContentJson.decodeBlockModelElement(element.getAsJsonObject()));
			}
		}
		return elements;
	}
}
