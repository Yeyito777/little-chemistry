package com.yeyito.littlechemistry.client.weather;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.weather.DynamicPrecipitation;
import com.yeyito.littlechemistry.worldgen.DynamicBiomeFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Invented precipitation drawn as vanilla-style falling columns in the same pass as vanilla rain: extracted each frame
 * around the camera (only where an event reaches: its zone and biomes, above the terrain), built into one vertex buffer,
 * and drawn with vanilla's weather pipeline, one draw per event with its own texture and tint. Vanilla rain and snow
 * under a replacing event are removed column by column.
 */
public final class WeatherPrecipitation {
	private static final Identifier RAIN = Identifier.withDefaultNamespace("textures/environment/rain.png");
	private static final Identifier SNOW = Identifier.withDefaultNamespace("textures/environment/snow.png");
	private static final List<Column> COLUMNS = new ArrayList<>();
	private static final List<Segment> SEGMENTS = new ArrayList<>();
	private static final List<@Nullable AbstractTexture> SEGMENT_TEXTURES = new ArrayList<>();
	private static final Map<DynamicTextureSpec, DynamicTexture> TEXTURES = new IdentityHashMap<>();
	private static @Nullable GpuBuffer vertexBuffer;
	private static int indexCount;
	private static int radius;
	private static long extractNanos;

	private record Column(int x, int z, int bottomY, int topY, float u, float v, int light, int rgb, float opacity,
			float wind, float width) {
	}

	/** Columns [start, start + count) share one texture. */
	private record Segment(int start, int count, DynamicPrecipitation precipitation) {
	}

	private WeatherPrecipitation() {
	}

	/** After vanilla's extraction: our columns for this frame, and vanilla's removed where an event replaces them. */
	public static void extract(ClientLevel level, float partialTicks, Vec3 camera, WeatherRenderState state) {
		WeatherClient.STATS.frame();
		long started = System.nanoTime();
		COLUMNS.clear();
		SEGMENTS.clear();
		WeatherClient.Frame frame = WeatherClient.frame();
		if (frame.layers().isEmpty()) {
			extractNanos = 0;
			return;
		}
		radius = Math.min(15, Minecraft.getInstance().options.weatherRadius().get());
		int cameraX = Mth.floor(camera.x);
		int cameraY = Mth.floor(camera.y);
		int cameraZ = Mth.floor(camera.z);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		RandomSource random = RandomSource.createThreadLocalInstance();
		long ticks = level.getGameTime();
		List<WeatherClient.Layer> replacing = new ArrayList<>();
		for (WeatherClient.Layer layer : frame.layers()) {
			DynamicPrecipitation precipitation = layer.event().precipitation();
			if (precipitation == null || layer.intensity() <= 0.01F) continue;
			if (precipitation.replaceVanilla() && layer.intensity() > 0.3F) replacing.add(layer);
			if (precipitation.style() == DynamicPrecipitation.Style.NONE) continue;
			boolean allBiomes = everywhere(layer.event().where());
			int start = COLUMNS.size();
			long salt = layer.weather().uid() * 0x9E3779B97F4A7C15L;
			for (int z = cameraZ - radius; z <= cameraZ + radius; z++) {
				for (int x = cameraX - radius; x <= cameraX + radius; x++) {
					if (precipitation.density() < 1 && hash(x, z, salt) > precipitation.density()) continue;
					if (layer.zone() != null && !layer.zone().contains(x + 0.5, z + 0.5)) continue;
					int terrain = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
					int y0 = Math.max(cameraY - radius, terrain);
					int y1 = Math.max(cameraY + radius, terrain);
					if (y1 == y0) continue;
					if (!allBiomes && !layer.matcher().biome(level.getBiome(pos.set(x, cameraY, z)))) continue;
					int light = precipitation.glow() ? LightCoordsUtil.FULL_BRIGHT
							: LightCoordsUtil.getLightCoords(level, pos.set(x, Math.max(cameraY, terrain), z));
					random.setSeed(x * x * 3121L + x * 45238971L ^ z * z * 418711L + z * 13761L);
					COLUMNS.add(column(precipitation, random, ticks, partialTicks, x, z, y0, y1, light,
							layer.intensity()));
				}
			}
			if (COLUMNS.size() > start) SEGMENTS.add(new Segment(start, COLUMNS.size() - start, precipitation));
		}
		if (!replacing.isEmpty()) {
			state.rainColumns.removeIf(column -> replaced(level, replacing, column, cameraY, pos));
			state.snowColumns.removeIf(column -> replaced(level, replacing, column, cameraY, pos));
		}
		extractNanos = System.nanoTime() - started;
	}

	private static boolean replaced(ClientLevel level, List<WeatherClient.Layer> layers,
			WeatherEffectRenderer.ColumnInstance column, int cameraY, BlockPos.MutableBlockPos pos) {
		for (WeatherClient.Layer layer : layers) {
			if (layer.zone() != null && !layer.zone().contains(column.x() + 0.5, column.z() + 0.5)) continue;
			if (everywhere(layer.event().where()) || layer.matcher().biome(level.getBiome(pos.set(column.x(), cameraY, column.z())))) {
				return true;
			}
		}
		return false;
	}

	private static Column column(DynamicPrecipitation p, RandomSource random, long ticks, float partialTicks, int x,
			int z, int y0, int y1, int light, float intensity) {
		int wrapped = (int) (ticks & 131071L);
		float u;
		float v;
		if (p.style() == DynamicPrecipitation.Style.SNOW) {
			float time = (wrapped + partialTicks) * p.speed();
			u = (float) (random.nextDouble() + time * 0.01F * (float) random.nextGaussian() + p.wind() * time * 0.02F);
			v = (float) (random.nextDouble() + time * (float) random.nextGaussian() * 0.001F)
					- (((ticks & 511L) + partialTicks) / 512.0F) * p.speed();
			if (light != LightCoordsUtil.FULL_BRIGHT) {
				light = LightCoordsUtil.pack((LightCoordsUtil.block(light) * 3 + 15) / 4, (LightCoordsUtil.sky(light) * 3 + 15) / 4);
			}
		} else {
			int offset = x * x * 3121 + x * 45238971 + z * z * 418711 + z * 13761 & 0xFF;
			float rainSpeed = (3.0F + random.nextFloat()) * p.speed();
			u = 0;
			v = (-(wrapped + offset + partialTicks) / 32.0F * rainSpeed) % 32.0F;
		}
		return new Column(x, z, y0, y1, u, v, light, p.color(), p.opacity() * intensity, p.wind(), p.width());
	}

	/** Builds this frame's vertex buffer (vanilla's weather prepare has just run). */
	public static void prepare(Vec3 camera, WeatherRenderState state) {
		long started = System.nanoTime();
		indexCount = 0;
		if (COLUMNS.isEmpty()) return;
		float radiusSq = Math.max(1, radius * radius);
		try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(COLUMNS.size() * DefaultVertexFormat.PARTICLE.getVertexSize() * 4)) {
			BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.PARTICLE);
			for (Column column : COLUMNS) {
				float rx = (float) (column.x() + 0.5 - camera.x);
				float rz = (float) (column.z() + 0.5 - camera.z);
				float distance = Mth.length(rx, rz);
				float distanceSq = distance * distance;
				float alpha = Mth.lerp(Math.min(distanceSq / radiusSq, 1.0F), 1.0F, 0.5F) * column.opacity();
				int color = ARGB.color(Math.clamp((int) (alpha * 255), 0, 255), column.rgb());
				float halfX = distance < 1e-3F ? 0.5F : -rz / distance / 2.0F * column.width();
				float halfZ = distance < 1e-3F ? 0 : rx / distance / 2.0F * column.width();
				float y1 = (float) (column.topY() - camera.y);
				float y0 = (float) (column.bottomY() - camera.y);
				float slant = -column.wind() * (column.topY() - column.bottomY());
				float u0 = column.u();
				float u1 = column.u() + 1.0F;
				float v0 = column.bottomY() * 0.25F + column.v();
				float v1 = column.topY() * 0.25F + column.v();
				builder.addVertex(rx - halfX + slant, y1, rz - halfZ).setUv(u0, v0).setColor(color).setLight(column.light());
				builder.addVertex(rx + halfX + slant, y1, rz + halfZ).setUv(u1, v0).setColor(color).setLight(column.light());
				builder.addVertex(rx + halfX, y0, rz + halfZ).setUv(u1, v1).setColor(color).setLight(column.light());
				builder.addVertex(rx - halfX, y0, rz - halfZ).setUv(u0, v1).setColor(color).setLight(column.light());
			}
			try (MeshData mesh = builder.buildOrThrow()) {
				GpuDevice device = RenderSystem.getDevice();
				var buffer = mesh.vertexBuffer();
				if (vertexBuffer == null || vertexBuffer.size() < buffer.remaining()) {
					if (vertexBuffer != null) vertexBuffer.close();
					vertexBuffer = device.createBuffer(() -> "Little Chemistry weather", 40, Math.max(buffer.remaining(), 64 * 1024));
				}
				device.createCommandEncoder().writeToBuffer(vertexBuffer.slice(), buffer);
				indexCount = mesh.drawState().indexCount();
			}
		}
		RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(indexCount);
		// Textures load (and upload) here, outside any render pass: vanilla's rain.png is not loaded until it first rains.
		Minecraft minecraft = Minecraft.getInstance();
		SEGMENT_TEXTURES.clear();
		for (Segment segment : SEGMENTS) SEGMENT_TEXTURES.add(texture(minecraft, segment.precipitation()));
		WeatherClient.STATS.precipitation(extractNanos + System.nanoTime() - started, COLUMNS.size());
	}

	/** Draws our columns into vanilla's weather pass with the pipeline vanilla uses for this pass. */
	public static void render(RenderPass pass, RenderPipeline pipeline) {
		if (indexCount == 0 || vertexBuffer == null || SEGMENTS.isEmpty() || SEGMENT_TEXTURES.size() != SEGMENTS.size()) return;
		boolean grouped = false;
		try {
			Minecraft minecraft = Minecraft.getInstance();
			pass.pushDebugGroup(() -> "Little Chemistry weather");
			grouped = true;
			GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
			RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
			pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.setUniform("Sampler2", minecraft.gameRenderer.lightmap(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			pass.setIndexBuffer(indices.getBuffer(), indices.type());
			pass.setVertexBuffer(0, vertexBuffer.slice());
			for (int i = 0; i < SEGMENTS.size(); i++) {
				Segment segment = SEGMENTS.get(i);
				AbstractTexture texture = SEGMENT_TEXTURES.get(i);
				if (texture == null) continue;
				pass.setUniform("Sampler0", texture.getTextureView(), texture.getSampler());
				pass.drawIndexed(segment.count() * 6, 1, segment.start() * 6, 0, 0);
			}
		} catch (RuntimeException failure) {
			LittleChemistry.LOGGER.error("Invented precipitation failed to draw", failure);
			SEGMENTS.clear();
			indexCount = 0;
		} finally {
			if (grouped) pass.popDebugGroup();
		}
	}

	private static @Nullable AbstractTexture texture(Minecraft minecraft, DynamicPrecipitation precipitation) {
		DynamicTextureSpec spec = precipitation.texture();
		if (spec == null) {
			return minecraft.getTextureManager().getTexture(precipitation.style() == DynamicPrecipitation.Style.SNOW ? SNOW : RAIN);
		}
		DynamicTexture texture = TEXTURES.get(spec);
		if (texture == null) {
			if (TEXTURES.size() > 32) clearTextures();
			int[] argb = spec.argb();
			NativeImage image = new NativeImage(spec.width(), spec.height(), false);
			for (int y = 0; y < spec.height(); y++) {
				for (int x = 0; x < spec.width(); x++) image.setPixel(x, y, argb[y * spec.width() + x]);
			}
			texture = new DynamicTexture(() -> "Little Chemistry precipitation", image);
			TEXTURES.put(spec, texture);
		}
		return texture;
	}

	static void clearTextures() {
		for (DynamicTexture texture : TEXTURES.values()) texture.close();
		TEXTURES.clear();
	}

	private static boolean everywhere(DynamicBiomeFilter where) {
		return where.biomes().isEmpty() && where.excluded().isEmpty();
	}

	private static float hash(int x, int z, long salt) {
		long h = x * 0x632BE59BD9B4E019L + z * 0x85157AF5L + salt;
		h ^= h >>> 29;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		return (h & 0xFFFFFF) / (float) 0x1000000;
	}
}
