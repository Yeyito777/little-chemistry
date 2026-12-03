package com.yeyito.littlechemistry.space;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The world's biome map as the planet seen from space: an equirectangular grid of palette indices (longitude along
 * world X, latitude along world Z, centred on spawn) plus one RGB colour per palette entry. Serialized compactly so the
 * server can cache it in the world folder and send it to clients once.
 */
public record PlanetMapData(int width, int height, int[] palette, byte[] indices) {
	public static final int FORMAT = 1;
	public static final int MAX_ENCODED_BYTES = 1 << 20;
	private static final int MAX_SIDE = 2048;

	public PlanetMapData {
		if (width <= 0 || height <= 0 || width > MAX_SIDE || height > MAX_SIDE || indices.length != width * height
				|| palette.length == 0 || palette.length > 256) {
			throw new IllegalArgumentException("Invalid planet map " + width + "x" + height);
		}
		for (byte index : indices) {
			if ((index & 0xFF) >= palette.length) throw new IllegalArgumentException("Planet map index out of palette");
		}
	}

	public int colorAt(int x, int y) {
		return palette[indices[y * width + x] & 0xFF];
	}

	public byte[] encode() {
		try {
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			DataOutputStream out = new DataOutputStream(bytes);
			out.writeInt(FORMAT);
			out.writeInt(width);
			out.writeInt(height);
			out.writeInt(palette.length);
			for (int color : palette) out.writeInt(color);
			Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
			deflater.setInput(indices);
			deflater.finish();
			byte[] buffer = new byte[8192];
			ByteArrayOutputStream compressed = new ByteArrayOutputStream();
			while (!deflater.finished()) compressed.write(buffer, 0, deflater.deflate(buffer));
			deflater.end();
			out.writeInt(compressed.size());
			compressed.writeTo(out);
			out.flush();
			return bytes.toByteArray();
		} catch (IOException impossible) {
			throw new IllegalStateException(impossible);
		}
	}

	public static PlanetMapData decode(byte[] encoded) throws IOException {
		if (encoded.length > MAX_ENCODED_BYTES) throw new IOException("Planet map is too large");
		DataInputStream in = new DataInputStream(new ByteArrayInputStream(encoded));
		if (in.readInt() != FORMAT) throw new IOException("Unknown planet map format");
		int width = in.readInt();
		int height = in.readInt();
		int paletteSize = in.readInt();
		if (width <= 0 || height <= 0 || width > MAX_SIDE || height > MAX_SIDE || paletteSize <= 0 || paletteSize > 256) {
			throw new IOException("Invalid planet map header");
		}
		int[] palette = new int[paletteSize];
		for (int i = 0; i < paletteSize; i++) palette[i] = in.readInt();
		int compressedSize = in.readInt();
		if (compressedSize < 0 || compressedSize > encoded.length) throw new IOException("Invalid planet map body");
		byte[] compressed = in.readNBytes(compressedSize);
		Inflater inflater = new Inflater();
		inflater.setInput(compressed);
		byte[] indices = new byte[width * height];
		try {
			int read = 0;
			while (read < indices.length && !inflater.finished()) {
				int n = inflater.inflate(indices, read, indices.length - read);
				if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break;
				read += n;
			}
			if (read != indices.length) throw new IOException("Truncated planet map");
		} catch (DataFormatException corrupt) {
			throw new IOException("Corrupt planet map", corrupt);
		} finally {
			inflater.end();
		}
		try {
			return new PlanetMapData(width, height, palette, indices);
		} catch (IllegalArgumentException invalid) {
			throw new IOException(invalid.getMessage(), invalid);
		}
	}
}
