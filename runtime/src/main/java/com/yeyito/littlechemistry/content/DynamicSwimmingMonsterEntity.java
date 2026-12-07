package com.yeyito.littlechemistry.content;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;

/** Hostile swimming carrier with vanilla Enemy interoperability and monster-category semantics. */
public final class DynamicSwimmingMonsterEntity extends DynamicSwimmingEntity implements Enemy {
	public DynamicSwimmingMonsterEntity(EntityType<? extends DynamicSwimmingMonsterEntity> type, Level level) {
		super(type, level);
	}
}
