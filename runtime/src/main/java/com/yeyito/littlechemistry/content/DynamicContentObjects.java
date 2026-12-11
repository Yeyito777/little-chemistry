package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.crafting.DynamicWorkstationMenu;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ContainerStorage;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.UUID;

public final class DynamicContentObjects {
	public static DataComponentType<Identifier> CONTENT_ID;
	public static DataComponentType<UUID> STORAGE_ID;
	public static DataComponentType<DynamicHeldState> HELD_STATE;
	/** Hold-to-use for ordinary generated items: animation and duration (see {@link DynamicItemUse}). */
	public static DataComponentType<DynamicItemUse> USE;
	/** A gauge bar under the slot driven by a held-state value (see {@link DynamicItemBar}). */
	public static DataComponentType<DynamicItemBar> ITEM_BAR;
	/** Item tags this stack belongs to beyond its carrier's (see {@link DynamicItemTags}). */
	public static DataComponentType<DynamicItemTags> ITEM_TAGS;
	/** What a generated ingredient leaves in the grid when a recipe consumes it (an empty bottle, bucket, or mold). */
	public static DataComponentType<net.minecraft.world.item.ItemStackTemplate> CRAFT_REMAINDER;
	public static DynamicCarrierItem ITEM;
	public static DynamicCarrierItem TOOL_HELD_ITEM;
	private static final Map<DynamicHeldType, Item> HELD_ITEMS = new EnumMap<>(DynamicHeldType.class);
	public static DynamicCarrierItem ARMOR_HEAD;
	public static DynamicCarrierItem ARMOR_CHEST;
	public static DynamicCarrierItem ARMOR_LEGGINGS;
	public static DynamicCarrierItem ARMOR_BOOTS;
	public static DynamicEntitySpawnerItem ENTITY_SPAWNER;
	public static DynamicCarrierBlock BLOCK;
	public static DynamicCarrierBlockItem BLOCK_ITEM;
	public static BlockEntityType<DynamicBlockEntity> BLOCK_ENTITY_TYPE;

	private DynamicContentObjects() {
	}

	public static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(
				DynamicRegistryAccess::serverStarted);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(
				stopped -> DynamicRegistryAccess.serverStopped());
		CONTENT_ID = Registry.register(
				BuiltInRegistries.DATA_COMPONENT_TYPE,
				Engine.id("content_id"),
				DataComponentType.<Identifier>builder()
						.persistent(Identifier.CODEC)
						.networkSynchronized(Identifier.STREAM_CODEC)
						.build()
		);
		STORAGE_ID = Registry.register(
				BuiltInRegistries.DATA_COMPONENT_TYPE,
				Engine.id("storage_id"),
				DataComponentType.<UUID>builder()
						.persistent(UUIDUtil.STRING_CODEC)
						.networkSynchronized(UUIDUtil.STREAM_CODEC)
						.build()
		);

		KeptBlockContents.register();

		HELD_STATE = Registry.register(
				BuiltInRegistries.DATA_COMPONENT_TYPE,
				Engine.id("held_state"),
				DataComponentType.<DynamicHeldState>builder()
						.persistent(DynamicHeldState.CODEC)
						.networkSynchronized(DynamicHeldState.STREAM_CODEC)
						.build()
		);

		USE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Engine.id("use"),
				DataComponentType.<DynamicItemUse>builder().persistent(DynamicItemUse.CODEC)
						.networkSynchronized(DynamicItemUse.STREAM_CODEC).build());
		ITEM_BAR = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Engine.id("item_bar"),
				DataComponentType.<DynamicItemBar>builder().persistent(DynamicItemBar.CODEC)
						.networkSynchronized(DynamicItemBar.STREAM_CODEC).build());
		ITEM_TAGS = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Engine.id("item_tags"),
				DataComponentType.<DynamicItemTags>builder().persistent(DynamicItemTags.CODEC)
						.networkSynchronized(DynamicItemTags.STREAM_CODEC).build());

		CRAFT_REMAINDER = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, Engine.id("craft_remainder"),
				DataComponentType.<net.minecraft.world.item.ItemStackTemplate>builder()
						.persistent(net.minecraft.world.item.ItemStackTemplate.CODEC)
						.networkSynchronized(net.minecraft.world.item.ItemStackTemplate.STREAM_CODEC).build());

		ITEM = registerHeldCarrier(DynamicHeldType.REGULAR, "dynamic_item",
				DynamicCarrierItem::new, UnaryOperator.identity());
		TOOL_HELD_ITEM = registerHeldCarrier(DynamicHeldType.TOOL, "dynamic_tool",
				DynamicCarrierItem::new, properties -> properties.stacksTo(1));
		registerHeldCarrier(DynamicHeldType.ROD, "dynamic_rod",
				DynamicCarrierItem::new, UnaryOperator.identity());
		registerHeldCarrier(DynamicHeldType.BOW, "dynamic_bow",
				DynamicBowCarrierItem::new, UnaryOperator.identity());
		registerHeldCarrier(DynamicHeldType.CROSSBOW, "dynamic_crossbow",
				DynamicCrossbowCarrierItem::new, properties -> properties
						.component(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY));
		registerHeldCarrier(DynamicHeldType.MACE, "dynamic_mace",
				DynamicCarrierItem::new, UnaryOperator.identity());
		registerHeldCarrier(DynamicHeldType.SPEAR, "dynamic_spear",
				DynamicCarrierItem::new, UnaryOperator.identity());

		ARMOR_HEAD = registerArmorCarrier("dynamic_armor_head");
		ARMOR_CHEST = registerArmorCarrier("dynamic_armor_chest");
		ARMOR_LEGGINGS = registerArmorCarrier("dynamic_armor_leggings");
		ARMOR_BOOTS = registerArmorCarrier("dynamic_armor_boots");

		ResourceKey<Item> entitySpawnerKey = ResourceKey.create(Registries.ITEM,
				Engine.id("dynamic_entity"));
		ENTITY_SPAWNER = Registry.register(BuiltInRegistries.ITEM, entitySpawnerKey,
				new DynamicEntitySpawnerItem(new Item.Properties().setId(entitySpawnerKey)));

		ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, Engine.id("dynamic_block"));
		BLOCK = Registry.register(
				BuiltInRegistries.BLOCK,
				blockKey,
				new DynamicCarrierBlock(BlockBehaviour.Properties.of()
						.setId(blockKey)
						.strength(1.5F, 6.0F)
						.randomTicks()
						.dynamicShape()
						.lightLevel(state -> state.getValue(DynamicCarrierBlock.LIGHT_LEVEL)))
		);

		ResourceKey<Item> blockItemKey = ResourceKey.create(Registries.ITEM, Engine.id("dynamic_block"));
		BLOCK_ITEM = Registry.register(
				BuiltInRegistries.ITEM,
				blockItemKey,
				new DynamicCarrierBlockItem(BLOCK, new Item.Properties().setId(blockItemKey).useBlockDescriptionPrefix())
		);

		BLOCK_ENTITY_TYPE = Registry.register(
				BuiltInRegistries.BLOCK_ENTITY_TYPE,
				Engine.id("dynamic_block"),
				new BlockEntityType<>(DynamicBlockEntity::new, Set.of(BLOCK))
		);
			DynamicWorkstationMenu.register();
			ItemStorage.SIDED.registerForBlockEntity((blockEntity, side) -> {
				return com.yeyito.littlechemistry.transport.TransportStorages.items(blockEntity, side,
						blockEntity.isWorkstation() ? new DynamicWorkstationItemStorage(blockEntity, side)
						: blockEntity.isStorage() ? ContainerStorage.of(blockEntity, side) : null);
			},
					BLOCK_ENTITY_TYPE);
	}

	public static ItemStack createStack(DynamicContentDefinition definition) {
		Item carrier = switch (definition.type()) {
			case BLOCK -> BLOCK_ITEM;
			case ITEM -> heldCarrier(definition.item().heldType());
			case ARMOR -> armorCarrier(definition.armor().slot());
			case ENTITY -> ENTITY_SPAWNER;
		};
		ItemStack stack = new ItemStack(carrier);
		stack.set(CONTENT_ID, Engine.id(definition.name()));
		stack.set(DataComponents.RARITY, definition.rarity());
		if (definition.item() != null) {
			DynamicItemProperties properties = definition.item();
			int projectileDurability = projectileDurability(properties);
			if (properties.heldType().isNativeProjectileWeapon() && projectileDurability > 0) {
				stack.set(DataComponents.MAX_STACK_SIZE, properties.maxStack());
				stack.set(DataComponents.MAX_DAMAGE, projectileDurability);
				stack.set(DataComponents.DAMAGE, 0);
			} else {
				stack.set(DataComponents.MAX_STACK_SIZE, properties.maxStack());
				if (properties.heldType().isNativeProjectileWeapon()) {
					stack.remove(DataComponents.MAX_DAMAGE);
					stack.remove(DataComponents.DAMAGE);
				}
			}
			setFoil(stack, properties.foil());
			if (properties.enchantability() > 0) {
				stack.set(DataComponents.ENCHANTABLE, new Enchantable(properties.enchantability()));
			} else stack.remove(DataComponents.ENCHANTABLE);
			if (properties.food() != null) {
				DynamicFoodProperties food = properties.food();
				stack.set(DataComponents.FOOD, new FoodProperties(food.hunger(), food.saturation(), food.alwaysEdible()));
				var consumable = Consumables.defaultFood().consumeSeconds(food.consumeSeconds());
				for (DynamicFoodEffect effect : food.effects()) {
					var instance = effect.instance();
					if (instance != null) consumable.onConsume(new ApplyStatusEffectsConsumeEffect(instance, effect.probability()));
				}
				stack.set(DataComponents.CONSUMABLE, consumable.build());
			}
			if (properties.tool() == DynamicTool.NONE && properties.durability() > 0) {
				stack.set(DataComponents.MAX_DAMAGE, properties.durability());
				stack.set(DataComponents.DAMAGE, 0);
			}
			if (properties.tool() != DynamicTool.NONE) {
				stack.set(DataComponents.TOOL, tool(properties));
				stack.set(DataComponents.MAX_DAMAGE, properties.durability());
				stack.set(DataComponents.DAMAGE, 0);
				// Axes knock a raised shield down for 5 seconds, as vanilla axes do.
				stack.set(DataComponents.WEAPON, new Weapon(properties.damagePerAttack(),
						properties.tool() == DynamicTool.AXE ? 5.0F : 0.0F));
				setBlockTransformer(stack, properties.tool());
			} else if (properties.itemType() != DynamicItemType.TOOL && properties.damagePerAttack() > 0) {
				stack.set(DataComponents.WEAPON, new Weapon(properties.damagePerAttack()));
			}
				ItemAttributeModifiers attributes = attributes(properties);
				if (attributes != null) stack.set(DataComponents.ATTRIBUTE_MODIFIERS, attributes);
				if (definition.storage() != null) {
					stack.set(DataComponents.MAX_STACK_SIZE, 1);
					stack.set(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
				}
		}
		if (definition.armor() != null) {
			DynamicArmorProperties armor = definition.armor();
			stack.set(DataComponents.MAX_STACK_SIZE, 1);
			setFoil(stack, armor.foil());
			if (armor.enchantability() > 0) {
				stack.set(DataComponents.ENCHANTABLE, new Enchantable(armor.enchantability()));
			}
			stack.set(DataComponents.MAX_DAMAGE, armor.durability());
			stack.set(DataComponents.DAMAGE, 0);
			stack.set(DataComponents.EQUIPPABLE, Equippable.builder(armor.slot().equipmentSlot())
					.setAsset(armorAsset(definition.effectiveArmorDisplayTextureHash()))
					.build());
			stack.set(DataComponents.ATTRIBUTE_MODIFIERS, attributes(armor));
		}
		if (definition.entity() != null) {
			stack.set(DataComponents.MAX_STACK_SIZE, 64);
		}
		applyGeneratedComponents(stack, definition, DynamicRegistryAccess.current());
		com.yeyito.littlechemistry.screen.ScreenServer.applyBook(definition, stack);
		if (definition.enchantment() != null) {
			com.yeyito.littlechemistry.enchantment.DynamicEnchantments.decorateTome(definition, stack);
		}
		com.yeyito.littlechemistry.live.LiveContentHooks.stackCreated(definition.name(), stack);
		return stack;
	}

	/**
	 * Applies the definition's native components over the engine's. Attribute modifiers add to the engine's (attack,
	 * reach, armor) rather than replacing them; armor keeps its slot and worn artwork.
	 */
	static void applyGeneratedComponents(ItemStack stack, DynamicContentDefinition definition,
			net.minecraft.core.HolderLookup.Provider registries) {
		if (definition.components().isEmpty()) return;
		net.minecraft.core.component.DataComponentPatch patch = definition.components().patch(registries);
		if (patch.isEmpty()) return;
		ItemAttributeModifiers engineModifiers = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
		stack.applyComponents(patch);
		ItemAttributeModifiers generated = stack.get(DataComponents.ATTRIBUTE_MODIFIERS);
		if (engineModifiers != null && generated != null && generated != engineModifiers) {
			stack.set(DataComponents.ATTRIBUTE_MODIFIERS, withEngineModifiers(generated, engineModifiers));
		}
		if (definition.armor() != null) {
			Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
			var asset = java.util.Optional.of(armorAsset(definition.effectiveArmorDisplayTextureHash()));
			var slot = definition.armor().slot().equipmentSlot();
			if (equippable != null && (equippable.slot() != slot || !equippable.assetId().equals(asset))) {
				stack.set(DataComponents.EQUIPPABLE, new Equippable(slot, equippable.equipSound(), asset,
						equippable.cameraOverlay(), equippable.allowedEntities(), equippable.dispensable(),
						equippable.swappable(), equippable.damageOnHurt(), equippable.equipOnInteract(),
						equippable.canBeSheared(), equippable.shearingSound()));
			}
		}
	}

	/** {@code current} with every engine-owned modifier (matched by attribute and ID) present at its engine value. */
	static ItemAttributeModifiers withEngineModifiers(ItemAttributeModifiers current, ItemAttributeModifiers engine) {
		List<ItemAttributeModifiers.Entry> merged = new ArrayList<>(current.modifiers().size() + engine.modifiers().size());
		outer:
		for (ItemAttributeModifiers.Entry entry : current.modifiers()) {
			for (ItemAttributeModifiers.Entry owned : engine.modifiers()) {
				if (entry.matches(owned.attribute(), owned.modifier().id())) continue outer;
			}
			merged.add(entry);
		}
		merged.addAll(engine.modifiers());
		return new ItemAttributeModifiers(List.copyOf(merged));
	}

	/** Mining rules a vanilla tool of the same kind has; swords keep vanilla's cobweb and instant-break rules. */
	private static Tool tool(DynamicItemProperties properties) {
		List<Tool.Rule> rules = new ArrayList<>();
		if (properties.tool() == DynamicTool.SWORD) {
			rules.add(Tool.Rule.minesAndDrops(net.minecraft.core.HolderSet.direct(
					net.minecraft.world.level.block.Blocks.COBWEB.builtInRegistryHolder()),
					Math.max(15.0F, properties.breakingSpeed())));
			rules.add(Tool.Rule.overrideSpeed(BuiltInRegistries.BLOCK.getOrThrow(
					net.minecraft.tags.BlockTags.SWORD_INSTANTLY_MINES), Float.MAX_VALUE));
			rules.add(Tool.Rule.overrideSpeed(BuiltInRegistries.BLOCK.getOrThrow(properties.tool().mineableBlocks()),
					properties.breakingSpeed()));
			return new Tool(List.copyOf(rules), 1.0F, properties.damagePerBlock(), false);
		}
		rules.add(Tool.Rule.deniesDrops(BuiltInRegistries.BLOCK.getOrThrow(properties.breakingPower().incorrectBlocks())));
		rules.add(Tool.Rule.minesAndDrops(BuiltInRegistries.BLOCK.getOrThrow(properties.tool().mineableBlocks()),
				properties.breakingSpeed()));
		return new Tool(List.copyOf(rules), 1.0F, properties.damagePerBlock(), true);
	}

	/** Axes strip and scrape, shovels flatten paths, hoes till: 26.3 does these through a block-transformer component. */
	private static void setBlockTransformer(ItemStack stack, DynamicTool tool) {
		var key = switch (tool) {
			case AXE -> net.minecraft.world.item.component.BlockTransformers.AXE;
			case SHOVEL -> net.minecraft.world.item.component.BlockTransformers.SHOVEL;
			case HOE -> net.minecraft.world.item.component.BlockTransformers.HOE;
			default -> null;
		};
		var registries = DynamicRegistryAccess.current();
		if (key == null || registries == null) return;
		registries.lookup(Registries.BLOCK_TRANSFORMER).flatMap(lookup -> lookup.get(key))
				.ifPresent(holder -> stack.set(DataComponents.BLOCK_TRANSFORMER, holder));
	}

	/** A tellraw-style item link with the custom tier color and vanilla item hover event. */
	public static Component displayName(DynamicContentDefinition definition) {
		return createStack(definition).getDisplayName().copy().withStyle(definition.rarityTier().nameStyle());
	}

	/** Plain name for screen titles: no chat brackets, hover card or rarity colour. */
	public static Component title(DynamicContentDefinition definition) {
		return createStack(definition).getHoverName().plainCopy();
	}

	public static void refreshDynamicAttributes(ItemStack stack) {
		DynamicContentDefinition definition = definition(stack);
		if (definition == null) return;
		Rarity currentRarity = stack.getOrDefault(DataComponents.RARITY, Rarity.COMMON);
		if (currentRarity != definition.rarity()) stack.set(DataComponents.RARITY, definition.rarity());
			if (definition.item() != null) {
				DynamicItemProperties properties = definition.item();
				if (definition.storage() != null) {
					if (stack.getOrDefault(DataComponents.MAX_STACK_SIZE, 1) != 1) {
						stack.set(DataComponents.MAX_STACK_SIZE, 1);
					}
					if (!stack.has(DataComponents.CONTAINER)) {
						stack.set(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
					}
				}
				if (properties.enchantability() > 0) {
				Enchantable expected = new Enchantable(properties.enchantability());
				if (!expected.equals(stack.get(DataComponents.ENCHANTABLE))) {
					stack.set(DataComponents.ENCHANTABLE, expected);
				}
			} else stack.remove(DataComponents.ENCHANTABLE);
			if (properties.heldType().isNativeProjectileWeapon()) {
				int durability = projectileDurability(properties);
				if (durability > 0) {
					if (stack.getOrDefault(DataComponents.MAX_STACK_SIZE, 1) != 1) {
						stack.set(DataComponents.MAX_STACK_SIZE, 1);
					}
					if (stack.getOrDefault(DataComponents.MAX_DAMAGE, 0) != durability) {
						stack.set(DataComponents.MAX_DAMAGE, durability);
					}
					int damage = stack.getOrDefault(DataComponents.DAMAGE, 0);
					if (!stack.has(DataComponents.DAMAGE) || damage < 0 || damage > durability) {
						stack.set(DataComponents.DAMAGE, Math.max(0, Math.min(damage, durability)));
					}
				} else {
					// Old V3.5 catalogs could define stackable visual bows. Remove damage first so their
					// decoded stacks never transiently combine MAX_DAMAGE with a stack size above one.
					stack.remove(DataComponents.DAMAGE);
					stack.remove(DataComponents.MAX_DAMAGE);
					if (stack.getOrDefault(DataComponents.MAX_STACK_SIZE, 1) != properties.maxStack()) {
						stack.set(DataComponents.MAX_STACK_SIZE, properties.maxStack());
					}
				}
			}
		}
		if (definition.item() != null && definition.item().tool() != DynamicTool.NONE
				&& !stack.has(DataComponents.BLOCK_TRANSFORMER)
				&& !definition.components().sets(DataComponents.BLOCK_TRANSFORMER)) {
			setBlockTransformer(stack, definition.item().tool());
		}
		// Stacks made before foil stopped forcing the glint off: enchanted generated gear shows the glint again.
		if (Boolean.FALSE.equals(stack.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE))) {
			stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
		}
		ItemAttributeModifiers expected = definition.armor() != null
				? attributes(definition.armor())
				: definition.item() != null ? attributes(definition.item()) : null;
		if (expected == null) return;
		// Only the engine's own modifiers are enforced: generated components and behavior may add their own.
		ItemAttributeModifiers current = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		if (!hasEngineModifiers(current, expected)) {
			stack.set(DataComponents.ATTRIBUTE_MODIFIERS, withEngineModifiers(current, expected));
		}
	}

	/** Foil forces the glint on; otherwise the glint follows enchantments as on vanilla items. */
	private static void setFoil(ItemStack stack, boolean foil) {
		if (foil) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		else stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
	}

	private static boolean hasEngineModifiers(ItemAttributeModifiers current, ItemAttributeModifiers engine) {
		for (ItemAttributeModifiers.Entry owned : engine.modifiers()) {
			if (!current.modifiers().contains(owned)) return false;
		}
		return true;
	}

	/** Total attack damage; an ordinary item that only sets attack speed hits like a fist. */
	private static double attackDamage(DynamicItemProperties properties) {
		return properties.itemType() != DynamicItemType.TOOL && properties.attackDamage() == 0.0
				? Attributes.ATTACK_DAMAGE.value().getDefaultValue() : properties.attackDamage();
	}

	private static ItemAttributeModifiers attributes(DynamicItemProperties properties) {
		ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
		boolean hasAttributes = false;
		if (properties.itemType() == DynamicItemType.TOOL || properties.hasAttack()) {
			double baseAttackDamage = Attributes.ATTACK_DAMAGE.value().getDefaultValue();
			double baseAttackSpeed = Attributes.ATTACK_SPEED.value().getDefaultValue();
			builder
					.add(Attributes.ATTACK_DAMAGE,
							new AttributeModifier(Item.BASE_ATTACK_DAMAGE_ID, attackDamage(properties) - baseAttackDamage, AttributeModifier.Operation.ADD_VALUE),
							EquipmentSlotGroup.MAINHAND)
					.add(Attributes.ATTACK_SPEED,
							new AttributeModifier(Item.BASE_ATTACK_SPEED_ID, properties.attackSpeed() - baseAttackSpeed, AttributeModifier.Operation.ADD_VALUE),
							EquipmentSlotGroup.MAINHAND);
			hasAttributes = true;
		}
		if (properties.reach() > 0.0) {
			builder
					.add(Attributes.BLOCK_INTERACTION_RANGE,
							new AttributeModifier(Engine.id("dynamic_item_block_reach"), properties.reach(), AttributeModifier.Operation.ADD_VALUE),
							EquipmentSlotGroup.MAINHAND)
					.add(Attributes.ENTITY_INTERACTION_RANGE,
							new AttributeModifier(Engine.id("dynamic_item_entity_reach"), properties.reach(), AttributeModifier.Operation.ADD_VALUE),
							EquipmentSlotGroup.MAINHAND);
			hasAttributes = true;
		}
		return hasAttributes ? builder.build() : null;
	}

	private static ItemAttributeModifiers attributes(DynamicArmorProperties armor) {
		ItemAttributeModifiers.Builder builder = ItemAttributeModifiers.builder();
		Identifier modifierId = Engine.id("armor." + armor.slot().serializedName());
		builder.add(Attributes.ARMOR,
				new AttributeModifier(modifierId, armor.defense(), AttributeModifier.Operation.ADD_VALUE),
				armor.slot().slotGroup());
		builder.add(Attributes.ARMOR_TOUGHNESS,
				new AttributeModifier(modifierId, armor.toughness(), AttributeModifier.Operation.ADD_VALUE),
				armor.slot().slotGroup());
		if (armor.knockbackResistance() > 0.0) {
			builder.add(Attributes.KNOCKBACK_RESISTANCE,
					new AttributeModifier(modifierId, armor.knockbackResistance(), AttributeModifier.Operation.ADD_VALUE),
					armor.slot().slotGroup());
		}
		return builder.build();
	}

	public static ResourceKey<EquipmentAsset> armorAsset(String textureHash) {
		return ResourceKey.create(EquipmentAssets.ROOT_ID, Engine.id("dynamic/" + textureHash));
	}

	private static <T extends Item> T registerHeldCarrier(DynamicHeldType heldType, String name,
			Function<Item.Properties, T> factory, UnaryOperator<Item.Properties> configure) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Engine.id(name));
		T carrier = Registry.register(BuiltInRegistries.ITEM, key,
				factory.apply(configure.apply(new Item.Properties().setId(key))));
		HELD_ITEMS.put(heldType, carrier);
		return carrier;
	}

	private static Item heldCarrier(DynamicHeldType heldType) {
		Item carrier = HELD_ITEMS.get(heldType);
		if (carrier == null) throw new IllegalStateException("No carrier registered for held type " + heldType);
		return carrier;
	}

	static Class<? extends Item> carrierClassFor(DynamicHeldType heldType) {
		return switch (heldType) {
			case BOW -> DynamicBowCarrierItem.class;
			case CROSSBOW -> DynamicCrossbowCarrierItem.class;
			default -> DynamicCarrierItem.class;
		};
	}

	private static int projectileDurability(DynamicItemProperties properties) {
		if (!properties.heldType().isNativeProjectileWeapon()) return 0;
		if (properties.projectileWeapon() != null) return properties.projectileWeapon().durability();
		return properties.maxStack() == 1 ? properties.heldType().nativeDurability() : 0;
	}

	private static DynamicCarrierItem registerArmorCarrier(String name) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Engine.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key,
				new DynamicCarrierItem(new Item.Properties().setId(key).stacksTo(1)));
	}

	private static DynamicCarrierItem armorCarrier(DynamicArmorSlot slot) {
		return switch (slot) {
			case HEAD -> ARMOR_HEAD;
			case CHEST -> ARMOR_CHEST;
			case LEGGINGS -> ARMOR_LEGGINGS;
			case BOOTS -> ARMOR_BOOTS;
		};
	}

	/** The remainder a consumed ingredient leaves: a generated stack's own, else its item's vanilla one; null for none. */
	public static net.minecraft.world.item.ItemStackTemplate craftingRemainder(ItemStack stack) {
		if (CRAFT_REMAINDER != null) {
			net.minecraft.world.item.ItemStackTemplate own = stack.get(CRAFT_REMAINDER);
			if (own != null) return own;
		}
		return stack.getItem().getCraftingRemainder();
	}

	public static ItemStack createBlockStack(Identifier contentId) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(contentId);
		if (definition != null && definition.type() == DynamicContentType.BLOCK) {
			return createStack(definition);
		}
		ItemStack stack = new ItemStack(BLOCK_ITEM);
		if (contentId != null) {
			stack.set(CONTENT_ID, contentId);
		}
		return stack;
	}

	public static DynamicContentDefinition definition(ItemStack stack) {
		Identifier contentId = stack.get(CONTENT_ID);
		return DynamicContentCatalog.find(contentId);
	}

	/**
	 * Whether two stacks hold the same item: the same registry item and, for generated content, the same invention
	 * ({@link #CONTENT_ID}). Count, damage, and other components are ignored, like {@link ItemStack#isSameItem}.
	 *
	 * <p>Every generated item of one kind shares a carrier item, so {@code a.getItem() == b.getItem()} and
	 * {@code a.is(b.getItem())} match ANY two inventions of that kind (scoria and pumice). Compare stacks with this
	 * (or {@link ItemStack#isSameItem}, which the engine makes respect invention identity) or, ignoring nothing,
	 * {@link ItemStack#isSameItemSameComponents}.</p>
	 */
	public static boolean sameItem(ItemStack first, ItemStack second) {
		return first.is(second.getItem()) && sameContent(first, second);
	}

	/** Whether two stacks carry the same generated-content id (both none for ordinary items). */
	public static boolean sameContent(ItemStack first, ItemStack second) {
		return CONTENT_ID == null || java.util.Objects.equals(first.get(CONTENT_ID), second.get(CONTENT_ID));
	}

	/** Infrastructure carriers are never valid standalone item identities. */
	public static boolean isCarrierItem(Item item) {
		return item instanceof DynamicItemCarrier || item instanceof DynamicCarrierBlockItem
				|| item instanceof DynamicEntitySpawnerItem;
	}
}
