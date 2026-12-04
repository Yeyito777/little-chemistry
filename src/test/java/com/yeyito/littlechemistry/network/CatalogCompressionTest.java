package com.yeyito.littlechemistry.network;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CatalogCompressionTest {
	private static final int PLAIN_PAYLOAD_LIMIT = 8 * 1024 * 1024;
	private static final int INFLATED_LIMIT = 64 * 1024 * 1024;

	@Test
	void roundTripsACatalogLargerThanThePlainPayloadLimit() throws IOException {
		StringBuilder json = new StringBuilder("[");
		for (int index = 0; json.length() < 12 * 1024 * 1024; index++) {
			json.append("{\"id\":\"item_").append(index).append("\",\"source\":\"public final class C { int x = ")
					.append(index * 31).append("; }\"},");
		}
		byte[] bytes = json.append("{}]").toString().getBytes(StandardCharsets.UTF_8);

		byte[] deflated = CatalogCompression.deflate(bytes);

		assertTrue(bytes.length > PLAIN_PAYLOAD_LIMIT);
		assertTrue(deflated.length < PLAIN_PAYLOAD_LIMIT);
		assertArrayEquals(bytes, CatalogCompression.inflate(deflated, INFLATED_LIMIT));
	}

	@Test
	void rejectsTruncatedCorruptAndOversizedSnapshots() {
		byte[] bytes = "{\"definitions\":[1,2,3,4,5,6,7,8,9]}".repeat(200).getBytes(StandardCharsets.UTF_8);
		byte[] deflated = CatalogCompression.deflate(bytes);

		assertThrows(IOException.class, () -> CatalogCompression.inflate(Arrays.copyOf(deflated, deflated.length / 2),
				INFLATED_LIMIT));
		assertThrows(IOException.class, () -> CatalogCompression.inflate(new byte[] {1, 2, 3, 4, 5}, INFLATED_LIMIT));
		assertThrows(IOException.class, () -> CatalogCompression.inflate(deflated, bytes.length - 1));
	}
}
