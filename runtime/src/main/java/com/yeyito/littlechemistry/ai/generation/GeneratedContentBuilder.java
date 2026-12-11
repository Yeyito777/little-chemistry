package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicArmorDisplayTextureSpec;
import com.yeyito.littlechemistry.content.DynamicArmorGeometry;
import com.yeyito.littlechemistry.content.DynamicArmorProperties;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicEntityProperties;
import com.yeyito.littlechemistry.content.DynamicHeldModel;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemVisuals;
import com.yeyito.littlechemistry.content.DynamicParticleDefinition;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicRenderFx;
import com.yeyito.littlechemistry.content.DynamicStorageSpec;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.util.List;

/** A composable convenience builder available to world-authored generated Java. */
public final class GeneratedContentBuilder {
	private com.yeyito.littlechemistry.screen.DynamicScreenSpec screens;
	private DynamicTextureSpec texture;
	private DynamicBlockProperties block;
	private DynamicItemProperties item;
	private DynamicArmorProperties armor;
	private DynamicArmorDisplayTextureSpec armorDisplayTexture;
	private DynamicBlockModel blockModel;
	private DynamicRarity rarity;
	private String description = "";
	private List<DynamicParticleDefinition> particles = List.of();
	private DynamicWorkstationSpec workstation;
	private DynamicEntityProperties entity;
	private DynamicEntityModel entityModel;
	private DynamicItemVisuals itemVisuals = DynamicItemVisuals.NONE;
	private DynamicStorageSpec storage;
	private DynamicArmorGeometry armorGeometry;
	private DynamicHeldModel heldModel;
	private DynamicFluidSpec fluid;
	private com.yeyito.littlechemistry.content.DynamicEnchantmentSpec enchantment;
	private List<com.yeyito.littlechemistry.sound.DynamicSound> sounds = List.of();
	private com.yeyito.littlechemistry.content.DynamicAlchemy alchemy = com.yeyito.littlechemistry.content.DynamicAlchemy.NONE;
	private com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities;
	private net.minecraft.core.component.DataComponentPatch.Builder components;
	private com.yeyito.littlechemistry.transport.DynamicBlockConnections connections;
	private com.yeyito.littlechemistry.transport.DynamicTransportSpec transport;
	private DynamicRenderFx renderFx = DynamicRenderFx.NONE;
	private com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx;
	private com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension;
	private com.yeyito.littlechemistry.npc.DynamicNpcSpec npc;
	private com.yeyito.littlechemistry.content.DynamicPlayerForm playerForm;
	private com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen;
	private com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression;
	private com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather;
	private com.yeyito.littlechemistry.art.DynamicArtSpec art = com.yeyito.littlechemistry.art.DynamicArtSpec.NONE;

	private GeneratedContentBuilder() {
	}

	public static GeneratedContentBuilder create() {
		return new GeneratedContentBuilder();
	}

	public GeneratedContentBuilder texture(DynamicTextureSpec value) { texture = value; return this; }
	public GeneratedContentBuilder block(DynamicBlockProperties value) { block = value; return this; }
	public GeneratedContentBuilder item(DynamicItemProperties value) { item = value; return this; }
	public GeneratedContentBuilder armor(DynamicArmorProperties value) { armor = value; return this; }
	public GeneratedContentBuilder armorDisplayTexture(DynamicArmorDisplayTextureSpec value) {
		armorDisplayTexture = value;
		return this;
	}
	public GeneratedContentBuilder blockModel(DynamicBlockModel value) { blockModel = value; return this; }
	public GeneratedContentBuilder rarity(DynamicRarity value) { rarity = value; return this; }
	/** Tooltip text, at most 200 characters (wrapped in game); say how to use the content, including controls. */
	public GeneratedContentBuilder description(String value) { description = value; return this; }
	public GeneratedContentBuilder particles(List<DynamicParticleDefinition> value) { particles = value; return this; }
	public GeneratedContentBuilder workstation(DynamicWorkstationSpec value) { workstation = value; return this; }
	public GeneratedContentBuilder entity(DynamicEntityProperties value) { entity = value; return this; }
	public GeneratedContentBuilder entityModel(DynamicEntityModel value) { entityModel = value; return this; }
	public GeneratedContentBuilder itemVisuals(DynamicItemVisuals value) { itemVisuals = value; return this; }
	public GeneratedContentBuilder storage(DynamicStorageSpec value) { storage = value; return this; }
	public GeneratedContentBuilder armorGeometry(DynamicArmorGeometry value) { armorGeometry = value; return this; }
	/** Optional 3D model shown in hands, on the ground and in frames; the inventory keeps the icon unless it opts in. */
	public GeneratedContentBuilder heldModel(DynamicHeldModel value) { heldModel = value; return this; }
	/** Makes this item a bucket of a real placeable fluid (see the fluid contract). */
	public GeneratedContentBuilder fluid(DynamicFluidSpec value) { fluid = value; return this; }
	/** Joins this block to its neighbours with per-face model parts (see the connections contract). */
	public GeneratedContentBuilder connections(com.yeyito.littlechemistry.transport.DynamicBlockConnections value) {
		connections = value;
		return this;
	}
	/** Energy, fluid, and item transport: conduits, buffers, and ports (see the transport contract). */
	public GeneratedContentBuilder transport(com.yeyito.littlechemistry.transport.DynamicTransportSpec value) {
		transport = value;
		return this;
	}

	/** AI-authored sounds (see the sounds contract), usually {@code DynamicSound.fromJson("sounds/<id>/x.json")}. */
	public GeneratedContentBuilder sounds(com.yeyito.littlechemistry.sound.DynamicSound... value) {
		sounds = List.of(value);
		return this;
	}
	public GeneratedContentBuilder sounds(List<com.yeyito.littlechemistry.sound.DynamicSound> value) {
		sounds = List.copyOf(value);
		return this;
	}
	/** Invents a status effect this content owns (see the effects contract); call once per effect. */
	public GeneratedContentBuilder effect(com.yeyito.littlechemistry.content.DynamicEffectSpec value) {
		alchemy = alchemy.withEffect(value);
		return this;
	}
	/** Invents a brewable potion type this content owns (see the effects contract); call once per potion. */
	/** A named modifier this content defines (contract {@code modifiers.md}); up to 4. */
	public GeneratedContentBuilder modifier(com.yeyito.littlechemistry.modifier.DynamicModifierSpec value) {
		alchemy = alchemy.withModifier(value);
		return this;
	}

	public GeneratedContentBuilder potion(com.yeyito.littlechemistry.content.DynamicPotionSpec value) {
		alchemy = alchemy.withPotion(value);
		return this;
	}
	/** Abilities on keys or use, per-player meters, and built-in HUD pieces (see the abilities contract). */
	public GeneratedContentBuilder abilities(com.yeyito.littlechemistry.ability.DynamicAbilitySpec value) {
		abilities = value;
		return this;
	}
	/** Makes this item the tome of a real enchantment (see the enchantment contract). */
	public GeneratedContentBuilder enchantment(com.yeyito.littlechemistry.content.DynamicEnchantmentSpec value) {
		enchantment = value;
		return this;
	}

	/**
	 * Puts a native Minecraft data component on every stack of this content (see the item contract): e.g.
	 * {@code DataComponents.GLIDER}, {@code CONSUMABLE}, {@code USE_REMAINDER}, {@code DAMAGE_RESISTANT},
	 * {@code ATTRIBUTE_MODIFIERS}, {@code EQUIPPABLE}, {@code BLOCKS_ATTACKS}, or Little Chemistry's
	 * {@code DynamicContentObjects.USE}, {@code ITEM_BAR}, and {@code ITEM_TAGS}.
	 */
	public <T> GeneratedContentBuilder component(net.minecraft.core.component.DataComponentType<T> type, T value) {
		if (components == null) components = net.minecraft.core.component.DataComponentPatch.builder();
		components.set(type, value);
		return this;
	}

	/** Removes a component the engine would otherwise give the stack (for example a tool's default block transformer). */
	public <T> GeneratedContentBuilder removeComponent(net.minecraft.core.component.DataComponentType<T> type) {
		if (components == null) components = net.minecraft.core.component.DataComponentPatch.builder();
		components.remove(type);
		return this;
	}

	/** Changes how the player looks and moves while held, used, worn, or granted (see the players contract). */
	public GeneratedContentBuilder playerForm(com.yeyito.littlechemistry.content.DynamicPlayerForm value) {
		playerForm = value;
		return this;
	}

	/** Makes it occur in the world on its own: ores, patches, growth, structures, spawns (see the worldgen contract). */
	public GeneratedContentBuilder worldgen(com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec value) { worldgen = value; return this; }

	/** Glow layers, texture animations, and beam/arc/rope/trail styles (see the renderfx contract). */
	public GeneratedContentBuilder renderFx(DynamicRenderFx value) { renderFx = value; return this; }
	/** Camera/screen effects and carried light (see the screen-fx contract). */
	public GeneratedContentBuilder fx(com.yeyito.littlechemistry.screenfx.DynamicFxSpec value) { fx = value; return this; }
	/** Invented weather events and sky objects (see the weather contract). */
	public GeneratedContentBuilder weather(com.yeyito.littlechemistry.weather.DynamicWeatherSpec value) { weather = value; return this; }

	/** Screens, world text/image displays, and a written book (see the screens contract). */
	public GeneratedContentBuilder screens(com.yeyito.littlechemistry.screen.DynamicScreenSpec value) { screens = value; return this; }

	/** Plugs it into progression: villager trades, an invented profession, loot, advancements (progression.md), quests (quests.md). */
	public GeneratedContentBuilder progression(com.yeyito.littlechemistry.progression.DynamicProgressionSpec value) {
		progression = value;
		return this;
	}

	/** Opens a whole new dimension (a realm) reached by portal or behavior code (see the dimension contract). */
	public GeneratedContentBuilder dimension(com.yeyito.littlechemistry.dimension.DynamicDimensionSpec value) { dimension = value; return this; }

	/** Adds an AI-painted painting variant this item places (see the art contract). */
	public GeneratedContentBuilder painting(com.yeyito.littlechemistry.art.DynamicPaintingSpec value) {
		art = art.withPainting(value);
		return this;
	}

	/** Adds a banner pattern this item provides in the loom (see the art contract). */
	public GeneratedContentBuilder bannerPattern(com.yeyito.littlechemistry.art.DynamicBannerPatternSpec value) {
		art = art.withPattern(value);
		return this;
	}

	/** Makes this entity a character players talk to (see the npc contract). */
	public GeneratedContentBuilder npc(com.yeyito.littlechemistry.npc.DynamicNpcSpec value) { npc = value; return this; }

	public GeneratedContentSpec build(String behaviorSource) {
		DynamicItemVisuals visuals = heldModel == null ? itemVisuals : itemVisuals.withHeldModel(heldModel);
		return new GeneratedContentSpec(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel,
				rarity, description, particles, workstation, entity, entityModel, visuals, storage, armorGeometry, fluid,
				components == null ? com.yeyito.littlechemistry.content.DynamicItemComponents.NONE
						: com.yeyito.littlechemistry.content.DynamicItemComponents.encode(components.build(),
								com.yeyito.littlechemistry.content.DynamicRegistryAccess.serverOrCurrent()),
				alchemy, sounds, playerForm,
				abilities, enchantment, worldgen, renderFx, connections, transport, fx, weather, screens, progression, dimension, art, npc);
	}
}
