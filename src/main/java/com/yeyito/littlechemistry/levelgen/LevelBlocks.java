package com.yeyito.littlechemistry.levelgen;

import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import com.yeyito.littlechemistry.worldgen.WorldgenBlocks;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Resolves level block references: vanilla states, a generated fluid's liquid, and generated blocks with their variant
 * states ({@code content:lamp[state=broken,facing=east]}) on the plain no-block-entity carriers when they have one, else
 * their natural form, else the block-entity carrier.
 */
final class LevelBlocks {
	private LevelBlocks() {
	}

	/** A content reference split into name ({@code self} or the content id) and its {@code [k=v,...]} properties. */
	record ContentReference(String name, Map<String, String> properties) {
	}

	static @Nullable ContentReference content(String reference) {
		String base = reference;
		String props = "";
		int open = reference.indexOf('[');
		if (open >= 0) {
			if (!reference.endsWith("]")) throw new IllegalArgumentException("Block reference " + reference + " has an unclosed [");
			base = reference.substring(0, open);
			props = reference.substring(open + 1, reference.length() - 1);
		}
		String name;
		if (base.equals("self")) name = "self";
		else if (base.startsWith("content:")) name = base.substring("content:".length());
		else return null;
		Map<String, String> properties = new LinkedHashMap<>();
		for (String pair : props.split(",")) {
			if (pair.isBlank()) continue;
			int equals = pair.indexOf('=');
			if (equals <= 0) throw new IllegalArgumentException("Block reference " + reference + ": properties are key=value");
			properties.put(pair.substring(0, equals).strip(), pair.substring(equals + 1).strip());
		}
		return new ContentReference(name, Map.copyOf(properties));
	}

	/** Resolution against the live catalog ({@code owner} is {@code self}). */
	static LevelPalette.Resolver runtime(@Nullable DynamicContentDefinition owner,
			Function<String, @Nullable DynamicContentDefinition> catalog) {
		return reference -> {
			ContentReference content = content(reference);
			if (content == null) return vanilla(reference);
			DynamicContentDefinition target = content.name().equals("self") ? owner : catalog.apply(content.name());
			if (target == null) {
				throw new IllegalArgumentException(content.name().equals("self") ? "self has no committed content here"
						: "No generated content named " + content.name() + " (block reference " + reference + ")");
			}
			return generated(reference, target, content.properties());
		};
	}

	/**
	 * Resolution while verifying an uncommitted result: {@code self} is a stand-in coloured like the result (it has no
	 * carrier yet), everything else resolves for real.
	 */
	static LevelPalette.Resolver verifying(GeneratedContentSpec self, Function<String, @Nullable DynamicContentDefinition> catalog) {
		LevelPalette.Resolver live = runtime(null, catalog);
		return reference -> {
			ContentReference content = content(reference);
			if (content == null || !content.name().equals("self")) return live.resolve(reference);
			if (self.fluid() != null) {
				return new LevelPalette.Resolved(Blocks.WATER.defaultBlockState(), null, average(self.texture()), 0);
			}
			if (self.block() == null) throw new IllegalArgumentException("self is not a block, so a level cannot place it");
			int light = self.block().lightLevel();
			BlockState stand = light > 0 ? Blocks.SEA_LANTERN.defaultBlockState() : Blocks.SMOOTH_QUARTZ.defaultBlockState();
			return new LevelPalette.Resolved(stand, null, average(self.texture()), light);
		};
	}

	static LevelPalette.Resolved vanilla(String reference) {
		if (reference.indexOf(':') < 0) {
			throw new IllegalArgumentException("Block reference " + reference + " needs a namespace: minecraft:" + reference
					+ ", content:<name>, or self");
		}
		BlockState state = WorldgenRefs.state(reference);
		return new LevelPalette.Resolved(state, null, mapColor(state), state.getLightEmission());
	}

	private static LevelPalette.Resolved generated(String reference, DynamicContentDefinition target, Map<String, String> properties) {
		if (target.fluid() != null) {
			if (!properties.isEmpty()) throw new IllegalArgumentException(reference + ": a fluid has no properties");
			BlockState state = DynamicFluids.block(target.fluid().slot()).defaultBlockState();
			return new LevelPalette.Resolved(state, null, average(target.texture()), state.getLightEmission());
		}
		if (target.type() != DynamicContentType.BLOCK || target.block() == null) {
			throw new IllegalArgumentException(reference + ": " + target.name() + " is a " + target.type().name().toLowerCase()
					+ ", not a block");
		}
		BlockState plain = Plain.state(target, properties);
		if (plain != null) {
			int color = Plain.mapColor(plain);
			return new LevelPalette.Resolved(plain, null, color != 0 ? 0xFF000000 | color : average(target.texture()),
					plain.getLightEmission());
		}
		WorldgenBlocks.Source source;
		try {
			source = WorldgenBlocks.source(target);
		} catch (IllegalArgumentException invalid) {
			throw new IllegalArgumentException(reference + ": " + invalid.getMessage());
		}
		BlockState state = source.preview();
		String carrier = null;
		for (Map.Entry<String, String> property : properties.entrySet()) {
			if (property.getKey().equals("facing") && state.hasProperty(DynamicCarrierBlock.FACING)) {
				Direction facing = Direction.byName(property.getValue());
				if (facing == null || facing.getAxis().isVertical()) {
					throw new IllegalArgumentException(reference + ": facing is north, east, south, or west");
				}
				state = state.setValue(DynamicCarrierBlock.FACING, facing);
			} else {
				throw new IllegalArgumentException(reference + ": " + target.name() + " has no variant property "
						+ property.getKey() + Plain.describe(target));
			}
		}
		if (source instanceof WorldgenBlocks.Carrier) carrier = target.name();
		return new LevelPalette.Resolved(state, carrier, average(target.texture()), state.getLightEmission());
	}

	static int mapColor(BlockState state) {
		if (state.isAir()) return 0;
		if (state.is(Blocks.WATER)) return 0xFF3F76E4;
		if (state.is(Blocks.LAVA)) return 0xFFD4600E;
		int color = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
		return 0xFF000000 | (color == 0 ? 0x808080 : color);
	}

	static int average(@Nullable DynamicTextureSpec texture) {
		if (texture == null) return 0xFF808080;
		long r = 0, g = 0, b = 0, n = 0;
		for (int pixel : texture.argb()) {
			if ((pixel >>> 24) < 128) continue;
			r += pixel >> 16 & 0xFF;
			g += pixel >> 8 & 0xFF;
			b += pixel & 0xFF;
			n++;
		}
		return n == 0 ? 0xFF808080 : 0xFF000000 | (int) (r / n) << 16 | (int) (g / n) << 8 | (int) (b / n);
	}

	/**
	 * The blocks lane's plain no-block-entity carriers ({@code com.yeyito.littlechemistry.plain.PlainBlocks}), looked up
	 * by name so this compiles with or without them.
	 */
	static final class Plain {
		private static final @Nullable MethodHandle STATE;
		private static final @Nullable MethodHandle COLOR;
		private static final @Nullable MethodHandle NAMES;

		static {
			MethodHandle state = null, color = null, names = null;
			try {
				Class<?> plain = Class.forName("com.yeyito.littlechemistry.plain.PlainBlocks");
				MethodHandles.Lookup lookup = MethodHandles.publicLookup();
				state = lookup.findStatic(plain, "state", MethodType.methodType(BlockState.class, DynamicContentDefinition.class, Map.class));
				color = lookup.findStatic(plain, "mapColor", MethodType.methodType(int.class, BlockState.class));
				names = lookup.findStatic(plain, "stateNames", MethodType.methodType(java.util.List.class, DynamicContentDefinition.class));
			} catch (ReflectiveOperationException | LinkageError absent) {
				// Plain carriers are not in this build: generated blocks use their natural form or carrier.
			}
			STATE = state;
			COLOR = color;
			NAMES = names;
		}

		private Plain() {
		}

		static @Nullable BlockState state(DynamicContentDefinition definition, Map<String, String> properties) {
			if (STATE == null) return null;
			try {
				return (BlockState) STATE.invoke(definition, properties);
			} catch (IllegalArgumentException invalid) {
				throw invalid;
			} catch (Throwable failure) {
				throw new IllegalArgumentException("Plain carrier lookup failed for " + definition.name() + ": " + failure, failure);
			}
		}

		static int mapColor(BlockState state) {
			if (COLOR == null) return 0;
			try {
				return (int) COLOR.invoke(state);
			} catch (Throwable failure) {
				return 0;
			}
		}

		static String describe(DynamicContentDefinition definition) {
			if (NAMES == null) return " (it has no variant states)";
			try {
				java.util.List<?> names = (java.util.List<?>) NAMES.invoke(definition);
				return names.isEmpty() ? " (it has no variant states)" : " (its variants: state=" + String.join("|",
						names.stream().map(String::valueOf).toList()) + ")";
			} catch (Throwable failure) {
				return "";
			}
		}
	}
}
