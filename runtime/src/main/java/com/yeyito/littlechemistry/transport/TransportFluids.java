package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * Names fluids the way generated content does: {@code water}, {@code lava}, a generated fluid's bucket content name,
 * or a registry id for any other mod's fluid. Tanks persist the name, never a carrier slot, so a tank of a deleted
 * generated fluid empties instead of turning into whichever fluid reuses its carrier.
 */
public final class TransportFluids {
	private TransportFluids() {
	}

	public static @Nullable String name(Fluid fluid) {
		if (fluid == null || fluid == Fluids.EMPTY) return null;
		Fluid source = fluid instanceof net.minecraft.world.level.material.FlowingFluid flowing ? flowing.getSource() : fluid;
		if (source == Fluids.WATER) return "water";
		if (source == Fluids.LAVA) return "lava";
		int slot = DynamicFluids.slotOf(source);
		if (slot >= 0) {
			DynamicContentDefinition definition = DynamicFluids.definition(slot);
			return definition == null ? null : definition.name();
		}
		Identifier id = BuiltInRegistries.FLUID.getKey(source);
		return id.toString();
	}

	/** The still fluid a name refers to, or null when nothing (any more) has that name. */
	public static @Nullable Fluid resolve(@Nullable String name) {
		if (name == null || name.isEmpty()) return null;
		if (name.equals("water")) return Fluids.WATER;
		if (name.equals("lava")) return Fluids.LAVA;
		if (name.indexOf(':') < 0) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(name);
			if (definition == null || definition.fluid() == null) return null;
			return DynamicFluids.source(definition.fluid().slot());
		}
		Identifier id = Identifier.tryParse(name);
		if (id == null) return null;
		Fluid fluid = BuiltInRegistries.FLUID.getValue(id);
		return fluid == null || fluid == Fluids.EMPTY ? null : fluid;
	}

	/** Whether a tank's accept list admits this fluid name (empty accepts everything). */
	public static boolean accepts(DynamicFluidTank tank, String name) {
		if (name == null) return false;
		if (tank.accepts().isEmpty()) return true;
		for (String accepted : tank.accepts()) {
			if (accepted.equals(name)) return true;
			if (accepted.equals("minecraft:water") && name.equals("water")) return true;
			if (accepted.equals("minecraft:lava") && name.equals("lava")) return true;
		}
		return false;
	}

	/** The fluid a full bucket stack holds, or null when the stack is not a full bucket. */
	public static @Nullable Fluid bucketContent(ItemStack stack) {
		if (stack.isEmpty()) return null;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null) return definition.fluid() == null ? null : DynamicFluids.source(definition.fluid().slot());
		Item item = stack.getItem();
		if (item instanceof BucketItem bucket) {
			Fluid content = bucket.getContent();
			return content == Fluids.EMPTY ? null : content;
		}
		return null;
	}

	/** A full bucket for a fluid, or empty when that fluid has no bucket. */
	public static ItemStack filledBucket(Fluid fluid) {
		if (fluid == Fluids.WATER) return new ItemStack(Items.WATER_BUCKET);
		if (fluid == Fluids.LAVA) return new ItemStack(Items.LAVA_BUCKET);
		int slot = DynamicFluids.slotOf(fluid);
		if (slot >= 0) {
			DynamicContentDefinition definition = DynamicFluids.definition(slot);
			return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
		}
		Item bucket = fluid.getBucket();
		return bucket == null || bucket == Items.AIR || bucket == Items.BUCKET ? ItemStack.EMPTY : new ItemStack(bucket);
	}
}
