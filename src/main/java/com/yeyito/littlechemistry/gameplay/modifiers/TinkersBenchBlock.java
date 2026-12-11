package com.yeyito.littlechemistry.gameplay.modifiers;

import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.Modifiers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The Tinker's Bench: with a piece of gear in one hand and an Essence in the other, using the bench works the
 * essence's modifier into the gear (costs levels); with lapis instead of an essence it rerolls the gear's modifiers
 * (costs lapis and levels). The grindstone takes modifiers off. Used any other way, it opens the wish screen.
 */
public final class TinkersBenchBlock extends Block {
	/** Opens the wish screen on the client (set by the client; a no-op on a dedicated server). */
	public static volatile java.util.function.Consumer<BlockPos> openWish = pos -> {
	};

	public TinkersBenchBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack held, BlockState state, Level level, BlockPos pos, Player player,
			InteractionHand hand, BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND) return InteractionResult.TRY_WITH_EMPTY_HAND;
		ItemStack main = player.getMainHandItem();
		ItemStack off = player.getOffhandItem();
		ItemStack gear;
		ItemStack material;
		if (isMaterial(off) && isGear(main)) {
			gear = main;
			material = off;
		} else if (isMaterial(main) && isGear(off)) {
			gear = off;
			material = main;
		} else return InteractionResult.TRY_WITH_EMPTY_HAND;
		if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
		ModifierRolls rolls = LcModifiers.rolls();
		if (material.is(Items.LAPIS_LAZULI)) {
			if (material.getCount() < rolls.essence().rerollLapis() && !player.isCreative()) {
				return refuse(player, "Needs " + rolls.essence().rerollLapis() + " lapis");
			}
			if (!pay(player, rolls.essence().rerollLevels())) {
				return refuse(player, "Needs " + rolls.essence().rerollLevels() + " levels");
			}
			Modifiers.clear(gear, null);
			DynamicModifierSpec rolled = ModifierRolls.pick(server.getRandom(), Modifiers.all(),
					spec -> Modifiers.fits(spec, gear), rolls.items().curseWeight());
			if (rolled != null) Modifiers.apply(gear, rolled.id());
			if (!player.isCreative()) material.shrink(rolls.essence().rerollLapis());
			done(server, pos, player, rolled == null ? Component.literal("Nothing took")
					: Component.literal("Rerolled: ").append(Modifiers.name(rolled, 1)));
			return InteractionResult.SUCCESS_SERVER;
		}
		String id = ModifierEssenceItem.modifier(material);
		DynamicModifierSpec spec = id == null ? null : Modifiers.spec(id);
		if (spec == null) return refuse(player, "This essence has faded");
		if (!Modifiers.fits(spec, gear)) return refuse(player, spec.name() + " does not take on this");
		if (Modifiers.stacks(gear, spec.id()) >= spec.maxStacks()) return refuse(player, "Already as " + spec.name() + " as it gets");
		if (!pay(player, rolls.essence().applyLevels())) return refuse(player, "Needs " + rolls.essence().applyLevels() + " levels");
		Modifiers.apply(gear, spec.id());
		if (!player.isCreative()) material.shrink(1);
		done(server, pos, player, Modifiers.name(spec, Modifiers.stacks(gear, spec.id())).copy().append(Component.literal(" worked in")));
		return InteractionResult.SUCCESS_SERVER;
	}

	/**
	 * Anything but gear plus an essence or lapis: the wish screen (type a modifier you want; what you hold is the
	 * offering). Handled by {@code BenchWishes}.
	 */
	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
			BlockHitResult hit) {
		if (level.isClientSide()) openWish.accept(pos);
		return InteractionResult.SUCCESS;
	}

	private static boolean isMaterial(ItemStack stack) {
		return stack.is(Items.LAPIS_LAZULI) || ModifierEssenceItem.modifier(stack) != null;
	}

	private static boolean isGear(ItemStack stack) {
		return !stack.isEmpty() && stack.getMaxStackSize() == 1 && ModifierEssenceItem.modifier(stack) == null;
	}

	private static boolean pay(Player player, int levels) {
		if (player.isCreative() || levels <= 0) return true;
		if (player.experienceLevel < levels) return false;
		player.giveExperienceLevels(-levels);
		return true;
	}

	private static InteractionResult refuse(Player player, String message) {
		if (!player.level().isClientSide()) {
			player.sendOverlayMessage(Component.literal(message).withStyle(ChatFormatting.RED));
		}
		return InteractionResult.FAIL;
	}

	private static void done(ServerLevel level, BlockPos pos, Player player, Component message) {
		player.sendOverlayMessage(message);
		level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 1, 1.1f);
		level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1, 1);
		level.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 24, 0.3, 0.2,
				0.3, 0.6);
	}
}
