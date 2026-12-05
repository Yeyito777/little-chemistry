package com.yeyito.littlechemistry.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shulker-box style keeping ({@link com.yeyito.littlechemistry.behavior.KeepContentsBehavior}): a removed block's items
 * go into its dropped item's {@code minecraft:container}, and its block and workstation state into
 * {@code little_chemistry:kept_block_state}; placing the item restores both.
 *
 * <p>Vanilla removes a block (spilling its container) before it rolls the block's drops, so the contents are taken at
 * removal and parked here, keyed by the removed block entity, until {@link DynamicCarrierBlock#getDrops} puts them into
 * the matching drop. Whatever no drop claimed by the end of the tick is spilled where the block stood, so nothing is
 * ever lost.</p>
 */
public final class KeptBlockContents {
	public static DataComponentType<State> STATE;

	/** Block state ({@code DynamicBlockState}) and workstation persistent state carried by a dropped block item. */
	public record State(Map<String, String> generated, Map<String, Long> persistent) {
		public static final Codec<State> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("state", Map.of()).forGetter(State::generated),
				Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("workstation", Map.of()).forGetter(State::persistent)
		).apply(instance, State::new));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8), State::generatedMap,
				ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_LONG), State::persistentMap,
				State::new);

		public State {
			generated = Map.copyOf(generated);
			persistent = Map.copyOf(persistent);
		}

		private HashMap<String, String> generatedMap() { return new HashMap<>(generated); }
		private HashMap<String, Long> persistentMap() { return new HashMap<>(persistent); }
	}

	/** What a removed block carried. */
	record Kept(List<ItemStack> items, Map<String, String> generated, Map<String, Long> persistent) {
		boolean isEmpty() {
			return generated.isEmpty() && persistent.isEmpty() && items.stream().allMatch(ItemStack::isEmpty);
		}
	}

	private record Pending(ServerLevel level, BlockPos position, Kept kept, DynamicContentDefinition definition,
			boolean creative) {
	}

	private record Place(ServerLevel level, BlockPos position) {
	}

	/** Server thread only: blocks removed this tick whose contents wait for their drop. */
	private static final Map<DynamicBlockEntity, Pending> PENDING = new IdentityHashMap<>();
	/** Server thread only: blocks a creative player is breaking this tick (no drops are rolled for them). */
	private static final java.util.Set<Place> CREATIVE = new java.util.HashSet<>();

	private KeptBlockContents() {
	}

	static void register() {
		STATE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LittleChemistry.id("kept_block_state"),
				DataComponentType.<State>builder().persistent(State.CODEC).networkSynchronized(State.STREAM_CODEC).build());
		ServerTickEvents.END_SERVER_TICK.register(server -> spillUnclaimed());
	}

	/** At removal: whether this block keeps its contents, asked of its behavior. */
	static boolean wantsToKeep(ServerLevel level, BlockPos position, DynamicContentDefinition definition,
			Map<String, String> state) {
		return DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.KEEP_CONTENTS)
				&& DynamicBehaviorRegistry.keepContentsWhenMined(definition, level, position, state);
	}

	static void park(DynamicBlockEntity entity, ServerLevel level, BlockPos position, Kept kept,
			DynamicContentDefinition definition) {
		if (kept.isEmpty()) return;
		boolean creative = CREATIVE.remove(new Place(level, position.immutable()));
		PENDING.put(entity, new Pending(level, position.immutable(), kept, definition, creative));
	}

	/**
	 * A creative player is about to break this block: like a shulker box, a block that keeps its contents then drops
	 * itself holding them (only when it holds items), since creative breaking rolls no drops.
	 */
	static void creativeBreak(ServerLevel level, BlockPos position) {
		CREATIVE.add(new Place(level, position.immutable()));
	}

	/** Whether this stack is a block item holding kept items (it may not go inside shulker boxes or bundles). */
	public static boolean isPacked(ItemStack stack) {
		if (STATE == null || stack.isEmpty() || !stack.has(STATE)) return false;
		ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
		return contents != null && contents.nonEmptyItems().iterator().hasNext();
	}

	/**
	 * From {@code getDrops}: moves the contents into the first drop that is exactly one of this block's own item.
	 * A player's break removes the block first, so its contents are already parked; {@code /setblock … destroy} and
	 * explosions roll drops while the block still stands, so they are copied from it and the block is told not to spill
	 * them when it goes. With no such drop, parked contents spill at the end of the tick.
	 */
	static void claim(@Nullable DynamicBlockEntity entity, List<ItemStack> drops, DynamicContentDefinition definition) {
		if (entity == null) return;
		Pending pending = PENDING.isEmpty() ? null : PENDING.get(entity);
		Kept kept;
		if (pending != null) {
			kept = pending.kept;
		} else {
			if (entity.isRemoved()) return;
			kept = entity.keptForDrop();
			if (kept == null || kept.isEmpty()) return;
		}
		for (ItemStack drop : drops) {
			var content = drop.get(DynamicContentObjects.CONTENT_ID);
			if (drop.getCount() != 1 || content == null || !content.getPath().equals(definition.name())) continue;
			if (kept.items.stream().anyMatch(stack -> !stack.isEmpty())) {
				drop.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(kept.items));
			}
			drop.set(STATE, new State(kept.generated, kept.persistent));
			if (pending != null) {
				PENDING.remove(entity);
			} else {
				entity.contentsWentIntoDrop();
			}
			return;
		}
	}

	/** On placement from an item: the contents it carries, or null for an ordinary item. */
	static @Nullable Kept carried(DataComponentGetter components, int slots) {
		if (STATE == null) return null;
		State state = components.get(STATE);
		if (state == null) return null;
		NonNullList<ItemStack> items = NonNullList.withSize(Math.max(0, slots), ItemStack.EMPTY);
		ItemContainerContents contents = components.get(DataComponents.CONTAINER);
		if (contents != null) contents.copyInto(items);
		return new Kept(items, new LinkedHashMap<>(state.generated), new LinkedHashMap<>(state.persistent));
	}

	static void spillUnclaimed() {
		CREATIVE.clear();
		if (PENDING.isEmpty()) return;
		Map<DynamicBlockEntity, Pending> left = new IdentityHashMap<>(PENDING);
		PENDING.clear();
		for (Pending pending : left.values()) {
			BlockPos at = pending.position;
			if (pending.creative && pending.kept.items.stream().anyMatch(stack -> !stack.isEmpty())) {
				ItemStack packed = DynamicContentObjects.createStack(pending.definition);
				packed.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(pending.kept.items));
				packed.set(STATE, new State(pending.kept.generated, pending.kept.persistent));
				net.minecraft.world.entity.item.ItemEntity entity = new net.minecraft.world.entity.item.ItemEntity(
						pending.level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, packed);
				entity.setDefaultPickUpDelay();
				pending.level.addFreshEntity(entity);
				continue;
			}
			for (ItemStack stack : pending.kept.items) {
				if (!stack.isEmpty()) {
					Containers.dropItemStack(pending.level, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, stack);
				}
			}
		}
	}
}
