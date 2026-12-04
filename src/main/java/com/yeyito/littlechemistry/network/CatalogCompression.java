package com.yeyito.littlechemistry.network;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/** Deflate/inflate for the catalog snapshot and deltas. */
public final class CatalogCompression {
	private CatalogCompression() {
	}

	public static byte[] deflate(byte[] data) {
		Deflater deflater = new Deflater(Deflater.BEST_SPEED);
		try {
			deflater.setInput(data);
			deflater.finish();
			ByteArrayOutputStream output = new ByteArrayOutputStream(data.length / 3 + 64);
			byte[] buffer = new byte[64 * 1024];
			while (!deflater.finished()) output.write(buffer, 0, deflater.deflate(buffer));
			return output.toByteArray();
		} finally {
			deflater.end();
		}
	}

	public static byte[] inflate(byte[] deflated, int maxBytes) throws IOException {
		Inflater inflater = new Inflater();
		try {
			inflater.setInput(deflated);
			ByteArrayOutputStream output = new ByteArrayOutputStream((int) Math.min(Integer.MAX_VALUE - 8L, deflated.length * 4L));
			byte[] buffer = new byte[64 * 1024];
			while (!inflater.finished()) {
				int count = inflater.inflate(buffer);
				if (count == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
					throw new IOException("Truncated Little Chemistry catalog snapshot");
				}
				output.write(buffer, 0, count);
				if (output.size() > maxBytes) throw new IOException("Little Chemistry catalog snapshot is too large");
			}
			return output.toByteArray();
		} catch (DataFormatException invalid) {
			throw new IOException("Corrupt Little Chemistry catalog snapshot", invalid);
		} finally {
			inflater.end();
		}
	}
}
