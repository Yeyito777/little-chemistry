package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.ability.AbilityServer;
import com.yeyito.littlechemistry.behavior.DynamicBlockState;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicHeldState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * What a generated screen is open on, on the server: a placed block, an entity, the stack in a hand, or the player
 * alone. It owns the {@code state:} values widgets read and write and answers whether the screen may stay open.
 */
public sealed interface ScreenHost {
	int BLOCK = 0;
	int ENTITY = 1;
	int ITEM = 2;
	int PLAYER = 3;

	DynamicContentDefinition definition();

	ServerLevel level();

	/** Raw value of {@code state:<key>}, or null when unset. */
	String state(String key);

	void setState(String key, String value);

	/** The inventory slot widgets show, or null. */
	default Container container() {
		return null;
	}

	boolean stillValid(Player player);

	/** {@code host:} values; NaN when the host has none. */
	double hostValue(String field);

	int kind();

	/** Block position, entity id, or hand ordinal, for the client's opening data. */
	long locator();

	record Block(ServerLevel level, BlockPos position, DynamicContentDefinition definition) implements ScreenHost {
		public Block {
			position = position.immutable();
		}

		@Override
		public String state(String key) {
			return entity() == null ? null : entity().generatedState(key);
		}

		@Override
		public void setState(String key, String value) {
			DynamicBlockState.at(level, position).setString(key, value);
		}

		@Override
		public Container container() {
			DynamicBlockEntity entity = entity();
			return entity != null && (entity.isStorage() || entity.isWorkstation()) ? entity : null;
		}

		@Override
		public boolean stillValid(Player player) {
			DynamicBlockEntity entity = entity();
			return entity != null && definition.name().equals(entity.contentId() == null ? null : entity.contentId().getPath())
					&& player.distanceToSqr(position.getX() + 0.5, position.getY() + 0.5, position.getZ() + 0.5) <= 64;
		}

		@Override
		public double hostValue(String field) {
			return switch (field) {
				case "x" -> position.getX();
				case "y" -> position.getY();
				case "z" -> position.getZ();
				case "redstone" -> level.getBestNeighborSignal(position);
				default -> Double.NaN;
			};
		}

		DynamicBlockEntity entity() {
			return level.getBlockEntity(position) instanceof DynamicBlockEntity dynamic ? dynamic : null;
		}

		@Override
		public int kind() {
			return BLOCK;
		}

		@Override
		public long locator() {
			return position.asLong();
		}
	}

	record EntityHost(Entity entity, DynamicContentDefinition definition) implements ScreenHost {
		@Override
		public ServerLevel level() {
			return (ServerLevel) entity.level();
		}

		@Override
		public String state(String key) {
			return entity instanceof DynamicCarrierEntity carrier ? carrier.dynamicState().getString(key, null) : null;
		}

		@Override
		public void setState(String key, String value) {
			if (entity instanceof DynamicCarrierEntity carrier) carrier.dynamicState().setString(key, value);
		}

		@Override
		public boolean stillValid(Player player) {
			return entity.isAlive() && player.distanceToSqr(entity) <= 100;
		}

		@Override
		public double hostValue(String field) {
			return switch (field) {
				case "x" -> entity.getX();
				case "y" -> entity.getY();
				case "z" -> entity.getZ();
				case "health" -> entity instanceof net.minecraft.world.entity.LivingEntity living ? living.getHealth() : Double.NaN;
				case "max_health" -> entity instanceof net.minecraft.world.entity.LivingEntity living ? living.getMaxHealth() : Double.NaN;
				default -> Double.NaN;
			};
		}

		@Override
		public int kind() {
			return ENTITY;
		}

		@Override
		public long locator() {
			return entity.getId();
		}
	}

	record Item(ServerPlayer player, InteractionHand hand, DynamicContentDefinition definition) implements ScreenHost {
		static final String TAG = "little_chemistry_screen";

		@Override
		public ServerLevel level() {
			return (ServerLevel) player.level();
		}

		public ItemStack stack() {
			return player.getItemInHand(hand);
		}

		@Override
		public String state(String key) {
			ItemStack stack = stack();
			CustomData data = stack.get(DataComponents.CUSTOM_DATA);
			if (data != null) {
				CompoundTag tag = data.copyTag().getCompoundOrEmpty(TAG);
				if (tag.contains(key)) return tag.getStringOr(key, null);
			}
			DynamicHeldState held = stack.get(DynamicContentObjects.HELD_STATE);
			if (held == null || !held.values().containsKey(key)) return null;
			return ScreenBinding.raw(held.values().get(key));
		}

		@Override
		public void setState(String key, String value) {
			ItemStack stack = stack();
			double number = ScreenBinding.number(value);
			if (value != null && Double.isNaN(number)) {
				CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
					CompoundTag own = tag.getCompoundOrEmpty(TAG);
					own.putString(key, value.length() > 256 ? value.substring(0, 256) : value);
					tag.put(TAG, own);
				});
				return;
			}
			CustomData data = stack.get(DataComponents.CUSTOM_DATA);
			if (data != null && data.copyTag().getCompoundOrEmpty(TAG).contains(key)) {
				CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
					CompoundTag own = tag.getCompoundOrEmpty(TAG);
					own.remove(key);
					if (own.isEmpty()) tag.remove(TAG); else tag.put(TAG, own);
				});
			}
			DynamicHeldState.set(stack, key, value == null ? 0 : number);
		}

		@Override
		public boolean stillValid(Player viewer) {
			ItemStack stack = stack();
			DynamicContentDefinition held = DynamicContentObjects.definition(stack);
			return viewer == player && held != null && held.name().equals(definition.name());
		}

		@Override
		public double hostValue(String field) {
			return switch (field) {
				case "x" -> player.getX();
				case "y" -> player.getY();
				case "z" -> player.getZ();
				default -> Double.NaN;
			};
		}

		@Override
		public int kind() {
			return ITEM;
		}

		@Override
		public long locator() {
			return hand.ordinal();
		}
	}

	/** A screen opened on the player alone (abilities, keys): state is the player's own per-content values. */
	record PlayerHost(ServerPlayer player, DynamicContentDefinition definition) implements ScreenHost {
		@Override
		public ServerLevel level() {
			return (ServerLevel) player.level();
		}

		private String key(String local) {
			return definition.name() + ":" + local;
		}

		@Override
		public String state(String local) {
			var state = AbilityServer.state(player);
			String text = state.text(key(local));
			if (text != null && !text.isEmpty()) return text;
			return state.hasValue(key(local)) ? ScreenBinding.raw(state.value(key(local))) : null;
		}

		@Override
		public void setState(String local, String value) {
			var state = AbilityServer.state(player);
			double number = ScreenBinding.number(value);
			if (value != null && Double.isNaN(number)) {
				state.setText(key(local), value);
			} else {
				state.setText(key(local), "");
				state.setValue(key(local), value == null ? 0 : number);
			}
		}

		@Override
		public boolean stillValid(Player viewer) {
			return viewer == player && player.isAlive();
		}

		@Override
		public double hostValue(String field) {
			return switch (field) {
				case "x" -> player.getX();
				case "y" -> player.getY();
				case "z" -> player.getZ();
				case "health" -> player.getHealth();
				case "max_health" -> player.getMaxHealth();
				default -> Double.NaN;
			};
		}

		@Override
		public int kind() {
			return PLAYER;
		}

		@Override
		public long locator() {
			return 0;
		}
	}

	/** The content a block at {@code position} shows, or null. */
	static DynamicContentDefinition blockDefinition(ServerLevel level, BlockPos position) {
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity entity) || entity.contentId() == null) return null;
		return DynamicContentCatalog.find(entity.contentId());
	}
}
