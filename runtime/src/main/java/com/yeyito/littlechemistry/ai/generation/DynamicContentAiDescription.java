package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicArmorProperties;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicDropEntry;
import com.yeyito.littlechemistry.content.DynamicFoodEffect;
import com.yeyito.littlechemistry.content.DynamicFoodProperties;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemType;
import com.yeyito.littlechemistry.content.DynamicParticleEmitter;
import com.yeyito.littlechemistry.content.DynamicPlacementProperties;
import com.yeyito.littlechemistry.content.DynamicWorkstationJson;

/** Produces complete and summary views of generated content for the AI agents. */
public final class DynamicContentAiDescription {
	private DynamicContentAiDescription() {
	}

	/**
	 * The recipe-prompt view of an invented ingredient. Its Java is not pasted (it made prompts up to 191k characters
	 * and pushed upgrades into near-copies); the summary names the callbacks, and {@code sourcePath} points at the
	 * full source the job already has under {@code existing/}.
	 */
	public static JsonObject describe(DynamicContentDefinition definition) {
		JsonObject result = summarize(definition);
		result.getAsJsonObject("behavior").addProperty("sourcePath", "existing/"
				+ GenerationWorkspace.category(definition.type()) + "/" + definition.name() + "/");
		if (definition.workstation() != null) {
			JsonObject workstation = DynamicWorkstationJson.encode(definition.workstation());
			workstation.addProperty("recipePolicy", definition.workstation().recipePolicy());
			workstation.remove("recipeSystemPrompt");
			result.add("workstation", workstation);
		}
		return result;
	}

	/** Returns searchable gameplay and capability data without embedding the potentially large Java source. */
	public static JsonObject summarize(DynamicContentDefinition definition) {
		JsonObject result = new JsonObject();
		result.addProperty("contentId", Engine.NAMESPACE + ":" + definition.name());
		result.addProperty("type", definition.type().serializedName());
		result.addProperty("name", definition.name());
		result.addProperty("displayName", definition.displayName());
		result.addProperty("description", definition.description());
		result.addProperty("rarity", definition.rarityTier().serializedName());
		result.add("gameplayProperties", switch (definition.type()) {
			case BLOCK -> describeBlock(definition.block());
			case ITEM -> describeItem(definition.item());
			case ARMOR -> describeArmor(definition.armor(), definition.armorGeometry() != null);
			case ENTITY -> describeEntity(definition.entity());
		});
		if (definition.blockModel() != null) {
			JsonObject model = new JsonObject();
			model.addProperty("textureCount", definition.blockModel().textures().size());
			model.addProperty("customElementCount", definition.blockModel().elements().size());
			model.addProperty("particleTexture", definition.blockModel().particleTexture());
			JsonArray textures = new JsonArray();
			for (var texture : definition.blockModel().textures()) {
				JsonObject encoded = new JsonObject();
				encoded.addProperty("id", texture.id());
				encoded.addProperty("width", texture.texture().width());
				encoded.addProperty("height", texture.texture().height());
				textures.add(encoded);
			}
			model.add("textures", textures);
			result.add("visualModel", model);
		}
		if (definition.entityModel() != null) {
			JsonObject model = new JsonObject();
			model.addProperty("profile", definition.entityModel().profile().serializedName());
			model.addProperty("animatedVanillaModel", definition.entityModel().usesVanillaModel());
			model.addProperty("textureCount", definition.entityModel().textures().size());
			var rig = definition.entityModel().rig();
			model.addProperty("cuboidCount", rig == null ? definition.entityModel().elements().size() : rig.cubeCount());
			if (rig != null) {
				model.addProperty("boneCount", rig.bones().size());
				model.addProperty("animationChannels", rig.animations().size());
			}
			JsonArray textures = new JsonArray();
			for (var texture : definition.entityModel().textures()) {
				JsonObject encoded = new JsonObject();
				encoded.addProperty("id", texture.id());
				encoded.addProperty("width", texture.texture().width());
				encoded.addProperty("height", texture.texture().height());
				textures.add(encoded);
			}
			model.add("textures", textures);
			result.add("visualModel", model);
		}
		JsonArray customParticles = new JsonArray();
		for (var particle : definition.customParticles()) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("id", particle.id());
			encoded.addProperty("frameCount", particle.frames().size());
			encoded.addProperty("frameWidth", particle.frames().getFirst().texture().width());
			encoded.addProperty("frameHeight", particle.frames().getFirst().texture().height());
			encoded.addProperty("frameTicks", particle.frameTicks());
			encoded.addProperty("loop", particle.loop());
			encoded.addProperty("lifetimeTicks", particle.lifetimeTicks());
			encoded.addProperty("startSize", particle.startSize());
			encoded.addProperty("endSize", particle.endSize());
			encoded.addProperty("startColor", particle.startColor());
			encoded.addProperty("endColor", particle.endColor());
			encoded.addProperty("gravity", particle.gravity());
			encoded.addProperty("friction", particle.friction());
			encoded.addProperty("collision", particle.collision());
			encoded.addProperty("emissive", particle.emissive());
			encoded.addProperty("spin", particle.spin());
			customParticles.add(encoded);
		}
		result.add("customParticles", customParticles);
		if (!definition.components().isEmpty()) result.add("nativeComponents", definition.components().json());
			result.addProperty("isWorkstation", definition.workstation() != null);
			if (definition.storage() != null) {
				JsonObject storage = new JsonObject();
					storage.addProperty("rows", definition.storage().rows());
					storage.addProperty("slots", definition.storage().slots());
					storage.addProperty("acceptsContainerItems", definition.storage().acceptsContainerItems());
				result.add("storage", storage);
			}
		if (definition.alchemy() != null) result.add("alchemy", describeAlchemy(definition.alchemy()));
		if (definition.abilities() != null) {
			result.add("abilities", com.yeyito.littlechemistry.ability.AbilityDescriptions.describe(definition));
		}
		if (definition.screens() != null) {
			result.add("screens", com.yeyito.littlechemistry.screen.ScreenJson.describe(definition.screens()));
		}
		if (definition.fluid() != null) {
			var spec = definition.fluid();
			JsonObject fluid = new JsonObject();
			fluid.addProperty("placesFluid", true);
			fluid.addProperty("stillFrames", spec.still().size());
			fluid.addProperty("flowingFrames", spec.flowing().size());
			fluid.addProperty("frameTicks", spec.frameTicks());
			fluid.addProperty("tint", String.format(java.util.Locale.ROOT, "%08X", spec.tint()));
			fluid.addProperty("fogColor", String.format(java.util.Locale.ROOT, "%06X", spec.fogColor()));
			fluid.addProperty("fogDistance", spec.fogDistance());
			fluid.addProperty("lightLevel", spec.lightLevel());
			fluid.addProperty("viscosity", spec.viscosity());
			fluid.addProperty("density", spec.density());
			fluid.addProperty("tickDelay", spec.tickDelay());
			fluid.addProperty("flowDistance", spec.flowDistance());
			fluid.addProperty("infinite", spec.infinite());
			fluid.addProperty("temperature", spec.temperature().serializedName());
			fluid.addProperty("damage", spec.damage());
			fluid.addProperty("drowns", spec.drowns());
			fluid.addProperty("extinguishes", spec.extinguishes());
			JsonArray contacts = new JsonArray();
			for (var contact : spec.contacts()) {
				contacts.add(contact.touching() + " -> source " + contact.sourceBecomes() + ", flowing "
						+ contact.flowingBecomes());
			}
			fluid.add("contacts", contacts);
			result.add("fluid", fluid);
		}
		if (definition.connections() != null) {
			JsonObject connections = new JsonObject();
			JsonArray rules = new JsonArray();
			definition.connections().connectTo().forEach(rules::add);
			connections.add("connectTo", rules);
			JsonArray traits = new JsonArray();
			definition.connections().traits().forEach(traits::add);
			connections.add("traits", traits);
			connections.addProperty("sides", definition.connections().sides().name());
			result.add("connections", connections);
		}
		if (definition.transport() != null) {
			result.add("transport", com.yeyito.littlechemistry.transport.TransportJson.encodeTransport(definition.transport()));
		}
		if (!definition.fx().isEmpty()) {
			result.add("screenFx", com.yeyito.littlechemistry.screenfx.DynamicFxJson.describe(definition.fx()));
		}
		if (definition.progression() != null) {
			JsonArray progression = new JsonArray();
			com.yeyito.littlechemistry.progression.ProgressionDescriptions.summary(definition.progression(), definition.name())
					.forEach(progression::add);
			if (!progression.isEmpty()) result.add("progression", progression);
		}
		// A persona no host offers any more is not shown: the entity is a silent creature now.
		if (com.yeyito.littlechemistry.npc.NpcDefinitions.npc(definition) != null) {
			result.add("npc", com.yeyito.littlechemistry.npc.DynamicNpcJson.encode(definition.npc()));
		}
		if (definition.worldgen() != null) {
			JsonArray natural = new JsonArray();
			com.yeyito.littlechemistry.worldgen.WorldgenDescription.lines(definition.worldgen()).forEach(natural::add);
			result.add("naturalOccurrence", natural);
		}
		if (definition.art() != null) {
			com.google.gson.JsonArray art = new com.google.gson.JsonArray();
			for (var painting : definition.art().paintings()) {
				art.add("painting \"" + painting.title() + "\" " + painting.width() + "x" + painting.height() + " blocks ("
						+ painting.pixelsPerBlock() + " px/block, variant little_chemistry:art_" + painting.slot() + ")");
			}
			for (var pattern : definition.art().patterns()) {
				art.add("banner pattern \"" + pattern.name() + "\" (little_chemistry:pattern_" + pattern.slot() + ")");
			}
			result.add("art", art);
		}
		if (definition.dimension() != null) {
			JsonArray realm = new JsonArray();
			com.yeyito.littlechemistry.dimension.RealmDescription.lines(definition.name(), definition.dimension()).forEach(realm::add);
			result.add("dimension", realm);
		}
		if (definition.weather() != null) {
			JsonArray weather = new JsonArray();
			com.yeyito.littlechemistry.weather.WeatherDescription.lines(definition.weather()).forEach(weather::add);
			result.add("weather", weather);
		}
		if (definition.enchantment() != null) {
			var spec = definition.enchantment();
			JsonObject enchantment = new JsonObject();
			enchantment.addProperty("tomeOf", spec.name());
			enchantment.addProperty("enchantmentId", "little_chemistry:generated_" + spec.slot());
			enchantment.addProperty("maxLevel", spec.maxLevel());
			enchantment.addProperty("bookLevel", spec.bookLevel());
			enchantment.addProperty("supportedItems", String.join(", ", spec.supportedItems()));
			enchantment.addProperty("slots", String.join(", ", spec.slots()));
			enchantment.addProperty("weight", spec.weight());
			enchantment.addProperty("treasure", spec.treasure());
			enchantment.addProperty("curse", spec.curse());
			enchantment.addProperty("enchantingTable", spec.enchantingTable());
			enchantment.addProperty("exclusiveWith", String.join(", ", spec.exclusiveWith()));
			enchantment.addProperty("effects", spec.effects());
			result.add("enchantment", enchantment);
		}
		if (definition.workstation() != null) {
			JsonObject workstation = new JsonObject();
			workstation.addProperty("processDescription", definition.workstation().processDescription());
			workstation.addProperty("slotCount", definition.workstation().slots().size());
			JsonArray slots = new JsonArray();
			for (var slot : definition.workstation().slots()) {
				JsonObject encoded = new JsonObject();
				encoded.addProperty("id", slot.id());
				encoded.addProperty("role", slot.role().serializedName());
				slots.add(encoded);
			}
			workstation.add("slots", slots);
			workstation.addProperty("labelCount", definition.workstation().ui().labels().size());
			workstation.addProperty("gaugeCount", definition.workstation().ui().gauges().size());
			workstation.addProperty("buttonCount", definition.workstation().ui().buttons().size());
			JsonArray channels = new JsonArray();
			definition.workstation().ui().stateChannels().forEach(channel -> channels.add(channel.id()));
			workstation.add("stateChannels", channels);
			result.add("workstation", workstation);
		}
		result.add("behavior", summarizeBehavior(definition.behaviorSource()));
		return result;
	}

	private static JsonObject describeBlock(DynamicBlockProperties block) {
		JsonObject result = new JsonObject();
		result.addProperty("material", block.material().getSerializedName());
		result.addProperty("hardness", block.hardness());
		result.addProperty("preferredTool", block.preferredTool().serializedName());
		result.addProperty("requiresCorrectTool", block.requiresCorrectTool());
		result.addProperty("shape", block.shape().serializedName());
		result.addProperty("directional", block.directional());
		result.addProperty("redstonePower", block.redstonePower());
		result.addProperty("comparatorPower", block.comparatorPower());
		result.addProperty("lightLevel", block.lightLevel());
		if (block.assembly() != null) {
			result.addProperty("assemblyCells", block.assembly().initialVariant().cells().size());
			JsonArray variants = new JsonArray();
			block.assembly().variants().forEach(variant -> variants.add(variant.id()));
			result.add("assemblyVariants", variants);
		}
		result.addProperty("visuallyEmissive", block.visuallyEmissive());
		com.yeyito.littlechemistry.content.DynamicBlockRulesDescription.describe(result, block);
		JsonObject drops = new JsonObject();
		JsonArray dropEntries = new JsonArray();
		for (DynamicDropEntry entry : block.drops().entries()) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("targetKind", entry.targetKind().serializedName());
			encoded.addProperty("target", entry.target());
			encoded.addProperty("minCount", entry.minCount());
			encoded.addProperty("maxCount", entry.maxCount());
			encoded.addProperty("chance", entry.chance());
			encoded.addProperty("fortune", entry.fortune().serializedName());
			dropEntries.add(encoded);
		}
		drops.add("entries", dropEntries);
		drops.addProperty("silkTouchDropsSelf", block.drops().silkTouchDropsSelf());
		drops.addProperty("explosionDecay", block.drops().explosionDecay());
		result.add("drops", drops);
		JsonArray particles = new JsonArray();
		for (DynamicParticleEmitter emitter : block.particles()) {
			JsonObject particle = new JsonObject();
			particle.addProperty("particle", emitter.particle());
			particle.addProperty("chancePerTick", emitter.chancePerTick());
			particle.addProperty("count", emitter.count());
			particle.addProperty("velocity", emitter.velocity());
			particle.addProperty("region", emitter.topSurface() ? "top" : "all");
			particles.add(particle);
		}
		result.add("particles", particles);
		return result;
	}

	private static JsonObject describeItem(DynamicItemProperties item) {
		JsonObject result = new JsonObject();
		result.addProperty("itemType", item.itemType().serializedName());
		result.addProperty("heldType", item.heldType().serializedName());
		result.addProperty("maxStack", item.maxStack());
		result.addProperty("craftingUse", item.craftingUse().serializedName());
		result.addProperty("fuelBurnTicks", item.fuelBurnTicks());
		result.addProperty("foil", item.foil());
		result.addProperty("enchantability", item.enchantability());
		result.addProperty("reach", item.reach());
		if (item.itemType() == DynamicItemType.TOOL) {
			JsonObject tool = new JsonObject();
			tool.addProperty("category", item.tool().serializedName());
			tool.addProperty("breakingPower", item.breakingPower().serializedName());
			tool.addProperty("breakingSpeed", item.breakingSpeed());
			tool.addProperty("attackDamage", item.attackDamage());
			tool.addProperty("attackSpeed", item.attackSpeed());
			tool.addProperty("durability", item.durability());
			tool.addProperty("damagePerBlock", item.damagePerBlock());
			tool.addProperty("damagePerAttack", item.damagePerAttack());
			result.add("tool", tool);
		}
		if (item.itemType() != DynamicItemType.TOOL && item.durability() > 0) {
			result.addProperty("durability", item.durability());
		}
		if (item.itemType() != DynamicItemType.TOOL && (item.hasAttack() || item.damagePerAttack() > 0)) {
			JsonObject weapon = new JsonObject();
			weapon.addProperty("attackDamage", item.attackDamage());
			weapon.addProperty("attackSpeed", item.attackSpeed());
			weapon.addProperty("damagePerAttack", item.damagePerAttack());
			result.add("weapon", weapon);
		}
		if (item.food() != null) result.add("food", describeFood(item.food()));
		if (item.placement() != null) result.add("placement", describePlacement(item.placement()));
		return result;
	}

	private static JsonObject describeFood(DynamicFoodProperties food) {
		JsonObject result = new JsonObject();
		result.addProperty("hunger", food.hunger());
		result.addProperty("saturation", food.saturation());
		result.addProperty("consumeSeconds", food.consumeSeconds());
		result.addProperty("alwaysEdible", food.alwaysEdible());
		JsonArray effects = new JsonArray();
		for (DynamicFoodEffect effect : food.effects()) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("effect", effect.effect().toString());
			encoded.addProperty("durationSeconds", effect.durationSeconds());
			encoded.addProperty("amplifier", effect.amplifier());
			encoded.addProperty("probability", effect.probability());
			encoded.addProperty("ambient", effect.ambient());
			encoded.addProperty("showParticles", effect.showParticles());
			encoded.addProperty("showIcon", effect.showIcon());
			effects.add(encoded);
		}
		result.add("effects", effects);
		return result;
	}

	private static JsonObject describePlacement(DynamicPlacementProperties placement) {
		JsonObject result = new JsonObject();
		result.addProperty("shape", placement.shape().serializedName());
		JsonArray supports = new JsonArray();
		placement.supports().forEach(supports::add);
		result.add("supports", supports);
		result.addProperty("lightLevel", placement.lightLevel());
		result.addProperty("visuallyEmissive", placement.visuallyEmissive());
		return result;
	}

	private static JsonObject describeArmor(DynamicArmorProperties armor, boolean authoredGeometry) {
		JsonObject result = new JsonObject();
		result.addProperty("slot", armor.slot().serializedName());
		result.addProperty("displayRoute", authoredGeometry ? "authored_geometry" : "vanilla_humanoid_wrap");
		result.addProperty("foil", armor.foil());
		result.addProperty("enchantability", armor.enchantability());
		result.addProperty("defense", armor.defense());
		result.addProperty("toughness", armor.toughness());
		result.addProperty("knockbackResistance", armor.knockbackResistance());
		result.addProperty("durability", armor.durability());
		return result;
	}

	private static JsonObject describeEntity(com.yeyito.littlechemistry.content.DynamicEntityProperties entity) {
		JsonObject result = new JsonObject();
		result.addProperty("movement", entity.movement().serializedName());
		result.addProperty("disposition", entity.disposition().serializedName());
		result.addProperty("width", entity.width());
		result.addProperty("height", entity.height());
		result.addProperty("eyeHeight", entity.eyeHeight());
		result.addProperty("maxHealth", entity.maxHealth());
		result.addProperty("movementSpeed", entity.movementSpeed());
		result.addProperty("attackDamage", entity.attackDamage());
		result.addProperty("armor", entity.armor());
		result.addProperty("knockbackResistance", entity.knockbackResistance());
		result.addProperty("followRange", entity.followRange());
		result.addProperty("experienceReward", entity.experienceReward());
		result.addProperty("fireImmune", entity.fireImmune());
		result.addProperty("ambientSound", entity.ambientSound().toString());
		result.addProperty("hurtSound", entity.hurtSound().toString());
		result.addProperty("deathSound", entity.deathSound().toString());
		JsonArray drops = new JsonArray();
		for (var drop : entity.drops()) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("item", drop.item().toString());
			encoded.addProperty("minimum", drop.minimum());
			encoded.addProperty("maximum", drop.maximum());
			encoded.addProperty("chance", drop.chance());
			drops.add(encoded);
		}
		result.add("drops", drops);
		if (entity.vehicle() != null) {
			result.add("vehicle", com.yeyito.littlechemistry.content.DynamicContentJson.encodeVehicle(entity.vehicle()));
		}
		return result;
	}

	private static JsonObject summarizeBehavior(String source) {
		JsonObject result = new JsonObject();
		JsonArray callbacks = new JsonArray();
		for (DynamicBehaviorCapability capability : DynamicBehaviorSource.capabilities(source)) {
			callbacks.add(capability.callbackName());
		}
		result.add("implementedCallbacks", callbacks);
		return result;
	}

	/** Invented effects and potions, by the ids other content and commands use. */
	private static JsonObject describeAlchemy(com.yeyito.littlechemistry.content.DynamicAlchemy alchemy) {
		JsonObject encoded = new JsonObject();
		JsonArray effects = new JsonArray();
		for (var effect : alchemy.effects()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", "little_chemistry:" + effect.id());
			value.addProperty("name", effect.displayName());
			value.addProperty("category", effect.category().serializedName());
			value.addProperty("color", String.format(java.util.Locale.ROOT, "%06X", effect.color()));
			JsonArray attributes = new JsonArray();
			for (var attribute : effect.attributes()) {
				attributes.add(attribute.attribute() + " " + attribute.operation() + " " + attribute.amount() + " per level");
			}
			value.add("attributes", attributes);
			if (effect.pulse() != 0) value.addProperty("pulse", effect.pulse() + " health every " + effect.tickInterval() + " ticks per level");
			if (effect.instant()) value.addProperty("instant", true);
			effects.add(value);
		}
		encoded.add("effects", effects);
		JsonArray potions = new JsonArray();
		for (var potion : alchemy.potions()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", "little_chemistry:" + potion.id());
			value.addProperty("name", "Potion of " + potion.displayName());
			JsonArray effectsGiven = new JsonArray();
			for (var effect : potion.effects()) {
				effectsGiven.add(effect.effect() + " " + effect.durationTicks() + " ticks, amplifier " + effect.amplifier());
			}
			value.add("effects", effectsGiven);
			JsonArray recipes = new JsonArray();
			for (var recipe : potion.recipes()) recipes.add(recipe.base() + " + " + recipe.reagent());
			value.add("brewedFrom", recipes);
			potions.add(value);
		}
		encoded.add("potions", potions);
		return encoded;
	}
}
