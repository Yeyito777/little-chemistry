package com.yeyito.littlechemistry.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Objects;

/**
 * Native placement rules of a generated block, like vanilla torches, lanterns, vines, plants, logs, and grass:
 * which faces it attaches to, how placement turns it, what it needs to rest on (it breaks and drops when that goes),
 * and whether placing another block replaces it.
 *
 * <p>{@code supports} name what the support block (below a floor block, above a ceiling block, behind a wall block) must
 * be; any one entry is enough, and an empty list needs nothing. Entries: {@code sturdy} (a full face toward the block,
 * like a torch needs), {@code center} (anything that holds a lantern: full faces, fences, walls, chains), {@code any}
 * (any non-air block), {@code self} (the same generated block, so vines or ladders hang from each other), a block id
 * ({@code minecraft:farmland}) or a block tag ({@code #minecraft:dirt}).</p>
 */
public record DynamicBlockPlacement(
		List<DynamicBlockAttach> attach,
		DynamicBlockRotation rotation,
		List<String> supports,
		boolean replaceable
) {
	public static final int MAX_SUPPORTS = 16;

	public DynamicBlockPlacement {
		if (attach == null || attach.isEmpty()) {
			throw new IllegalArgumentException("Block placement needs at least one attach face (floor, wall, ceiling)");
		}
		attach = List.copyOf(new java.util.LinkedHashSet<>(attach));
		if (rotation == null) rotation = DynamicBlockRotation.NONE;
		supports = supports == null ? List.of() : List.copyOf(supports);
		if (supports.size() > MAX_SUPPORTS) {
			ValidationProblems.report("Block placement may list at most " + MAX_SUPPORTS + " supports");
		}
		for (String support : supports) validateSupport(support);
	}

	/** Attaches to the given faces with no rotation, no support needed, and not replaceable. */
	public static DynamicBlockPlacement on(DynamicBlockAttach... faces) {
		return new DynamicBlockPlacement(List.of(faces), DynamicBlockRotation.NONE, List.of(), false);
	}

	public DynamicBlockPlacement withRotation(DynamicBlockRotation value) {
		return new DynamicBlockPlacement(attach, value, supports, replaceable);
	}

	/** What the support must be; see the class documentation for the entries. */
	public DynamicBlockPlacement withSupports(String... value) {
		return new DynamicBlockPlacement(attach, rotation, List.of(value), replaceable);
	}

	/** Placing another block into it replaces it, like grass or snow layers. */
	public DynamicBlockPlacement withReplaceable(boolean value) {
		return new DynamicBlockPlacement(attach, rotation, supports, value);
	}

	public boolean allows(DynamicBlockAttach face) {
		return attach.contains(face);
	}

	public boolean needsSupport() {
		return !supports.isEmpty();
	}

	/** The side of a placed block where its support is. */
	public static Direction supportSide(DynamicBlockAttach face, Direction facing) {
		return switch (face) {
			case FLOOR -> Direction.DOWN;
			case CEILING -> Direction.UP;
			case WALL -> facing.getOpposite();
		};
	}

	/**
	 * Whether a block {@code contentId} attached by {@code face} (wall blocks face out of the wall toward
	 * {@code facing}) at {@code position} has what it needs.
	 */
	public boolean supported(LevelReader level, BlockPos position, DynamicBlockAttach face, Direction facing,
			Identifier contentId) {
		if (supports.isEmpty()) return true;
		Direction side = supportSide(face, facing);
		BlockPos supportPosition = position.relative(side);
		BlockState support = level.getBlockState(supportPosition);
		Direction toward = side.getOpposite();
		for (String rule : supports) {
			switch (rule) {
				case "sturdy" -> {
					if (support.isFaceSturdy(level, supportPosition, toward)) return true;
				}
				case "center" -> {
					if (Block.canSupportCenter(level, supportPosition, toward)) return true;
				}
				case "any" -> {
					if (!support.isAir() && !(support.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock)) {
						return true;
					}
				}
				case "self" -> {
					if (contentId != null && support.is(DynamicContentObjects.BLOCK)
							&& level.getBlockEntity(supportPosition) instanceof DynamicBlockEntity entity
							&& Objects.equals(entity.contentId(), contentId)) {
						return true;
					}
				}
				default -> {
					if (rule.startsWith("#")) {
						if (support.is(TagKey.create(Registries.BLOCK, Identifier.parse(rule.substring(1))))) return true;
					} else {
						Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.parse(rule)).orElse(null);
						if (block != null && support.is(block)) return true;
					}
				}
			}
		}
		return false;
	}

	private static void validateSupport(String support) {
		if (support == null || support.isBlank() || support.length() > 128) {
			ValidationProblems.report("Invalid block placement support: " + support);
			return;
		}
		if (support.equals("sturdy") || support.equals("center") || support.equals("any") || support.equals("self")) return;
		boolean tag = support.startsWith("#");
		Identifier id = Identifier.tryParse(tag ? support.substring(1) : support);
		if (id == null) {
			ValidationProblems.report("Invalid block placement support '" + support
					+ "': use sturdy, center, any, self, a block id, or #a block tag");
		} else if (tag) {
			if (BuiltInRegistries.BLOCK.get(TagKey.create(Registries.BLOCK, id)).isEmpty()) {
				ValidationProblems.report("Unknown or empty block tag in placement supports: " + support);
			}
		} else if (!BuiltInRegistries.BLOCK.containsKey(id)) {
			ValidationProblems.report("Unknown block in placement supports: " + support
					+ " (generated blocks: use self)");
		}
	}
}
