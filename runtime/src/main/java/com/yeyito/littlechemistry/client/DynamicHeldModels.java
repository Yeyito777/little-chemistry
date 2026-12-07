package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.content.DynamicHeldDisplay;
import com.yeyito.littlechemistry.content.DynamicHeldModel;
import com.yeyito.littlechemistry.content.DynamicHeldState;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicRigBone;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Per-definition baked held models: real ModelParts built from the rig with plate extrusion and box shaping (as
 * entity and armor rigs), the resolved display transform for each context, and rest-pose extents. Rebuilt when the
 * definition's held model or held type changes; cleared with the runtime textures on disconnect.
 */
public final class DynamicHeldModels {
	/** Minecraft's full-bright packed light. */
	static final int FULL_BRIGHT = 0xF000F0;
	private static final Map<String, Entry> CACHE = new HashMap<>();

	private DynamicHeldModels() {
	}

	static synchronized Entry find(String name, DynamicHeldModel model, DynamicHeldType heldType) {
		Entry entry = CACHE.get(name);
		if (entry == null || entry.model != model || entry.heldType != heldType) {
			entry = new Entry(model, heldType);
			CACHE.put(name, entry);
		}
		return entry;
	}

	public static synchronized void clear() {
		CACHE.clear();
	}

	static final class Entry {
		final DynamicHeldModel model;
		final DynamicHeldType heldType;
		final DynamicRigParts parts;
		final ModelPart root;
		final boolean animated;
		/** Per part in pose order: draws its own cubes in the full-bright pass. */
		private final boolean[] glowing;
		private final Map<ItemDisplayContext, ItemTransform> transforms = new EnumMap<>(ItemDisplayContext.class);
		final Supplier<Vector3fc[]> extents;
		private final PoseStack scratch = new PoseStack();

		private Entry(DynamicHeldModel model, DynamicHeldType heldType) {
			this.model = model;
			this.heldType = heldType;
			int width = model.skin().texture().width();
			int height = model.skin().texture().height();
			parts = DynamicRigParts.build(model.rig(), DynamicRigSource.ITEM, width, height,
					DynamicPlateExtrusion.Texels.of(model.skin().texture()));
			root = parts.root();
			animated = parts.pose.animated();
			List<DynamicRigBone> bones = parts.pose.bones();
			glowing = new boolean[bones.size()];
			for (int index = 0; index < bones.size(); index++) {
				glowing[index] = model.glowingBones().contains(bones.get(index).id());
			}
			for (ItemDisplayContext context : ItemDisplayContext.values()) {
				DynamicHeldModel.Display display = DynamicHeldDisplay.resolve(heldType, model, context);
				transforms.put(context, display == null ? ItemTransform.NO_TRANSFORM : new ItemTransform(
						new Vector3f(display.rotationX(), display.rotationY(), display.rotationZ()),
						new Vector3f(display.translationX(), display.translationY(), display.translationZ()).mul(1 / 16F),
						new Vector3f(display.scaleX(), display.scaleY(), display.scaleZ())));
			}
			float[] bounds = DynamicHeldModel.restBounds(model.rig(), width, height);
			Vector3fc[] corners = new Vector3fc[8];
			for (int corner = 0; corner < 8; corner++) {
				float x = (corner & 1) == 0 ? bounds[0] : bounds[3];
				float y = (corner & 2) == 0 ? bounds[1] : bounds[4];
				float z = (corner & 4) == 0 ? bounds[2] : bounds[5];
				corners[corner] = toItemSpace(x, y, z);
			}
			extents = () -> corners;
			apply(null);
		}

		ItemTransform transform(ItemDisplayContext context) {
			return transforms.get(context);
		}

		boolean glows() {
			return model.glows();
		}

		/** Poses the shared parts and draws one pass; callers run on the render thread, one item at a time. */
		void draw(PoseStack.Pose pose, VertexConsumer vertices, double[] sources, int light, int overlay,
				boolean glowPass) {
			if (animated) apply(sources);
			if (model.glows()) {
				for (int index = 0; index < glowing.length; index++) parts.parts[index].skipDraw = glowing[index] != glowPass;
			}
			scratch.last().set(pose);
			root.render(scratch, vertices, glowPass ? FULL_BRIGHT : light, overlay);
		}

		private void apply(double[] sources) {
			parts.apply(sources);
		}

		double[] newSources() {
			return parts.pose.newSources();
		}
	}

	/** Icon pixels (x right, y down, z toward the back) to Minecraft item space (0..1, y up, front toward +z). */
	static Vector3f toItemSpace(float x, float y, float z) {
		return new Vector3f(x / 16F, 1 - y / 16F, 1 - z / 16F);
	}

	/** Fills the animation inputs documented on {@link DynamicRigSource#ITEM} plus the stack's declared states. */
	static void fillSources(double[] sources, DynamicHeldModel model, ItemStack stack, ItemDisplayContext context,
			ClientLevel level, ItemOwner owner) {
		java.util.Arrays.fill(sources, 0.0);
		Minecraft minecraft = Minecraft.getInstance();
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		ClientLevel world = level != null ? level : minecraft.level;
		sources[DynamicRigSource.TIME.slot()] = world != null ? (world.getGameTime() + partial) / 20.0
				: net.minecraft.util.Util.getMillis() / 1000.0;
		sources[DynamicRigSource.IN_HAND.slot()] = context.firstPerson() || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
				|| context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND ? 1 : 0;
		sources[DynamicRigSource.FIRST_PERSON.slot()] = context.firstPerson() ? 1 : 0;
		if (world != null) {
			Vec3 position = owner != null ? owner.position()
					: minecraft.player != null ? minecraft.player.position() : Vec3.ZERO;
			try {
				Float angle = world.environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE, position);
				sources[DynamicRigSource.DAY_TIME.slot()] = angle == null ? 0 : angle / 360.0;
			} catch (RuntimeException ignored) {
				// Environment attributes are unavailable while a level is still loading.
			}
		}
		ChargedProjectiles charged = stack.get(DataComponents.CHARGED_PROJECTILES);
		if (charged != null && !charged.isEmpty()) {
			sources[DynamicRigSource.CHARGED.slot()] = charged.contains(Items.FIREWORK_ROCKET) ? 2 : 1;
		}
		LivingEntity entity = owner == null ? null : owner.asLivingEntity();
		if (entity != null) {
			// Remote players carry no client velocity; their per-tick position change is what moves on screen.
			double dx = entity.getX() - entity.xo;
			double dz = entity.getZ() - entity.zo;
			sources[DynamicRigSource.SPEED.slot()] = Math.sqrt(dx * dx + dz * dz) * 20.0;
			sources[DynamicRigSource.VERTICAL_SPEED.slot()] = (entity.getY() - entity.yo) * 20.0;
			sources[DynamicRigSource.ON_GROUND.slot()] = entity.onGround() ? 1 : 0;
			sources[DynamicRigSource.IN_WATER.slot()] = entity.isInWater() ? 1 : 0;
			sources[DynamicRigSource.SNEAKING.slot()] = entity.isCrouching() ? 1 : 0;
			if (sources[DynamicRigSource.IN_HAND.slot()] != 0) {
				sources[DynamicRigSource.ATTACK.slot()] = entity.getSwingAnimation(partial);
			}
			if (entity.isUsingItem() && entity.getUseItem() == stack) {
				float ticks = entity.getTicksUsingItem(partial);
				sources[DynamicRigSource.USING.slot()] = 1;
				sources[DynamicRigSource.USE_TIME.slot()] = ticks / 20.0;
				double pull = stack.getItem() instanceof CrossbowItem
						? ticks / Math.max(1, CrossbowItem.getChargeDuration(stack, entity))
						: ticks / 20.0;
				sources[DynamicRigSource.PULL.slot()] = Math.min(1.0, pull);
			}
		}
		List<String> states = model.rig().states();
		if (!states.isEmpty()) {
			DynamicHeldState state = stack.get(DynamicContentObjects.HELD_STATE);
			if (state != null) {
				for (int index = 0; index < states.size(); index++) {
					Float value = state.values().get(states.get(index));
					if (value != null) sources[DynamicRigSource.COUNT + index] = value;
				}
			}
		}
	}
}
