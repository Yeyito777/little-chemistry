package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Per-world record of which Exocortex conversation (and job directory) produced each generated content name. */
final class ConversationLedger {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	record Entry(String conversationId, Path jobRoot) {
	}

	private ConversationLedger() {
	}

	private static Path file(Path worldRoot) {
		return worldRoot.resolve(".conversations.json");
	}

	static synchronized void record(Path worldRoot, String name, String conversationId, Path jobRoot) {
		try {
			JsonObject root = read(worldRoot);
			JsonObject entry = new JsonObject();
			entry.addProperty("conversation", conversationId);
			entry.addProperty("jobRoot", jobRoot.toAbsolutePath().normalize().toString());
			root.add(name, entry);
			Path target = file(worldRoot);
			Files.createDirectories(target.getParent());
			Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
			Files.writeString(temporary, GSON.toJson(root), StandardCharsets.UTF_8);
			Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException | RuntimeException ignored) {
			// Without an entry a repair starts a new conversation; nothing else depends on the ledger.
		}
	}

	static synchronized Entry find(Path worldRoot, String name) {
		try {
			JsonObject root = read(worldRoot);
			if (!(root.get(name) instanceof JsonObject entry)) return null;
			return new Entry(entry.get("conversation").getAsString(), Path.of(entry.get("jobRoot").getAsString()));
		} catch (IOException | RuntimeException unreadable) {
			return null;
		}
	}

	private static JsonObject read(Path worldRoot) throws IOException {
		Path source = file(worldRoot);
		if (!Files.isRegularFile(source)) return new JsonObject();
		return JsonParser.parseString(Files.readString(source, StandardCharsets.UTF_8)).getAsJsonObject();
	}
}
