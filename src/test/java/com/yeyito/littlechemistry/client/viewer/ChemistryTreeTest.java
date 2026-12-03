package com.yeyito.littlechemistry.client.viewer;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import com.yeyito.littlechemistry.viewer.ViewerSnapshotBuilder;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChemistryTreeTest {
	private static DataComponentType<Identifier> previous;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.PAPER, Items.STICK, Items.COAL, Items.IRON_INGOT, Items.CRAFTING_TABLE,
				Items.FURNACE)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
		// Stand-in for the mod's registered content-id component (registries are frozen in unit tests).
		previous = DynamicContentObjects.CONTENT_ID;
		DynamicContentObjects.CONTENT_ID = DataComponents.ITEM_MODEL;
		STICK = slot(new ItemStack(Items.STICK));
	}

	@AfterAll
	static void restore() {
		DynamicContentObjects.CONTENT_ID = previous;
	}

	private static ItemStack content(String name) {
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DynamicContentObjects.CONTENT_ID, Identifier.fromNamespaceAndPath("little_chemistry", name));
		return stack;
	}

	private static ViewerSnapshot.Slot slot(ItemStack... alternatives) {
		return ViewerSnapshot.Slot.of(List.of(alternatives));
	}

	private static ViewerSnapshot.Slot slot(String content) {
		return slot(content(content));
	}

	private static ViewerSnapshot.Slot STICK;

	private static ViewerSnapshotBuilder builder() {
		ViewerSnapshotBuilder builder = new ViewerSnapshotBuilder();
		builder.category(ViewerSnapshotBuilder.AI_CRAFTING, "AI Crafting", ViewerSnapshot.Layout.CRAFTING,
				new ItemStack(Items.CRAFTING_TABLE));
		builder.category(ViewerSnapshotBuilder.FUEL, "Fuel", ViewerSnapshot.Layout.FUEL, new ItemStack(Items.FURNACE));
		return builder;
	}

	private static int recipeCount;

	private static void craft(ViewerSnapshotBuilder builder, String output, ViewerSnapshot.Slot... inputs) {
		craftIn(builder, ViewerSnapshotBuilder.AI_CRAFTING, output, inputs);
	}

	private static void craftIn(ViewerSnapshotBuilder builder, String category, String output,
			ViewerSnapshot.Slot... inputs) {
		builder.recipe(new ViewerSnapshot.Recipe("r" + recipeCount++, category, 0, 0, List.of(inputs),
				List.of(slot(output)), 0, 0, ""));
	}

	private static ChemistryTree build(ViewerSnapshotBuilder builder, String... extraContent) {
		return ChemistryTree.build(builder.build(1), List.of(extraContent), null);
	}

	private static int depth(ChemistryTree tree, String name) {
		return tree.node(name).depth();
	}

	private static Set<String> names(ChemistryTree tree, int[] nodes) {
		Set<String> names = new HashSet<>();
		for (int node : nodes) names.add(tree.nodes().get(node).name());
		return names;
	}

	private static boolean hasEdge(ChemistryTree tree, String from, String to) {
		return tree.edges().stream().anyMatch(edge -> edge.from() == tree.indexOf(from) && edge.to() == tree.indexOf(to));
	}

	@Test
	void depthCountsInventionStepsAboveVanilla() {
		ViewerSnapshotBuilder builder = builder();
		craft(builder, "ring", STICK);
		craft(builder, "charged_ring", slot("ring"), STICK);
		craft(builder, "crown", slot("ring"), slot("charged_ring"));
		ChemistryTree tree = build(builder);
		assertEquals(0, depth(tree, "ring"));
		assertEquals(1, depth(tree, "charged_ring"));
		assertEquals(2, depth(tree, "crown"));
		assertEquals(2, tree.maxDepth());
		assertEquals(Set.of("ring", "charged_ring"), names(tree, tree.node("crown").ingredients()));
		assertEquals(Set.of("charged_ring", "crown"), names(tree, tree.node("ring").products()));
		assertEquals(3, tree.edges().size());
	}

	@Test
	void workstationsAreIngredientsOfWhatTheyMake() {
		ViewerSnapshotBuilder builder = builder();
		craft(builder, "forge", STICK);
		builder.workstationCategory("forge", "Forge", content("forge"));
		String forgeCategory = ViewerSnapshotBuilder.WORKSTATION_PREFIX + "forge";
		craftIn(builder, forgeCategory, "blade", slot(new ItemStack(Items.IRON_INGOT)));
		ChemistryTree tree = build(builder);
		assertEquals(1, depth(tree, "blade"));
		assertTrue(hasEdge(tree, "forge", "blade"));
		assertEquals("Forge", tree.node("blade").madeIn());
	}

	@Test
	void theShallowestRecipeSetsDepthButEveryRecipeDrawsEdges() {
		ViewerSnapshotBuilder builder = builder();
		craft(builder, "a", STICK);
		craft(builder, "b", slot("a"));
		craft(builder, "c", slot("b"));
		craft(builder, "dust", slot("c"), STICK);
		craft(builder, "dust", slot(new ItemStack(Items.COAL)), slot(new ItemStack(Items.COAL)));
		ChemistryTree tree = build(builder);
		ChemistryTree.Node dust = tree.node("dust");
		assertEquals(0, dust.depth());
		assertEquals(2, dust.recipes());
		assertTrue(hasEdge(tree, "c", "dust"));
		ChemistryTree.Edge fromC = tree.edges().stream()
				.filter(edge -> edge.from() == tree.indexOf("c") && edge.to() == tree.indexOf("dust")).findFirst().orElseThrow();
		assertFalse(fromC.primary());
		// The shallowest recipe's inputs, merged by item with counts added.
		assertEquals(1, dust.inputs().size());
		assertEquals(Items.COAL, dust.inputs().getFirst().getItem());
		assertEquals(2, dust.inputs().getFirst().getCount());
	}

	@Test
	void slotsAVanillaAlternativeSatisfiesDoNotDeepenButStillDrawAnEdge() {
		ViewerSnapshotBuilder builder = builder();
		craft(builder, "a", STICK);
		craft(builder, "b", slot("a"));
		craft(builder, "plank", slot(content("b"), new ItemStack(Items.STICK)));
		ChemistryTree tree = build(builder);
		assertEquals(0, depth(tree, "plank"));
		assertTrue(hasEdge(tree, "b", "plank"));
	}

	@Test
	void cyclesResolveToFiniteDepths() {
		ViewerSnapshotBuilder builder = builder();
		craft(builder, "yin", slot("yang"));
		craft(builder, "yang", slot("yin"));
		craft(builder, "balance", slot("yin"), slot("yang"));
		ChemistryTree tree = build(builder);
		int yin = depth(tree, "yin");
		int yang = depth(tree, "yang");
		assertNotEquals(ChemistryTree.UNKNOWN, yin);
		assertNotEquals(ChemistryTree.UNKNOWN, yang);
		assertEquals(1, Math.abs(yin - yang));
		assertEquals(Math.max(yin, yang) + 1, depth(tree, "balance"));
		assertTrue(hasEdge(tree, "yin", "yang"));
		assertTrue(hasEdge(tree, "yang", "yin"));
	}

	@Test
	void recipesThatNeedTheirOwnProductAreNotWaysToMakeIt() {
		ViewerSnapshotBuilder builder = builder();
		craft(builder, "a", STICK);
		craft(builder, "b", slot("a"));
		craft(builder, "b", slot("b"), STICK);
		ChemistryTree tree = build(builder);
		assertEquals(1, tree.node("b").recipes());
		assertFalse(hasEdge(tree, "b", "b"));
	}

	@Test
	void contentWithoutRecipesIsARootAndFuelIsIgnored() {
		ViewerSnapshotBuilder builder = builder();
		craft(builder, "glow", slot("wand_made"));
		builder.recipe(new ViewerSnapshot.Recipe("fuel", ViewerSnapshotBuilder.FUEL, 0, 0,
				List.of(slot("coal_brick")), List.of(), 1600, 0, ""));
		ChemistryTree tree = build(builder, "lonely");
		assertEquals(0, depth(tree, "lonely"));
		assertEquals(0, depth(tree, "wand_made"));
		assertEquals(1, depth(tree, "glow"));
		assertEquals(-1, tree.indexOf("coal_brick"));
		assertEquals(3, tree.nodes().size());
	}

	@Test
	void layoutPutsDeeperBandsToTheRightWithoutOverlaps() {
		ChemistryTree tree = randomTree(400, 7);
		ChemistryTreeLayout layout = new ChemistryTreeLayout(tree);
		int[] maxX = new int[tree.maxDepth() + 1];
		int[] minX = new int[tree.maxDepth() + 1];
		Arrays.fill(minX, Integer.MAX_VALUE);
		Set<Long> cells = new HashSet<>();
		for (int node = 0; node < tree.nodes().size(); node++) {
			int depth = tree.nodes().get(node).depth();
			maxX[depth] = Math.max(maxX[depth], layout.x(node));
			minX[depth] = Math.min(minX[depth], layout.x(node));
			assertTrue(cells.add(((long) layout.x(node) << 32) | layout.y(node)), "two nodes share a spot");
			assertTrue(layout.x(node) + ChemistryTreeLayout.NODE <= layout.width());
			assertTrue(layout.y(node) + ChemistryTreeLayout.NODE <= layout.height());
		}
		for (int depth = 1; depth <= tree.maxDepth(); depth++) {
			if (minX[depth] == Integer.MAX_VALUE || minX[depth - 1] == Integer.MAX_VALUE) continue;
			assertTrue(maxX[depth - 1] + ChemistryTreeLayout.NODE < minX[depth], "band " + depth + " overlaps the one before");
		}
		// Tall bands wrap, so the drawing stays roughly as tall as the row limit allows.
		assertTrue(layout.height() <= (layout.rowLimit() + 1) * ChemistryTreeLayout.CELL_HEIGHT);
	}

	@Test
	void layoutKeepsChildrenInTheOrderOfTheirParents() {
		ViewerSnapshotBuilder builder = builder();
		String[] parents = {"p_d", "p_b", "p_a", "p_c"};
		for (String parent : parents) {
			craft(builder, parent, STICK);
			craft(builder, "child_of_" + parent, slot(parent));
		}
		ChemistryTree tree = build(builder);
		ChemistryTreeLayout layout = new ChemistryTreeLayout(tree);
		List<String> byParent = new ArrayList<>(List.of(parents));
		byParent.sort((left, right) -> Integer.compare(layout.y(tree.indexOf(left)), layout.y(tree.indexOf(right))));
		List<String> byChild = new ArrayList<>(List.of(parents));
		byChild.sort((left, right) -> Integer.compare(layout.y(tree.indexOf("child_of_" + left)),
				layout.y(tree.indexOf("child_of_" + right))));
		assertEquals(byParent, byChild);
	}

	@Test
	void aThousandInventionsBuildAndLayOutQuickly() {
		long start = System.nanoTime();
		ChemistryTree tree = randomTree(1000, 11);
		ChemistryTreeLayout layout = new ChemistryTreeLayout(tree);
		long millis = (System.nanoTime() - start) / 1_000_000;
		assertEquals(1000, tree.nodes().size());
		assertTrue(layout.width() > 0 && layout.height() > 0);
		assertTrue(millis < 2000, "took " + millis + " ms");
	}

	/** A world-like graph: a fifth made from vanilla, the rest from up to three earlier (or, rarely, later) inventions. */
	private static ChemistryTree randomTree(int size, long seed) {
		Random random = new Random(seed);
		ViewerSnapshotBuilder builder = builder();
		for (int node = 0; node < size; node++) {
			List<ViewerSnapshot.Slot> inputs = new ArrayList<>();
			inputs.add(STICK);
			if (node >= size / 5) {
				int ingredients = 1 + random.nextInt(3);
				for (int index = 0; index < ingredients; index++) inputs.add(slot("n" + random.nextInt(node)));
				if (random.nextInt(50) == 0) inputs.add(slot("n" + random.nextInt(size)));
			}
			craft(builder, "n" + node, inputs.toArray(ViewerSnapshot.Slot[]::new));
		}
		return build(builder);
	}
}
