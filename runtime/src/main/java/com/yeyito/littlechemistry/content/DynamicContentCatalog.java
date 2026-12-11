package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.runtime.Engine;
import net.minecraft.resources.Identifier;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The definitions currently visible to this process. On a dedicated server the
 * server manager owns this snapshot; on a client it is replaced by sync packets.
 */
public final class DynamicContentCatalog {
	private static final Snapshot EMPTY = new Snapshot(List.of(), Map.of());
	private static volatile Snapshot visible = EMPTY;

	private DynamicContentCatalog() {
	}

	public static List<DynamicContentDefinition> definitions() {
		return visible.definitions();
	}

	public static void replace(List<DynamicContentDefinition> definitions) {
		List<DynamicContentDefinition> ordered = definitions.stream()
				.sorted(Comparator.comparing(DynamicContentDefinition::type)
						.thenComparing(DynamicContentDefinition::name))
				.toList();
		Map<String, DynamicContentDefinition> byName = ordered.stream().collect(Collectors.toUnmodifiableMap(
				DynamicContentDefinition::name,
				Function.identity()
		));
		visible = new Snapshot(ordered, byName);
		com.yeyito.littlechemistry.fluid.DynamicFluids.rebind(ordered);
		com.yeyito.littlechemistry.effect.DynamicEffects.rebind(ordered);
		com.yeyito.littlechemistry.modifier.ModifierRegistry.rebind(ordered);
		com.yeyito.littlechemistry.enchantment.DynamicEnchantments.rebind(ordered);
		com.yeyito.littlechemistry.worldgen.NaturalWorldgen.rebind(ordered);
		com.yeyito.littlechemistry.plain.PlainBlocks.rebind(ordered);
		com.yeyito.littlechemistry.progression.ProgressionIndex.rebind(ordered);
		com.yeyito.littlechemistry.dimension.DynamicDimensions.rebind(ordered);
		com.yeyito.littlechemistry.art.DynamicArt.rebind(ordered);
	}

	public static DynamicContentDefinition find(String name) {
		return visible.definitionsByName().get(name);
	}

	/**
	 * Content by id: the engine namespace ({@code little_chemistry:<name>}, what stacks and blocks carry) or the
	 * namespace of the host that owns it ({@code backrooms:<name>}). Names are unique across hosts.
	 */
	public static DynamicContentDefinition find(Identifier id) {
		if (id == null) return null;
		DynamicContentDefinition definition = visible.definitionsByName().get(id.getPath());
		if (definition == null) return null;
		String namespace = id.getNamespace();
		return Engine.NAMESPACE.equals(namespace) || definition.host().equals(namespace) ? definition : null;
	}

	public static void clear() {
		visible = EMPTY;
		com.yeyito.littlechemistry.fluid.DynamicFluids.rebind(java.util.List.of());
		com.yeyito.littlechemistry.effect.DynamicEffects.rebind(java.util.List.of());
		com.yeyito.littlechemistry.modifier.ModifierRegistry.rebind(java.util.List.of());
		com.yeyito.littlechemistry.enchantment.DynamicEnchantments.rebind(java.util.List.of());
		com.yeyito.littlechemistry.worldgen.NaturalWorldgen.clear();
		com.yeyito.littlechemistry.plain.PlainBlocks.clear();
		com.yeyito.littlechemistry.progression.ProgressionIndex.rebind(java.util.List.of());
		com.yeyito.littlechemistry.dimension.DynamicDimensions.rebind(java.util.List.of());
		com.yeyito.littlechemistry.art.DynamicArt.rebind(java.util.List.of());
	}

	private record Snapshot(List<DynamicContentDefinition> definitions,
			Map<String, DynamicContentDefinition> definitionsByName) {
	}
}
