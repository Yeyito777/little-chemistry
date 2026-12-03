package com.yeyito.littlechemistry.client.space;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.space.SkyPalette;
import com.yeyito.littlechemistry.space.SpaceAltitude;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Draws the planet and its atmosphere after the vanilla sky, in the same sky pass, so terrain and entities still draw
 * over it. One cube around the camera and one fragment shader (ray/sphere intersection plus single scattering) in planet
 * units: nothing is ever placed at y = 1,000,000 in float coordinates, and nothing is rebuilt per frame.
 */
public final class SpaceSkyRenderer {
	/** Compiled lazily on first use from the full resource set (registering it would make the vanilla-only UI preload fail). */
	public static final RenderPipeline PIPELINE = RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
			.withLocation(LittleChemistry.id("pipeline/space_sky"))
			.withVertexShader(LittleChemistry.id("core/space_sky"))
			.withFragmentShader(LittleChemistry.id("core/space_sky"))
			.withBindGroupLayout(BindGroupLayouts.SAMPLER0)
			.withVertexBinding(0, DefaultVertexFormat.POSITION)
			.withPrimitiveTopology(PrimitiveTopology.QUADS)
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT_PREMULTIPLIED_ALPHA))
			.withCull(false)
			.build();
	private static final float CUBE = 50.0F;
	/** Planet surface spin: one turn every two Minecraft days; clouds drift a little faster. */
	private static final double SPIN_TICKS = 48_000.0;

	private static GpuBuffer cube;
	/** Set after any failure so a broken driver or shader never takes the game down; the vanilla sky remains. */
	private static boolean disabled;

	private SpaceSkyRenderer() {
	}

	/** Camera height this frame, or NaN when the space sky does not apply (other dimensions, no level). */
	public static double cameraY() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.level.dimensionType().skybox() != DimensionType.Skybox.OVERWORLD) {
			return Double.NaN;
		}
		return minecraft.gameRenderer.mainCamera().position().y;
	}

	/** Where the render-distance fog fully hides terrain, in blocks (vanilla's FogRenderer uses the same value). */
	public static double terrainFogEnd() {
		return Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0;
	}

	public static void render(SkyRenderState state) {
		if (disabled || state.skybox != DimensionType.Skybox.OVERWORLD) return;
		try {
			draw(state);
		} catch (RuntimeException failure) {
			disabled = true;
			LittleChemistry.LOGGER.error("Disabling the space sky after a rendering failure", failure);
		}
	}

	private static void draw(SkyRenderState state) {
		double y = cameraY();
		double strength = SkyPalette.strength(y);
		if (!(strength > 0.001)) return;
		Minecraft minecraft = Minecraft.getInstance();
		PlanetTexture.Baked planet = PlanetTexture.current();
		if (planet == null) return;
		double t = SpaceAltitude.progress(y);

		Vector3f sun = new Matrix4f().rotationY((float) (-Math.PI / 2)).rotateX(state.sunAngle)
				.transformDirection(new Vector3f(0, 1, 0));
		long gameTime = minecraft.level.getGameTime();
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		double time = gameTime + partial;
		float surfaceSpin = (float) ((time / SPIN_TICKS) % 1.0 * Math.PI * 2);
		float cloudSpin = (float) ((time / (SPIN_TICKS * 0.87)) % 1.0 * Math.PI * 2);
		double h = SpaceAltitude.planetAltitude(y);
		// Detail noise frequency on the unit sphere: features about a third of the camera height across, so the ground
		// below always has some texture (the shader fades it out where it would alias).
		float detail = (float) Math.clamp(2.5 / Math.max(h, 1e-4), 40.0, 20000.0);
		Matrix4f params = new Matrix4f(
				sun.x, sun.y, sun.z, state.rainBrightness,
				(float) h, (float) t, (float) SkyPalette.clarity(y), (float) SkyPalette.glow(t),
				surfaceSpin, cloudSpin, state.starAngle, (float) SpaceAltitude.smoothstep(0.35, 0.9, t),
				detail, planet.fromWorld() ? 1.0F : 0.0F, (float) terrainFogEnd(), 0.0F);

		GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(
				RenderSystem.getModelViewMatrixCopy(), new Vector4f(1, 1, 1, (float) strength), new Vector3f(), params);
		CompiledRenderPipeline compiled = RenderSystem.getCompiledPipelineNullable(PIPELINE);
		if (compiled == null) {
			disabled = true;
			LittleChemistry.LOGGER.error("The space sky shader did not compile; keeping the vanilla sky");
			return;
		}
		var target = minecraft.gameRenderer.mainRenderTarget();
		GpuSampler sampler = RenderSystem.getSamplerCache().getSampler(
				AddressMode.REPEAT, AddressMode.CLAMP_TO_EDGE, FilterMode.LINEAR, FilterMode.LINEAR, false);
		GpuBuffer vertices = cube();
		RenderSystem.AutoStorageIndexBuffer quadIndices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
				() -> "Little Chemistry space", target.getColorTextureView(), Optional.empty(),
				target.getDepthTextureView(), OptionalDouble.empty())) {
			pass.setPipeline(compiled);
			RenderSystem.bindDefaultUniforms(pass);
			pass.setUniform("DynamicTransforms", transforms);
			pass.setUniform("Sampler0", planet.texture().getTextureView(), sampler);
			pass.setVertexBuffer(0, vertices.slice());
			pass.setIndexBuffer(quadIndices.getBuffer(36), quadIndices.type());
			pass.drawIndexed(36, 1, 0, 0, 0);
		}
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
				cube = RenderSystem.getDevice().createBuffer(() -> "Little Chemistry space cube", 32, mesh.vertexBuffer());
			}
		}
		return cube;
	}
}
