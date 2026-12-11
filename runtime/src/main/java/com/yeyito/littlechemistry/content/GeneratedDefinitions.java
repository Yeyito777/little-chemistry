package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.enchantment.DynamicEnchantmentSlots;
import com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec;
import com.yeyito.littlechemistry.worldgen.NaturalPool;
import com.yeyito.littlechemistry.worldgen.NaturalSlots;

import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Turns a generated spec into its {@link DynamicContentDefinition}: the one path both generation {@code verify} and the
 * server-thread commit use, so every check a commit makes (the definition's own constructor, rig bounds, render-effect
 * targets, texture hashes, catalog room for carrier slots, drop targets) has already run when {@code verify} succeeds.
 *
 * <p>{@link #check} binds carrier slots without reserving them (a dry run against a catalog snapshot); the content
 * manager's commit binds them for real through its own {@link Slots}.</p>
 */
public final class GeneratedDefinitions {
	private GeneratedDefinitions() {
	}

	/** Binds a new definition's carriers (fluid, effects and potions, enchantment, natural form) to free slots. */
	public interface Slots {
		DynamicFluidSpec fluid(DynamicFluidSpec fluid) throws IOException;

		DynamicAlchemy alchemy(DynamicAlchemy alchemy) throws IOException;

		DynamicEnchantmentSpec enchantment(DynamicEnchantmentSpec enchantment) throws IOException;

		DynamicWorldgenSpec worldgen(DynamicWorldgenSpec worldgen, DynamicContentType type, DynamicBlockProperties block,
				boolean workstationOrStorage) throws IOException;

		/** Binds a realm to a free dimension carrier (open-sky or enclosed pool). */
		default com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension(
				com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension) throws IOException {
			return dimension;
		}

		com.yeyito.littlechemistry.art.DynamicArtSpec art(com.yeyito.littlechemistry.art.DynamicArtSpec art)
				throws IOException;

		/** Binds a plain block ({@code withPlain}) to a free plain carrier; its own carrier when regenerated. */
		DynamicBlockProperties block(String name, DynamicBlockProperties block) throws IOException;
	}

	/** Rendered texture assets of a generated spec, checked against their declared hashes. */
	public record Assets(String textureHash, Map<String, byte[]> textures, byte[] armorDisplayTextureBytes,
			String armorDisplayTextureHash) {
	}

	/**
	 * Everything a commit checks before it touches the catalog, against {@code existing} and without reserving slots.
	 * The display name is the one the commit will use; it is not checked for being free (crafting renames on collision).
	 */
	public static DynamicContentDefinition check(DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			String requestedName, GeneratedContentSpec generated, Collection<DynamicContentDefinition> existing)
			throws IOException {
		validateRequest(type, requestedArmorSlot, generated, DynamicContentManager.normalizeIdentifier(
				DynamicContentManager.normalizeDisplayName(requestedName)), existing);
		return build(type, requestedName, generated, generated.behaviorSource(), 0L, assets(generated),
				dryRun(existing));
	}

	/** The armor slot a commit uses: the requested one, else the generated armor's own. */
	public static DynamicArmorSlot armorSlot(DynamicArmorSlot requested, GeneratedContentSpec generated) {
		if (requested != null) return requested;
		return generated.armor() == null ? null : generated.armor().slot();
	}

	static void validateRequest(DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			GeneratedContentSpec generated, String name, Collection<DynamicContentDefinition> existing) {
		if ((type == DynamicContentType.ARMOR) != (requestedArmorSlot != null)) {
			throw new IllegalArgumentException("Armor content must specify head, chest, leggings, or boots");
		}
		if ((type == DynamicContentType.BLOCK && generated.block() == null)
				|| (type == DynamicContentType.ITEM && generated.item() == null)
				|| (type == DynamicContentType.ARMOR && (generated.armor() == null
						|| generated.armor().slot() != requestedArmorSlot))
				|| (type == DynamicContentType.ENTITY && generated.entity() == null)) {
			throw new IllegalArgumentException("Generated properties do not match the requested content type");
		}
		if (generated.item() != null && generated.item().heldType().isNativeProjectileWeapon()) {
			generated.itemVisuals().requireCompleteFor(generated.item().heldType());
		}
		if (generated.block() != null) {
			Map<String, DynamicContentDefinition> byName = existing.stream().collect(
					Collectors.toUnmodifiableMap(DynamicContentDefinition::name, definition -> definition,
							(first, second) -> first));
			generated.block().drops().validateNewTargets(name, byName::get);
			com.yeyito.littlechemistry.crafting.WorkstationFamilies.validate(name, generated.workstation(), byName::get);
		}
	}

	/** Renders every texture asset once and checks each against the hash the spec declares. */
	static Assets assets(GeneratedContentSpec generated) throws IOException {
		Map<String, byte[]> textures = new HashMap<>();
		byte[] textureBytes = generated.texture().renderPng();
		String textureHash = DynamicTextureAsset.sha256(textureBytes);
		textures.put(textureHash, textureBytes);
		if (generated.blockModel() != null) {
			for (DynamicBlockTexture modelTexture : generated.blockModel().textures()) {
				put(textures, modelTexture, "Generated block model texture hash mismatch for " + modelTexture.id());
			}
			textureHash = generated.blockModel().particleTextureAsset().hash();
		}
		if (generated.entityModel() != null) {
			for (DynamicBlockTexture modelTexture : generated.entityModel().textures()) {
				put(textures, modelTexture, "Generated entity model texture hash mismatch for " + modelTexture.id());
			}
		}
		if (generated.armorGeometry() != null && generated.armorGeometry().skin() != null) {
			put(textures, generated.armorGeometry().skin(), "Generated armor rig skin hash mismatch");
		}
		for (DynamicParticleDefinition particle : generated.customParticles()) {
			for (DynamicParticleFrame frame : particle.frames()) {
				byte[] bytes = frame.texture().renderPng();
				String actualHash = DynamicTextureAsset.sha256(bytes);
				if (!actualHash.equals(frame.textureHash())) {
					throw new IOException("Generated custom particle texture hash mismatch for " + particle.id());
				}
				textures.put(actualHash, bytes);
			}
		}
		if (generated.itemVisuals().heldModel() != null) {
			put(textures, generated.itemVisuals().heldModel().skin(), "Generated held model skin hash mismatch");
		}
		if (generated.playerForm() != null) {
			for (DynamicBlockTexture formTexture : generated.playerForm().textures()) {
				put(textures, formTexture, "Generated player form texture hash mismatch for " + formTexture.id());
			}
		}
		for (DynamicItemTexture state : generated.itemVisuals().states()) {
			byte[] bytes = state.texture().renderPng();
			String actualHash = DynamicTextureAsset.sha256(bytes);
			if (!actualHash.equals(state.hash())) {
				throw new IOException("Generated item visual texture hash mismatch for " + state.id());
			}
			textures.put(actualHash, bytes);
		}
		if (generated.armorDisplayTexture() != null) {
			for (var state : generated.armorDisplayTexture().states()) textures.put(state.hash(), state.sheet().renderPng());
		}
		byte[] armorDisplayBytes = generated.armorDisplayTexture() == null
				? null : generated.armorDisplayTexture().renderPng();
		String armorDisplayHash = armorDisplayBytes == null ? null : DynamicTextureAsset.sha256(armorDisplayBytes);
		return new Assets(textureHash, textures, armorDisplayBytes, armorDisplayHash);
	}

	private static void put(Map<String, byte[]> textures, DynamicBlockTexture texture, String mismatch)
			throws IOException {
		byte[] bytes = texture.texture().renderPng();
		String actualHash = DynamicTextureAsset.sha256(bytes);
		if (!actualHash.equals(texture.hash())) throw new IOException(mismatch);
		textures.put(actualHash, bytes);
	}

	/** Constructs the definition exactly as a commit does, binding carriers through {@code slots}. */
	static DynamicContentDefinition build(DynamicContentType type, String requestedName, GeneratedContentSpec generated,
			String behaviorSource, long textureSeed, Assets assets, Slots slots) throws IOException {
		// Flickering coplanar faces and stretched uvs are fixed here, so verify, preview and commit all see the fix.
		var repaired = DynamicBlockModelRepair.repair(generated);
		generated = repaired.value();
		if (repaired.report().changed()) {
			com.yeyito.littlechemistry.runtime.Engine.LOGGER.info("Repaired the block model of {}: {} flickering faces, "
					+ "{} stretched faces", requestedName, repaired.report().zFightPairs(),
					repaired.report().stretchedFaces());
		}
		String displayName = DynamicContentManager.normalizeDisplayName(requestedName);
		String name = DynamicContentManager.normalizeIdentifier(displayName);
		boolean workstationOrStorage = generated.workstation() != null || generated.storage() != null;
		DynamicContentDefinition definition = new DynamicContentDefinition(
				type,
				name,
				displayName,
				generated.description(),
				generated.rarityTier(),
				textureSeed,
				assets.textureHash(),
				generated.texture(),
				assets.armorDisplayTextureHash(),
				generated.armorDisplayTexture(),
				slots.block(name, generated.block()),
				generated.item(),
				generated.armor(),
				behaviorSource,
				generated.blockModel(),
				generated.customParticles(),
				generated.workstation(),
				generated.entity(),
				generated.entityModel(),
				generated.itemVisuals(),
				generated.storage(),
				generated.armorGeometry(),
				slots.fluid(generated.fluid()),
				generated.components(),
				slots.alchemy(generated.alchemy()),
				generated.sounds(),
				generated.playerForm(),
				generated.abilities(),
				slots.enchantment(generated.enchantment()),
				slots.worldgen(generated.worldgen(), type, generated.block(), workstationOrStorage),
				generated.renderFx(),
				generated.connections(),
				generated.transport(),
				generated.fx(),
				generated.weather(),
				themed(generated),
				generated.progression(),
				slots.dimension(generated.dimension()),
				slots.art(generated.art()),
				generated.npc()
		);
		if (definition.fluid() == null && generated.fluid() != null) {
			throw new IllegalStateException("Generated fluid was not carried into its definition");
		}
		if (definition.npc() == null && generated.npc() != null) {
			throw new IllegalStateException("Generated NPC persona was not carried into its definition");
		}
		if (definition.enchantment() == null && generated.enchantment() != null) {
			throw new IllegalStateException("Generated enchantment was not carried into its definition");
		}
		if (definition.progression() == null && generated.progression() != null) {
			throw new IllegalStateException("Generated progression was not carried into its definition");
		}
		if (definition.art() == null && generated.art() != null && !generated.art().isEmpty()) {
			throw new IllegalStateException("Generated paintings and banner patterns were not carried into their definition");
		}
		return definition;
	}

	/** New content's screens get the host's default theme unless they chose one (old catalog entries keep theirs). */
	static com.yeyito.littlechemistry.screen.DynamicScreenSpec themed(GeneratedContentSpec generated) {
		var spec = generated.screens();
		if (spec != null) return spec.withDefaultTheme();
		String theme = com.yeyito.littlechemistry.screen.ScreenTheme.defaultForNew();
		if (generated.workstation() == null || theme == null) return null;
		return com.yeyito.littlechemistry.screen.DynamicScreenSpec.create().withTheme(theme);
	}

	static String fluidsFull() {
		return "This world already has " + DynamicFluidSpec.SLOTS
				+ " generated fluids; delete one before inventing another";
	}

	static String alchemyFull(DynamicAlchemySlots.Pool pool, int count) {
		return "This world has no " + count + " free generated " + pool.name().toLowerCase(java.util.Locale.ROOT)
				+ " carriers (of " + pool.size() + "); delete some before inventing more";
	}

	/** Slots chosen the way a commit would choose them when no released list reorders them; nothing is written. */
	public static Slots dryRun(Collection<DynamicContentDefinition> existing) {
		List<DynamicContentDefinition> catalog = List.copyOf(existing);
		return new Slots() {
			@Override
			public DynamicBlockProperties block(String name, DynamicBlockProperties block) throws IOException {
				return com.yeyito.littlechemistry.plain.PlainSlots.assign(name, block, catalog, null);
			}

			@Override
			public DynamicFluidSpec fluid(DynamicFluidSpec fluid) {
				if (fluid == null) return null;
				int slot = DynamicFluidSlots.choose(catalog, List.of());
				if (slot < 0) throw new IllegalArgumentException(fluidsFull());
				return fluid.withSlot(slot);
			}

			@Override
			public DynamicAlchemy alchemy(DynamicAlchemy alchemy) {
				if (alchemy == null || alchemy.isEmpty()) return null;
				return alchemy.withSlots(take(DynamicAlchemySlots.Pool.EFFECT, alchemy.effects().size()),
						take(DynamicAlchemySlots.Pool.POTION, alchemy.potions().size()));
			}

			private List<Integer> take(DynamicAlchemySlots.Pool pool, int count) {
				if (count == 0) return List.of();
				List<Integer> slots = DynamicAlchemySlots.choose(catalog, pool, List.of(), count);
				if (slots == null) throw new IllegalArgumentException(alchemyFull(pool, count));
				return slots;
			}

			@Override
			public DynamicEnchantmentSpec enchantment(DynamicEnchantmentSpec enchantment) {
				if (enchantment == null) return null;
				int slot = DynamicEnchantmentSlots.choose(catalog, List.of());
				if (slot < 0) {
					throw new IllegalArgumentException("This world already has " + DynamicEnchantmentSpec.SLOTS
							+ " generated enchantments; delete one before inventing another");
				}
				return enchantment.withSlot(slot);
			}

			@Override
			public DynamicWorldgenSpec worldgen(DynamicWorldgenSpec spec, DynamicContentType type,
					DynamicBlockProperties block, boolean workstationOrStorage) {
				if (spec == null || spec.isEmpty()) return null;
				if (!spec.needsSlot(type, block, workstationOrStorage)) return spec.withSlot(-1);
				NaturalPool pool = DynamicWorldgenSpec.poolFor(block, workstationOrStorage);
				Set<Integer> used = new HashSet<>();
				for (DynamicContentDefinition definition : catalog) {
					if (NaturalSlots.pool(definition) == pool) used.add(definition.worldgen().slot());
				}
				for (int slot = 0; slot < DynamicWorldgenSpec.SLOTS; slot++) {
					if (!used.contains(slot)) return spec.withSlot(slot);
				}
				throw new IllegalArgumentException("This world already has " + DynamicWorldgenSpec.SLOTS + " natural "
						+ (pool == NaturalPool.CUBE ? "full-cube" : "plant") + " blocks; delete one before inventing another");
			}

			@Override
			public com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension(
					com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension) {
				if (dimension == null) return null;
				int slot = com.yeyito.littlechemistry.dimension.RealmSlots.choose(catalog, dimension.openSky(), List.of());
				if (slot < 0) throw new IllegalArgumentException(com.yeyito.littlechemistry.dimension.RealmSlots.full(dimension.openSky()));
				return dimension.withSlot(slot);
			}

			@Override
			public com.yeyito.littlechemistry.art.DynamicArtSpec art(com.yeyito.littlechemistry.art.DynamicArtSpec art) {
				return com.yeyito.littlechemistry.art.DynamicArtSlots.assignDryRun(catalog, art);
			}
		};
	}
}
