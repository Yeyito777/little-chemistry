package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyRuntime;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicBlockRig;
import com.yeyito.littlechemistry.content.DynamicBlockRigMotion;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicRig;
import com.yeyito.littlechemistry.content.DynamicRigAnimation;
import com.yeyito.littlechemistry.content.DynamicRigBone;
import com.yeyito.littlechemistry.content.DynamicRigExpression;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Client side of animated blocks ({@link DynamicBlockRig}): one set of real ModelParts per rig, and per placed block an
 * animator holding its eased states, spins and last pose. Only blocks with a rig get here, so other blocks pay nothing.
 *
 * <p>Cost control: a rig is drawn once per frame for a whole assembly (the first of its visible cells claims it), its
 * pose is re-evaluated every frame within {@link #FULL_RATE_DISTANCE} and less often further away, and it is not drawn
 * at all past the distance where its rest pose would cover about three pixels.</p>
 */
public final class DynamicBlockRigs {
	/** Rigs nearer than this (blocks) are re-posed every frame. */
	static final double FULL_RATE_DISTANCE = 32;
	/** Slowest pose refresh for far rigs, seconds. */
	private static final double SLOWEST_REFRESH = 0.25;
	/** Distance per block of rest-pose radius past which a rig is under ~3 pixels at 1080p and normal FOV. */
	private static final double CULL_DISTANCE_PER_BLOCK = 512;
	private static final double MIN_CULL_DISTANCE = 64;
	/** What {@code player_distance} reads when no player is this close. */
	static final double FAR_PLAYER = 64;

	/** {@code -Dlittlechemistry.blockRigProfile=true} logs the rigs' per-frame CPU cost every five seconds. */
	static final boolean PROFILE = Boolean.getBoolean("littlechemistry.blockRigProfile");
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("LittleChemistry/BlockRigs");
	private static long profileFrames;
	private static long profileStart;
	private static long extractNanos;
	private static long drawNanos;
	static long staticNanos;
	private static long rigsDrawn;
	private static long staticDrawn;

	/** By definition name; a new rig object (repair, catalog delta) replaces its entry instead of piling up. */
	private static final Map<String, Model> MODELS = new java.util.HashMap<>();
	private static final Map<DynamicBlockEntity, Animator> ANIMATORS = new WeakHashMap<>();
	private static long frame;

	private DynamicBlockRigs() {
	}

	public static void initialize() {
		com.yeyito.littlechemistry.mixin.ItemModelsAccessor.littleChemistry$idMapper().put(
				LittleChemistry.id("block_rig"), DynamicBlockRigItemModel.Unbaked.MAP_CODEC);
		LevelExtractionEvents.END_EXTRACTION.register(context -> {
			frame++;
			if (PROFILE) profileFrame();
		});
	}

	private static void profileFrame() {
		long now = System.nanoTime();
		if (profileStart == 0) profileStart = now;
		profileFrames++;
		if (now - profileStart < 5_000_000_000L) return;
		double frames = Math.max(1, profileFrames);
		LOGGER.info("block rigs: {} fps, {} rigs/frame ({} animators): extract {} us/frame, draw {} us/frame; "
						+ "static LC block draws {} /frame, {} us/frame",
				String.format(java.util.Locale.ROOT, "%.1f", profileFrames / ((now - profileStart) / 1e9)),
				String.format(java.util.Locale.ROOT, "%.0f", rigsDrawn / frames), animatorCount(),
				String.format(java.util.Locale.ROOT, "%.0f", extractNanos / frames / 1000),
				String.format(java.util.Locale.ROOT, "%.0f", drawNanos / frames / 1000),
				String.format(java.util.Locale.ROOT, "%.0f", staticDrawn / frames),
				String.format(java.util.Locale.ROOT, "%.0f", staticNanos / frames / 1000));
		profileStart = now;
		profileFrames = 0;
		extractNanos = drawNanos = staticNanos = rigsDrawn = staticDrawn = 0;
	}

	static void profileStatic(long nanos) {
		staticNanos += nanos;
		staticDrawn++;
	}

	static synchronized Model model(String name, DynamicBlockRig rig) {
		Model model = MODELS.get(name);
		if (model == null || model.rig != rig) {
			model = new Model(rig);
			MODELS.put(name, model);
		}
		return model;
	}

	public static synchronized void clear() {
		MODELS.clear();
		ANIMATORS.clear();
	}

	/** Number of placed blocks with a live animator (tests and the perf probe). */
	static synchronized int animatorCount() {
		return ANIMATORS.size();
	}

	/**
	 * Fills the render state's rig for one placed cell, or leaves it null when another cell of the same assembly already
	 * drew it this frame, its root is not loaded, or it is too far to see.
	 */
	static synchronized void extract(DynamicBlockEntity blockEntity, String name, DynamicBlockRig rig,
			DynamicBlockRenderState state, float partialTick, Vec3 camera) {
		long started = PROFILE ? System.nanoTime() : 0;
		extractRig(blockEntity, name, rig, state, partialTick, camera);
		if (PROFILE) {
			extractNanos += System.nanoTime() - started;
			if (state.rig != null) rigsDrawn++;
		}
	}

	private static void extractRig(DynamicBlockEntity blockEntity, String name, DynamicBlockRig rig,
			DynamicBlockRenderState state, float partialTick, Vec3 camera) {
		Level level = blockEntity.getLevel();
		if (level == null) return;
		BlockPos offset = blockEntity.assemblyOffset();
		DynamicBlockEntity root = offset.equals(BlockPos.ZERO) ? blockEntity
				: DynamicBlockAssemblyRuntime.rootEntity(level, blockEntity.getBlockPos());
		if (root == null) return;
		Animator animator = ANIMATORS.get(root);
		if (animator == null || animator.model.rig != rig) {
			animator = new Animator(model(name, rig), root.getBlockPos());
			ANIMATORS.put(root, animator);
		}
		if (animator.claimed == frame) return;
		animator.claimed = frame;
		BlockPos rootPosition = root.getBlockPos();
		double dx = rootPosition.getX() + 0.5 - camera.x;
		double dy = rootPosition.getY() + 0.5 - camera.y;
		double dz = rootPosition.getZ() + 0.5 - camera.z;
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		Model model = animator.model;
		if (distance > model.cullDistance) return;
		animator.update(root, level, partialTick, distance);
		state.rig = model;
		state.rigPose = animator.pose;
		state.rigOffsetX = offset.getX();
		state.rigOffsetY = offset.getY();
		state.rigOffsetZ = offset.getZ();
	}

	/** Shared parts and what the rig's expressions read. */
	static final class Model {
		final DynamicBlockRig rig;
		final DynamicRigParts parts;
		final ModelPart root;
		final boolean animated;
		final float[] restPose;
		/** Rest pose in north-authored block-element pixels. */
		final float[] restElementBounds;
		final double cullDistance;
		private final boolean[] glowing;
		private final boolean usesPowered;
		private final boolean usesSignal;
		private final boolean usesDistance;
		private final boolean usesOpened;
		private final boolean usesDayTime;
		private final PoseStack scratch = new PoseStack();

		Model(DynamicBlockRig rig) {
			this.rig = rig;
			int width = rig.skin().texture().width();
			int height = rig.skin().texture().height();
			parts = DynamicRigParts.build(rig.rig(), DynamicRigSource.BLOCK, width, height,
					DynamicPlateExtrusion.Texels.of(rig.skin().texture()));
			root = parts.root();
			animated = parts.pose.animated();
			restPose = parts.pose.newPose();
			parts.pose.evaluate(null, restPose);
			List<DynamicRigBone> bones = parts.pose.bones();
			glowing = new boolean[bones.size()];
			for (int index = 0; index < bones.size(); index++) {
				glowing[index] = rig.glowingBones().contains(bones.get(index).id());
			}
			Set<Integer> used = referencedSlots(rig.rig());
			usesPowered = used.contains(DynamicRigSource.POWERED.slot());
			usesSignal = used.contains(DynamicRigSource.SIGNAL.slot());
			usesDistance = used.contains(DynamicRigSource.PLAYER_DISTANCE.slot());
			usesOpened = used.contains(DynamicRigSource.OPENED.slot());
			usesDayTime = used.contains(DynamicRigSource.DAY_TIME.slot());
			restElementBounds = rig.restElementBounds();
			double sx = restElementBounds[3] - restElementBounds[0];
			double sy = restElementBounds[4] - restElementBounds[1];
			double sz = restElementBounds[5] - restElementBounds[2];
			double radius = Math.sqrt(sx * sx + sy * sy + sz * sz) / 32.0;
			cullDistance = Math.max(MIN_CULL_DISTANCE, radius * CULL_DISTANCE_PER_BLOCK);
		}

		boolean glows() {
			return rig.glows();
		}

		double[] newSources() {
			return parts.pose.newSources();
		}

		/** Poses the shared parts with {@code pose} and draws one pass; render thread, one block at a time. */
		void draw(PoseStack.Pose pose, VertexConsumer vertices, float[] posed, int light, int overlay, boolean glowPass) {
			long started = PROFILE ? System.nanoTime() : 0;
			drawPosed(pose, vertices, posed, light, overlay, glowPass);
			if (PROFILE) drawNanos += System.nanoTime() - started;
		}

		private void drawPosed(PoseStack.Pose pose, VertexConsumer vertices, float[] posed, int light, int overlay,
				boolean glowPass) {
			parts.applyPose(posed == null ? restPose : posed);
			if (rig.glows()) {
				for (int index = 0; index < glowing.length; index++) parts.parts[index].skipDraw = glowing[index] != glowPass;
			}
			scratch.last().set(pose);
			root.render(scratch, vertices, glowPass ? DynamicHeldModels.FULL_BRIGHT : light, overlay);
		}

		private static Set<Integer> referencedSlots(DynamicRig rig) {
			DynamicRig.SourceTable table = new DynamicRig.SourceTable(DynamicRigSource.BLOCK, rig.states());
			Set<Integer> used = new HashSet<>();
			for (DynamicRigAnimation animation : rig.animations()) {
				for (int axis = 0; axis < 3; axis++) {
					String expression = animation.axis(axis);
					if (expression == null) continue;
					DynamicRigExpression.parse(expression, name -> {
						int slot = table.index(name);
						if (slot >= 0) used.add(slot);
						return slot;
					});
				}
			}
			return used;
		}
	}

	/** One placed block's (or assembly's) motion and pose. */
	static final class Animator {
		final Model model;
		final DynamicBlockRigMotion motion;
		final double[] sources;
		final double[] targets;
		final float[] pose;
		final double seed;
		long claimed = -1;
		private long lastTick = Long.MIN_VALUE;
		private double posedAt = Double.NEGATIVE_INFINITY;
		private boolean posed;

		Animator(Model model, BlockPos position) {
			this.model = model;
			motion = new DynamicBlockRigMotion(model.rig);
			sources = model.newSources();
			targets = new double[motion.states()];
			pose = model.parts.pose.newPose();
			System.arraycopy(model.restPose, 0, pose, 0, pose.length);
			seed = seed(position);
		}

		void update(DynamicBlockEntity root, Level level, float partialTick, double distance) {
			if (!model.animated) return;
			long tick = level.getGameTime();
			double now = (tick + partialTick) / 20.0;
			if (tick != lastTick) {
				lastTick = tick;
				refreshTick(root, level, now);
			}
			if (posed && distance > FULL_RATE_DISTANCE) {
				double interval = Math.min(SLOWEST_REFRESH, 0.05 * (distance / FULL_RATE_DISTANCE - 1));
				if (now - posedAt < interval && now >= posedAt) return;
			}
			motion.advance(now);
			sources[DynamicRigSource.TIME.slot()] = now;
			if (model.usesDistance) sources[DynamicRigSource.PLAYER_DISTANCE.slot()] = nearestPlayer(level, root.getBlockPos());
			motion.write(sources, DynamicRigSource.COUNT);
			model.parts.pose.evaluate(sources, pose);
			posedAt = now;
			posed = true;
		}

		private void refreshTick(DynamicBlockEntity root, Level level, double now) {
			List<String> states = model.rig.rig().states();
			for (int index = 0; index < states.size(); index++) {
				targets[index] = DynamicBlockRigMotion.parse(root.generatedState(states.get(index)));
			}
			motion.target(targets, now);
			sources[DynamicRigSource.SEED.slot()] = seed;
			BlockPos position = root.getBlockPos();
			if (model.usesPowered || model.usesSignal) {
				int signal = level.getBestNeighborSignal(position);
				sources[DynamicRigSource.POWERED.slot()] = signal > 0 ? 1 : 0;
				sources[DynamicRigSource.SIGNAL.slot()] = signal;
			}
			if (model.usesOpened) sources[DynamicRigSource.OPENED.slot()] = "open".equals(root.visualState()) ? 1 : 0;
			if (model.usesDayTime) {
				try {
					Float angle = level.environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE,
							Vec3.atCenterOf(position));
					sources[DynamicRigSource.DAY_TIME.slot()] = angle == null ? 0 : angle / 360.0;
				} catch (RuntimeException ignored) {
					// Environment attributes are unavailable while a level is still loading.
				}
			}
		}

		private static double nearestPlayer(Level level, BlockPos position) {
			double best = FAR_PLAYER * FAR_PLAYER;
			double x = position.getX() + 0.5, y = position.getY() + 0.5, z = position.getZ() + 0.5;
			for (Player player : level.players()) {
				double distance = player.distanceToSqr(x, y, z);
				if (distance < best) best = distance;
			}
			return Math.sqrt(best);
		}
	}

	/** Stable 0..1 per position. */
	static double seed(BlockPos position) {
		long hash = position.asLong() * 0x9E3779B97F4A7C15L;
		hash ^= hash >>> 29;
		hash *= 0xBF58476D1CE4E5B9L;
		hash ^= hash >>> 32;
		return (hash >>> 11) * 0x1.0p-53;
	}
}
