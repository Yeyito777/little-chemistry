package com.yeyito.littlechemistry.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.screen.DynamicDisplay;
import com.yeyito.littlechemistry.screen.DynamicScreenSpec;
import com.yeyito.littlechemistry.screen.ScreenBinding;
import com.yeyito.littlechemistry.screen.ScreenValues;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * World displays on generated blocks and entities. Extraction (client thread, once per frame per host) resolves the
 * bindings from synced state and looks up the text's line layout in a cache keyed by the resolved text, so a display
 * whose values do not change re-splits nothing; submission emits the cached lines and image quads.
 */
public final class DisplayRendering {
	private static final float TEXT_SCALE = 0.025F;
	private static final int LINE_HEIGHT = 10;
	private static final Map<String, Layout> LAYOUTS = new LinkedHashMap<>(256, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Layout> eldest) {
			return size() > 1_024;
		}
	};

	private DisplayRendering() {
	}

	record Line(FormattedCharSequence text, int width) {
	}

	record Layout(List<Line> lines, int width) {
	}

	/** One display ready to draw: its layout or texture, light, and world-space placement. */
	public record Prepared(DynamicDisplay display, Layout layout, Identifier texture, boolean translucent, int light,
			float hostYaw, float originX, float originY, float originZ) {
		Prepared withHostYaw(float yaw) {
			return new Prepared(display, layout, texture, translucent, light, yaw, originX, originY, originZ);
		}
	}

	/** A host's displays as last prepared; values change at most once a tick, so frames within a tick reuse them. */
	private record Recent(long tick, DynamicContentDefinition definition, List<Prepared> prepared) {
	}

	private static final long TICK_NANOS = 50_000_000L;
	private static final Map<Object, Recent> RECENT = new java.util.WeakHashMap<>();

	private static List<Prepared> recent(Object host, DynamicContentDefinition definition, long tick) {
		Recent recent = RECENT.get(host);
		return recent != null && recent.tick() == tick && recent.definition() == definition ? recent.prepared() : null;
	}

	private static List<Prepared> remember(Object host, DynamicContentDefinition definition, long tick,
			List<Prepared> prepared) {
		RECENT.put(host, new Recent(tick, definition, prepared == null ? List.of() : prepared));
		return prepared;
	}

	public static void clear() {
		synchronized (LAYOUTS) {
			LAYOUTS.clear();
		}
		RECENT.clear();
	}

	/** Displays of a placed block; null when it has none in range. */
	public static List<Prepared> block(DynamicBlockEntity entity, DynamicContentDefinition definition, float facingYaw,
			Vec3 camera) {
		DynamicScreenSpec spec = definition == null ? null : definition.screens();
		if (spec == null || spec.displays().isEmpty() || entity.getLevel() == null) return null;
		long tick = System.nanoTime() / TICK_NANOS;
		List<Prepared> cached = recent(entity, definition, tick);
		if (cached != null) return cached.isEmpty() ? null : cached;
		BlockPos position = entity.getBlockPos();
		Level level = entity.getLevel();
		ScreenValues.Context context = new ClientContext(definition, level) {
			@Override public String state(String key) { return entity.generatedState(key); }
			@Override public double host(String field) {
				return switch (field) {
					case "x" -> position.getX();
					case "y" -> position.getY();
					case "z" -> position.getZ();
					case "redstone" -> level.getBestNeighborSignal(position);
					default -> Double.NaN;
				};
			}
		};
		return remember(entity, definition, tick, prepare(spec, context, level, position.getX() + 0.5,
				position.getY() + 0.5, position.getZ() + 0.5, facingYaw, 0.5F, 0.5F, 0.5F, camera));
	}

	/** Displays of a generated entity; null when it has none in range. */
	public static List<Prepared> entity(DynamicCarrierEntity entity, DynamicContentDefinition definition, float bodyYaw,
			Vec3 camera, float partialTick) {
		DynamicScreenSpec spec = definition == null ? null : definition.screens();
		if (spec == null || spec.displays().isEmpty()) return null;
		long tick = System.nanoTime() / TICK_NANOS;
		List<Prepared> cached = recent(entity, definition, tick);
		if (cached != null) {
			if (cached.isEmpty()) return null;
			if (cached.getFirst().hostYaw() == bodyYaw) return cached;
			List<Prepared> turned = new ArrayList<>(cached.size());
			for (Prepared item : cached) turned.add(item.withHostYaw(bodyYaw));
			return turned;
		}
		Level level = entity.level();
		ScreenValues.Context context = new ClientContext(definition, level) {
			@Override public String state(String key) { return entity.displayState(key); }
			@Override public double host(String field) {
				return switch (field) {
					case "x" -> entity.getX();
					case "y" -> entity.getY();
					case "z" -> entity.getZ();
					case "health" -> entity.getHealth();
					case "max_health" -> entity.getMaxHealth();
					default -> Double.NaN;
				};
			}
		};
		Vec3 position = entity.getPosition(partialTick);
		return remember(entity, definition, tick, prepare(spec, context, level, position.x, position.y, position.z,
				bodyYaw, 0, 0, 0, camera));
	}

	private static List<Prepared> prepare(DynamicScreenSpec spec, ScreenValues.Context context, Level level,
			double worldX, double worldY, double worldZ, float hostYaw, float originX, float originY, float originZ,
			Vec3 camera) {
		List<Prepared> prepared = null;
		Font font = Minecraft.getInstance().font;
		double radians = Math.toRadians(-hostYaw);
		double sin = Math.sin(radians);
		double cos = Math.cos(radians);
		for (DynamicDisplay display : spec.displays()) {
			double wx = worldX + display.x() * cos + display.z() * sin;
			double wy = worldY + display.y();
			double wz = worldZ - display.x() * sin + display.z() * cos;
			if (camera != null && camera.distanceToSqr(wx, wy, wz) > (double) display.range() * display.range()) continue;
			if (display.when() != null && !ScreenBinding.truthy(ScreenValues.resolve(display.when(), context))) continue;
			int light = display.glow() ? LightCoordsUtil.FULL_BRIGHT
					: LightCoordsUtil.getLightCoords(level, BlockPos.containing(wx, wy, wz));
			Layout layout = null;
			Identifier texture = null;
			boolean translucent = false;
			if (display.kind() == DynamicDisplay.Kind.TEXT) {
				String text = ScreenBinding.expand(display.text(), binding -> ScreenValues.resolve(binding, context));
				layout = layout(font, text, display.lineWidth());
			} else {
				List<String> frames = display.frames();
				int frame = frames.size() == 1 ? 0
						: (int) ((level.getGameTime() / display.frameTicks()) % frames.size());
				DynamicTextureSpec spec0 = spec.textures().get(frames.get(frame));
				if (spec0 == null) continue;
				texture = ScreenTextures.get(spec0);
				if (texture == null) continue;
				translucent = spec0.translucent();
			}
			if (prepared == null) prepared = new ArrayList<>(spec.displays().size());
			prepared.add(new Prepared(display, layout, texture, translucent, light, hostYaw, originX, originY, originZ));
		}
		return prepared;
	}

	private static Layout layout(Font font, String text, int lineWidth) {
		String key = lineWidth + "|" + text;
		synchronized (LAYOUTS) {
			Layout cached = LAYOUTS.get(key);
			if (cached != null) return cached;
		}
		List<Line> lines = new ArrayList<>();
		int width = 0;
		for (String paragraph : text.split("\n", -1)) {
			for (FormattedCharSequence line : font.split(Component.literal(paragraph), lineWidth)) {
				int lineWidthPixels = font.width(line);
				width = Math.max(width, lineWidthPixels);
				lines.add(new Line(line, lineWidthPixels));
			}
			if (paragraph.isEmpty()) lines.add(new Line(FormattedCharSequence.EMPTY, 0));
		}
		Layout layout = new Layout(List.copyOf(lines), width);
		synchronized (LAYOUTS) {
			LAYOUTS.put(key, layout);
		}
		return layout;
	}

	/** Submits prepared displays; {@code poseStack} is at the block's corner or the entity's feet. */
	public static void submit(List<Prepared> prepared, PoseStack poseStack, SubmitNodeCollector nodes,
			CameraRenderState camera) {
		if (prepared == null || prepared.isEmpty()) return;
		Font font = Minecraft.getInstance().font;
		for (Prepared item : prepared) {
			DynamicDisplay display = item.display();
			poseStack.pushPose();
			poseStack.translate(item.originX(), item.originY(), item.originZ());
			poseStack.rotate(Axis.YP.rotationDegrees(-item.hostYaw()));
			poseStack.translate(display.x(), display.y(), display.z());
			switch (display.facing()) {
				case FIXED -> {
					poseStack.rotate(Axis.YP.rotationDegrees(display.yaw()));
					poseStack.rotate(Axis.XP.rotationDegrees(display.pitch()));
				}
				case VERTICAL -> {
					poseStack.rotate(Axis.YP.rotationDegrees(item.hostYaw()));
					poseStack.rotate(Axis.YP.rotationDegrees(180.0F - camera.yRot));
				}
				case BILLBOARD -> {
					poseStack.rotate(Axis.YP.rotationDegrees(item.hostYaw()));
					poseStack.rotate(new Quaternionf().rotationYXZ((float) Math.toRadians(180.0F - camera.yRot),
							(float) Math.toRadians(-camera.xRot), 0));
				}
			}
			if (item.layout() != null) submitText(item, font, poseStack, nodes);
			else submitImage(item, poseStack, nodes);
			poseStack.popPose();
		}
	}

	private static void submitText(Prepared item, Font font, PoseStack poseStack, SubmitNodeCollector nodes) {
		DynamicDisplay display = item.display();
		Layout layout = item.layout();
		float scale = TEXT_SCALE * display.scale();
		poseStack.scale(scale, -scale, scale);
		int width = layout.width();
		int height = layout.lines().size() * LINE_HEIGHT - 1;
		poseStack.translate(-width / 2.0F, -height / 2.0F, 0);
		Font.DisplayMode mode = display.seeThrough() ? Font.DisplayMode.SEE_THROUGH : Font.DisplayMode.POLYGON_OFFSET;
		if ((display.background() >>> 24) != 0) {
			nodes.submitTextBackground(poseStack, -2.0F, -2.0F, width + 1.0F, height + 1.0F, display.background(), mode,
					item.light());
		}
		float y = 0;
		for (Line line : layout.lines()) {
			float x = switch (display.align()) {
				case LEFT -> 0;
				case RIGHT -> width - line.width();
				case CENTER -> (width - line.width()) / 2.0F;
			};
			nodes.submitText(poseStack, x, y, line.text(), display.shadow(), mode, item.light(), display.color(), 0, 0);
			y += LINE_HEIGHT;
		}
	}

	private static void submitImage(Prepared item, PoseStack poseStack, SubmitNodeCollector nodes) {
		DynamicDisplay display = item.display();
		float halfWidth = display.width() / 2;
		float halfHeight = display.height() / 2;
		int color = display.color();
		int light = item.light();
		var type = item.translucent() ? RenderTypes.entityTranslucent(item.texture()) : RenderTypes.entityCutout(item.texture());
		nodes.submitCustomGeometry(poseStack, type, (pose, vertices) -> {
			vertex(pose, vertices, -halfWidth, -halfHeight, 0, 1, color, light);
			vertex(pose, vertices, halfWidth, -halfHeight, 1, 1, color, light);
			vertex(pose, vertices, halfWidth, halfHeight, 1, 0, color, light);
			vertex(pose, vertices, -halfWidth, halfHeight, 0, 0, color, light);
		});
	}

	private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, float x, float y, float u, float v,
			int color, int light) {
		vertices.addVertex(pose, x, y, 0)
				.setColor(color)
				.setUv(u, v)
				.setOverlay(OverlayTexture.NO_OVERLAY)
				.setLight(light)
				.setNormal(pose, 0, 0, 1);
	}

	/** Client-side binding context for world displays: the viewer's own synced values. */
	private abstract static class ClientContext implements ScreenValues.Context {
		private final DynamicContentDefinition definition;
		private final Level level;

		ClientContext(DynamicContentDefinition definition, Level level) {
			this.definition = definition;
			this.level = level;
		}

		@Override public DynamicContentDefinition definition() { return definition; }
		@Override public Player player() { return Minecraft.getInstance().player; }
		@Override public Level level() { return level; }
		@Override public double channel(String id) { return Double.NaN; }
	}
}
