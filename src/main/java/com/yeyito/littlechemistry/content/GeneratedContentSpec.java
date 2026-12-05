package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;

import java.util.List;

public record GeneratedContentSpec(
		DynamicTextureSpec texture,
		DynamicBlockProperties block,
		DynamicItemProperties item,
		DynamicArmorProperties armor,
		DynamicArmorDisplayTextureSpec armorDisplayTexture,
		String behaviorSource,
		DynamicBlockModel blockModel,
		DynamicRarity rarityTier,
		String description,
		List<DynamicParticleDefinition> customParticles,
		DynamicWorkstationSpec workstation,
		DynamicEntityProperties entity,
		DynamicEntityModel entityModel,
		DynamicItemVisuals itemVisuals,
		DynamicStorageSpec storage,
		DynamicArmorGeometry armorGeometry,
		DynamicFluidSpec fluid,
		DynamicItemComponents components,
		DynamicAlchemy alchemy,
		List<com.yeyito.littlechemistry.sound.DynamicSound> sounds,
		DynamicPlayerForm playerForm,
		com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities,
		DynamicEnchantmentSpec enchantment,
		com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen,
		DynamicRenderFx renderFx,
		com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
		com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
		com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
		com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
		com.yeyito.littlechemistry.screen.DynamicScreenSpec screens,
		com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression,
		com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension,
		com.yeyito.littlechemistry.art.DynamicArtSpec art,
		com.yeyito.littlechemistry.npc.DynamicNpcSpec npc
) {
	/** Compatibility constructor for generated source written before talking NPCs. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
			com.yeyito.littlechemistry.screen.DynamicScreenSpec screens,
			com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression,
			com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension,
			com.yeyito.littlechemistry.art.DynamicArtSpec art) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, progression, dimension, art, null);
	}

	/** Compatibility constructor for generated source written before invented paintings and banner patterns. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
			com.yeyito.littlechemistry.screen.DynamicScreenSpec screens,
			com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression,
			com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, progression, dimension, null);
	}

	/** Compatibility constructor for generated source written before realms (AI-invented dimensions). */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
			com.yeyito.littlechemistry.screen.DynamicScreenSpec screens,
			com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, progression, null);
	}

	/** Compatibility constructor for generated source written before trades, loot, advancements, and quests. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
			com.yeyito.littlechemistry.screen.DynamicScreenSpec screens) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, null);
	}

	/** Compatibility constructor for generated source written before generated screens and world displays. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, null);
	}

	/** Compatibility constructor for generated source written before invented weather. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, null);
	}

	/** Compatibility constructor for generated source written before screen effects and carried light. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections, com.yeyito.littlechemistry.transport.DynamicTransportSpec transport) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				null);
	}

	/** Compatibility constructor for generated source written before block connections and transport. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, null, null, null);
	}

	/** Compatibility constructor for generated source written before render effects. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, null);
	}

	/** Compatibility constructor for generated source written before natural world generation. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, null);
	}

	/** Compatibility constructor for generated source written before generated enchantments. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, null, null);
	}

	/** Compatibility constructor for generated source written before abilities, meters, and HUD pieces. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds, DynamicPlayerForm playerForm) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, null);
	}

	/** Compatibility constructor for generated source written before player forms. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy,
			List<com.yeyito.littlechemistry.sound.DynamicSound> sounds) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, null);
	}

	/** Compatibility constructor for generated source written before AI-authored sounds. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components, DynamicAlchemy alchemy) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, List.of());
	}

	/** Compatibility constructor for generated source written before invented effects and potions. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid,
			DynamicItemComponents components) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, (DynamicAlchemy) null);
	}

	/** Compatibility constructor for generated source written before native item components. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry, DynamicFluidSpec fluid) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				DynamicItemComponents.NONE);
	}

	/** Compatibility constructor for generated source written before generated fluids. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, null, null);
	}

	/** Compatibility constructor for generated source written before authored equipment geometry. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals,
			DynamicStorageSpec storage) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, null, null);
	}

	/** Compatibility constructor for generated source written before native storage. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel, DynamicItemVisuals itemVisuals) {
		this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel, rarityTier, description,
				customParticles, workstation, entity, entityModel, itemVisuals, null);
	}

	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, String behaviorSource) {
			this(texture, block, item, null, null, behaviorSource, null,
						DynamicRarity.fromProperties(block, item, null), "", List.of(), null, null, null,
						DynamicItemVisuals.NONE, null);
	}

	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource) {
			this(texture, block, item, armor, armorDisplayTexture, behaviorSource, null,
						DynamicRarity.fromProperties(block, item, armor), "", List.of(), null, null, null,
						DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for callers predating generated descriptions. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel) {
			this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel,
						DynamicRarity.fromProperties(block, item, armor), "", List.of(), null, null, null,
						DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for callers predating generated custom particles. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description) {
			this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel,
						rarityTier, description, List.of(), null, null, null, DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for callers predating optional workstation blocks. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles) {
			this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel,
						rarityTier, description, customParticles, null, null, null, DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for workstation-aware callers predating generated entities. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation) {
			this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel,
						rarityTier, description, customParticles, workstation, null, null, DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for generated entities from the standalone entity subsystem. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			DynamicEntityProperties entity, DynamicEntityModel entityModel) {
			this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel,
						rarityTier, description, List.of(), null, entity, entityModel, DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for generated source written before stateful projectile artwork. */
	public GeneratedContentSpec(DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, String behaviorSource,
			DynamicBlockModel blockModel, DynamicRarity rarityTier, String description,
			List<DynamicParticleDefinition> customParticles, DynamicWorkstationSpec workstation,
			DynamicEntityProperties entity, DynamicEntityModel entityModel) {
			this(texture, block, item, armor, armorDisplayTexture, behaviorSource, blockModel,
					rarityTier, description, customParticles, workstation, entity, entityModel, DynamicItemVisuals.NONE, null);
	}

	public GeneratedContentSpec {
		// A block's primary texture is by definition its model's particle texture: derive it instead of rejecting a
		// mismatch (the third most common verify failure in the Dec 2026 audit).
		if (block != null && blockModel != null && blockModel.findTexture(blockModel.particleTexture()) != null) {
			texture = blockModel.particleTextureAsset().texture();
		}
		if (texture == null) {
			throw new IllegalArgumentException("Generated content requires a texture");
		}
		int propertyKinds = (block == null ? 0 : 1) + (item == null ? 0 : 1)
				+ (armor == null ? 0 : 1) + (entity == null ? 0 : 1);
		if (propertyKinds != 1) {
			throw new IllegalArgumentException("Generated content must contain exactly one property kind");
		}
		if (rarityTier == null) throw new IllegalArgumentException("Generated content requires a rarity");
		if (alchemy != null && alchemy.isEmpty()) alchemy = null;
		itemVisuals = itemVisuals == null ? DynamicItemVisuals.NONE : itemVisuals;
		components = components == null ? DynamicItemComponents.NONE : components;
		renderFx = renderFx == null ? DynamicRenderFx.NONE : renderFx;
		fx = fx == null ? com.yeyito.littlechemistry.screenfx.DynamicFxSpec.NONE : fx;
		fx.validateFor(block != null ? DynamicContentType.BLOCK : entity != null ? DynamicContentType.ENTITY
				: armor != null ? DynamicContentType.ARMOR : DynamicContentType.ITEM, fluid != null);
		com.yeyito.littlechemistry.npc.NpcVerification.validateFor(npc, entity != null ? DynamicContentType.ENTITY
				: DynamicContentType.ITEM, entity);
		if (item == null) {
			if (!itemVisuals.isEmpty()) throw new IllegalArgumentException("Only generated items may have item visual states");
		} else {
			itemVisuals.validateFor(item.heldType());
			for (DynamicItemTexture state : itemVisuals.states()) {
				if (state.texture().equals(texture)) {
					throw new IllegalArgumentException("Item visual states must differ from the base texture");
				}
			}
		}
		customParticles = DynamicParticleDefinition.validateLibrary(customParticles);
		DynamicContentType soundType = block != null ? DynamicContentType.BLOCK : item != null ? DynamicContentType.ITEM
				: armor != null ? DynamicContentType.ARMOR : DynamicContentType.ENTITY;
		sounds = com.yeyito.littlechemistry.sound.DynamicSound.validateLibrary(sounds, soundType,
				entity != null && entity.vehicle() != null, fluid != null);
		if (workstation != null && block == null) {
			throw new IllegalArgumentException("Only generated blocks may define a workstation");
		}
		if (storage != null) {
			if (armor != null || entity != null || (block == null && item == null)) {
				throw new IllegalArgumentException("Only ordinary generated items or blocks may define storage");
			}
			if (workstation != null) {
				throw new IllegalArgumentException("A workstation already owns its machine inventory and cannot also define storage");
			}
			if (item != null && (item.itemType() != DynamicItemType.ITEM || item.heldType() != DynamicHeldType.REGULAR
					|| item.maxStack() != 1 || item.food() != null || item.placement() != null)) {
				throw new IllegalArgumentException(
						"Portable storage must be an ordinary regular-held, non-food, non-placeable item with maxStack 1");
			}
		}
		if ((connections != null || transport != null) && block == null) {
			throw new IllegalArgumentException("Only a generated block may declare connections or transport");
		}
		if (fluid != null) {
			if (item == null) throw new IllegalArgumentException("Only a generated item (the bucket) may carry a fluid");
			DynamicContentDefinition.requireBucketItem(item, storage);
		}
		if (abilities != null) abilities = abilities.isEmpty() ? null : abilities.validate();
		if (enchantment != null) {
			if (item == null) throw new IllegalArgumentException("Only a generated item (the tome) may define an enchantment");
			DynamicContentDefinition.requireTomeItem(item, storage, fluid);
		}
		if (art != null && art.isEmpty()) art = null;
		if (art != null) {
			if (item == null) throw new IllegalArgumentException("Only a generated item may define paintings or banner patterns");
			if (!art.paintings().isEmpty() && (item.placement() != null || storage != null || fluid != null)) {
				throw new IllegalArgumentException("An item that places a painting cannot also place a block, store items, "
						+ "or carry a fluid");
			}
			for (var painting : art.paintings()) {
				if (painting.slot() != -1) throw new IllegalArgumentException("Leave painting slots -1; the engine assigns them");
			}
			for (var pattern : art.patterns()) {
				if (pattern.slot() != -1) throw new IllegalArgumentException("Leave banner pattern slots -1; the engine assigns them");
			}
		}
		if (worldgen != null && worldgen.isEmpty()) worldgen = null;
		if (dimension != null && dimension.slot() != -1) {
			throw new IllegalArgumentException("Leave the realm slot -1; the engine assigns it");
		}
		if (dimension != null) dimension.requireComplete();
		if (weather != null && weather.isEmpty()) weather = null;
		screens = com.yeyito.littlechemistry.screen.ScreenRules.forDefinition(screens, block != null
				? DynamicContentType.BLOCK : entity != null ? DynamicContentType.ENTITY
				: armor != null ? DynamicContentType.ARMOR : DynamicContentType.ITEM);
		if (worldgen != null) {
			worldgen.validateFor(block != null ? DynamicContentType.BLOCK : entity != null ? DynamicContentType.ENTITY
					: armor != null ? DynamicContentType.ARMOR : DynamicContentType.ITEM, block, entity,
					workstation != null || storage != null);
			if (worldgen.slot() != -1) throw new IllegalArgumentException("Leave the natural slot -1; the engine assigns it");
		}
		if (progression != null && progression.isEmpty()) progression = null;
		if (progression != null) progression.validateFor(block != null ? DynamicContentType.BLOCK
				: entity != null ? DynamicContentType.ENTITY : armor != null ? DynamicContentType.ARMOR
				: DynamicContentType.ITEM, block != null);
		if (item != null && item.heldType().isNativeProjectileWeapon()
				&& item.itemType() != DynamicItemType.ITEM) {
			throw new IllegalArgumentException("Generated bows and crossbows must use ordinary item properties");
		}
		if (block != null) {
			if (blockModel == null) throw new IllegalArgumentException("Generated blocks require a visual model");
			blockModel.validateFor(block.shape());
			if (block.assembly() != null) block.assembly().validateTextures(blockModel);
		} else {
			if (blockModel != null) throw new IllegalArgumentException("Only generated blocks may have a block model");
			DynamicIconSizes.require(texture);
		}
		if ((armor == null) != (armorDisplayTexture == null)) {
			throw new IllegalArgumentException("Generated armor requires a separate 64x32 display texture");
		}
		if (armorGeometry != null) {
			if (armor == null) throw new IllegalArgumentException("Only generated armor may define authored equipment geometry");
			armorGeometry.validateFor(armor.slot());
		}
		if (entity == null
				&& DynamicRarity.fromProperties(block, item, armor).vanillaRarity() != rarityTier.vanillaRarity()) {
			throw new IllegalArgumentException("Generated rarity does not match the content's vanilla rarity component");
		}
		if (entity == null && entityModel != null) {
			throw new IllegalArgumentException("Only generated entities may have an entity model");
		}
		if (entity != null) {
			if (armorDisplayTexture != null) throw new IllegalArgumentException("Entities cannot have armor display textures");
			if (entityModel == null) throw new IllegalArgumentException("Generated entities require a visual model");
		}
		if (playerForm != null) {
			playerForm.validateFor(block != null ? DynamicContentType.BLOCK : item != null ? DynamicContentType.ITEM
					: armor != null ? DynamicContentType.ARMOR : DynamicContentType.ENTITY);
		}
		if (behaviorSource == null || behaviorSource.isBlank()) {
			throw new IllegalArgumentException("Generated content requires Java behavior source");
		}
		description = DynamicContentDefinition.normalizeDescription(description);
		behaviorSource = behaviorSource.strip();
		if (behaviorSource.length() > com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler.MAX_SOURCE_CHARS
				|| behaviorSource.indexOf('\0') >= 0) {
			throw new IllegalArgumentException("Generated behavior source is invalid");
		}
		boolean workstationBehavior = DynamicBehaviorSource.supports(
				behaviorSource, DynamicBehaviorCapability.WORKSTATION);
		if ((workstation != null) != workstationBehavior) {
			throw new IllegalArgumentException(workstation == null
					? "Ordinary generated content must not implement WorkstationBehavior"
					: "Generated workstations must implement WorkstationBehavior");
		}
		if (workstation != null && !DynamicBehaviorSource.supports(
				behaviorSource, DynamicBehaviorCapability.WORKSTATION_TICK)) {
			throw new IllegalArgumentException("Generated workstations must implement WorkstationTickBehavior");
		}
			DynamicParticleDefinition.validateAmbientEmitters(block, customParticles);
			DynamicParticleDefinition.validateWorkstationParticles(workstation, customParticles);
		}
}
