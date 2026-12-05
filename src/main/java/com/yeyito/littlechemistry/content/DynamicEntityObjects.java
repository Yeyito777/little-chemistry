package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.LittleChemistry;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

/** Fixed registry infrastructure used by every logical generated entity. */
public final class DynamicEntityObjects {
	public static EntityType<DynamicCarrierEntity> GROUND_CREATURE;
	public static EntityType<DynamicGroundMonsterEntity> GROUND_MONSTER;
	public static EntityType<DynamicFlyingEntity> FLYING_CREATURE;
	public static EntityType<DynamicFlyingMonsterEntity> FLYING_MONSTER;
	public static EntityType<DynamicVehicleEntity> VEHICLE;
	public static EntityType<DynamicSwimmingEntity> SWIMMING_CREATURE;
	public static EntityType<DynamicSwimmingMonsterEntity> SWIMMING_MONSTER;

	private DynamicEntityObjects() {
	}

	public static void register() {
		ResourceKey<EntityType<?>> groundCreatureKey = key("dynamic_ground_creature");
		GROUND_CREATURE = Registry.register(BuiltInRegistries.ENTITY_TYPE, groundCreatureKey,
				EntityType.Builder.of(DynamicCarrierEntity::new, MobCategory.CREATURE)
						.sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(2)
						.noSummon().noLootTable().build(groundCreatureKey));

		ResourceKey<EntityType<?>> groundMonsterKey = key("dynamic_ground_monster");
		GROUND_MONSTER = Registry.register(BuiltInRegistries.ENTITY_TYPE, groundMonsterKey,
				EntityType.Builder.of(DynamicGroundMonsterEntity::new, MobCategory.MONSTER)
						.sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(2)
						.noSummon().noLootTable().notInPeaceful().build(groundMonsterKey));

		ResourceKey<EntityType<?>> flyingCreatureKey = key("dynamic_flying_creature");
		FLYING_CREATURE = Registry.register(BuiltInRegistries.ENTITY_TYPE, flyingCreatureKey,
				EntityType.Builder.of(DynamicFlyingEntity::new, MobCategory.CREATURE)
						.sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(2)
						.noSummon().noLootTable().build(flyingCreatureKey));

		ResourceKey<EntityType<?>> flyingMonsterKey = key("dynamic_flying_monster");
		FLYING_MONSTER = Registry.register(BuiltInRegistries.ENTITY_TYPE, flyingMonsterKey,
				EntityType.Builder.of(DynamicFlyingMonsterEntity::new, MobCategory.MONSTER)
						.sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(2)
						.noSummon().noLootTable().notInPeaceful().build(flyingMonsterKey));

		ResourceKey<EntityType<?>> vehicleKey = key("dynamic_vehicle");
		VEHICLE = Registry.register(BuiltInRegistries.ENTITY_TYPE, vehicleKey,
				EntityType.Builder.of(DynamicVehicleEntity::new, MobCategory.MISC)
						.sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(1)
						.noSummon().noLootTable().build(vehicleKey));

		ResourceKey<EntityType<?>> swimmingCreatureKey = key("dynamic_swimming_creature");
		SWIMMING_CREATURE = Registry.register(BuiltInRegistries.ENTITY_TYPE, swimmingCreatureKey,
				EntityType.Builder.of(DynamicSwimmingEntity::new, MobCategory.WATER_CREATURE)
						.sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(2)
						.noSummon().noLootTable().build(swimmingCreatureKey));

		ResourceKey<EntityType<?>> swimmingMonsterKey = key("dynamic_swimming_monster");
		SWIMMING_MONSTER = Registry.register(BuiltInRegistries.ENTITY_TYPE, swimmingMonsterKey,
				EntityType.Builder.of(DynamicSwimmingMonsterEntity::new, MobCategory.MONSTER)
						.sized(1.0F, 1.0F).clientTrackingRange(10).updateInterval(2)
						.noSummon().noLootTable().notInPeaceful().build(swimmingMonsterKey));

		FabricDefaultAttributeRegistry.register(SWIMMING_CREATURE, DynamicCarrierEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(SWIMMING_MONSTER, DynamicCarrierEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(VEHICLE, DynamicCarrierEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(GROUND_CREATURE, DynamicCarrierEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(GROUND_MONSTER, DynamicCarrierEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(FLYING_CREATURE, DynamicCarrierEntity.createAttributes());
		FabricDefaultAttributeRegistry.register(FLYING_MONSTER, DynamicCarrierEntity.createAttributes());
	}

	public static EntityType<? extends DynamicCarrierEntity> carrier(DynamicEntityMovement movement,
			DynamicEntityDisposition disposition) {
		if (movement == DynamicEntityMovement.VEHICLE) return VEHICLE;
		boolean hostile = disposition == DynamicEntityDisposition.HOSTILE;
		if (movement == DynamicEntityMovement.FLYING) return hostile ? FLYING_MONSTER : FLYING_CREATURE;
		if (movement == DynamicEntityMovement.SWIMMING) return hostile ? SWIMMING_MONSTER : SWIMMING_CREATURE;
		return hostile ? GROUND_MONSTER : GROUND_CREATURE;
	}

	public static boolean matches(DynamicCarrierEntity carrier, DynamicEntityProperties properties) {
		if (carrier instanceof DynamicVehicleEntity != (properties.movement() == DynamicEntityMovement.VEHICLE)) {
			return false;
		}
		if (carrier instanceof DynamicVehicleEntity) return true;
		boolean flying = carrier instanceof DynamicFlyingEntity;
		boolean swimming = carrier instanceof DynamicSwimmingEntity;
		boolean hostile = carrier instanceof net.minecraft.world.entity.monster.Enemy;
		return flying == (properties.movement() == DynamicEntityMovement.FLYING)
				&& swimming == (properties.movement() == DynamicEntityMovement.SWIMMING)
				&& hostile == (properties.disposition() == DynamicEntityDisposition.HOSTILE);
	}

	private static ResourceKey<EntityType<?>> key(String path) {
		return ResourceKey.create(Registries.ENTITY_TYPE, LittleChemistry.id(path));
	}
}
