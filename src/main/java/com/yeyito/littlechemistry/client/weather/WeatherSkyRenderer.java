package com.yeyito.littlechemistry.client.weather;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.weather.DynamicSkyObject;
import com.yeyito.littlechemistry.weather.SkyGeometry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Draws invented sky objects right after the vanilla sky (behind clouds and terrain): one cube around the camera per
 * object and one procedural fragment shader ({@code core/weather_sky}) that shades a body, aurora, comet, or meteor
 * shower from 23 numbers. Fragments far from a body are discarded early, so a small moon costs little.
 */
public final class WeatherSkyRenderer {
	public static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
			.withLocation(LittleChemistry.id("pipeline/weather_sky"))
			.withVertexShader(LittleChemistry.id("core/weather_sky"))
			.withFragmentShader(LittleChemistry.id("core/weather_sky"))
			.withVertexBinding(0, DefaultVertexFormat.POSITION)
			.withPrimitiveTopology(PrimitiveTopology.QUADS)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
			.withCull(false)
			.build();
	private static final float CUBE = 50.0F;
	private static GpuBuffer cube;
	private static boolean disabled;

	private WeatherSkyRenderer() {
	}

	public static void render(SkyRenderState state) {
		if (disabled || state.skybox == DimensionType.Skybox.NONE) return;
		WeatherClient.Frame frame = WeatherClient.frame();
		if (frame.sky().isEmpty()) return;
		long started = System.nanoTime();
		int draws = 0;
		try {
			draws = draw(state, frame);
		} catch (RuntimeException failure) {
			disabled = true;
			LittleChemistry.LOGGER.error("Disabling invented sky objects after a rendering failure", failure);
		}
		WeatherClient.STATS.sky(System.nanoTime() - started, draws);
	}

	private static int draw(SkyRenderState state, WeatherClient.Frame frame) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) return 0;
		CompiledRenderPipeline compiled = RenderSystem.getCompiledPipelineNullable(PIPELINE);
		if (compiled == null) {
			disabled = true;
			LittleChemistry.LOGGER.error("The weather sky shader did not compile; invented sky objects are off");
			return 0;
		}
		long gameTime = minecraft.level.getGameTime();
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double ticks = gameTime + partial;
		float seconds = (float) ((ticks / 20.0) % 3600.0);
		float day = SkyGeometry.daylight(state.sunAngle);
		var target = minecraft.gameRenderer.mainRenderTarget();
		GpuBuffer vertices = cube();
		RenderSystem.AutoStorageIndexBuffer quadIndices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		int draws = 0;
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
				() -> "Little Chemistry sky objects", target.getColorTextureView(), Optional.empty(),
				target.getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(compiled);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setVertexBuffer(0, vertices.slice());
			pass.setIndexBuffer(quadIndices.getBuffer(36), quadIndices.type());
			for (WeatherClient.SkyItem item : frame.sky()) {
				DynamicSkyObject object = item.object();
				float visibility = item.weight() * SkyGeometry.visibility(object.visibility(), day);
				if (object.kind() == DynamicSkyObject.Kind.BODY) visibility *= 0.35F + 0.65F * state.rainBrightness;
				if (visibility <= 0.003F) continue;
				Vector3f direction = SkyGeometry.direction(object, state.sunAngle, state.moonAngle, state.starAngle, ticks);
				Matrix4f params = SkyGeometry.parameters(object, direction, seconds);
				Vector4f color = new Vector4f(SkyGeometry.red(object.ring()), SkyGeometry.green(object.ring()),
						SkyGeometry.blue(object.ring()), visibility * object.brightness());
				Vector3f extra = new Vector3f(seconds, object.ring() >= 0 ? 1 : 0, day);
				GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(
						RenderSystem.getModelViewMatrixCopy(), color, extra, params);
				pass.setUniform("DynamicTransforms", transforms);
				pass.drawIndexed(36, 1, 0, 0, 0);
				draws++;
			}
		}
		return draws;
	}

	private static GpuBuffer cube() {
		if (cube != null) return cube;
		try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(24 * DefaultVertexFormat.POSITION.getVertexSize())) {
			BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION);
			float s = CUBE;
			float[][] faces = {
					{-s, -s, -s, s, -s, -s, s, -s, s, -s, -s, s},
					{-s, s, -s, -s, s, s, s, s, s, s, s, -s},
					{-s, -s, -s, -s, s, -s, s, s, -s, s, -s, -s},
					{-s, -s, s, s, -s, s, s, s, s, -s, s, s},
					{-s, -s, -s, -s, -s, s, -s, s, s, -s, s, -s},
					{s, -s, -s, s, s, -s, s, s, s, s, -s, s},
			};
			for (float[] face : faces) {
				for (int i = 0; i < 12; i += 3) builder.addVertex(face[i], face[i + 1], face[i + 2]);
			}
			try (MeshData mesh = builder.buildOrThrow()) {
				cube = RenderSystem.getDevice().createBuffer(() -> "Little Chemistry sky cube", 32, mesh.vertexBuffer());
			}
		}
		return cube;
	}
}
