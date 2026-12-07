package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.sound.DynamicSound;
import net.minecraft.world.item.Rarity;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public record DynamicContentDefinition(
		DynamicContentType type,
		String name,
		String displayName,
		String description,
		DynamicRarity rarityTier,
		long textureSeed,
		String textureHash,
		DynamicTextureSpec texture,
		String armorDisplayTextureHash,
		DynamicArmorDisplayTextureSpec armorDisplayTexture,
		DynamicBlockProperties block,
		DynamicItemProperties item,
		DynamicArmorProperties armor,
		String behaviorSource,
		DynamicBlockModel blockModel,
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
		List<DynamicSound> sounds,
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
		com.yeyito.littlechemistry.npc.DynamicNpcSpec npc,
		String host
) {
	/** Compatibility constructor for definitions persisted before runtime hosts (all belong to Little Chemistry). */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
			com.yeyito.littlechemistry.screen.DynamicScreenSpec screens,
			com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression,
			com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension,
			com.yeyito.littlechemistry.art.DynamicArtSpec art,
			com.yeyito.littlechemistry.npc.DynamicNpcSpec npc) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, progression, dimension, art, npc, null);
	}

	/** Compatibility constructor for definitions persisted before talking NPCs. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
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
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, progression, dimension, art, null);
	}

	/** Compatibility constructor for definitions persisted before invented paintings and banner patterns. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
			com.yeyito.littlechemistry.screen.DynamicScreenSpec screens,
			com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression,
			com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, progression, dimension, null);
	}

	/** Compatibility constructor for definitions persisted before realms (AI-invented dimensions). */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
			com.yeyito.littlechemistry.screen.DynamicScreenSpec screens,
			com.yeyito.littlechemistry.progression.DynamicProgressionSpec progression) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, progression, null);
	}

	/** Compatibility constructor for definitions persisted before trades, loot, advancements, and quests. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather,
			com.yeyito.littlechemistry.screen.DynamicScreenSpec screens) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, screens, null);
	}

	/** Compatibility constructor for definitions persisted before generated screens and world displays. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx,
			com.yeyito.littlechemistry.weather.DynamicWeatherSpec weather) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, weather, null);
	}

	/** Compatibility constructor for definitions persisted before invented weather. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections,
			com.yeyito.littlechemistry.transport.DynamicTransportSpec transport,
			com.yeyito.littlechemistry.screenfx.DynamicFxSpec fx) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				fx, null);
	}

	/** Compatibility constructor for definitions persisted before screen effects and carried light. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx,
			com.yeyito.littlechemistry.transport.DynamicBlockConnections connections, com.yeyito.littlechemistry.transport.DynamicTransportSpec transport) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport,
				null);
	}

	/** Compatibility constructor for definitions persisted before block connections and transport. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicRenderFx renderFx) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, null, null, null);
	}

	/** Compatibility constructor for definitions persisted before render effects. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment,
			com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, worldgen, null);
	}

	/** Compatibility constructor for definitions persisted before natural world generation. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities, DynamicEnchantmentSpec enchantment) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment, null);
	}

	/** Compatibility constructor for definitions persisted before generated enchantments. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm,
			com.yeyito.littlechemistry.ability.DynamicAbilitySpec abilities) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, null, null);
	}

	/** Compatibility constructor for definitions persisted before abilities, meters, and HUD pieces. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds, DynamicPlayerForm playerForm) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, null);
	}

	/** Compatibility constructor for definitions persisted before player forms. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy,
			List<DynamicSound> sounds) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, null);
	}

	/** Compatibility constructor for definitions persisted before AI-authored sounds. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components, DynamicAlchemy alchemy) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, List.of());
	}

	/** Compatibility constructor for definitions persisted before invented effects and potions. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid, DynamicItemComponents components) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, (DynamicAlchemy) null);
	}

	/** Compatibility constructor for definitions persisted before native item components. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry,
			DynamicFluidSpec fluid) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				DynamicItemComponents.NONE);
	}

	/** Compatibility constructor for definitions persisted before generated fluids. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage, DynamicArmorGeometry armorGeometry) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, null, null);
	}

	/** Compatibility constructor for definitions persisted before authored equipment geometry. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals, DynamicStorageSpec storage) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, null, null);
	}

	/** Compatibility constructor for definitions persisted before native generated storage. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel,
			DynamicItemVisuals itemVisuals) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
				armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, null);
	}


	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, long textureSeed,
			String textureHash, DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, String behaviorSource) {
			this(type, name, displayName, "", DynamicRarity.fromProperties(block, item, null),
						textureSeed, textureHash, texture, null, null,
						block, item, null, behaviorSource, null, List.of(), null, null, null, DynamicItemVisuals.NONE, null);
	}

	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, long textureSeed,
			String textureHash, DynamicTextureSpec texture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor, String behaviorSource) {
			this(type, name, displayName, "", DynamicRarity.fromProperties(block, item, armor),
					textureSeed, textureHash, texture, null, null,
						block, item, armor, behaviorSource, null, List.of(), null, null, null, DynamicItemVisuals.NONE, null);
	}

	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, long textureSeed,
			String textureHash, DynamicTextureSpec texture, String armorDisplayTextureHash,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor, String behaviorSource) {
			this(type, name, displayName, "", DynamicRarity.fromProperties(block, item, armor),
					textureSeed, textureHash, texture, armorDisplayTextureHash,
						armorDisplayTexture, block, item, armor, behaviorSource, null, List.of(), null, null, null,
						DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for callers predating generated descriptions. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, long textureSeed,
			String textureHash, DynamicTextureSpec texture, String armorDisplayTextureHash,
			DynamicArmorDisplayTextureSpec armorDisplayTexture, DynamicBlockProperties block,
			DynamicItemProperties item, DynamicArmorProperties armor, String behaviorSource,
			DynamicBlockModel blockModel) {
			this(type, name, displayName, "", DynamicRarity.fromProperties(block, item, armor),
					textureSeed, textureHash, texture, armorDisplayTextureHash,
						armorDisplayTexture, block, item, armor, behaviorSource, blockModel, List.of(), null, null, null,
						DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for callers predating generated custom particles. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel) {
			this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
						armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
						List.of(), null, null, null, DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for callers predating optional workstation blocks. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles) {
			this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
						armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
						customParticles, null, null, null, DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for workstation-aware callers predating generated entities. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation) {
			this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
						armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
						customParticles, workstation, null, null, DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for entity definitions created before particles and workstations were integrated. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, DynamicEntityProperties entity,
			DynamicEntityModel entityModel) {
			this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
						armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
						List.of(), null, entity, entityModel, DynamicItemVisuals.NONE, null);
	}

	/** Compatibility constructor for definitions persisted before stateful projectile artwork. */
	public DynamicContentDefinition(DynamicContentType type, String name, String displayName, String description,
			DynamicRarity rarityTier, long textureSeed, String textureHash, DynamicTextureSpec texture,
			String armorDisplayTextureHash, DynamicArmorDisplayTextureSpec armorDisplayTexture,
			DynamicBlockProperties block, DynamicItemProperties item, DynamicArmorProperties armor,
			String behaviorSource, DynamicBlockModel blockModel, List<DynamicParticleDefinition> customParticles,
			DynamicWorkstationSpec workstation, DynamicEntityProperties entity, DynamicEntityModel entityModel) {
		this(type, name, displayName, description, rarityTier, textureSeed, textureHash, texture,
					armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
					customParticles, workstation, entity, entityModel, DynamicItemVisuals.NONE, null);
	}

	public DynamicContentDefinition {
		if (name == null || !name.matches("[a-z0-9_]{1,64}")) {
			throw new IllegalArgumentException("Dynamic content ID is invalid");
		}
		host = host == null ? com.yeyito.littlechemistry.runtime.Engine.NAMESPACE : host;
		if (!host.matches("[a-z0-9_.-]{1,64}")) throw new IllegalArgumentException("Runtime host '" + host + "' is invalid");
		displayName = DynamicDisplayName.normalize(displayName);
		description = normalizeDescription(description);
		itemVisuals = itemVisuals == null ? DynamicItemVisuals.NONE : itemVisuals;
		components = components == null ? DynamicItemComponents.NONE : components;
		renderFx = renderFx == null ? DynamicRenderFx.NONE : renderFx;
		fx = fx == null ? com.yeyito.littlechemistry.screenfx.DynamicFxSpec.NONE : fx;
		fx.validateFor(type, fluid != null);
		com.yeyito.littlechemistry.npc.NpcVerification.validateFor(npc, type, entity);
		if (!renderFx.isEmpty()) {
			renderFx.validateTargets(DynamicRenderFx.textureSizes(textureHash, texture, armorDisplayTextureHash,
					blockModel, entityModel, itemVisuals, armorGeometry), type.serializedName());
		}
		if (rarityTier == null) throw new IllegalArgumentException("Dynamic content rarity is required");
		if (textureHash == null || !textureHash.matches("[a-f0-9]{64}")) {
			throw new IllegalArgumentException("Dynamic content texture hash is invalid");
		}
		if ((armorDisplayTextureHash == null) != (armorDisplayTexture == null)) {
			throw new IllegalArgumentException("Armor display texture hash and specification must be supplied together");
		}
		if (armorDisplayTextureHash != null && !armorDisplayTextureHash.matches("[a-f0-9]{64}")) {
			throw new IllegalArgumentException("Dynamic armor display texture hash is invalid");
		}
		if (armorGeometry != null) {
			if (type != DynamicContentType.ARMOR || armor == null) {
				throw new IllegalArgumentException("Only armor content may define authored equipment geometry");
			}
			armorGeometry.validateFor(armor.slot());
		}
		if (playerForm != null) playerForm.validateFor(type);
		if (behaviorSource == null || behaviorSource.isBlank()) {
			throw new IllegalArgumentException("Dynamic content requires Java behavior source");
		}
		behaviorSource = behaviorSource.strip();
		if (behaviorSource.length() > com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler.MAX_SOURCE_CHARS
				|| behaviorSource.indexOf('\0') >= 0) {
			throw new IllegalArgumentException("Dynamic behavior source is invalid");
		}
		customParticles = DynamicParticleDefinition.validateLibrary(customParticles);
		sounds = DynamicSound.validateLibrary(sounds, type, entity != null && entity.vehicle() != null, fluid != null);
		if (type != DynamicContentType.ITEM && !itemVisuals.isEmpty()) {
			throw new IllegalArgumentException("Only item content may define item visual states");
		}
		if (workstation != null && type != DynamicContentType.BLOCK) {
			throw new IllegalArgumentException("Only block content may define a workstation");
		}
		if (storage != null) {
			if (type != DynamicContentType.ITEM && type != DynamicContentType.BLOCK) {
				throw new IllegalArgumentException("Only ordinary items or blocks may define storage");
			}
			if (workstation != null) {
				throw new IllegalArgumentException("A workstation cannot also define ordinary storage");
			}
			if (type == DynamicContentType.ITEM && (item.itemType() != DynamicItemType.ITEM
					|| item.heldType() != DynamicHeldType.REGULAR || item.maxStack() != 1
					|| item.food() != null || item.placement() != null)) {
				throw new IllegalArgumentException("Portable storage has incompatible item properties");
			}
		}
		if (fluid != null) {
			if (type != DynamicContentType.ITEM) throw new IllegalArgumentException("Only item content (the bucket) may carry a fluid");
			requireBucketItem(item, storage);
			if (fluid.slot() < 0) throw new IllegalArgumentException("A committed fluid needs its carrier slot");
		}
		com.yeyito.littlechemistry.transport.TransportValidation.validateDefinition(type, block, blockModel, storage,
				workstation, connections, transport, behaviorSource);
		com.yeyito.littlechemistry.plain.PlainValidation.validateDefinition(type, block, blockModel, item, workstation,
				storage, connections, transport, renderFx, behaviorSource);
		if (alchemy != null && alchemy.isEmpty()) alchemy = null;
		if (alchemy != null && !alchemy.bound()) {
			throw new IllegalArgumentException("Committed effects and potions need their carrier slots");
		}
		if (abilities != null) {
			abilities = abilities.isEmpty() ? null : abilities.validate();
			if (abilities != null && type != DynamicContentType.ITEM
					&& abilities.abilities().stream().anyMatch(com.yeyito.littlechemistry.ability.DynamicAbility::onUse)) {
				throw new IllegalArgumentException("Only item content may trigger an ability on use");
			}
		}
		if (enchantment != null) {
			if (type != DynamicContentType.ITEM) throw new IllegalArgumentException("Only item content (the tome) may define an enchantment");
			requireTomeItem(item, storage, fluid);
			if (enchantment.slot() < 0) throw new IllegalArgumentException("A committed enchantment needs its carrier slot");
		}
		if (worldgen != null && worldgen.isEmpty()) worldgen = null;
		if (dimension != null && dimension.slot() < 0) {
			throw new IllegalArgumentException("A realm must be bound to a carrier slot");
		}
		if (dimension != null) dimension.requireComplete();
		if (weather != null && weather.isEmpty()) weather = null;
		screens = com.yeyito.littlechemistry.screen.ScreenRules.forDefinition(screens, type);
		if (progression != null && progression.isEmpty()) progression = null;
		if (progression != null) progression.validateFor(type, block != null);
		if (art != null && art.isEmpty()) art = null;
		if (art != null) {
			if (type != DynamicContentType.ITEM) {
				throw new IllegalArgumentException("Only item content may define paintings or banner patterns");
			}
			if (!art.bound()) throw new IllegalArgumentException("Committed paintings and banner patterns need their carrier slots");
		}
		if (worldgen != null) {
			worldgen.validateFor(type, block, entity, workstation != null || storage != null);
			if (worldgen.needsSlot(type, block, workstation != null || storage != null) != (worldgen.slot() >= 0)) {
				throw new IllegalArgumentException("A natural block needs exactly its natural-form carrier slot");
			}
		}
		Set<String> particleIds = customParticles.stream()
				.map(DynamicParticleDefinition::id)
				.collect(java.util.stream.Collectors.toUnmodifiableSet());
		for (String referenced : DynamicBehaviorSource.referencedCustomParticleIds(behaviorSource)) {
			if (!particleIds.contains(referenced)) {
				throw new IllegalArgumentException("Behavior references undefined custom particle: " + referenced);
			}
		}
		switch (type) {
			case BLOCK -> {
				if (block == null || item != null || armor != null || entity != null
						|| armorDisplayTexture != null || entityModel != null) {
					throw new IllegalArgumentException("Block content must have block properties only");
				}
				if (blockModel != null) {
					blockModel.validateFor(block.shape());
					if (block.assembly() != null) block.assembly().validateTextures(blockModel);
					if (blockModel.rig() != null) blockModel.rig().validateFor(block);
					DynamicBlockTexture primary = blockModel.particleTextureAsset();
					if (!primary.hash().equals(textureHash) || !primary.texture().equals(texture)) {
						throw new IllegalArgumentException("Block primary texture must match its model particle texture");
					}
				} else if (block.shape() == DynamicBlockShape.CUSTOM
						|| block.shape() == DynamicBlockShape.CROSS || block.shape() == DynamicBlockShape.TORCH) {
					throw new IllegalArgumentException("This block shape requires a runtime visual model");
				}
			}
			case ITEM -> {
				if (item == null || block != null || armor != null || entity != null
						|| armorDisplayTexture != null || blockModel != null || entityModel != null) {
					throw new IllegalArgumentException("Item content must have item properties only");
				}
				if (texture != null) DynamicIconSizes.require(texture);
				itemVisuals.validateFor(item.heldType());
			}
			case ARMOR -> {
				if (armor == null || block != null || item != null || entity != null
						|| blockModel != null || entityModel != null) {
					throw new IllegalArgumentException("Armor content must have armor properties only");
				}
				if (texture != null) DynamicIconSizes.require(texture);
			}
			case ENTITY -> {
				if (entity == null || block != null || item != null || armor != null
						|| armorDisplayTexture != null || blockModel != null || entityModel == null) {
					throw new IllegalArgumentException("Entity content must have entity properties and a visual model only");
				}
				if (texture == null) throw new IllegalArgumentException("Entity content requires a spawner icon texture");
				DynamicIconSizes.require(texture);
			}
		}
		if (entity == null
				&& DynamicRarity.fromProperties(block, item, armor).vanillaRarity() != rarityTier.vanillaRarity()) {
			throw new IllegalArgumentException("Dynamic rarity does not match the content's vanilla rarity component");
		}
		boolean workstationBehavior = DynamicBehaviorSource.supports(
				behaviorSource, com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability.WORKSTATION);
		if ((workstation != null) != workstationBehavior) {
			throw new IllegalArgumentException(workstation == null
					? "Ordinary dynamic content must not implement WorkstationBehavior"
					: "Dynamic workstations must implement WorkstationBehavior");
		}
		if (workstation != null && !DynamicBehaviorSource.supports(behaviorSource,
				com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability.WORKSTATION_TICK)) {
			throw new IllegalArgumentException("Dynamic workstations must implement WorkstationTickBehavior");
		}
			DynamicParticleDefinition.validateAmbientEmitters(block, customParticles);
			DynamicParticleDefinition.validateWorkstationParticles(workstation, customParticles);
		}

	/** The same content owned by another runtime host (the mod whose generation made it). */
	public DynamicContentDefinition withHost(String owner) {
		return new DynamicContentDefinition(type, name, displayName, description, rarityTier, textureSeed, textureHash,
				texture, armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid, components,
				alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport, fx, weather,
				screens, progression, dimension, art, npc, owner);
	}

	/** The content id under its host's namespace ({@code <host>:<name>}); stacks keep the engine id. */
	public net.minecraft.resources.Identifier hostId() {
		return net.minecraft.resources.Identifier.fromNamespaceAndPath(host, name);
	}

	/** The same content with a new generated behavior (a repair); validates like any definition. */
	public DynamicContentDefinition withBehaviorSource(String source) {
		return new DynamicContentDefinition(type, name, displayName, description, rarityTier, textureSeed, textureHash,
				texture, armorDisplayTextureHash, armorDisplayTexture, block, item, armor, source, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid, components,
				alchemy, sounds, playerForm, abilities, enchantment, worldgen, renderFx, connections, transport, fx, weather, screens, progression, dimension, art, npc, host);
	}

	/** The same content with its natural form bound to a carrier slot (-1 when it needs none). */
	public DynamicContentDefinition withWorldgenSlot(int slot) {
		return new DynamicContentDefinition(type, name, displayName, description, rarityTier, textureSeed, textureHash,
				texture, armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid, components,
				alchemy, sounds, playerForm, abilities, enchantment, worldgen == null ? null : worldgen.withSlot(slot),
				renderFx, connections, transport, fx, weather, screens, progression, dimension, art, npc, host);
	}

	/** The same content with its fluid bound to a carrier slot. */
	public DynamicContentDefinition withFluidSlot(int slot) {
		if (fluid == null) throw new IllegalStateException("Not a fluid");
		return new DynamicContentDefinition(type, name, displayName, description, rarityTier, textureSeed, textureHash,
				texture, armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry,
				fluid.withSlot(slot), components, alchemy, sounds, playerForm, abilities, enchantment, worldgen,
				renderFx, connections, transport, fx, weather, screens, progression, dimension, art, npc, host);
	}

	/** The same content with its enchantment bound to a carrier slot. */
	public DynamicContentDefinition withEnchantmentSlot(int slot) {
		if (enchantment == null) throw new IllegalStateException("Not an enchantment tome");
		return new DynamicContentDefinition(type, name, displayName, description, rarityTier, textureSeed, textureHash,
				texture, armorDisplayTextureHash, armorDisplayTexture, block, item, armor, behaviorSource, blockModel,
				customParticles, workstation, entity, entityModel, itemVisuals, storage, armorGeometry, fluid,
				components, alchemy, sounds, playerForm, abilities, enchantment.withSlot(slot), worldgen, renderFx,
				connections, transport, fx, weather, screens, progression, dimension, art, npc, host);
	}

	/** An enchantment's tome: an ordinary regular-held item that stacks to one and is nothing else. */
	static void requireTomeItem(DynamicItemProperties item, DynamicStorageSpec storage, DynamicFluidSpec fluid) {
		if (item == null || item.itemType() != DynamicItemType.ITEM || item.heldType() != DynamicHeldType.REGULAR
				|| item.maxStack() != 1 || item.food() != null || item.placement() != null || storage != null
				|| fluid != null) {
			throw new IllegalArgumentException("An enchantment's tome must be an ordinary regular-held item with "
					+ "maxStack 1, no food, placement, storage, or fluid");
		}
	}

	/** A fluid's carrier is its bucket: an ordinary regular-held item that stacks to one. */
	static void requireBucketItem(DynamicItemProperties item, DynamicStorageSpec storage) {
		if (item == null || item.itemType() != DynamicItemType.ITEM || item.heldType() != DynamicHeldType.REGULAR
				|| item.maxStack() != 1 || item.food() != null || item.placement() != null || storage != null) {
			throw new IllegalArgumentException("A fluid's bucket must be an ordinary regular-held item with maxStack 1, "
					+ "no food, placement, or storage");
		}
	}

	public String idPath() {
		return name;
	}

	public Rarity rarity() {
		return rarityTier.vanillaRarity();
	}

	/** Tooltips and the viewer wrap descriptions, so the limit allows the controls players need (was 120). */
	public static final int MAX_DESCRIPTION_CHARS = 200;

	public static String normalizeDescription(String raw) {
		String normalized = raw == null ? "" : raw.strip();
		if (normalized.chars().anyMatch(character -> Character.isISOControl(character)
				&& character != '\n' && character != '\r')) {
			throw new IllegalArgumentException("Description may contain only printable characters and line breaks");
		}
		normalized = normalized.replaceAll("[\\s\\p{Z}]+", " ").strip();
		if (normalized.length() > MAX_DESCRIPTION_CHARS) {
			ValidationProblems.report("Description is " + normalized.length() + " characters; the limit is "
					+ MAX_DESCRIPTION_CHARS);
		}
		return normalized;
	}

	/**
	 * Legacy armor definitions did not store separate worn artwork and continue to use their icon hash
	 * until they are recreated. New definitions always return the dedicated 64x32 asset hash.
	 */
	public String effectiveArmorDisplayTextureHash() {
		if (type != DynamicContentType.ARMOR) {
			throw new IllegalStateException("Only armor has an equipped display texture");
		}
		return armorDisplayTextureHash == null ? textureHash : armorDisplayTextureHash;
	}

	/** All ordinary textures needed to render this definition, excluding the separate worn-armor sheet. */
	public java.util.Set<String> renderTextureHashes() {
		Set<String> hashes = contentTextureHashes();
		if (playerForm == null || playerForm.textures().isEmpty()) return hashes;
		Set<String> withForm = new HashSet<>(hashes);
		for (DynamicBlockTexture texture : playerForm.textures()) withForm.add(texture.hash());
		return Set.copyOf(withForm);
	}

	private java.util.Set<String> contentTextureHashes() {
		if (blockModel != null) return blockModel.textureHashes();
		if (armorGeometry != null && armorGeometry.skin() != null) {
			return java.util.stream.Stream.of(textureHash, armorGeometry.skin().hash())
					.collect(java.util.stream.Collectors.toUnmodifiableSet());
		}
		if (entityModel == null) {
			if (itemVisuals.isEmpty()) return java.util.Set.of(textureHash);
			Set<String> hashes = new HashSet<>(itemVisuals.textureHashes());
			hashes.add(textureHash);
			if (itemVisuals.heldModel() != null) hashes.add(itemVisuals.heldSkinHash());
			return Set.copyOf(hashes);
		}
		java.util.Set<String> hashes = new java.util.HashSet<>(entityModel.textureHashes());
		hashes.add(textureHash);
		return java.util.Set.copyOf(hashes);
	}

	public Set<String> customParticleTextureHashes() {
		Set<String> hashes = new HashSet<>();
		for (DynamicParticleDefinition particle : customParticles) hashes.addAll(particle.textureHashes());
		return Set.copyOf(hashes);
	}

	/** This content's own sound with the given id, or null. */
	public DynamicSound sound(String id) {
		return DynamicSound.find(sounds, id);
	}

	public DynamicParticleDefinition customParticle(String id) {
		for (DynamicParticleDefinition particle : customParticles) {
			if (particle.id().equals(id)) return particle;
		}
		return null;
	}

}
