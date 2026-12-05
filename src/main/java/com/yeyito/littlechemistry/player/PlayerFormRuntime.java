package com.yeyito.littlechemistry.player;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicPlayerForm;
import com.yeyito.littlechemistry.content.DynamicPlayerShape;
import com.yeyito.littlechemistry.content.DynamicPlayerTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Works out which forms are on each player once per tick on each side, and applies what they change: on the server the
 * attribute modifiers, scale and flight (vanilla syncs those), on both sides the hitbox, which every side derives from
 * the same synced equipment and {@link PlayerFormData}. Costs one catalog lookup per equipment slot per player tick.
 */
public final class PlayerFormRuntime {
	private static final float VANILLA_FLY_SPEED = 0.05F;
	private static final String MODIFIER_PREFIX = "form/";

	private PlayerFormRuntime() {
	}

	public static PlayerFormState state(Player player) {
		return ((PlayerFormHolder) player).littleChemistry$forms();
	}

	public static PlayerFormData data(Player player) {
		PlayerFormData data = PlayerFormData.TYPE == null ? null : player.getAttached(PlayerFormData.TYPE);
		return data == null ? PlayerFormData.EMPTY : data;
	}

	/** Called at the end of every {@code Player.tick} on both sides. */
	public static void tick(Player player) {
		PlayerFormState state = state(player);
		if (state == null) return;
		if (player instanceof ServerPlayer serverPlayer && player.tickCount % 20 == 0) prune(serverPlayer);
		List<ActiveForm> active = compute(player, state);
		state.active = active;
		if (sameIdentity(active, state.appliedIdentity)) return;
		ActiveForm shape = null;
		boolean glide = false;
		boolean fly = false;
		float flySpeed = 0;
		for (ActiveForm form : active) {
			if (form.form().shape() != null && (shape == null || form.since() >= shape.since())) shape = form;
			glide |= form.form().glide();
			fly |= form.form().fly();
			flySpeed = Math.max(flySpeed, form.form().flySpeed());
		}
		state.shape = shape;
		state.glide = glide;
		state.fly = fly;
		state.flySpeed = flySpeed;
		state.dimensions = shape == null ? null : dimensions(shape.form().shape());
		if (player instanceof ServerPlayer serverPlayer) applyServer(serverPlayer, state, active);
		List<Object> identity = new ArrayList<>(active.size());
		for (ActiveForm form : active) identity.add(form.definition());
		state.appliedIdentity = identity;
		player.refreshDimensions();
	}

	private static boolean sameIdentity(List<ActiveForm> active, List<Object> applied) {
		if (applied == null || applied.size() != active.size()) return false;
		for (int index = 0; index < active.size(); index++) {
			if (active.get(index).definition() != applied.get(index)) return false;
		}
		return true;
	}

	/** The forms on {@code player} right now, oldest first, from grants and equipment. */
	static List<ActiveForm> compute(Player player, PlayerFormState state) {
		long now = player.level().getGameTime();
		PlayerFormData data = data(player);
		List<ActiveForm> active = new ArrayList<>(2);
		Set<String> seen = new HashSet<>();
		for (PlayerFormData.Grant grant : data.grants()) {
			if (!grant.permanent() && now >= grant.until()) continue;
			DynamicContentDefinition definition = DynamicContentCatalog.find(grant.content());
			if (definition == null || definition.playerForm() == null
					|| !definition.playerForm().triggers().contains(DynamicPlayerTrigger.GRANTED)) continue;
			if (seen.add(definition.name())) active.add(new ActiveForm(definition, definition.playerForm(), grant.since(), true));
		}
		equipment(player, InteractionHand.MAIN_HAND, player.getMainHandItem(), seen, active, state, now);
		equipment(player, InteractionHand.OFF_HAND, player.getOffhandItem(), seen, active, state, now);
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
				EquipmentSlot.FEET}) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isEmpty()) continue;
			DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
			if (definition == null || definition.playerForm() == null || definition.type() != DynamicContentType.ARMOR
					|| !definition.playerForm().triggers().contains(DynamicPlayerTrigger.WORN)) continue;
			add(definition, seen, active, state, now);
		}
		if (!state.since.isEmpty()) state.since.keySet().retainAll(seen);
		if (active.size() > 1) active.sort(java.util.Comparator.comparingLong(ActiveForm::since));
		return List.copyOf(active);
	}

	private static void equipment(Player player, InteractionHand hand, ItemStack stack, Set<String> seen,
			List<ActiveForm> active, PlayerFormState state, long now) {
		if (stack.isEmpty()) return;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition == null || definition.playerForm() == null) return;
		Set<DynamicPlayerTrigger> triggers = definition.playerForm().triggers();
		boolean on = triggers.contains(DynamicPlayerTrigger.HELD)
				|| hand == InteractionHand.MAIN_HAND && triggers.contains(DynamicPlayerTrigger.MAIN_HAND)
				|| triggers.contains(DynamicPlayerTrigger.USING) && player.isUsingItem() && player.getUsedItemHand() == hand;
		if (on) add(definition, seen, active, state, now);
	}

	private static void add(DynamicContentDefinition definition, Set<String> seen, List<ActiveForm> active,
			PlayerFormState state, long now) {
		if (!seen.add(definition.name())) return;
		long since = state.since.computeIfAbsent(definition.name(), ignored -> now);
		active.add(new ActiveForm(definition, definition.playerForm(), since, false));
	}

	/** Hitbox and camera height for a shape before the player's scale; vanilla dimensions while sleeping or dying. */
	public static EntityDimensions dimensions(Player player, Pose pose) {
		PlayerFormState state = state(player);
		if (state == null || state.dimensions == null || pose == Pose.SLEEPING || pose == Pose.DYING) return null;
		return state.dimensions;
	}

	static EntityDimensions dimensions(DynamicPlayerShape shape) {
		float width = shape.width();
		float height = shape.height();
		float eye = shape.eyeHeight();
		float typeEye = 0;
		if (width == 0 || height == 0) {
			float[] native0 = nativeSize(shape);
			if (native0 != null) {
				if (width == 0) width = native0[0];
				if (height == 0) {
					height = native0[1];
					typeEye = native0[2];
				}
			}
		}
		if (width <= 0) width = 0.6F;
		if (height <= 0) height = 1.8F;
		if (eye <= 0) eye = typeEye > 0 ? typeEye : height * 0.85F;
		return EntityDimensions.scalable(width, height).withEyeHeight(Math.min(eye, height));
	}

	/** Width, height and eye height of the shape's entity type, or null when unknown here. */
	static float[] nativeSize(DynamicPlayerShape shape) {
		if (shape.generatedEntity()) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(shape.generatedEntityName());
			if (definition == null || definition.entity() == null) return null;
			return new float[] {definition.entity().width(), definition.entity().height(), 0};
		}
		if (shape.entity() == null) return null;
		Identifier id = Identifier.tryParse(shape.entity());
		Optional<EntityType<?>> type = id == null ? Optional.empty() : BuiltInRegistries.ENTITY_TYPE.getOptional(id);
		if (type.isEmpty()) return null;
		EntityDimensions dimensions = type.get().getDimensions();
		return new float[] {dimensions.width(), dimensions.height(), dimensions.eyeHeight()};
	}

	private static void applyServer(ServerPlayer player, PlayerFormState state, List<ActiveForm> active) {
		for (PlayerFormState.Applied applied : state.modifiers) {
			AttributeInstance instance = player.getAttribute(applied.attribute());
			if (instance != null) instance.removeModifier(applied.id());
		}
		state.modifiers.clear();
		for (ActiveForm form : active) {
			DynamicPlayerForm spec = form.form();
			if (spec.scale() != 1) {
				modifier(player, state, Attributes.SCALE, id(form, "scale"), spec.scale() - 1,
						AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
			}
			for (int index = 0; index < spec.attributes().size(); index++) {
				DynamicPlayerForm.Attribute attribute = spec.attributes().get(index);
				Identifier attributeId = Identifier.tryParse(attribute.attribute());
				Optional<Holder.Reference<Attribute>> holder = attributeId == null ? Optional.empty()
						: BuiltInRegistries.ATTRIBUTE.get(attributeId);
				if (holder.isEmpty()) {
					LittleChemistry.LOGGER.warn("Player form {} names unknown attribute {}", form.name(), attribute.attribute());
					continue;
				}
				modifier(player, state, holder.get(), id(form, Integer.toString(index)), attribute.amount(),
						AttributeModifier.Operation.valueOf(attribute.operation().name()));
			}
		}
		applyFlight(player, state);
	}

	private static Identifier id(ActiveForm form, String suffix) {
		return Identifier.fromNamespaceAndPath(LittleChemistry.MOD_ID, MODIFIER_PREFIX + form.name() + "/" + suffix);
	}

	private static void modifier(ServerPlayer player, PlayerFormState state, Holder<Attribute> attribute, Identifier id,
			double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) return;
		instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
		state.modifiers.add(new PlayerFormState.Applied(attribute, id));
	}

	private static void applyFlight(ServerPlayer player, PlayerFormState state) {
		PlayerFormData data = data(player);
		Abilities abilities = player.getAbilities();
		boolean privileged = player.isCreative() || player.isSpectator();
		if (state.fly) {
			float speed = state.flySpeed > 0 ? state.flySpeed : VANILLA_FLY_SPEED;
			if (!abilities.mayfly || abilities.getFlyingSpeed() != speed) {
				abilities.mayfly = true;
				abilities.setFlyingSpeed(speed);
				player.onUpdateAbilities();
			}
			if (!data.flyGranted() && !privileged) player.setAttached(PlayerFormData.TYPE, data.withFlyGranted(true));
		} else if (data.flyGranted()) {
			if (!privileged) {
				abilities.mayfly = false;
				abilities.flying = false;
			}
			abilities.setFlyingSpeed(VANILLA_FLY_SPEED);
			player.onUpdateAbilities();
			player.setAttached(PlayerFormData.TYPE, data.withFlyGranted(false));
		}
	}

	/** Drops ended grants and the grants and states of content that no longer exists. */
	static void prune(ServerPlayer player) {
		PlayerFormData data = data(player);
		if (data.isEmpty()) return;
		long now = player.level().getGameTime();
		PlayerFormData next = data.withoutGrants(grant -> !grant.permanent() && now >= grant.until()
				|| DynamicContentCatalog.find(grant.content()) == null)
				.withoutStatesOf(content -> DynamicContentCatalog.find(content) == null);
		if (next != data) player.setAttached(PlayerFormData.TYPE, next);
	}

	/** Whether a form on this player lets it glide like with an elytra. */
	public static boolean canGlide(Player player) {
		PlayerFormState state = state(player);
		return state != null && state.glide;
	}
}
