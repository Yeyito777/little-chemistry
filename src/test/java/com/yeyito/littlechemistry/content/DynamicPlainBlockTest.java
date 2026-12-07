package com.yeyito.littlechemistry.content;

import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

final class DynamicPlainBlockTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static DynamicPlainBlock lamp() {
		return DynamicPlainBlock.of(
				DynamicPlainState.of("on").light(15).emissive(true).flicker(DynamicPlainFlicker.of(DynamicPlainFlicker.Pattern.FLICKER)
						.withGroups(3).withRegion(8).towards("off").withMinBrightness(0.1F)),
				DynamicPlainState.of("off").light(0),
				DynamicPlainState.of("broken").light(0).noCollision().hardness(0.3F).sound(DynamicMaterial.GLASS)
						.elements(List.of(new DynamicBlockModelElement(0, 0, 0, 16, 2, 16, true, face("panel")))))
				.withSlot(7);
	}

	@Test
	void specSurvivesTheCatalogJson() {
		DynamicPlainBlock plain = lamp();
		DynamicBlockRules rules = DynamicBlockRules.DEFAULT.withPlain(plain);
		JsonObject block = new JsonObject();
		DynamicBlockRules.encodeInto(block, rules);
		DynamicBlockRules decoded = DynamicBlockRules.decode(block);
		assertEquals(plain, decoded.plain());
		assertEquals(7, decoded.plain().slot());
		assertEquals(List.of("on", "off", "broken"), decoded.plain().names());
		assertNull(DynamicBlockRules.decode(new JsonObject()).plain(), "old catalogs have no plain form");
		assertSame(DynamicBlockRules.DEFAULT, DynamicBlockRules.decode(new JsonObject()));
	}

	@Test
	void statesInheritTheBlockUntilSet() {
		DynamicBlockProperties block = new DynamicBlockProperties(DynamicMaterial.STONE, 2.0F, DynamicTool.PICKAXE, false,
				DynamicBlockShape.FULL_CUBE, false, Rarity.COMMON, 0, 0, 9, true, List.of(), DynamicBlockDrops.DEFAULT);
		DynamicPlainState plain = DynamicPlainState.of("default");
		assertEquals(9, plain.lightFor(block));
		assertTrue(plain.emissiveFor(block));
		assertEquals(2.0F, plain.hardnessFor(block));
		assertEquals(DynamicMaterial.STONE, plain.materialFor(block));
		DynamicPlainState off = plain.light(0).emissive(false).unbreakable();
		assertEquals(0, off.lightFor(block));
		assertFalse(off.emissiveFor(block));
		assertEquals(-1.0F, off.hardnessFor(block));
	}

	@Test
	void badSpecsSayWhatToFix() {
		assertThrows(IllegalArgumentException.class, () -> DynamicPlainBlock.of("a", "a"));
		assertThrows(IllegalArgumentException.class, () -> DynamicPlainBlock.of("a", "b", "c", "d", "e", "f", "g", "h", "i"));
		assertThrows(IllegalArgumentException.class, () -> DynamicPlainState.of("On"));
		assertThrows(IllegalArgumentException.class, () -> DynamicPlainState.of("on").light(16));
		var towardsMissing = assertThrows(IllegalArgumentException.class, () -> DynamicPlainBlock.of(
				DynamicPlainState.of("on").flicker(DynamicPlainFlicker.of(DynamicPlainFlicker.Pattern.BUZZ).towards("dark"))));
		assertTrue(towardsMissing.getMessage().contains("dark"));
		assertThrows(IllegalArgumentException.class, () -> DynamicPlainFlicker.of(DynamicPlainFlicker.Pattern.PULSE).withGroups(9));
	}

	@Test
	void flickerIsDeterministicAndInRange() {
		for (DynamicPlainFlicker.Pattern pattern : DynamicPlainFlicker.Pattern.values()) {
			DynamicPlainFlicker flicker = DynamicPlainFlicker.of(pattern).withMinBrightness(0.2F);
			float low = 1;
			float high = 0;
			for (int tick = 0; tick < 4000; tick++) {
				float value = flicker.intensity(tick, 1);
				assertEquals(value, flicker.intensity(tick, 1), pattern + " is a pure function of time");
				assertTrue(value >= 0.2F - 1e-6 && value <= 1.0F + 1e-6, pattern + " stays in range: " + value);
				low = Math.min(low, value);
				high = Math.max(high, value);
			}
			assertTrue(high - low > 0.05F, pattern + " actually changes");
		}
		DynamicPlainFlicker fluorescent = DynamicPlainFlicker.of(DynamicPlainFlicker.Pattern.FLICKER);
		int on = 0;
		for (int tick = 0; tick < 20_000; tick++) if (fluorescent.intensity(tick, 0) > 0.99F) on++;
		assertTrue(on > 18_000, "a flickering tube is mostly on: " + on);
		DynamicPlainFlicker dying = DynamicPlainFlicker.of(DynamicPlainFlicker.Pattern.DYING);
		int dark = 0;
		for (int tick = 0; tick < 20_000; tick++) if (dying.intensity(tick, 0) < 0.1F) dark++;
		assertTrue(dark > 10_000, "a dying tube is mostly dark: " + dark);
	}

	@Test
	void phaseGroupsFollowRegions() {
		DynamicPlainFlicker sync = DynamicPlainFlicker.of(DynamicPlainFlicker.Pattern.FLICKER).withGroups(1);
		assertEquals(0, sync.group(5, 6, 7));
		DynamicPlainFlicker rooms = DynamicPlainFlicker.of(DynamicPlainFlicker.Pattern.FLICKER).withGroups(8).withRegion(16);
		assertEquals(rooms.group(0, 64, 0), rooms.group(15, 79, 15), "one region, one phase");
		boolean[] seen = new boolean[8];
		for (int x = 0; x < 64; x++) for (int z = 0; z < 64; z++) seen[rooms.group(x * 16, 64, z * 16)] = true;
		for (boolean group : seen) assertTrue(group, "regions spread over every group");
	}

	private static EnumMap<Direction, DynamicBlockModelFace> face(String texture) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(texture, null));
		return faces;
	}

	static DynamicContentDefinition definition(String name, DynamicBlockProperties properties, DynamicBlockModel model,
			String behavior) {
		return new DynamicContentDefinition(DynamicContentType.BLOCK, name, name, "", DynamicRarity.COMMON, 0L,
				model.particleTextureAsset().hash(), model.particleTextureAsset().texture(), null, null, properties, null,
				null, behavior == null ? DynamicBehaviorSource.completeLegacySource(null) : behavior, model, List.of(), null);
	}

	static DynamicBlockModel cube(String id) {
		DynamicTextureSpec texture = new DynamicTextureSpec(List.of("405060FF"),
				Stream.generate(() -> "0".repeat(16)).limit(16).toList());
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(id, null));
		return new DynamicBlockModel(List.of(new DynamicBlockTexture(id, "c".repeat(64), texture)), id, faces, List.of());
	}

	@Test
	void plainBlocksRejectBlockEntityFeatures() {
		DynamicBlockProperties properties = new DynamicBlockProperties(DynamicMaterial.STONE, 1.5F, DynamicTool.NONE,
				false, DynamicBlockShape.FULL_CUBE, false, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT)
				.withPlain(DynamicPlainBlock.of("on", "off").withSlot(0));
		assertNotNull(definition("wall", properties, cube("w"), null).block().plain());
		var fence = assertThrows(IllegalArgumentException.class, () -> definition("wall",
				new DynamicBlockProperties(DynamicMaterial.STONE, 1.5F, DynamicTool.NONE, false, DynamicBlockShape.FENCE,
						false, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT)
						.withPlain(DynamicPlainBlock.single().withSlot(0)), cube("w"), null));
		assertTrue(fence.getMessage().contains("fence"), fence.getMessage());
		String ticking = "package x; public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.BlockTickBehavior {"
				+ " public void blockTick(net.minecraft.server.level.ServerLevel l, net.minecraft.core.BlockPos p,"
				+ " net.minecraft.world.level.block.state.BlockState s, DynamicContentDefinition d) {} }";
		var tick = assertThrows(IllegalArgumentException.class, () -> definition("wall", properties, cube("w"), ticking));
		assertTrue(tick.getMessage().contains("PlainBlocks.set"), tick.getMessage());
	}
}
