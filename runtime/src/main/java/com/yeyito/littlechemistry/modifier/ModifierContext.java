package com.yeyito.littlechemistry.modifier;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What a running rule (or an escape-hatch {@code behavior} action) knows. Server thread.
 *
 * @param level        the bearer's level
 * @param bearer       the entity carrying the modifier (an item modifier's holder; an effect's affected entity)
 * @param trigger      what fired
 * @param id           the modifier's (or effect's) id
 * @param stacks       stack count (an effect's amplifier + 1)
 * @param modifier     the modifier, or null for an effect's rules
 * @param stack        an item modifier's stack, else null
 * @param owner        the generated content that owns the modifier or effect, or null for a host's own
 * @param other        the trigger's other party (victim, attacker, killer, target), or null
 * @param damageSource the damage of a hit/hurt/kill/death trigger, or null
 * @param damage       its amount, or 0
 */
public record ModifierContext(ServerLevel level, LivingEntity bearer, ModifierTrigger trigger, String id, int stacks,
		@Nullable DynamicModifierSpec modifier, @Nullable ItemStack stack, @Nullable DynamicContentDefinition owner,
		@Nullable Entity other, @Nullable DamageSource damageSource, float damage) {
}
