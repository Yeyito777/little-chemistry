package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.progression.mixin.AdvancementNodeAccessor;
import com.yeyito.littlechemistry.progression.mixin.ServerAdvancementManagerAccessor;
import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.advancements.AdvancementRewards;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.advancements.triggers.ImpossibleTrigger;
import net.minecraft.core.ClientAsset;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Invented advancements as real advancements in the server's advancement manager and tree. When the catalog changes
 * (or a data pack reload rebuilds the manager) the invented set is swapped in place and every online player's
 * advancements are saved and reloaded, which resends the tree like {@code /reload} does: new tabs and nodes appear in
 * the open game, and deleted ones disappear with their progress. Each advancement has one impossible criterion,
 * {@code done}, that only Little Chemistry awards (from its own objective counting or behavior code).
 */
public final class ProgressionAdvancements {
	public static final String CRITERION = "done";
	private static ServerAdvancementManager appliedTo;
	private static Map<Identifier, String> applied = Map.of();

	private ProgressionAdvancements() {
	}

	/** Swaps the invented advancements in; reloads players only when something changed. Server thread. */
	public static synchronized void apply(MinecraftServer server) {
		ServerAdvancementManager manager = server.getAdvancements();
		ProgressionIndex index = ProgressionIndex.current();
		Map<Identifier, String> desired = new LinkedHashMap<>();
		for (ProgressionIndex.AdvancementEntry entry : index.advancements().values()) {
			desired.put(entry.id(), fingerprint(entry));
		}
		if (manager == appliedTo && desired.equals(applied)) return;
		Map<Identifier, AdvancementHolder> all = new LinkedHashMap<>();
		Set<Identifier> stale = new HashSet<>();
		for (AdvancementHolder holder : manager.getAllAdvancements()) {
			if (invented(holder.id())) stale.add(holder.id());
			else all.put(holder.id(), holder);
		}
		AdvancementTree tree = manager.tree();
		Set<Identifier> presentStale = new HashSet<>();
		for (Identifier id : stale) {
			AdvancementNode node = tree.get(id);
			if (node == null) continue;
			presentStale.add(id);
			// Vanilla's remove forgets the node but leaves it in its parent's children, where visibility still finds it.
			if (node.parent() != null) ((AdvancementNodeAccessor) node.parent()).littlechemistry$children().remove(node);
		}
		if (!presentStale.isEmpty()) tree.remove(presentStale);
		List<AdvancementHolder> added = new ArrayList<>();
		for (ProgressionIndex.AdvancementEntry entry : ordered(index)) {
			if (entry.parent() != null && !all.containsKey(entry.parent())) {
				LittleChemistry.LOGGER.warn("Invented advancement {} skipped: parent {} does not exist", entry.id(), entry.parent());
				desired.remove(entry.id());
				continue;
			}
			AdvancementHolder holder = build(entry);
			all.put(holder.id(), holder);
			added.add(holder);
		}
		tree.addAll(added);
		tree.repositionNodes();
		((ServerAdvancementManagerAccessor) manager).littlechemistry$setAdvancements(Map.copyOf(all));
		boolean firstApply = appliedTo != manager && applied.isEmpty() && desired.isEmpty();
		appliedTo = manager;
		applied = desired;
		if (firstApply) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.getAdvancements().save();
			player.getAdvancements().reload(manager);
		}
	}

	public static void forget() {
		appliedTo = null;
		applied = Map.of();
	}

	static boolean invented(Identifier id) {
		return id.getNamespace().equals(LittleChemistry.MOD_ID) && id.getPath().startsWith("invented/");
	}

	/** Parents (within the invented set) before children. */
	private static List<ProgressionIndex.AdvancementEntry> ordered(ProgressionIndex index) {
		List<ProgressionIndex.AdvancementEntry> result = new ArrayList<>();
		Set<Identifier> placed = new HashSet<>();
		List<ProgressionIndex.AdvancementEntry> pending = new ArrayList<>(index.advancements().values());
		boolean progress = true;
		while (!pending.isEmpty() && progress) {
			progress = false;
			for (var iterator = pending.iterator(); iterator.hasNext(); ) {
				ProgressionIndex.AdvancementEntry entry = iterator.next();
				Identifier parent = entry.parent();
				if (parent == null || !invented(parent) || placed.contains(parent)) {
					result.add(entry);
					placed.add(entry.id());
					iterator.remove();
					progress = true;
				}
			}
		}
		for (ProgressionIndex.AdvancementEntry orphan : pending) {
			LittleChemistry.LOGGER.warn("Invented advancement {} skipped: parent {} is not available", orphan.id(), orphan.parent());
		}
		return result;
	}

	private static String fingerprint(ProgressionIndex.AdvancementEntry entry) {
		return entry.advancement().toString() + "|" + entry.parent() + "|" + iconKey(entry);
	}

	private static String iconKey(ProgressionIndex.AdvancementEntry entry) {
		ItemStack icon = ProgressionRefs.stack(entry.advancement().icon(), entry.owner(), 1);
		return icon.isEmpty() ? "" : Objects.toString(icon.getComponents());
	}

	static AdvancementHolder build(ProgressionIndex.AdvancementEntry entry) {
		DynamicAdvancement spec = entry.advancement();
		ItemStack icon = ProgressionRefs.stack(spec.icon(), entry.owner(), 1);
		ItemStackTemplate template = icon.isEmpty() ? new ItemStackTemplate(Items.BOOK) : ItemStackTemplate.fromNonEmptyStack(icon, 1);
		AdvancementType type = switch (spec.frame()) {
			case TASK -> AdvancementType.TASK;
			case GOAL -> AdvancementType.GOAL;
			case CHALLENGE -> AdvancementType.CHALLENGE;
		};
		DisplayInfo display = new DisplayInfo(template, Component.literal(spec.title()), Component.literal(spec.description()),
				spec.tab() ? java.util.Optional.of(new ClientAsset.ResourceTexture(Identifier.parse(spec.background())))
						: java.util.Optional.empty(),
				type, spec.toast(), spec.announce(), spec.secret());
		Advancement.Builder builder = Advancement.Builder.advancement()
				.display(display)
				.rewards(AdvancementRewards.Builder.experience(spec.xp()))
				.addCriterion(CRITERION, CriteriaTriggers.IMPOSSIBLE.createCriterion(new ImpossibleTrigger.TriggerInstance()));
		if (entry.parent() != null) builder.parent(entry.parent());
		return builder.build(entry.id());
	}

	/** Awards an invented advancement; gives its item rewards the first time. True when newly earned. */
	public static boolean award(ServerPlayer player, ProgressionIndex.AdvancementEntry entry) {
		MinecraftServer server = player.level().getServer();
		if (server == null) return false;
		AdvancementHolder holder = server.getAdvancements().get(entry.id());
		if (holder == null) return false;
		if (player.getAdvancements().getOrStartProgress(holder).isDone()) return false;
		boolean earned = player.getAdvancements().award(holder, CRITERION);
		if (earned) {
			for (DynamicReward reward : entry.advancement().rewards()) ProgressionPlayers.give(player, reward, entry.owner());
		}
		return earned;
	}

	public static boolean has(ServerPlayer player, Identifier id) {
		MinecraftServer server = player.level().getServer();
		AdvancementHolder holder = server == null ? null : server.getAdvancements().get(id);
		return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
	}
}
