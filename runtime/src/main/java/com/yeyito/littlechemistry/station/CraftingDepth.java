package com.yeyito.littlechemistry.station;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.runtime.Engine;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.ToIntFunction;

/**
 * Engine-computed crafting depth of every item, from the recipe graph hosts report. Vanilla and other registered items
 * have the host's baseline (0 unless {@link #vanillaBaseline} says otherwise); a generated item is one more than the
 * deepest input of its cheapest recipe. Hosts report their recipes through {@link #addSource} and call
 * {@link #invalidate} when they change; a catalog change (content added or deleted) invalidates by itself. The graph is
 * rebuilt lazily on the next query, on whichever thread asks (queries are cheap map lookups after that).
 */
public final class CraftingDepth {
	/** Reports every recipe a host knows: its output and each non-empty input. */
	@FunctionalInterface
	public interface RecipeSource {
		void forEachRecipe(RecipeSink sink);
	}

	@FunctionalInterface
	public interface RecipeSink {
		void recipe(ItemStack output, List<ItemStack> inputs);

		/**
		 * The same by stored output name (a registry id or a generated content name), which skips building the output
		 * stack: cheaper for large recipe books.
		 */
		default void recipe(String output, List<ItemStack> inputs) {
			recipe(com.yeyito.littlechemistry.crafting.RecipeOutputs.prototype(output), inputs);
		}
	}

	private static final List<RecipeSource> SOURCES = new CopyOnWriteArrayList<>();
	private static volatile ToIntFunction<Identifier> baseline = id -> 0;
	private static volatile int withoutRecipe = 1;
	private static volatile @Nullable Map<String, Integer> depths;
	private static volatile @Nullable Object catalogSeen;
	private static volatile long revision;
	private static volatile long lastBuildNanos;
	private static volatile int lastBuildEdges;
	private static volatile long lastReadNanos;

	private CraftingDepth() {
	}

	public static void addSource(RecipeSource source) {
		SOURCES.add(source);
		invalidate();
	}

	/** The depth of registered (non-generated) items, by registry id; default 0. */
	public static void vanillaBaseline(ToIntFunction<Identifier> function) {
		baseline = function;
		invalidate();
	}

	/** The depth of generated content no known recipe makes (made by a command or wand); default 1. */
	public static void generatedWithoutRecipe(int depth) {
		withoutRecipe = Math.max(0, depth);
		invalidate();
	}

	public static void invalidate() {
		depths = null;
		revision++;
	}

	/** Increases whenever depths may have changed; cheap for callers that cache derived values. */
	public static long revision() {
		current();
		return revision;
	}

	public static int of(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return 0;
		return of(key(stack));
	}

	/** Depth by id: a generated content id ({@code little_chemistry:<name>} or its host namespace) or an item id. */
	public static int of(Identifier id) {
		if (id == null) return 0;
		DynamicContentDefinition definition = DynamicContentCatalog.find(id);
		if (definition != null) return of(Engine.NAMESPACE + ":" + definition.name());
		return Math.max(0, baseline.applyAsInt(id));
	}

	/** The depth a new item made from {@code inputs} would have: one more than the deepest input. */
	public static int forNewItem(List<ItemStack> inputs) {
		int deepest = 0;
		for (ItemStack input : inputs) if (input != null && !input.isEmpty()) deepest = Math.max(deepest, of(input));
		return Math.min(DepthGraph.MAX_DEPTH, deepest + 1);
	}

	/** The deepest of {@code inputs} (0 when all are vanilla or empty). */
	public static int deepest(List<ItemStack> inputs) {
		int deepest = 0;
		for (ItemStack input : inputs) if (input != null && !input.isEmpty()) deepest = Math.max(deepest, of(input));
		return deepest;
	}

	/** The graph key of a stored recipe output (a registry id or a generated content name), or null if unknown. */
	public static @Nullable String outputKey(String output) {
		if (output == null) return null;
		if (com.yeyito.littlechemistry.crafting.RecipeOutputs.isRegistryOutput(output)) {
			Identifier id = Identifier.tryParse(output);
			return id == null ? null : id.toString();
		}
		DynamicContentDefinition definition = DynamicContentCatalog.find(output);
		return definition == null ? null : Engine.NAMESPACE + ":" + definition.name();
	}

	/** The graph key of a stack: {@code little_chemistry:<name>} for generated content, else its item id. */
	public static String key(ItemStack stack) {
		Identifier content = DynamicContentObjects.CONTENT_ID == null ? null : stack.get(DynamicContentObjects.CONTENT_ID);
		if (content != null) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(content);
			return Engine.NAMESPACE + ":" + (definition != null ? definition.name() : content.getPath());
		}
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	/** How long the last graph build took and how many recipes it read, for host diagnostics. */
	public static String lastBuild() {
		return "depth graph: " + lastBuildEdges + " recipes in " + lastBuildNanos / 1000 + " us ("
				+ lastReadNanos / 1000 + " us reading them)";
	}

	/** Every depth the graph knows, by {@link #key(ItemStack) key} (items no recipe reaches are absent). */
	public static Map<String, Integer> known() {
		return current();
	}

	private static int of(String key) {
		Map<String, Integer> map = current();
		Integer depth = map.get(key);
		if (depth != null) return depth;
		if (isGenerated(key)) return DynamicContentCatalog.find(key.substring(key.indexOf(':') + 1)) == null ? 0 : withoutRecipe;
		Identifier id = Identifier.tryParse(key);
		return id == null ? 0 : Math.max(0, baseline.applyAsInt(id));
	}

	private static Map<String, Integer> current() {
		Object catalog = DynamicContentCatalog.definitions();
		Map<String, Integer> map = depths;
		if (map != null && catalog == catalogSeen) return map;
		synchronized (CraftingDepth.class) {
			if (depths != null && catalog == catalogSeen) return depths;
			long started = System.nanoTime();
			if (catalog != catalogSeen) revision++;
			catalogSeen = catalog;
			List<DepthGraph.Edge> edges = new ArrayList<>();
			boolean complete = true;
			for (RecipeSource source : SOURCES) {
				try {
					source.forEachRecipe(new RecipeSink() {
						@Override
						public void recipe(ItemStack output, List<ItemStack> inputs) {
							if (output == null || output.isEmpty()) return;
							add(key(output), inputs);
						}

						@Override
						public void recipe(String output, List<ItemStack> inputs) {
							String key = outputKey(output);
							if (key != null) add(key, inputs);
						}

						private void add(String output, List<ItemStack> inputs) {
							List<String> keys = new ArrayList<>(inputs.size());
							for (ItemStack input : inputs) if (input != null && !input.isEmpty()) keys.add(key(input));
							edges.add(new DepthGraph.Edge(output, keys));
						}
					});
				} catch (RuntimeException error) {
					complete = false;
					Engine.LOGGER.warn("A crafting-depth recipe source failed; its recipes are left out", error);
				}
			}
			long read = System.nanoTime() - started;
			List<String> generated = new ArrayList<>();
			for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
				generated.add(Engine.NAMESPACE + ":" + definition.name());
			}
			ToIntFunction<Identifier> base = baseline;
			map = Map.copyOf(DepthGraph.compute(edges, generated, CraftingDepth::isGenerated, key -> {
				Identifier id = Identifier.tryParse(key);
				return id == null ? 0 : base.applyAsInt(id);
			}, withoutRecipe));
			// A source that failed (read while its owner was changing) is retried on the next query.
			if (complete) depths = map;
			lastBuildNanos = System.nanoTime() - started;
			lastBuildEdges = edges.size();
			lastReadNanos = read;
			return map;
		}
	}

	private static boolean isGenerated(String key) {
		if (!key.startsWith(Engine.NAMESPACE + ":")) return false;
		return DynamicContentCatalog.find(key.substring(Engine.NAMESPACE.length() + 1)) != null;
	}
}
