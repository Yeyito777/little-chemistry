package com.yeyito.littlechemistry.client.viewer;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.viewer.ViewerKeys;
import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * Everything invented in this world as a graph built from the synchronized recipe snapshot: one node per
 * invented content, an edge from each invented ingredient (or the workstation it is made in) to its product.
 * A node's depth is how many invention steps it sits above vanilla, using its shallowest recipe.
 */
public final class ChemistryTree {
	public static final ChemistryTree EMPTY = new ChemistryTree(List.of(), List.of());
	static final int UNKNOWN = Integer.MAX_VALUE;

	private final List<Node> nodes;
	private final List<Edge> edges;
	private final Map<String, Integer> byName = new HashMap<>();
	private final int maxDepth;

	private ChemistryTree(List<Node> nodes, List<Edge> edges) {
		this.nodes = List.copyOf(nodes);
		this.edges = List.copyOf(edges);
		int deepest = -1;
		for (int index = 0; index < this.nodes.size(); index++) {
			byName.put(this.nodes.get(index).name(), index);
			deepest = Math.max(deepest, this.nodes.get(index).depth());
		}
		this.maxDepth = deepest;
	}

	public List<Node> nodes() {
		return nodes;
	}

	public List<Edge> edges() {
		return edges;
	}

	public int maxDepth() {
		return maxDepth;
	}

	/** Index of the named content, or -1. */
	public int indexOf(String name) {
		return byName.getOrDefault(name, -1);
	}

	public Node node(String name) {
		int index = indexOf(name);
		return index < 0 ? null : nodes.get(index);
	}

	/**
	 * One invented thing. {@code ingredients} and {@code products} are node indices over every recipe;
	 * {@code inputs} are the merged input stacks of the shallowest recipe, made in {@code madeIn}.
	 */
	public record Node(String name, ItemStack stack, int depth, int[] ingredients, int[] products,
			List<ItemStack> inputs, String madeIn, int recipes) {
	}

	/** Ingredient → product. Primary edges belong to the product's shallowest recipe. */
	public record Edge(int from, int to, boolean primary) {
	}

	/** Recipe reduced to what the graph needs: per slot, the invented alternatives and whether vanilla also fits. */
	private record Made(ViewerSnapshot.Recipe recipe, String madeIn, List<int[]> slots, List<Boolean> vanilla) {
	}

	/**
	 * Builds the graph. {@code contentNames} are every invented content the client knows about (nodes even
	 * without recipes); {@code stackFactory} gives a node its display stack and may return null, in which
	 * case a stack from a recipe is used.
	 */
	public static ChemistryTree build(ViewerSnapshot snapshot, Collection<String> contentNames,
			Function<String, ItemStack> stackFactory) {
		Map<String, Integer> index = new LinkedHashMap<>();
		Map<String, ItemStack> seenStacks = new HashMap<>();
		for (String name : new TreeSet<>(contentNames)) index.putIfAbsent(name, index.size());
		Map<String, String> categoryTitles = new HashMap<>();
		Map<String, String> workstations = new HashMap<>();
		Set<String> skipped = new LinkedHashSet<>();
		for (ViewerSnapshot.Category category : snapshot.categories()) {
			categoryTitles.put(category.id(), category.title());
			if (!category.workstation().isEmpty()) workstations.put(category.id(), category.workstation());
			if (category.layout() == ViewerSnapshot.Layout.FUEL) skipped.add(category.id());
		}

		// First pass: every invented thing named anywhere becomes a node.
		for (ViewerSnapshot.Recipe recipe : snapshot.recipes()) {
			if (skipped.contains(recipe.category())) continue;
			for (ViewerSnapshot.Slot slot : recipe.outputs()) collect(slot, index, seenStacks);
			for (ViewerSnapshot.Slot slot : recipe.inputs()) collect(slot, index, seenStacks);
			String workstation = workstations.get(recipe.category());
			if (workstation != null) index.putIfAbsent(workstation, index.size());
		}
		int count = index.size();
		List<List<Made>> recipesOf = new ArrayList<>(count);
		for (int node = 0; node < count; node++) recipesOf.add(new ArrayList<>());

		for (ViewerSnapshot.Recipe recipe : snapshot.recipes()) {
			if (skipped.contains(recipe.category())) continue;
			Set<Integer> outputs = new LinkedHashSet<>();
			for (ViewerSnapshot.Slot slot : recipe.outputs()) {
				for (ItemStack stack : slot.stacks()) {
					String name = contentName(stack);
					if (name != null) outputs.add(index.get(name));
				}
			}
			if (outputs.isEmpty()) continue;
			List<int[]> slots = new ArrayList<>();
			List<Boolean> vanilla = new ArrayList<>();
			Set<Integer> consumed = new LinkedHashSet<>();
			for (ViewerSnapshot.Slot slot : recipe.inputs()) {
				if (slot.isEmpty()) continue;
				List<Integer> alternatives = new ArrayList<>();
				boolean plain = false;
				for (ItemStack stack : slot.stacks()) {
					String name = contentName(stack);
					if (name == null) {
						plain = true;
					} else {
						alternatives.add(index.get(name));
					}
				}
				consumed.addAll(alternatives);
				slots.add(alternatives.stream().mapToInt(Integer::intValue).distinct().toArray());
				vanilla.add(plain);
			}
			String workstation = workstations.get(recipe.category());
			if (workstation != null) {
				int station = index.get(workstation);
				consumed.add(station);
				slots.add(new int[]{station});
				vanilla.add(false);
			}
			String madeIn = categoryTitles.getOrDefault(recipe.category(), "");
			for (int output : outputs) {
				// Repairs and upgrades that need the product itself are not a way to make it.
				if (consumed.contains(output)) continue;
				recipesOf.get(output).add(new Made(recipe, madeIn, slots, vanilla));
			}
		}

		int[] depth = depths(recipesOf, count);
		List<String> names = new ArrayList<>(index.keySet());
		List<Set<Integer>> ingredients = new ArrayList<>(count);
		List<Set<Integer>> products = new ArrayList<>(count);
		for (int node = 0; node < count; node++) {
			ingredients.add(new TreeSet<>());
			products.add(new TreeSet<>());
		}
		Map<Long, Boolean> edgeKinds = new LinkedHashMap<>();
		Made[] primary = new Made[count];
		for (int node = 0; node < count; node++) {
			int best = UNKNOWN;
			for (Made made : recipesOf.get(node)) {
				int candidate = recipeDepth(made, depth, false);
				if (primary[node] == null || candidate < best) {
					best = candidate;
					primary[node] = made;
				}
			}
			for (Made made : recipesOf.get(node)) {
				for (int[] slot : made.slots()) {
					for (int from : slot) {
						if (from == node) continue;
						ingredients.get(node).add(from);
						products.get(from).add(node);
						edgeKinds.merge(((long) from << 32) | node, made == primary[node], Boolean::logicalOr);
					}
				}
			}
		}

		List<Node> nodes = new ArrayList<>(count);
		for (int node = 0; node < count; node++) {
			String name = names.get(node);
			ItemStack stack = stackFactory == null ? null : stackFactory.apply(name);
			if (stack == null || stack.isEmpty()) stack = seenStacks.getOrDefault(name, ItemStack.EMPTY);
			Made made = primary[node];
			nodes.add(new Node(name, stack.copyWithCount(1), depth[node],
					ingredients.get(node).stream().mapToInt(Integer::intValue).toArray(),
					products.get(node).stream().mapToInt(Integer::intValue).toArray(),
					made == null ? List.of() : mergedInputs(made.recipe()), made == null ? "" : made.madeIn(),
					recipesOf.get(node).size()));
		}
		List<Edge> edges = new ArrayList<>(edgeKinds.size());
		for (Map.Entry<Long, Boolean> entry : edgeKinds.entrySet()) {
			long key = entry.getKey();
			edges.add(new Edge((int) (key >>> 32), (int) key, entry.getValue()));
		}
		return new ChemistryTree(nodes, edges);
	}

	private static void collect(ViewerSnapshot.Slot slot, Map<String, Integer> index, Map<String, ItemStack> stacks) {
		for (ItemStack stack : slot.stacks()) {
			String name = contentName(stack);
			if (name == null) continue;
			index.putIfAbsent(name, index.size());
			stacks.putIfAbsent(name, stack);
		}
	}

	/** The content name of an invented stack, or null for anything vanilla. */
	static String contentName(ItemStack stack) {
		if (stack == null || stack.isEmpty() || DynamicContentObjects.CONTENT_ID == null) return null;
		Identifier id = stack.get(DynamicContentObjects.CONTENT_ID);
		return id != null && LittleChemistry.MOD_ID.equals(id.getNamespace()) ? id.getPath() : null;
	}

	/**
	 * Depth = min over a node's recipes of 1 + the deepest slot, a slot costing its cheapest alternative and
	 * vanilla costing -1; things with no recipe sit at 0. Relaxed to a fixed point. Nodes only reachable
	 * through a cycle are then settled one at a time, shallowest first, ignoring the unsettled part of the cycle.
	 */
	static int[] depths(List<List<Made>> recipesOf, int count) {
		int[] depth = new int[count];
		Arrays.fill(depth, UNKNOWN);
		for (int node = 0; node < count; node++) {
			if (recipesOf.get(node).isEmpty()) depth[node] = 0;
		}
		while (true) {
			relax(recipesOf, depth);
			int pick = -1;
			int pickDepth = UNKNOWN;
			for (int node = 0; node < count; node++) {
				if (depth[node] != UNKNOWN) continue;
				int candidate = UNKNOWN;
				for (Made made : recipesOf.get(node)) candidate = Math.min(candidate, recipeDepth(made, depth, true));
				if (pick < 0 || candidate < pickDepth) {
					pick = node;
					pickDepth = candidate;
				}
			}
			if (pick < 0) return depth;
			depth[pick] = pickDepth == UNKNOWN ? 0 : pickDepth;
		}
	}

	private static void relax(List<List<Made>> recipesOf, int[] depth) {
		boolean changed = true;
		while (changed) {
			changed = false;
			for (int node = 0; node < depth.length; node++) {
				for (Made made : recipesOf.get(node)) {
					int candidate = recipeDepth(made, depth, false);
					if (candidate < depth[node]) {
						depth[node] = candidate;
						changed = true;
					}
				}
			}
		}
	}

	private static int recipeDepth(Made made, int[] depth, boolean ignoreUnknown) {
		int deepest = -1;
		for (int slot = 0; slot < made.slots().size(); slot++) {
			if (made.vanilla().get(slot)) continue;
			int cheapest = UNKNOWN;
			for (int alternative : made.slots().get(slot)) cheapest = Math.min(cheapest, depth[alternative]);
			if (cheapest == UNKNOWN) {
				if (ignoreUnknown) continue;
				return UNKNOWN;
			}
			deepest = Math.max(deepest, cheapest);
		}
		return deepest + 1;
	}

	/** The first alternative of every input slot, merged by identity with counts added up. */
	private static List<ItemStack> mergedInputs(ViewerSnapshot.Recipe recipe) {
		Map<String, ItemStack> merged = new LinkedHashMap<>();
		for (ViewerSnapshot.Slot slot : recipe.inputs()) {
			if (slot.isEmpty()) continue;
			ItemStack stack = slot.stacks().getFirst();
			int amount = Math.max(1, slot.count());
			ItemStack existing = merged.get(ViewerKeys.key(stack));
			if (existing == null) {
				merged.put(ViewerKeys.key(stack), stack.copyWithCount(amount));
			} else {
				existing.setCount(existing.getCount() + amount);
			}
		}
		return List.copyOf(merged.values());
	}
}
