package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** Evaluates a block's connection rules against its neighbours on the server. */
public final class ConnectionRules {
	private ConnectionRules() {
	}

	/** Set in {@link #compute}'s result when a face that may connect borders an unloaded chunk. */
	static final int UNLOADED = 1 << 6;

	/** The world-direction mask of faces that connect, plus {@link #UNLOADED} when a neighbour could not be read. */
	public static int compute(Level level, BlockPos position, DynamicContentDefinition definition) {
		DynamicBlockConnections connections = definition.connections();
		DynamicTransportSpec spec = definition.transport();
		if (connections == null) return 0;
		Direction facing = definition.block().directional()
				? level.getBlockState(position).getValue(DynamicCarrierBlock.FACING) : Direction.NORTH;
		int mask = 0;
		for (Direction world : Direction.values()) {
			Direction local = DynamicPortSide.toLocal(world, facing);
			if (!connections.sides().allows(local)) continue;
			if (!level.isLoaded(position.relative(world))) {
				mask |= UNLOADED;
				continue;
			}
			if (connects(level, position, definition, connections, spec, world)) mask |= ConnectionGeometry.bit(world);
		}
		return mask;
	}

	private static boolean connects(Level level, BlockPos position, DynamicContentDefinition definition,
			DynamicBlockConnections connections, @Nullable DynamicTransportSpec spec, Direction direction) {
		BlockPos neighborPosition = position.relative(direction);
		if (!level.isLoaded(neighborPosition)) return false;
		BlockState neighbor = level.getBlockState(neighborPosition);
		DynamicContentDefinition other = level.getBlockEntity(neighborPosition) instanceof DynamicBlockEntity generated
				&& generated.contentId() != null ? DynamicContentCatalog.find(generated.contentId()) : null;
		if (spec != null && spec.conduit() != null && spec.conduit().networked()
				&& medium(level, neighborPosition, other, direction.getOpposite(), spec.conduit().medium())) return true;
		for (String rule : connections.connectTo()) {
			boolean matched = switch (rule) {
				case "same" -> other != null && other.name().equals(definition.name());
				case "solid" -> neighbor.isFaceSturdy(level, neighborPosition, direction.getOpposite());
				case "energy" -> medium(level, neighborPosition, other, direction.getOpposite(), DynamicTransportMedium.ENERGY);
				case "fluid" -> medium(level, neighborPosition, other, direction.getOpposite(), DynamicTransportMedium.FLUID);
				case "item" -> medium(level, neighborPosition, other, direction.getOpposite(), DynamicTransportMedium.ITEM);
				case "port" -> medium(level, neighborPosition, other, direction.getOpposite(), DynamicTransportMedium.ENERGY)
						|| medium(level, neighborPosition, other, direction.getOpposite(), DynamicTransportMedium.FLUID)
						|| medium(level, neighborPosition, other, direction.getOpposite(), DynamicTransportMedium.ITEM);
				default -> prefixed(level, neighborPosition, rule, neighbor, other);
			};
			if (matched) return true;
		}
		return false;
	}

	private static boolean prefixed(Level level, BlockPos neighborPosition, String rule, BlockState neighbor,
			@Nullable DynamicContentDefinition other) {
		if (rule.startsWith("trait:")) {
			// The shared trait vocabulary: declared, implied, given at runtime, vanilla defaults (wood is flammable),
			// and older blocks' connection traits (DynamicTraits folds those in as flags).
			String trait = rule.substring(6);
			if (other != null && other.connections() != null && other.connections().traits().contains(trait)) return true;
			return com.yeyito.littlechemistry.trait.DynamicTraits.has(level, neighborPosition, trait);
		}
		if (rule.startsWith("tag:")) {
			Identifier id = Identifier.tryParse(rule.substring(4));
			return id != null && neighbor.is(TagKey.create(Registries.BLOCK, id));
		}
		if (rule.startsWith("block:")) {
			Identifier id = Identifier.tryParse(rule.substring(6));
			return id != null && BuiltInRegistries.BLOCK.getKey(neighbor.getBlock()).equals(id);
		}
		return false;
	}

	/** Whether the neighbour carries or exposes this medium on the face toward us. */
	static boolean medium(Level level, BlockPos neighborPosition, @Nullable DynamicContentDefinition other,
			Direction face, DynamicTransportMedium medium) {
		if (other != null) {
			DynamicTransportSpec spec = other.transport();
			if (spec != null) {
				if (spec.isConduit(medium)) return true;
				if (spec.conduit() == null && level.getBlockEntity(neighborPosition) instanceof DynamicBlockEntity generated
						&& spec.port(medium, face, TransportStorages.facing(generated, other)) != null) return true;
			}
			if (medium == DynamicTransportMedium.ENERGY) return false;
			if (spec != null && spec.conduit() != null) return false;
		} else if (medium == DynamicTransportMedium.ENERGY) return false;
		return medium == DynamicTransportMedium.FLUID
				? FluidStorage.SIDED.find(level, neighborPosition, face) != null
				: ItemStorage.SIDED.find(level, neighborPosition, face) != null;
	}

	/** Whether a block id or tag referenced by a rule exists, for verify. */
	public static @Nullable String unknownReference(String rule) {
		if (rule.startsWith("block:")) {
			Identifier id = Identifier.tryParse(rule.substring(6));
			if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) return "Unknown block in connection rule: " + rule;
		}
		if (rule.startsWith("tag:")) {
			Identifier id = Identifier.tryParse(rule.substring(4));
			if (id == null) return "Invalid tag in connection rule: " + rule;
			boolean exists = BuiltInRegistries.BLOCK.getTags().anyMatch(tag -> tag.key().location().equals(id));
			if (!exists && !id.getNamespace().equals("minecraft")) return "Unknown block tag in connection rule: " + rule;
		}
		return null;
	}

}
