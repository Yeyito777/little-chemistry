package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import io.netty.buffer.Unpooled;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/** Verification of a generated definition's native item components against the stack it will really make. */
public final class DynamicItemComponentsCheck {
	private DynamicItemComponentsCheck() {
	}

	/** Every problem at once, phrased for the model; empty when the components are coherent. */
	public static List<String> problems(DynamicContentType type, GeneratedContentSpec spec) {
		List<String> problems = new ArrayList<>();
		DynamicItemComponents components = spec.components();
		String source = spec.behaviorSource();
		boolean useCallbacks = DynamicBehaviorSource.supports(source, DynamicBehaviorCapability.ITEM_USE_TICK)
				|| DynamicBehaviorSource.supports(source, DynamicBehaviorCapability.ITEM_RELEASE);
		if (components.isEmpty()) {
			if (useCallbacks) {
				problems.add("ItemUseTickBehavior/ItemReleaseBehavior need component(DynamicContentObjects.USE, ...)");
			}
			return problems;
		}
		HolderLookup.Provider registries = DynamicRegistryAccess.serverOrCurrent();
		if (registries == null) return problems;
		DataComponentPatch patch = components.patch(registries);
		var added = patch.split().added();
		boolean ordinaryItem = type == DynamicContentType.ITEM && spec.item() != null
				&& !spec.item().heldType().isNativeProjectileWeapon();
		DynamicItemUse use = added.get(DynamicContentObjects.USE);
		if (use != null) {
			if (!ordinaryItem) problems.add("DynamicContentObjects.USE applies to ordinary (non-bow/crossbow) items only");
			if (spec.storage() != null || spec.fluid() != null) {
				problems.add("DynamicContentObjects.USE cannot combine with storage or a fluid bucket");
			}
			if (added.has(DataComponents.CONSUMABLE) || spec.item() != null && spec.item().food() != null) {
				problems.add("DynamicContentObjects.USE and CONSUMABLE/food both define what holding use does; keep one "
						+ "(CONSUMABLE for eaten or drunk items, USE for items that are not used up)");
			}
		} else if (useCallbacks) {
			problems.add("ItemUseTickBehavior/ItemReleaseBehavior need component(DynamicContentObjects.USE, ...)");
		}
		if (added.has(DynamicContentObjects.ITEM_BAR) && !ordinaryItem) {
			problems.add("DynamicContentObjects.ITEM_BAR applies to ordinary (non-bow/crossbow) items only");
		}
		if (added.has(DataComponents.GLIDER) && !added.has(DataComponents.EQUIPPABLE) && spec.armor() == null) {
			problems.add("GLIDER only works while worn: give the item an EQUIPPABLE slot or make it armor");
		}
		if (spec.armor() != null && added.get(DataComponents.EQUIPPABLE) instanceof
				net.minecraft.world.item.equipment.Equippable equippable
				&& equippable.slot() != spec.armor().slot().equipmentSlot()) {
			problems.add("Armor EQUIPPABLE must keep the armor's slot " + spec.armor().slot().equipmentSlot().getName());
		}
		if (problems.isEmpty()) problems.addAll(stackProblems(type, spec, registries));
		return problems;
	}

	/** Builds the real stack and proves it is valid, saveable, and synchronizable. */
	private static List<String> stackProblems(DynamicContentType type, GeneratedContentSpec spec,
			HolderLookup.Provider registries) {
		List<String> problems = new ArrayList<>();
		ItemStack stack;
		try {
			stack = DynamicContentObjects.createStack(probe(type, spec));
		} catch (RuntimeException failure) {
			problems.add("The stack could not be built with these components: " + failure.getMessage());
			return problems;
		}
		ItemStack.validateStrict(stack).error().ifPresent(error ->
				problems.add("The stack is invalid with these components: " + error.message()));
		ItemStack.CODEC.encodeStart(registries.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE), stack)
				.error().ifPresent(error -> problems.add("The stack cannot be saved: " + error.message()));
		if (registries instanceof RegistryAccess access) {
			RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), access);
			try {
				ItemStack.STREAM_CODEC.encode(buffer, stack);
				ItemStack decoded = ItemStack.STREAM_CODEC.decode(buffer);
				if (!ItemStack.isSameItemSameComponents(decoded, stack)) {
					problems.add("The stack does not reach clients unchanged");
				}
			} catch (RuntimeException failure) {
				problems.add("The stack cannot be sent to clients: " + failure.getMessage());
			} finally {
				buffer.release();
			}
		}
		return problems;
	}

	private static DynamicContentDefinition probe(DynamicContentType type, GeneratedContentSpec spec) {
		try {
			return probeDefinition(type, spec);
		} catch (java.io.IOException failure) {
			throw new IllegalArgumentException("Texture could not be rendered: " + failure.getMessage(), failure);
		}
	}

	/**
	 * The definition the stack is made from: every part of the spec that the definition checks against the behavior
	 * (a {@code TransportTickBehavior} needs its transport, for example) is carried; carriers that need a free catalog
	 * slot (alchemy, enchantment, natural form, realm, art) are left out, since they do not change the stack and verify
	 * checks them on their own.
	 */
	static DynamicContentDefinition probeDefinition(DynamicContentType type, GeneratedContentSpec spec)
			throws java.io.IOException {
		String hash = DynamicTextureAsset.sha256(spec.texture().renderPng());
		String armorHash = spec.armorDisplayTexture() == null ? null
				: DynamicTextureAsset.sha256(spec.armorDisplayTexture().renderPng());
		return new DynamicContentDefinition(type, "verify_probe", "Verify Probe", spec.description(),
				spec.rarityTier(), 0L, hash, spec.texture(), armorHash, spec.armorDisplayTexture(), spec.block(),
				spec.item(), spec.armor(), spec.behaviorSource(), spec.blockModel(), spec.customParticles(),
				spec.workstation(), spec.entity(), spec.entityModel(), spec.itemVisuals(), spec.storage(),
				spec.armorGeometry(), spec.fluid() == null ? null : spec.fluid().withSlot(0), spec.components(),
				null, spec.sounds(), spec.playerForm(), spec.abilities(), null, null, spec.renderFx(), spec.connections(),
				spec.transport(), spec.fx(), spec.weather(), spec.screens(), spec.progression(), null, null, spec.npc());
	}
}
