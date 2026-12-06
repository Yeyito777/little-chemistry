package com.yeyito.littlechemistry.content;

import com.google.gson.JsonObject;
import com.mojang.math.OctahedralGroup;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class DynamicBlockRulesTest {
	private static final String HASH = "b".repeat(64);
	private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

	@BeforeAll
	static void bootstrapMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void orientationMatrixDirectionsAndShapesAgree() {
		for (DynamicBlockRotation rotation : DynamicBlockRotation.values()) {
			for (AttachFace face : AttachFace.values()) {
				for (Direction facing : HORIZONTAL) {
					OctahedralGroup group = DynamicBlockOrientation.of(rotation, face, facing);
					for (Direction side : Direction.values()) {
						// The renderer's matrix, the direction mapping, and VoxelShape rotation are one rotation.
						Vector3f normal = new Vector3f(side.getStepX(), side.getStepY(), side.getStepZ());
						group.transformation().transform(normal);
						Direction mapped = DynamicBlockOrientation.toWorld(group, side);
						assertEquals(mapped.getStepX(), Math.round(normal.x), group + " " + side);
						assertEquals(mapped.getStepY(), Math.round(normal.y), group + " " + side);
						assertEquals(mapped.getStepZ(), Math.round(normal.z), group + " " + side);
						assertEquals(side, DynamicBlockOrientation.toModel(group, mapped));
						VoxelShape slab = slabOn(side);
						AABB rotated = Shapes.rotate(slab, group).bounds();
						assertEquals(slabOn(mapped).bounds(), rotated, group + " moves the " + side + " slab");
					}
				}
			}
		}
	}

	@Test
	void horizontalFacingMatchesTheLegacyYaw() {
		for (Direction facing : HORIZONTAL) {
			OctahedralGroup yaw = DynamicBlockOrientation.yaw(facing);
			for (Direction side : Direction.values()) {
				assertEquals(DynamicCarrierBlock.orientFromNorth(side, facing), yaw.rotate(side));
			}
			// The renderer used to turn by Y (180 - yRot) degrees; the orientation matrix is the same turn.
			org.joml.Matrix3f legacy = new org.joml.Matrix3f().rotateY((float) Math.toRadians(180.0F - facing.toYRot()));
			Vector3f north = legacy.transform(new Vector3f(0, 0, -1));
			assertEquals(facing.getStepX(), Math.round(north.x));
			assertEquals(facing.getStepZ(), Math.round(north.z));
		}
	}

	@Test
	void attachedModelsTurnTheirBottomOntoTheSupport() {
		var floor = DynamicBlockOrientation.of(DynamicBlockRotation.ATTACHED, AttachFace.FLOOR, Direction.EAST);
		assertEquals(Direction.DOWN, floor.rotate(Direction.DOWN));
		assertEquals(Direction.EAST, floor.rotate(Direction.NORTH));
		var ceiling = DynamicBlockOrientation.of(DynamicBlockRotation.ATTACHED, AttachFace.CEILING, Direction.SOUTH);
		assertEquals(Direction.UP, ceiling.rotate(Direction.DOWN));
		assertEquals(Direction.SOUTH, ceiling.rotate(Direction.NORTH));
		for (Direction facing : HORIZONTAL) {
			var wall = DynamicBlockOrientation.of(DynamicBlockRotation.ATTACHED, AttachFace.WALL, facing);
			assertEquals(facing.getOpposite(), wall.rotate(Direction.DOWN), "bottom against the wall");
			assertEquals(Direction.UP, wall.rotate(Direction.NORTH), "front points up");
			assertEquals(DynamicBlockPlacement.supportSide(DynamicBlockAttach.WALL, facing), wall.rotate(Direction.DOWN));
		}
		var log = DynamicBlockOrientation.of(DynamicBlockRotation.AXIS, AttachFace.WALL, Direction.EAST);
		assertEquals(Direction.Axis.X, log.rotate(Direction.UP).getAxis());
		assertEquals(OctahedralGroup.IDENTITY, DynamicBlockOrientation.of(DynamicBlockRotation.NONE, AttachFace.WALL,
				Direction.EAST));
		assertEquals(DynamicBlockOrientation.yaw(Direction.WEST),
				DynamicBlockOrientation.of(DynamicBlockRotation.FACING, AttachFace.CEILING, Direction.WEST));
	}

	@Test
	void elementsMayReachOneBlockPastTheirCellLikeVanilla() {
		var faces = faces("stone");
		var statue = new DynamicBlockModelElement(-16, 0, 4, 32, 32, 12, true, faces);
		assertTrue(statue.overhangs());
		assertFalse(new DynamicBlockModelElement(0, 0, 0, 16, 16, 16, true, faces).overhangs());
		assertThrows(IllegalArgumentException.class, () -> new DynamicBlockModelElement(0, 0, 0, 33, 1, 1, true, faces));
		assertThrows(IllegalArgumentException.class, () -> new DynamicBlockModelElement(-17, 0, 0, 1, 1, 1, true, faces));
		var turned = new DynamicBlockModelElement(0, 0, 0, 16, 16, 16, true, faces)
				.rotated(DynamicBlockElementRotation.axis('y', 45));
		assertTrue(turned.overhangs(), "a full cube turned 45 degrees pokes out of its cell");

		VoxelShape collision = DynamicCarrierBlock.customShape(List.of(statue), true, Direction.EAST);
		AABB bounds = collision.bounds();
		assertEquals(2.0, bounds.maxY, 1.0E-6);
		assertEquals(-1.0, bounds.minZ, 1.0E-6, "turned east, the west-east statue spans north-south");
		assertEquals(2.0, bounds.maxZ, 1.0E-6);
	}

	@Test
	void defaultUvCropsStayInsideTheTexture() {
		assertEquals(new DynamicBlockUv(2, 3, 10, 12), DynamicBlockUv.auto(2, 3, 10, 12));
		assertEquals(new DynamicBlockUv(4, 0, 12, 16), DynamicBlockUv.auto(20, -16, 28, 0), "shifted back by a cell");
		assertEquals(new DynamicBlockUv(4, 0, 16, 16), DynamicBlockUv.auto(-4, 0, 8, 16), "straddling the edge");
		assertEquals(new DynamicBlockUv(0, 0, 16, 16), DynamicBlockUv.auto(-16, -16, 32, 16), "longer faces stretch");
		DynamicBlockUv south = DynamicElementPlates.autoUv(Direction.SOUTH, -16, 0, 0, 32, 32, 16);
		assertEquals(new DynamicBlockUv(0, 0, 16, 16), south);
	}

	@Test
	void modelBoundsCoverEveryOverhangingElement() {
		var model = new DynamicBlockModel(List.of(texture("stone")), "stone", faces("stone"),
				List.of(new DynamicBlockModelElement(4, 0, 4, 12, 30, 12, true, faces("stone")),
						new DynamicBlockModelElement(-8, 20, 6, 24, 24, 10, false, faces("stone"))));
		var properties = new DynamicBlockProperties(DynamicMaterial.STONE, 2, DynamicTool.PICKAXE, false,
				DynamicBlockShape.CUSTOM, true, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT);
		var definition = definition(properties, model);
		assertTrue(DynamicBlockModelBounds.overhangs(definition));
		AABB bounds = DynamicBlockModelBounds.bounds(definition);
		assertEquals(-0.5, bounds.minX, 1.0E-6);
		assertEquals(1.5, bounds.maxX, 1.0E-6);
		assertEquals(30.0 / 16.0, bounds.maxY, 1.0E-6);
		// Only the cell part hides anything: the statue's arm through the cell does not make the block opaque.
		assertFalse(DynamicBlockStateSync.opaque(definition, Direction.NORTH));
	}

	@Test
	void rulesRoundTripThroughTheCatalogAndDefaultToNothing() {
		var placement = DynamicBlockPlacement.on(DynamicBlockAttach.FLOOR, DynamicBlockAttach.CEILING)
				.withSupports("center", "self", "minecraft:dirt", "minecraft:iron_chain")
				.withRotation(DynamicBlockRotation.FACING).withReplaceable(true);
		var block = DynamicBlockProperties.DEFAULT.withFlammability(30, 60).withPlacement(placement);
		JsonObject encoded = new JsonObject();
		DynamicBlockRules.encodeInto(encoded, block.rules());
		DynamicBlockRules decoded = DynamicBlockRules.decode(encoded);
		assertEquals(block.rules(), decoded);
		assertTrue(decoded.lavaIgnites(), "flammable blocks catch from lava by default, like wood");
		assertSame(DynamicBlockRules.DEFAULT, DynamicBlockRules.decode(new JsonObject()));
		JsonObject empty = new JsonObject();
		DynamicBlockRules.encodeInto(empty, DynamicBlockRules.DEFAULT);
		assertEquals(0, empty.size(), "blocks without rules keep their old catalog JSON");
		assertFalse(DynamicBlockProperties.DEFAULT.flammable());

		var tiered = new DynamicBlockProperties(DynamicMaterial.STONE, 3, DynamicTool.PICKAXE, true,
				DynamicBlockShape.FULL_CUBE, false, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT)
				.withMiningTier(DynamicBreakingPower.IRON);
		JsonObject tierJson = new JsonObject();
		DynamicBlockRules.encodeInto(tierJson, tiered.rules());
		assertEquals("iron", tierJson.get("miningTier").getAsString());
		assertEquals(DynamicBreakingPower.IRON, DynamicBlockRules.decode(tierJson).miningTier());
	}

	@Test
	void invalidRulesAreReportedTogether() {
		var outcome = ValidationProblems.collect(() -> new DynamicBlockProperties(DynamicMaterial.WOOD, 2,
				DynamicTool.NONE, false, DynamicBlockShape.CUSTOM, false, Rarity.COMMON, 0, 0, 0, false, List.of(),
				DynamicBlockDrops.DEFAULT, null, -1, false,
				new DynamicBlockRules(0, 40, false,
						DynamicBlockPlacement.on(DynamicBlockAttach.WALL).withSupports("minecraft:not_a_block"),
						DynamicBreakingPower.IRON)));
		assertEquals(3, outcome.problems().size(), outcome.problems().toString());
		assertTrue(outcome.problems().stream().anyMatch(problem -> problem.contains("igniteOdds")));
		assertTrue(outcome.problems().stream().anyMatch(problem -> problem.contains("not_a_block")));
		assertTrue(outcome.problems().stream().anyMatch(problem -> problem.contains("miningTier")));
	}

	@Test
	void assembliesNoLongerNeedDirectionalButCannotTilt() {
		var element = new DynamicBlockModelElement(0, 0, 0, 16, 16, 16, true, faces("stone"));
		var assembly = new DynamicBlockAssembly(List.of(new DynamicBlockAssemblyVariant("base", List.of(
				new DynamicBlockAssemblyCell(0, 0, 0, List.of(element)), new DynamicBlockAssemblyCell(0, 1, 0, List.of(element))))));
		var plain = new DynamicBlockProperties(DynamicMaterial.STONE, 2, DynamicTool.NONE, false,
				DynamicBlockShape.CUSTOM, false, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT,
				assembly);
		assertEquals(DynamicBlockRotation.FACING, plain.rotation(), "assemblies lay out by the facing state");
		assertFalse(plain.facesPlayer(), "a non-directional assembly is placed facing north");
		var tilted = ValidationProblems.collect(() -> plain.withPlacement(
				DynamicBlockPlacement.on(DynamicBlockAttach.WALL).withRotation(DynamicBlockRotation.ATTACHED)));
		assertEquals(1, tilted.problems().size());
	}

	@Test
	void miningTiersFollowVanillaToolMaterials() {
		assertEquals(DynamicBreakingPower.WOOD, DynamicBlockMining.toolTier(tool(Items.WOODEN_HOE,
				net.minecraft.tags.BlockTags.INCORRECT_FOR_WOODEN_TOOL)));
		assertEquals(DynamicBreakingPower.IRON, DynamicBlockMining.toolTier(tool(Items.IRON_HOE,
				net.minecraft.tags.BlockTags.INCORRECT_FOR_IRON_TOOL)));
		// GOLDEN_SHOVEL: crafting.ItemIdentityTest binds GOLDEN_HOE without a tool component (binding is global).
		assertEquals(DynamicBreakingPower.NETHERITE, DynamicBlockMining.toolTier(tool(Items.GOLDEN_SHOVEL, null)));
		assertEquals(DynamicBreakingPower.NONE, DynamicBlockMining.toolTier(ItemStack.EMPTY));
		assertFalse(DynamicBlockMining.tierAllows(DynamicBreakingPower.IRON, DynamicBreakingPower.STONE));
		assertFalse(DynamicBlockMining.tierAllows(DynamicBreakingPower.IRON, DynamicBreakingPower.GOLD));
		assertTrue(DynamicBlockMining.tierAllows(DynamicBreakingPower.IRON, DynamicBreakingPower.IRON));
		assertTrue(DynamicBlockMining.tierAllows(DynamicBreakingPower.IRON, DynamicBreakingPower.DIAMOND));
		assertTrue(DynamicBlockMining.tierAllows(DynamicBreakingPower.STONE, DynamicBreakingPower.COPPER));
		assertTrue(DynamicBlockMining.tierAllows(DynamicBreakingPower.WOOD, DynamicBreakingPower.GOLD));
	}

	/** A stack whose tool rules deny drops for {@code incorrect} like a vanilla tool of that material. */
	private static ItemStack tool(net.minecraft.world.item.Item item,
			net.minecraft.tags.TagKey<net.minecraft.world.level.block.Block> incorrect) {
		var holder = item.builtInRegistryHolder();
		if (!holder.areComponentsBound()) {
			var rules = incorrect == null ? List.<net.minecraft.world.item.component.Tool.Rule>of()
					: List.of(net.minecraft.world.item.component.Tool.Rule.deniesDrops(
							net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOrThrow(incorrect)));
			holder.bindComponents(net.minecraft.core.component.DataComponentMap.builder()
					.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1)
					.set(net.minecraft.core.component.DataComponents.TOOL,
							new net.minecraft.world.item.component.Tool(rules, 1.0F, 1, true)).build());
		}
		return new ItemStack(item);
	}

	@Test
	void supportsAttachToTheRightSide() {
		assertEquals(Direction.DOWN, DynamicBlockPlacement.supportSide(DynamicBlockAttach.FLOOR, Direction.EAST));
		assertEquals(Direction.UP, DynamicBlockPlacement.supportSide(DynamicBlockAttach.CEILING, Direction.EAST));
		assertEquals(Direction.WEST, DynamicBlockPlacement.supportSide(DynamicBlockAttach.WALL, Direction.EAST));
		assertEquals(DynamicBlockAttach.CEILING, DynamicBlockAttach.toward(Direction.UP));
		assertEquals(DynamicBlockAttach.WALL, DynamicBlockAttach.toward(Direction.NORTH));
	}

	private static VoxelShape slabOn(Direction side) {
		double[] min = {0.25, 0.25, 0.25};
		double[] max = {0.75, 0.75, 0.75};
		int axis = side.getAxis().ordinal();
		if (side.getAxisDirection() == Direction.AxisDirection.POSITIVE) max[axis] = 1.0; else min[axis] = 0.0;
		return Shapes.box(min[0], min[1], min[2], max[0], max[1], max[2]);
	}

	private static DynamicBlockTexture texture(String id) {
		return new DynamicBlockTexture(id, HASH, new DynamicTextureSpec(List.of("808080FF"), List.of("0")));
	}

	private static Map<Direction, DynamicBlockModelFace> faces(String texture) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(texture, null));
		return faces;
	}

	static DynamicContentDefinition definition(DynamicBlockProperties properties, DynamicBlockModel model) {
		return new DynamicContentDefinition(DynamicContentType.BLOCK, "statue", "Statue", "", DynamicRarity.COMMON, 0,
				HASH, model.texture("stone").texture(), null, null, properties, null, null,
				"public final class GeneratedBehaviorImpl {}", model, List.of(), null,
				null, null, DynamicItemVisuals.NONE, null, null, null);
	}
}
