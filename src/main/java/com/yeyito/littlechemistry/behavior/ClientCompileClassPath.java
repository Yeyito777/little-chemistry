package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;

/**
 * A dedicated server has no client classes, yet one generated behavior source may contain both halves of a live
 * feature. This supplies Mojang's matching client JAR as a compile-only class path entry; it is never loaded.
 */
public final class ClientCompileClassPath {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/compiler");
	private static final String MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
	private static volatile Path resolved;
	private static volatile boolean failed;

	private ClientCompileClassPath() {
	}

	static boolean needed() {
		try {
			return FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER;
		} catch (RuntimeException | LinkageError notInGame) {
			return false;
		}
	}

	/** The client JAR on a dedicated server (downloaded once per version), or null when unneeded/unavailable. */
	public static synchronized Path get() {
		if (!needed() || failed) return null;
		if (resolved != null) return resolved;
		String version = FabricLoader.getInstance().getModContainer("minecraft")
				.map(container -> container.getMetadata().getVersion().getFriendlyString()).orElse(null);
		if (version == null) return null;
		Path jar = RuntimeStorage.gameCacheDir()
				.resolve("client-classes").resolve(version + ".jar");
		try {
			if (!Files.isRegularFile(jar)) download(version, jar);
			resolved = jar;
			return jar;
		} catch (IOException | InterruptedException | RuntimeException error) {
			if (error instanceof InterruptedException) Thread.currentThread().interrupt();
			failed = true;
			LOGGER.warn("Could not fetch the {} client JAR; live features that reference client classes will not "
					+ "compile on this dedicated server: {}", version, error.getMessage());
			return null;
		}
	}

	/** Fetches in the background at server start so the first compile does not wait for the download. */
	public static void warmUp() {
		if (!needed()) return;
		Thread thread = new Thread(ClientCompileClassPath::get, "Little Chemistry client class fetch");
		thread.setDaemon(true);
		thread.start();
	}

	private static void download(String version, Path destination) throws IOException, InterruptedException {
		HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20))
				.followRedirects(HttpClient.Redirect.NORMAL).build();
		JsonObject manifest = JsonParser.parseString(get(http, MANIFEST)).getAsJsonObject();
		String versionUrl = null;
		for (var element : manifest.getAsJsonArray("versions")) {
			JsonObject entry = element.getAsJsonObject();
			if (version.equals(entry.get("id").getAsString())) versionUrl = entry.get("url").getAsString();
		}
		if (versionUrl == null) throw new IOException("Mojang's manifest has no version " + version);
		JsonObject client = JsonParser.parseString(get(http, versionUrl)).getAsJsonObject()
				.getAsJsonObject("downloads").getAsJsonObject("client");
		String url = client.get("url").getAsString();
		String sha1 = client.get("sha1").getAsString();
		Files.createDirectories(destination.getParent());
		Path temporary = destination.resolveSibling(destination.getFileName() + ".part");
		HttpResponse<InputStream> response = http.send(HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofMinutes(5)).build(), HttpResponse.BodyHandlers.ofInputStream());
		if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode() + " for " + url);
		try (InputStream body = response.body()) {
			Files.copy(body, temporary, StandardCopyOption.REPLACE_EXISTING);
		}
		String actual = sha1(temporary);
		if (!actual.equalsIgnoreCase(sha1)) {
			Files.deleteIfExists(temporary);
			throw new IOException("Client JAR checksum mismatch");
		}
		Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		LOGGER.info("Fetched the {} client JAR for compiling live features on this dedicated server", version);
	}

	private static String get(HttpClient http, String url) throws IOException, InterruptedException {
		HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(60)).build(), HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode() + " for " + url);
		return response.body();
	}

	private static String sha1(Path file) throws IOException {
		try (InputStream input = Files.newInputStream(file)) {
			MessageDigest digest = MessageDigest.getInstance("SHA-1");
			byte[] buffer = new byte[1 << 16];
			int read;
			while ((read = input.read(buffer)) >= 0) digest.update(buffer, 0, read);
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException impossible) {
			throw new IllegalStateException(impossible);
		}
	}
}
