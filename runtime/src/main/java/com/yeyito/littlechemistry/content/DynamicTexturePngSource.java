package com.yeyito.littlechemistry.content;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.concurrent.Callable;

/**
 * The workspace a generated factory may load authored PNG textures from. Generated source cannot use file I/O, so the
 * verifier binds the verified source snapshot here for exactly the duration of the factory call.
 */
public final class DynamicTexturePngSource {
	private static final ThreadLocal<Path> ROOT = new ThreadLocal<>();
	private static final long MAX_PNG_BYTES = 4L * 1024L * 1024L;

	private DynamicTexturePngSource() {
	}

	public static <T> T with(Path root, Callable<T> action) throws Exception {
		Path previous = ROOT.get();
		ROOT.set(root.toAbsolutePath().normalize());
		try {
			return action.call();
		} finally {
			if (previous == null) ROOT.remove();
			else ROOT.set(previous);
		}
	}

	/** A UTF-8 text file (such as a sound recipe) from the bound workspace, under the same path rules as PNGs. */
	public static String readText(String workspacePath, String extension, long maxChars) throws IOException {
		Path root = ROOT.get();
		if (root == null) {
			throw new IllegalStateException("Workspace files can only be loaded while verify or preview runs the factory");
		}
		if (workspacePath == null || workspacePath.isBlank() || workspacePath.indexOf('\\') >= 0
				|| !workspacePath.toLowerCase(java.util.Locale.ROOT).endsWith(extension)) {
			throw new IllegalArgumentException("Path must be a workspace-relative " + extension + " path such as "
					+ "sounds/<id>/hum" + extension);
		}
		Path path = root.resolve(workspacePath).normalize();
		if (Path.of(workspacePath).isAbsolute() || !path.startsWith(root)) {
			throw new IllegalArgumentException("Path escapes the workspace: " + workspacePath);
		}
		if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
			throw new IllegalArgumentException("File not found: " + workspacePath + " (only this content's own "
					+ "<category>/<id>/, textures/<id>/, and sounds/<id>/ directories are part of the verified source)");
		}
		if (Files.size(path) > maxChars * 4) throw new IllegalArgumentException("File is too large: " + workspacePath);
		String text = Files.readString(path, java.nio.charset.StandardCharsets.UTF_8);
		if (text.length() > maxChars) {
			throw new IllegalArgumentException(workspacePath + " is " + text.length() + " characters; the limit is "
					+ maxChars);
		}
		return text;
	}

	static BufferedImage read(String workspacePath) throws IOException {
		Path root = ROOT.get();
		if (root == null) {
			throw new IllegalStateException("PNG textures can only be loaded while verify or preview runs the factory");
		}
		if (workspacePath == null || workspacePath.isBlank() || workspacePath.indexOf('\\') >= 0
				|| !workspacePath.toLowerCase(java.util.Locale.ROOT).endsWith(".png")) {
			throw new IllegalArgumentException("PNG texture path must be a workspace-relative .png path such as "
					+ "textures/<id>/skin.png");
		}
		Path path = root.resolve(workspacePath).normalize();
		if (Path.of(workspacePath).isAbsolute() || !path.startsWith(root)) {
			throw new IllegalArgumentException("PNG texture path escapes the workspace: " + workspacePath);
		}
		if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
			throw new IllegalArgumentException("PNG texture not found: " + workspacePath + " (only this content's own "
					+ "<category>/<id>/ and textures/<id>/ directories are part of the verified source)");
		}
		if (Files.size(path) > MAX_PNG_BYTES) throw new IllegalArgumentException("PNG texture is too large: " + workspacePath);
		BufferedImage image;
		try (InputStream input = Files.newInputStream(path)) {
			image = ImageIO.read(input);
		}
		if (image == null) throw new IllegalArgumentException("Not a readable PNG image: " + workspacePath);
		return image;
	}
}
