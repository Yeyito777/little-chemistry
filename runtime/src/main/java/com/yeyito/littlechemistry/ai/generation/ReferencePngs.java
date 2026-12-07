package com.yeyito.littlechemistry.ai.generation;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Writes texture references as PNG files the model's Read tool shows as images: the exact texture, plus a
 * nearest-neighbour enlargement when it is small, because a 16x16 image is too small to study at a glance.
 */
final class ReferencePngs {
	static final int VIEW_SIZE = 256;

	private ReferencePngs() {
	}

	/**
	 * Writes {@code <base>.png} and, for textures under 256 pixels, {@code <base>@<k>x.png}; returns the workspace-
	 * relative path to view (the enlargement when there is one).
	 */
	static String write(Path workspaceRoot, String base, int width, int height, int[] argb) throws IOException {
		Path exact = workspaceRoot.resolve(base + ".png");
		BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, width, height, argb, 0, width);
		write(exact, image);
		int factor = Math.max(1, VIEW_SIZE / Math.max(width, height));
		if (factor == 1) return base + ".png";
		BufferedImage enlarged = new BufferedImage(width * factor, height * factor, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < height * factor; y++) for (int x = 0; x < width * factor; x++) {
			enlarged.setRGB(x, y, argb[(y / factor) * width + x / factor]);
		}
		String view = base + "@" + factor + "x.png";
		write(workspaceRoot.resolve(view), enlarged);
		return view;
	}

	static int[] argb(BufferedImage image) {
		return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
	}

	private static void write(Path path, BufferedImage image) throws IOException {
		Files.createDirectories(path.getParent());
		Path temporary = path.resolveSibling(path.getFileName() + ".tmp");
		try (OutputStream output = Files.newOutputStream(temporary)) {
			if (!ImageIO.write(image, "PNG", output)) throw new IOException("The Java runtime has no PNG writer");
		}
		Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
	}
}
