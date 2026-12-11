package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.station.CraftingDepth;
import com.yeyito.littlechemistry.station.StationLadder;
import com.yeyito.littlechemistry.station.StationProfile;
import com.yeyito.littlechemistry.station.StationWork;
import com.yeyito.littlechemistry.station.StationWorkStatus;
import com.yeyito.littlechemistry.transport.HostCharge;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Station work for placed crafting grids (the crafting table and Little Chemistry's ladder benches). Each table at a
 * position with a station profile owns a {@link StationWork}: the result of an AI-made item stays in the result slot
 * until its work is done (cranked by hand at a MANUAL table, paid from the bench's charge at a POWERED one), and a
 * result deeper than the station's cap cannot be taken at all. Vanilla results (depth 0) stay instant. Only tables with
 * work to do are ticked.
 */
public final class StationTableWork {
	private static final Map<SharedCraftingContainer, Entry> ENTRIES = new IdentityHashMap<>();
	private static final List<Entry> ACTIVE = new ArrayList<>();
	/** Nanoseconds spent ticking table work, for /lcstations stats. */
	static long tickNanos;
	static long ticks;
	static int lastActive;

	private StationTableWork() {
	}

	static final class Entry {
		final SharedCraftingContainer table;
		final ServerLevel level;
		final BlockPos position;
		final StationWork work;
		boolean dirty = true;
		/** The recipe the grid makes, when its caller knows it (an assembler crafting its pattern). */
		@Nullable RecipeHolder<CraftingRecipe> assumed;
		/** Set by an owner that refreshes the grid itself (an assembler): ticks never look its recipe up. */
		boolean owned;
		long key;
		ItemStack output = ItemStack.EMPTY;
		private net.fabricmc.fabric.api.lookup.v1.block.@Nullable BlockApiCache<HostCharge, net.minecraft.core.Direction> chargeCache;

		@Nullable HostCharge charge() {
			if (chargeCache == null) chargeCache = net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache.create(HostCharge.LOOKUP, level, position);
			return chargeCache.find(null);
		}
		boolean active;
		long depthRevision = -1;

		Entry(SharedCraftingContainer table, ServerLevel level, BlockPos position, StationProfile profile) {
			this.table = table;
			this.level = level;
			this.position = position;
			this.work = new StationWork(profile);
		}
	}

	/** The table's station entry, or null for portable grids and positions without a station profile. */
	static @Nullable Entry entry(SharedCraftingContainer table) {
		if (table.isPortable()) return null;
		Entry entry = ENTRIES.get(table);
		if (entry != null) return entry;
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager == null) return null;
		AiCraftingManager.TableKey key = table.key();
		ServerLevel level = manager.server().getLevel(key.dimension());
		if (level == null) return null;
		BlockPos position = BlockPos.of(key.packedPos());
		StationProfile profile = StationLadder.at(level, position).orElse(null);
		if (profile == null) return null;
		entry = new Entry(table, level, position, profile);
		ENTRIES.put(table, entry);
		return entry;
	}

	/** The grid changed (contents, a finished AI build): re-read what it makes. */
	static void changed(SharedCraftingContainer table) {
		Entry entry = ENTRIES.get(table);
		if (entry == null) return;
		entry.dirty = true;
		entry.assumed = null;
		activate(entry);
	}

	static void removed(SharedCraftingContainer table) {
		Entry entry = ENTRIES.remove(table);
		if (entry != null) entry.active = false;
	}

	public static void clear() {
		ENTRIES.clear();
		ACTIVE.clear();
	}

	private static void activate(Entry entry) {
		if (entry.active) return;
		entry.active = true;
		ACTIVE.add(entry);
	}

	private static void refresh(Entry entry) {
		long revision = CraftingDepth.revision();
		if (!entry.dirty && revision == entry.depthRevision) return;
		entry.depthRevision = revision;
		StationProfile profile = StationLadder.at(entry.level, entry.position).orElse(entry.work.profile());
		entry.work.setProfile(profile);
		if (entry.dirty) {
			// The grid changed: find what it makes (a recipe lookup, unless the caller told us).
			entry.dirty = false;
			entry.key = 0;
			entry.output = ItemStack.EMPTY;
			if (!entry.table.isEmpty() && !entry.table.isLocked()) {
				RecipeHolder<CraftingRecipe> recipe = entry.assumed != null ? entry.assumed
						: entry.level.getServer().getRecipeManager()
								.getRecipeFor(RecipeType.CRAFTING, entry.table.asCraftInput(), entry.level).orElse(null);
				if (recipe != null) {
					ItemStack output = recipe.value().assemble(entry.table.asCraftInput());
					if (!output.isEmpty()) {
						entry.output = output;
						entry.key = 31L * recipe.id().hashCode() + CraftingDepth.key(output).hashCode();
						if (entry.key == 0) entry.key = 1;
					}
				}
			}
		}
		// Only the recipe book changed: the same result, re-measured.
		entry.work.target(entry.key, entry.output.isEmpty() ? 0 : CraftingDepth.of(entry.output));
		if (entry.key != 0 && entry.table.isRecipeReady()) entry.work.prepay(entry.key);
		// Work that needs doing is ticked (a powered bench waiting for charge starts when the charge arrives).
		if (entry.work.active()) activate(entry);
	}

	/**
	 * The caller knows the recipe the grid makes now (it checked the layout): the next refresh skips the lookup. Any
	 * change to the grid forgets it.
	 */
	public static void assume(SharedCraftingContainer table, RecipeHolder<CraftingRecipe> recipe) {
		Entry entry = entry(table);
		if (entry != null) entry.owned = true;
		if (entry != null && entry.assumed != recipe) {
			if (entry.assumed != null && !entry.assumed.id().equals(recipe.id())) entry.dirty = true;
			entry.assumed = recipe;
		}
	}

	/** Whether the table's current result may be taken now. */
	public static boolean mayTake(SharedCraftingContainer table) {
		Entry entry = entry(table);
		if (entry == null) return true;
		refresh(entry);
		return entry.work.mayTake();
	}

	/** Keeps an unattended station's work ticking (an assembler nobody opened since a restart). */
	public static void keepWorking(SharedCraftingContainer table) {
		Entry entry = entry(table);
		if (entry == null) return;
		refresh(entry);
		if (entry.work.active()) activate(entry);
	}

	/** Whether the current result needs no work at all (vanilla results, or nothing to make). */
	public static boolean instant(SharedCraftingContainer table) {
		Entry entry = entry(table);
		if (entry == null) return true;
		refresh(entry);
		return entry.work.required() == 0;
	}

	/** A result was taken: the next craft needs its own work. */
	public static void taken(SharedCraftingContainer table) {
		Entry entry = ENTRIES.get(table);
		if (entry == null) return;
		// An owner (assembler) re-targets on its next tick with the recipe it knows; anyone else is re-read now.
		if (!entry.owned) refresh(entry);
		entry.work.consume();
		activate(entry);
	}

	public static @Nullable StationWorkStatus status(SharedCraftingContainer table) {
		Entry entry = entry(table);
		if (entry == null) return null;
		refresh(entry);
		HostCharge charge = entry.charge();
		return entry.work.status(charge == null ? 0 : charge.charge(), charge == null ? 0 : charge.capacity());
	}

	public static boolean crank(SharedCraftingContainer table, ServerPlayer player, boolean held) {
		Entry entry = entry(table);
		if (entry == null) return false;
		entry.work.crank(player.getUUID(), held);
		if (held) activate(entry);
		return true;
	}

	/** The work's current refusal text for a result the station cannot make, or null. */
	public static @Nullable String overCapMessage(SharedCraftingContainer table) {
		Entry entry = entry(table);
		if (entry == null) return null;
		refresh(entry);
		if (!entry.work.isOverCap()) return null;
		return StationLadder.refusal(entry.work.profile(), entry.work.outputDepth()).orElse(null);
	}

	/**
	 * Why the station at {@code position} may not invent a new item from {@code inputs} (it would be deeper than the
	 * station's cap), or null. A backstop before any AI work; the judge refuses the same with goals.
	 */
	public static @Nullable String newItemRefusal(net.minecraft.world.level.Level level, BlockPos position,
			List<ItemStack> inputs) {
		StationProfile profile = StationLadder.at(level, position).orElse(null);
		if (profile == null) return null;
		return StationLadder.refusal(profile, CraftingDepth.forNewItem(inputs)).orElse(null);
	}

	static @Nullable String newItemRefusal(SharedCraftingContainer table) {
		Entry entry = entry(table);
		if (entry == null) return null;
		return StationLadder.refusal(entry.work.profile(), CraftingDepth.forNewItem(table.getItems())).orElse(null);
	}

	public static void tick(MinecraftServer server) {
		if (ACTIVE.isEmpty()) return;
		long started = System.nanoTime();
		Iterator<Entry> iterator = ACTIVE.iterator();
		while (iterator.hasNext()) {
			Entry entry = iterator.next();
			if (ENTRIES.get(entry.table) != entry || entry.level.getServer() != server) {
				entry.active = false;
				iterator.remove();
				continue;
			}
			// An owner refreshes its own changed grid (with the recipe it knows) on its next tick.
			if (!(entry.owned && entry.dirty)) refresh(entry);
			if (entry.work.isCranked()) dropAbsentCrankers(entry);
			if (!entry.work.active()) {
				if (!entry.work.isCranked()) {
					entry.active = false;
					iterator.remove();
				}
				continue;
			}
			if (!entry.level.isLoaded(entry.position)) continue;
			entry.work.tick(amount -> {
				HostCharge charge = entry.charge();
				if (charge == null || charge.charge() < amount) return false;
				charge.take(amount);
				return true;
			});
		}
		lastActive = ACTIVE.size();
		tickNanos += System.nanoTime() - started;
		ticks++;
	}

	/** A cranker who closed the table (or left) stops cranking. */
	private static void dropAbsentCrankers(Entry entry) {
		entry.work.crankers().removeIf((UUID id) -> {
			ServerPlayer player = entry.level.getServer().getPlayerList().getPlayer(id);
			return player == null || !(player.containerMenu instanceof CraftingMenu menu)
					|| ((AiCraftingMenuAccess) menu).littleChemistry$getSharedTable() != entry.table;
		});
	}

	public static String stats() {
		long average = ticks == 0 ? 0 : tickNanos / ticks;
		String text = "table stations: " + ENTRIES.size() + " tracked, " + lastActive + " working, " + average
				+ " ns/tick average over " + ticks + " ticks";
		tickNanos = 0;
		ticks = 0;
		return text;
	}
}
