package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBeamKind;
import com.yeyito.littlechemistry.content.DynamicBeamStyle;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTrailTrigger;
import com.yeyito.littlechemistry.renderfx.BeamEndpoint;
import com.yeyito.littlechemistry.renderfx.BeamGeometry;
import com.yeyito.littlechemistry.renderfx.RenderFxPayload;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Client half of beams, arcs, ropes and trails: beams the server started (by handle), trails it started, and trails
 * that start themselves from their style's trigger. Everything is drawn as camera-facing ribbons (blade sweeps for
 * swing trails) during level rendering; the work per frame is a few dozen vertices per visible effect.
 */
public final class RenderFxBeams {
	private static final Map<Integer, Beam> BEAMS = new HashMap<>();
	private static final Map<String, Trail> TRAILS = new HashMap<>();
	private static final Map<DynamicTextureSpec, Identifier> TEXTURES = new HashMap<>();
	private static final int MAX_TRAILS = 256;
	/**
	 * How long a beam may wait for its content's style. The server sends a beam once per viewer, and on joining that
	 * can be before the catalog has synced; a persistent beam (a rope between two blocks) must survive that wait.
	 */
	static final int STYLE_WAIT_TICKS = 6000;
	/** Ticks a beam's entity endpoint may be missing before it ends. */
	static final int LOST_TICKS = 40;
	private static final double MAX_LENGTH = 256;
	private static @Nullable Identifier softTexture;
	private static boolean anyTriggeredTrails;
	private static List<DynamicContentDefinition> seenCatalog = List.of();
	/** The level the beams belong to: a new one (dimension change) drops them, as the server sends that level's anew. */
	private static @Nullable ClientLevel beamLevel;
	/** Nanoseconds the last frame spent building beam and trail geometry, for the frame-cost check. */
	static long lastFrameNanos;
	static int lastFrameQuads;

	private RenderFxBeams() {
	}

	public static void accept(RenderFxPayload payload) {
		Minecraft client = Minecraft.getInstance();
		if (client.level == null) return;
		followLevel(client.level);
		if (!payload.start()) {
			Beam removed = BEAMS.remove(payload.handle());
			if (removed != null && removed.trailKey != null) {
				Trail trail = TRAILS.get(removed.trailKey);
				if (trail != null) trail.until = 0;
			}
			return;
		}
		long now = client.level.getGameTime();
		Beam beam = new Beam(payload, now - payload.ageTicks());
		BEAMS.put(payload.handle(), beam);
		DynamicBeamStyle style = beam.style();
		if (style != null) classify(beam, style);
	}

	/** Once its style is known: a trail-kind beam becomes a trail behind its endpoint. */
	private static void classify(Beam beam, DynamicBeamStyle style) {
		beam.classified = true;
		if (style.kind() != DynamicBeamKind.TRAIL) return;
		RenderFxPayload payload = beam.payload;
		beam.trailKey = "h" + payload.handle();
		Trail trail = new Trail(payload.content(), payload.style(), payload.from(), null);
		trail.until = payload.durationTicks() <= 0 ? Long.MAX_VALUE : beam.started + payload.durationTicks();
		if (TRAILS.size() < MAX_TRAILS) TRAILS.put(beam.trailKey, trail);
	}

	private static void followLevel(ClientLevel level) {
		if (level == beamLevel) return;
		beamLevel = level;
		BEAMS.clear();
		TRAILS.clear();
	}

	/**
	 * Whether a beam has ended: its own duration ran out, its style never arrived, or an entity endpoint stayed
	 * missing. A beam whose style is not known yet waits for it rather than ending.
	 */
	static boolean ended(long ageTicks, int durationTicks, int stylelessTicks, int lostTicks) {
		if (durationTicks > 0 && ageTicks >= durationTicks + 1) return true;
		return stylelessTicks > STYLE_WAIT_TICKS || lostTicks > LOST_TICKS;
	}

	public static void clear() {
		BEAMS.clear();
		TRAILS.clear();
		Minecraft client = Minecraft.getInstance();
		for (Identifier id : TEXTURES.values()) client.getTextureManager().release(id);
		TEXTURES.clear();
		seenCatalog = List.of();
		beamLevel = null;
	}

	/** Client tick: drop finished beams and find which entities trail by themselves this tick. */
	public static void tick(Minecraft client) {
		ClientLevel level = client.level;
		if (level == null) {
			if (!BEAMS.isEmpty() || !TRAILS.isEmpty()) {
				BEAMS.clear();
				TRAILS.clear();
			}
			beamLevel = null;
			return;
		}
		followLevel(level);
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		if (catalog != seenCatalog) {
			seenCatalog = catalog;
			anyTriggeredTrails = false;
			for (DynamicContentDefinition definition : catalog) {
				for (DynamicBeamStyle style : definition.renderFx().beams()) {
					if (style.trigger() != DynamicTrailTrigger.NONE) anyTriggeredTrails = true;
				}
			}
		}
		long now = level.getGameTime();
		Iterator<Beam> beams = BEAMS.values().iterator();
		while (beams.hasNext()) {
			Beam beam = beams.next();
			DynamicBeamStyle style = beam.style();
			if (style == null) {
				beam.stylelessTicks++;
			} else {
				beam.stylelessTicks = 0;
				if (!beam.classified) classify(beam, style);
				if (beam.trailKey == null) {
					boolean lost = beam.payload.from().resolve(level, 1.0F) == null
							|| beam.payload.to().resolve(level, 1.0F) == null;
					beam.lostTicks = lost ? beam.lostTicks + 1 : 0;
				}
			}
			if (ended(now - beam.started, beam.payload.durationTicks(), beam.stylelessTicks, beam.lostTicks)) {
				beams.remove();
			}
		}
		for (Trail trail : TRAILS.values()) trail.activeThisTick = false;
		if (anyTriggeredTrails) findTriggeredTrails(level);
		Iterator<Map.Entry<String, Trail>> trails = TRAILS.entrySet().iterator();
		while (trails.hasNext()) {
			Map.Entry<String, Trail> entry = trails.next();
			Trail trail = entry.getValue();
			boolean triggered = entry.getKey().startsWith("a");
			if (triggered) trail.sampling = trail.activeThisTick;
			else trail.sampling = now < trail.until && trail.endpoint.resolve(level, 1.0F) != null;
			if (!trail.sampling && trail.samples.isEmpty()) trails.remove();
		}
	}

	private static void findTriggeredTrails(ClientLevel level) {
		for (Entity entity : level.entitiesForRendering()) {
			if (entity instanceof LivingEntity living) {
				ItemStack held = living.getMainHandItem();
				if (!held.isEmpty()) {
					DynamicContentDefinition definition = DynamicContentObjects.definition(held);
					if (definition != null) mark(living, definition, "hand", BeamEndpoint.Anchor.HAND, true);
				}
				for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
						EquipmentSlot.FEET}) {
					ItemStack worn = living.getItemBySlot(slot);
					if (worn.isEmpty()) continue;
					DynamicContentDefinition definition = DynamicContentObjects.definition(worn);
					if (definition == null || definition.armor() == null) continue;
					BeamEndpoint.Anchor anchor = switch (slot) {
						case HEAD -> BeamEndpoint.Anchor.HEAD;
						case FEET -> BeamEndpoint.Anchor.FEET;
						default -> BeamEndpoint.Anchor.CENTER;
					};
					mark(living, definition, slot.getName(), anchor, false);
				}
				if (living instanceof DynamicCarrierEntity carrier && carrier.definition() != null) {
					mark(living, carrier.definition(), "self", BeamEndpoint.Anchor.CENTER, true);
				}
			} else if (entity instanceof ItemEntity item) {
				DynamicContentDefinition definition = DynamicContentObjects.definition(item.getItem());
				if (definition != null) mark(entity, definition, "item", BeamEndpoint.Anchor.CENTER, false);
			} else if (entity instanceof ItemSupplier supplier) {
				DynamicContentDefinition definition = DynamicContentObjects.definition(supplier.getItem());
				if (definition != null) mark(entity, definition, "thrown", BeamEndpoint.Anchor.CENTER, false);
			}
		}
	}

	private static void mark(Entity entity, DynamicContentDefinition definition, String where,
			BeamEndpoint.Anchor anchor, boolean canSwing) {
		if (definition.renderFx().beams().isEmpty()) return;
		for (DynamicBeamStyle style : definition.renderFx().beams()) {
			if (style.kind() != DynamicBeamKind.TRAIL || style.trigger() == DynamicTrailTrigger.NONE) continue;
			boolean swing = style.trigger() == DynamicTrailTrigger.SWING;
			if (swing && !canSwing) continue;
			boolean active = switch (style.trigger()) {
				case SWING -> entity instanceof LivingEntity living && (living.isSwinging() || living.getSwingAnimation(1.0F) > 0);
				case MOVING -> entity.position().distanceToSqr(entity.xo, entity.yo, entity.zo) > 0.0009;
				case ALWAYS -> true;
				case NONE -> false;
			};
			if (!active) continue;
			String key = "a" + entity.getId() + ":" + where + ":" + definition.name() + ":" + style.id();
			Trail trail = TRAILS.get(key);
			if (trail == null) {
				if (TRAILS.size() >= MAX_TRAILS) continue;
				trail = new Trail(definition.name(), style.id(), BeamEndpoint.at(entity, anchor),
						swing ? (LivingEntity) entity : null);
				TRAILS.put(key, trail);
			}
			trail.activeThisTick = true;
		}
	}

	/** Level rendering: sample trails at this frame's positions and submit every visible effect. */
	public static void render(LevelRenderContext context) {
		if (BEAMS.isEmpty() && TRAILS.isEmpty()) {
			RenderFxStats.frame(0, 0);
			return;
		}
		long started = System.nanoTime();
		Minecraft client = Minecraft.getInstance();
		ClientLevel level = client.level;
		if (level == null) return;
		float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double nowTicks = level.getGameTime() + partial;
		Vec3 camera = context.levelState().cameraRenderState.pos;
		SubmitNodeCollector nodes = context.submitNodeCollector();
		PoseStack poseStack = context.poseStack();
		int quads = 0;
		for (Beam beam : BEAMS.values()) {
			if (beam.trailKey != null) continue;
			DynamicBeamStyle style = beam.style();
			if (style == null) continue;
			Vec3 a = beam.payload.from().resolve(level, partial);
			Vec3 b = beam.payload.to().resolve(level, partial);
			if (a == null || b == null || a.distanceToSqr(b) > MAX_LENGTH * MAX_LENGTH) continue;
			double age = nowTicks - beam.started;
			float fade = BeamGeometry.fade(age, beam.payload.durationTicks(), style.fadeTicks());
			if (fade <= 0.004F) continue;
			List<BeamGeometry.Strand> strands = BeamGeometry.strands(style, new double[] {a.x, a.y, a.z},
					new double[] {b.x, b.y, b.z}, nowTicks / 20.0, beam.payload.seed());
			int light = style.glow() ? GlowVertexConsumer.FULL_BRIGHT
					: net.minecraft.util.LightCoordsUtil.getLightCoords(level, BlockPos.containing(a.add(b).scale(0.5)));
			for (BeamGeometry.Strand strand : strands) {
				quads += ribbon(nodes, poseStack, style, strand, camera, fade * strand.alphaScale(), strand.widthScale(),
						light, nowTicks / 20.0, null);
			}
		}
		for (Trail trail : TRAILS.values()) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(trail.content);
			DynamicBeamStyle style = definition == null ? null : definition.renderFx().beam(trail.style);
			if (style == null) {
				trail.samples.clear();
				continue;
			}
			if (trail.sampling) trail.sample(level, partial, nowTicks, style);
			while (!trail.samples.isEmpty() && nowTicks - trail.samples.peekFirst()[6] > style.trailTicks()) {
				trail.samples.removeFirst();
			}
			if (trail.samples.size() < 2) continue;
			quads += trailRibbon(nodes, poseStack, style, trail, camera, nowTicks, level);
		}
		lastFrameQuads = quads;
		lastFrameNanos = System.nanoTime() - started;
		RenderFxStats.frame(lastFrameNanos, quads);
	}

	/** Unit direction from point {@code from} to point {@code to} (zero when they coincide). */
	private static double[] direction(double[] points, int from, int to) {
		double dx = points[to * 3] - points[from * 3];
		double dy = points[to * 3 + 1] - points[from * 3 + 1];
		double dz = points[to * 3 + 2] - points[from * 3 + 2];
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		return length < 1e-9 ? new double[3] : new double[] {dx / length, dy / length, dz / length};
	}

	/** A camera-facing band along a polyline: color and width run from start to end. */
	private static int ribbon(SubmitNodeCollector nodes, PoseStack poseStack, DynamicBeamStyle style,
			BeamGeometry.Strand strand, Vec3 camera, float alpha, float widthScale, int light, double seconds,
			float @Nullable [] ages) {
		int count = strand.size();
		if (count < 2) return 0;
		double[] points = strand.points();
		float[] side = new float[count * 3];
		double[] distance = new double[count];
		for (int index = 0; index < count; index++) {
			// Tangent: the sum of the unit directions in and out, so a sharp jag (arcs) cannot collapse it; at a
			// full reversal it falls back to the incoming direction.
			double[] in = direction(points, Math.max(0, index - 1), index);
			double[] out = direction(points, index, Math.min(count - 1, index + 1));
			double tx = in[0] + out[0];
			double ty = in[1] + out[1];
			double tz = in[2] + out[2];
			if (tx * tx + ty * ty + tz * tz < 0.04) {
				boolean incoming = index > 0;
				tx = incoming ? in[0] : out[0];
				ty = incoming ? in[1] : out[1];
				tz = incoming ? in[2] : out[2];
			}
			double cx = camera.x - points[index * 3];
			double cy = camera.y - points[index * 3 + 1];
			double cz = camera.z - points[index * 3 + 2];
			double sx = ty * cz - tz * cy;
			double sy = tz * cx - tx * cz;
			double sz = tx * cy - ty * cx;
			double length = Math.sqrt(sx * sx + sy * sy + sz * sz);
			if (length < 1e-9) {
				sx = 1;
				sy = 0;
				sz = 0;
				length = 1;
			}
			// Keep the side on the same hand as the previous point so no quad twists into a bow tie.
			if (index > 0 && sx * side[index * 3 - 3] + sy * side[index * 3 - 2] + sz * side[index * 3 - 1] < 0) length = -length;
			side[index * 3] = (float) (sx / length);
			side[index * 3 + 1] = (float) (sy / length);
			side[index * 3 + 2] = (float) (sz / length);
			if (index > 0) {
				double dx = points[index * 3] - points[index * 3 - 3];
				double dy = points[index * 3 + 1] - points[index * 3 - 2];
				double dz = points[index * 3 + 2] - points[index * 3 - 1];
				distance[index] = distance[index - 1] + Math.sqrt(dx * dx + dy * dy + dz * dz);
			}
		}
		double total = Math.max(1e-6, distance[count - 1]);
		Identifier texture = texture(style.texture());
		boolean glow = style.glow();
		int quads = 0;
		float[] layers = glow ? new float[] {2.4F, 1.0F} : new float[] {1.0F};
		float[] layerAlpha = glow ? new float[] {0.32F, 1.0F} : new float[] {1.0F};
		for (int layer = 0; layer < layers.length; layer++) {
			float widthFactor = layers[layer] * widthScale;
			float alphaFactor = layerAlpha[layer] * alpha;
			RenderType type = glow ? RenderTypes.entityTranslucentEmissive(texture) : RenderTypes.entityTranslucent(texture);
			nodes.order(layer).submitCustomGeometry(poseStack, type, (pose, vertices) -> {
				long emitStarted = RenderFxStats.ENABLED ? System.nanoTime() : 0;
				for (int index = 0; index < count - 1; index++) {
					for (int corner = 0; corner < 4; corner++) {
						int point = corner == 0 || corner == 3 ? index : index + 1;
						float sign = corner < 2 ? -1 : 1;
						double t = distance[point] / total;
						double age = ages == null ? t : ages[point];
						float width = (float) (style.width() + (style.endWidth() - style.width()) * age) * widthFactor;
						int color = BeamGeometry.lerpColor(style.color(), style.endColor(), age);
						int a = Math.round((color >>> 24) * alphaFactor);
						float u = (float) (distance[point] / Math.max(0.05, style.width() * 4) - style.scroll() * seconds);
						vertex(vertices, pose, (float) (points[point * 3] - camera.x + side[point * 3] * width * 0.5F * sign),
								(float) (points[point * 3 + 1] - camera.y + side[point * 3 + 1] * width * 0.5F * sign),
								(float) (points[point * 3 + 2] - camera.z + side[point * 3 + 2] * width * 0.5F * sign),
								a << 24 | color & 0xFFFFFF, u, sign < 0 ? 0 : 1, light);
					}
				}
				if (RenderFxStats.ENABLED) RenderFxStats.emit(System.nanoTime() - emitStarted);
			});
			quads += count - 1;
		}
		return quads;
	}

	private static int trailRibbon(SubmitNodeCollector nodes, PoseStack poseStack, DynamicBeamStyle style, Trail trail,
			Vec3 camera, double nowTicks, ClientLevel level) {
		int count = trail.samples.size();
		double[] points = new double[count * 3];
		float[] ages = new float[count];
		// Newest first so the style's start color and width sit at the anchor.
		int slot = count - 1;
		for (double[] sample : trail.samples) {
			points[slot * 3] = sample[0];
			points[slot * 3 + 1] = sample[1];
			points[slot * 3 + 2] = sample[2];
			ages[slot] = (float) Math.clamp((nowTicks - sample[6]) / style.trailTicks(), 0, 1);
			slot--;
		}
		int light = style.glow() ? GlowVertexConsumer.FULL_BRIGHT
				: net.minecraft.util.LightCoordsUtil.getLightCoords(level, BlockPos.containing(points[0], points[1], points[2]));
		if (trail.swinger == null) {
			return ribbon(nodes, poseStack, style, new BeamGeometry.Strand(points, 1.0F, 1.0F), camera, 1.0F, 1.0F, light,
					nowTicks / 20.0, ages);
		}
		// Blade sweep: a band between each sample's tip and inner point, not facing the camera.
		double[] inner = new double[count * 3];
		slot = count - 1;
		for (double[] sample : trail.samples) {
			inner[slot * 3] = sample[3];
			inner[slot * 3 + 1] = sample[4];
			inner[slot * 3 + 2] = sample[5];
			slot--;
		}
		Identifier texture = texture(style.texture());
		RenderType type = style.glow() ? RenderTypes.entityTranslucentEmissive(texture) : RenderTypes.entityTranslucent(texture);
		nodes.order(1).submitCustomGeometry(poseStack, type, (pose, vertices) -> {
			long emitStarted = RenderFxStats.ENABLED ? System.nanoTime() : 0;
			for (int i = 0; i < count - 1; i++) {
				for (int corner = 0; corner < 4; corner++) {
					int point = corner < 2 ? i : i + 1;
					boolean tip = corner == 1 || corner == 2;
					double[] source = tip ? points : inner;
					int color = BeamGeometry.lerpColor(style.color(), style.endColor(), ages[point]);
					vertex(vertices, pose, (float) (source[point * 3] - camera.x), (float) (source[point * 3 + 1] - camera.y),
							(float) (source[point * 3 + 2] - camera.z), color, (float) ages[point], tip ? 0.5F : 0.0F, light);
				}
			}
			if (RenderFxStats.ENABLED) RenderFxStats.emit(System.nanoTime() - emitStarted);
		});
		return count - 1;
	}

	private static void vertex(VertexConsumer vertices, PoseStack.Pose pose, float x, float y, float z, int color,
			float u, float v, int light) {
		vertices.addVertex(pose, x, y, z)
				.setColor(color)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light)
				.setNormal(pose, 0, 1, 0);
	}

	/** The style's own strip texture, or a soft band brightest along its middle. */
	private static Identifier texture(@Nullable DynamicTextureSpec spec) {
		Minecraft client = Minecraft.getInstance();
		if (spec == null) {
			if (softTexture == null) {
				NativeImage image = new NativeImage(NativeImage.Format.RGBA, 4, 32, false);
				for (int y = 0; y < 32; y++) {
					double across = Math.abs((y + 0.5) / 16.0 - 1.0);
					int alpha = (int) Math.round(255 * Math.pow(Math.max(0, 1 - across), 1.4));
					for (int x = 0; x < 4; x++) image.setPixel(x, y, alpha << 24 | 0xFFFFFF);
				}
				softTexture = LittleChemistry.id("renderfx/soft_beam");
				client.getTextureManager().register(softTexture, new DynamicTexture(() -> "Little Chemistry beam", image));
			}
			return softTexture;
		}
		Identifier existing = TEXTURES.get(spec);
		if (existing != null) return existing;
		int width = spec.width();
		int height = spec.height();
		int[] pixels = spec.argb();
		NativeImage image = new NativeImage(NativeImage.Format.RGBA, width, height, false);
		for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setPixel(x, y, pixels[y * width + x]);
		Identifier id = LittleChemistry.id("renderfx/beam_" + TEXTURES.size() + "_" + Integer.toHexString(spec.hashCode()));
		client.getTextureManager().register(id, new DynamicTexture(() -> "Little Chemistry beam texture", image));
		TEXTURES.put(spec, id);
		return id;
	}

	/** A beam the server started. */
	private static final class Beam {
		final RenderFxPayload payload;
		final long started;
		@Nullable String trailKey;
		/** Whether its style has been seen (and a trail made for a trail-kind style). */
		boolean classified;
		int lostTicks;
		int stylelessTicks;

		Beam(RenderFxPayload payload, long started) {
			this.payload = payload;
			this.started = started;
		}

		@Nullable DynamicBeamStyle style() {
			DynamicContentDefinition definition = DynamicContentCatalog.find(payload.content());
			return definition == null ? null : definition.renderFx().beam(payload.style());
		}
	}

	/** Recent anchor positions of one trail: {x, y, z, innerX, innerY, innerZ, ticks}. */
	private static final class Trail {
		final String content;
		final String style;
		final BeamEndpoint endpoint;
		final @Nullable LivingEntity swinger;
		final ArrayDeque<double[]> samples = new ArrayDeque<>();
		boolean sampling = true;
		boolean activeThisTick;
		long until = Long.MAX_VALUE;

		Trail(String content, String style, BeamEndpoint endpoint, @Nullable LivingEntity swinger) {
			this.content = content;
			this.style = style;
			this.endpoint = endpoint;
			this.swinger = swinger;
		}

		void sample(ClientLevel level, float partial, double nowTicks, DynamicBeamStyle style) {
			double[] next;
			if (swinger != null) {
				float progress = swinger.getSwingAnimation(partial);
				if (progress <= 0 && !swinger.isSwinging()) return;
				Vec3 eye = swinger.getEyePosition(partial);
				next = new double[7];
				double[] blade = BeamGeometry.swingBlade(new double[] {eye.x, eye.y, eye.z}, swinger.getViewYRot(partial),
						swinger.getViewXRot(partial), progress, Math.max(0.1, style.width()));
				System.arraycopy(blade, 0, next, 0, 6);
			} else {
				Vec3 at = endpoint.resolve(level, partial);
				if (at == null) return;
				next = new double[] {at.x, at.y, at.z, at.x, at.y, at.z, 0};
			}
			next[6] = nowTicks;
			double[] last = samples.peekLast();
			if (last != null) {
				double dx = last[0] - next[0];
				double dy = last[1] - next[1];
				double dz = last[2] - next[2];
				if (dx * dx + dy * dy + dz * dz < 0.0004 && nowTicks - last[6] < 1) return;
			}
			samples.addLast(next);
			while (samples.size() > 160) samples.removeFirst();
		}
	}

	/** For tests and diagnostics. */
	static int activeBeams() {
		return BEAMS.size();
	}

	static int activeTrails() {
		return TRAILS.size();
	}

	static List<String> describe() {
		List<String> lines = new ArrayList<>();
		lines.add("beams " + BEAMS.size() + ", trails " + TRAILS.size() + ", last frame " + lastFrameQuads + " quads in "
				+ lastFrameNanos / 1000 + " us");
		return lines;
	}
}
