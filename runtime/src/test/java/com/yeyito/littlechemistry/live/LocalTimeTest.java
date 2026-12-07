package com.yeyito.littlechemistry.live;

import com.yeyito.littlechemistry.network.LocalTimePayload;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalTimeTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@AfterEach
	void clear() {
		for (LocalTime.Field field : LocalTime.serverFields()) field.close();
	}

	@Test
	void ticksSpreadTheRateEvenly() {
		assertEquals(0, LocalTime.ticks(0.0, 1234));
		int half = 0, third = 0, triple = 0;
		for (long t = 0; t < 600; t++) {
			int h = LocalTime.ticks(0.5, t);
			assertTrue(h == 0 || h == 1);
			half += h;
			third += LocalTime.ticks(1.0 / 3.0, t);
			triple += LocalTime.ticks(3.0, t);
			assertTrue(LocalTime.ticks(2.5, t) == 2 || LocalTime.ticks(2.5, t) == 3);
		}
		assertEquals(300, half);
		assertTrue(Math.abs(third - 200) <= 1);
		assertEquals(1800, triple);
	}

	@Test
	void ratesAreClampedAndOverlappingAreasMultiply() {
		assertEquals((float) TimeField.MAX_RATE, LocalTime.clampRate(50));
		assertEquals(0f, LocalTime.clampRate(-1));
		assertThrows(IllegalArgumentException.class, () -> LocalTime.clampRate(Double.NaN));

		Object owner = new Object();
		LocalTime.Field slow = field(owner, new AABB(0, 0, 0, 10, 10, 10), 0.5);
		LocalTime.Field fast = field(owner, new AABB(5, 0, 0, 20, 10, 10), 4);
		LocalTime.Field[] fields = {slow, fast};
		assertEquals(0.5, LocalTime.rate(fields, Level.OVERWORLD, null, 2, 2, 2, null, TimeField.Affects.RANDOM_TICKS));
		assertEquals(2.0, LocalTime.rate(fields, Level.OVERWORLD, null, 7, 2, 2, null, TimeField.Affects.RANDOM_TICKS));
		assertEquals(4.0, LocalTime.rate(fields, Level.OVERWORLD, null, 15, 2, 2, null, TimeField.Affects.RANDOM_TICKS));
		assertEquals(1.0, LocalTime.rate(fields, Level.OVERWORLD, null, 30, 2, 2, null, TimeField.Affects.RANDOM_TICKS));
		assertEquals(1.0, LocalTime.rate(fields, Level.NETHER, null, 2, 2, 2, null, TimeField.Affects.RANDOM_TICKS));

		slow.only(TimeField.Affects.ENTITIES);
		assertEquals(1.0, LocalTime.rate(fields, Level.OVERWORLD, null, 2, 2, 2, null, TimeField.Affects.RANDOM_TICKS));
		slow.rate(0).only(TimeField.Affects.BLOCK_ENTITIES);
		assertEquals(0.0, LocalTime.rate(fields, Level.OVERWORLD, null, 7, 2, 2, null, TimeField.Affects.BLOCK_ENTITIES));
		assertThrows(IllegalStateException.class, () -> slow.radius(3));
	}

	@Test
	void featuresCloseTheirFieldsAndTheServerCapsTheCount() {
		Object owner = new Object();
		Object other = new Object();
		LocalTime.Field mine = add(owner, 0.5);
		LocalTime.Field theirs = add(other, 2);
		assertEquals(2, LocalTime.serverFieldCount());
		LocalTime.closeAll(owner);
		assertTrue(mine.isClosed());
		assertEquals(1, LocalTime.serverFieldCount());
		theirs.close();
		theirs.close();
		assertEquals(0, LocalTime.serverFieldCount());
		for (int i = 0; i < LocalTime.MAX_FIELDS; i++) add(owner, 1);
		assertThrows(IllegalStateException.class, () -> add(owner, 1));
	}

	@Test
	void fieldsReachTheClientUnchanged() {
		Object owner = new Object();
		LocalTime.Field field = add(owner, 0.25);
		field.only(TimeField.Affects.ENTITIES, TimeField.Affects.RANDOM_TICKS).includePlayers(true);
		LocalTimePayload sent = LocalTime.snapshot();
		RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		LocalTimePayload.CODEC.encode(buffer, sent);
		LocalTimePayload received = LocalTimePayload.CODEC.decode(buffer);
		assertEquals(sent, received);
		LocalTimePayload.Entry entry = received.entries().getFirst();
		assertEquals(0.25f, entry.rate());
		assertTrue(entry.players());
		LocalTime.accept(received);
		LocalTime.clearClient();

		var withTarget = new LocalTimePayload(List.of(new LocalTimePayload.Entry(9, Level.END.identifier(), 2, 0, 0, 0,
				0, 0, 0, 0, 77, UUID.randomUUID(), 0f, 1, true, List.of(UUID.randomUUID()))));
		buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		LocalTimePayload.CODEC.encode(buffer, withTarget);
		assertEquals(withTarget, LocalTimePayload.CODEC.decode(buffer));
	}

	private static LocalTime.Field field(Object owner, AABB box, double rate) {
		LocalTime.Field field = new LocalTime.Field(owner, Level.OVERWORLD, LocalTime.AREA, rate);
		field.box = box;
		return field;
	}

	private static LocalTime.Field add(Object owner, double rate) {
		LocalTime.Field field = field(owner, new AABB(0, 0, 0, 1, 1, 1), rate);
		LocalTime.add(field);
		return field;
	}
}
