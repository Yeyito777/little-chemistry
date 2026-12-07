package com.yeyito.littlechemistry.client;

import com.mojang.brigadier.Command;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyRuntime;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicGlowLayer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Generated blocks baked into vanilla chunk section meshes. A placed block's static look (preset shapes, custom
 * elements, assembly cells, fence and connection joins, visual-state textures) is emitted by {@link BakedBlockModel}
 * while its section meshes, lit and ambient-occluded by the renderer like any vanilla block, and costs nothing per
 * frame. The block-entity renderer keeps only what moves or changes every frame: block rigs, glow layers (and the
 * textures under them), tank contents. A block with none of those is left out of the section's block-entity list.
 *
 * Re-meshing: a catalog change re-meshes the blocks whose definitions (or texture slots) changed; a block entity whose
 * content, visual state, assembly cell or connected faces change re-meshes itself ({@link DynamicBlockEntity}).
 */
public final class BakedBlocks {
	/** {@code -Dlittlechemistry.bake=false} starts with the block-entity renderer, for comparisons. */
	private static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("littlechemistry.bake"));
	/** Plans by definition identity: a definition record's own hash walks its whole model on every lookup. */
	private static final Map<Identity, Plan> PLANS = new ConcurrentHashMap<>();

	private record Identity(DynamicContentDefinition definition) {
		@Override public boolean equals(Object other) {
			return other instanceof Identity identity && identity.definition == definition;
		}

		@Override public int hashCode() {
			return System.identityHashCode(definition);
		}
	}
	private static final Plan UNBAKED = new Plan(false, true, Set.of());
	private static List<DynamicContentDefinition> seenCatalog = List.of();
	private static Map<String, DynamicContentDefinition> seenByName = Map.of();

	private BakedBlocks() {
	}

	/**
	 * How a definition renders. {@code baked}: its static geometry is in chunk meshes. {@code needsRenderer}: its
	 * block entities still need the block-entity renderer. {@code glowTargets}: texture hashes the block-entity
	 * renderer draws so a glow lies over the very same vertices: every texture with a glow layer, and the rest of its
	 * visual-state family ({@link #rendererTextures}).
	 */
	public record Plan(boolean baked, boolean needsRenderer, Set<String> glowTargets) {
		boolean bakesTexture(String hash) {
			return baked && !glowTargets.contains(hash);
		}
	}

	/** What one placed cell draws: its mesh in model space, turned by {@code orientation} about the cell's centre. */
	record Look(DynamicContentDefinition definition, DynamicBlockModel model, DynamicBlockMeshes.Mesh mesh,
			com.mojang.math.OctahedralGroup orientation, @Nullable String visualState, boolean emissive,
			@Nullable SlotKeys slotKeys) {
		Look(DynamicContentDefinition definition, DynamicBlockModel model, DynamicBlockMeshes.Mesh mesh,
				com.mojang.math.OctahedralGroup orientation, @Nullable String visualState, boolean emissive) {
			this(definition, model, mesh, orientation, visualState, emissive, null);
		}

		/** The atlas slot key of a face texture: its hash, or a flicker phase copy of it (plain blocks). */
		String slotKey(String baseTextureId, String hash) {
			return slotKeys == null ? hash : slotKeys.key(baseTextureId, hash);
		}
	}

	/** Maps a face's texture to another atlas slot holding a copy (plain-block flicker phases). */
	@FunctionalInterface
	interface SlotKeys {
		String key(String baseTextureId, String hash);
	}

	public static void initialize() {
		ModelLoadingPlugin.register(context -> context.modifyBlockModelAfterBake().register((model, bake) ->
				bake.state().is(DynamicContentObjects.BLOCK) ? new BakedBlockModel(model) : model));
		ClientTickEvents.END_CLIENT_TICK.register(BakedBlocks::tick);
		ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			seenCatalog = List.of();
			seenByName = Map.of();
			PLANS.clear();
			BakedBlockAtlas.clear();
			BakeStats.SECTIONS.clear();
		});
		LevelExtractionEvents.END_EXTRACTION.register(context -> BakeStats.frame());
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(
				ClientCommands.literal("lcbake")
						.then(ClientCommands.literal("on").executes(context -> toggle(context.getSource(), true)))
						.then(ClientCommands.literal("off").executes(context -> toggle(context.getSource(), false)))
						.then(ClientCommands.literal("stats").executes(context -> {
							for (String line : BakeStats.report()) context.getSource().sendFeedback(Component.literal(line));
							LittleChemistry.LOGGER.info("lcbake stats: {}", String.join(" | ", BakeStats.report()));
							return Command.SINGLE_SUCCESS;
						}))
						.then(ClientCommands.literal("reset").executes(context -> {
							BakeStats.reset();
							context.getSource().sendFeedback(Component.literal("lcbake: counters reset"));
							return Command.SINGLE_SUCCESS;
						}))));
	}

	private static int toggle(net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource source, boolean on) {
		enabled = on;
		PLANS.clear();
		Minecraft.getInstance().levelExtractor.allChanged();
		BakeStats.SECTIONS.clear();
		BakeStats.reset();
		source.sendFeedback(Component.literal("lcbake: " + (on ? "chunk-meshed" : "block-entity renderer")));
		return Command.SINGLE_SUCCESS;
	}

	public static boolean enabled() {
		return enabled;
	}

	/** The plan of {@code definition}; callable from meshing threads. */
	public static Plan plan(@Nullable DynamicContentDefinition definition) {
		if (!enabled || definition == null || definition.block() == null || definition.blockModel() == null
				|| !BakedBlockAtlas.ready()) {
			return UNBAKED;
		}
		Identity key = new Identity(definition);
		Plan cached = PLANS.get(key);
		if (cached != null) return cached;
		Plan built = buildPlan(definition);
		PLANS.put(key, built);
		return built;
	}

	private static Plan buildPlan(DynamicContentDefinition definition) {
		DynamicBlockModel model = definition.blockModel();
		// Models reaching into neighbouring cells draw from the globally rendered set, culled by their whole bounds
		// (DynamicBlockOverhang); a section mesh would lose the overhang whenever the block's own section is culled.
		if (com.yeyito.littlechemistry.content.DynamicBlockModelBounds.overhangs(definition)) return UNBAKED;
		for (DynamicBlockTexture texture : model.textures()) {
			if (BakedBlockAtlas.slot(texture.hash()) == null) return UNBAKED;
		}
		Set<String> glows = new HashSet<>();
		for (DynamicGlowLayer glow : definition.renderFx().glows()) glows.add(glow.target());
		boolean tank = definition.transport() != null && definition.transport().tank() != null
				&& definition.transport().tank().showContents();
		boolean dynamic = model.rig() != null || !glows.isEmpty() || tank;
		return new Plan(true, dynamic, rendererTextures(model, glows));
	}

	/**
	 * The texture hashes the block-entity renderer draws: each glowing texture together with its visual-state family
	 * (a face's texture {@code id} and its {@code id_<state>} variants). A face whose idle texture is chunk-meshed but
	 * whose "active" one glows would otherwise move between the chunk mesh and the renderer on every state change:
	 * the renderer switches at once, the mesh only once its section is rebuilt, so the face showed twice (z-fighting)
	 * or not at all (a hole) until then, over and over while the state flapped.
	 */
	static Set<String> rendererTextures(DynamicBlockModel model, Set<String> glows) {
		if (glows.isEmpty()) return Set.of();
		Set<String> drawn = new HashSet<>(glows);
		for (DynamicBlockTexture base : model.textures()) {
			String prefix = base.id() + "_";
			boolean glowing = glows.contains(base.hash());
			for (DynamicBlockTexture other : model.textures()) {
				if (glowing) break;
				glowing = other.id().startsWith(prefix) && glows.contains(other.hash());
			}
			if (!glowing) continue;
			drawn.add(base.hash());
			for (DynamicBlockTexture other : model.textures()) {
				if (other.id().startsWith(prefix)) drawn.add(other.hash());
			}
		}
		return Set.copyOf(drawn);
	}

	/** False when the section mesher may leave this block entity out of the renderer's list. */
	public static boolean needsRenderer(BlockEntity blockEntity) {
		if (!(blockEntity instanceof DynamicBlockEntity dynamic)) return true;
		return plan(DynamicContentCatalog.find(dynamic.contentId())).needsRenderer();
	}

	/**
	 * The cell's look from its render data, resolved exactly like {@link DynamicBlockEntityRenderer} does from the
	 * live block entity. Null when nothing static can be drawn.
	 */
	static @Nullable Look look(DynamicContentDefinition definition, DynamicBlockEntity.RenderData data, BlockState state,
			BlockGetter level, BlockPos position) {
		DynamicBlockModel model = definition.blockModel();
		if (model == null || definition.block() == null) return null;
		boolean assembled = definition.block().assembly() != null;
		Direction facing = DynamicCarrierBlock.modelFacing(definition, state);
		var orientation = DynamicCarrierBlock.modelOrientation(definition, state);
		List<DynamicBlockModelElement> elements = assembled
				? DynamicBlockAssemblyRuntime.selectedElements(definition, data.assemblyOffset(), state) : null;
		if (!assembled && definition.connections() != null) {
			// As TransportRuntime.localLinks: connections turn with the block's facing only.
			int links = data.links() <= 0 ? 0 : com.yeyito.littlechemistry.transport.ConnectionGeometry.toLocal(
					data.links(), definition.block().directional() ? state.getValue(DynamicCarrierBlock.FACING)
							: Direction.NORTH);
			elements = com.yeyito.littlechemistry.transport.ConnectionGeometry.elements(
					model.elements(), definition.connections(), links);
		}
		String visualState = data.visualState();
		if (visualState == null && assembled) {
			visualState = DynamicBlockAssemblyRuntime.selectedVariantId(definition, state);
		}
		DynamicBlockShape shape = definition.block().shape();
		boolean fence = shape == DynamicBlockShape.FENCE;
		boolean north = fence && DynamicCarrierBlock.connectsFence(level, position,
				DynamicCarrierBlock.orientFromNorth(Direction.NORTH, facing));
		boolean east = fence && DynamicCarrierBlock.connectsFence(level, position,
				DynamicCarrierBlock.orientFromNorth(Direction.EAST, facing));
		boolean south = fence && DynamicCarrierBlock.connectsFence(level, position,
				DynamicCarrierBlock.orientFromNorth(Direction.SOUTH, facing));
		boolean west = fence && DynamicCarrierBlock.connectsFence(level, position,
				DynamicCarrierBlock.orientFromNorth(Direction.WEST, facing));
		DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(shape, model, elements, north, east, south, west);
		var placement = definition.item() == null ? null : definition.item().placement();
		boolean emissive = definition.block().visuallyEmissive() || placement != null && placement.visuallyEmissive();
		return new Look(definition, model, mesh, orientation, visualState, emissive);
	}

	/** Client tick: follow catalog changes (slots, plans, re-meshes) and write atlas pixels. */
	static void tick(Minecraft client) {
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		if (catalog != seenCatalog) catalogChanged(client, catalog);
		BakedBlockAtlas.tick(client);
	}

	private static void catalogChanged(Minecraft client, List<DynamicContentDefinition> catalog) {
		long started = System.nanoTime();
		Set<String> movedTextures = BakedBlockAtlas.sync(catalog);
		Map<String, DynamicContentDefinition> byName = new HashMap<>();
		for (DynamicContentDefinition definition : catalog) {
			if (definition.block() != null) byName.put(definition.name(), definition);
		}
		Set<String> changed = new HashSet<>();
		for (var entry : seenByName.entrySet()) {
			if (byName.get(entry.getKey()) != entry.getValue()) changed.add(entry.getKey());
		}
		for (var entry : byName.entrySet()) {
			DynamicContentDefinition definition = entry.getValue();
			if (seenByName.get(entry.getKey()) != definition) {
				changed.add(entry.getKey());
				continue;
			}
			if (!movedTextures.isEmpty() && definition.blockModel() != null) {
				for (DynamicBlockTexture texture : definition.blockModel().textures()) {
					if (movedTextures.contains(texture.hash())) {
						changed.add(entry.getKey());
						break;
					}
				}
			}
		}
		seenCatalog = catalog;
		seenByName = byName;
		PLANS.clear();
		int remeshed = changed.isEmpty() ? 0 : remesh(client, changed);
		PlainClient.catalogChanged(client, changed);
		if (!changed.isEmpty()) {
			LittleChemistry.LOGGER.debug("Baked blocks: {} definitions changed, {} slots moved, {} placed blocks "
					+ "re-meshed in {} ms", changed.size(), movedTextures.size(), remeshed,
					(System.nanoTime() - started) / 1_000_000);
		}
	}

	/** Marks every loaded placed block of the named definitions (and the neighbours that cull against it) dirty. */
	private static int remesh(Minecraft client, Set<String> names) {
		ClientLevel level = client.level;
		if (level == null || client.player == null) return 0;
		int centerX = SectionPos.blockToSectionCoord(client.player.getBlockX());
		int centerZ = SectionPos.blockToSectionCoord(client.player.getBlockZ());
		int radius = client.options.getEffectiveRenderDistance() + 1;
		int count = 0;
		for (int chunkX = centerX - radius; chunkX <= centerX + radius; chunkX++) {
			for (int chunkZ = centerZ - radius; chunkZ <= centerZ + radius; chunkZ++) {
				LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
				if (chunk == null) continue;
				for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
					if (!(blockEntity instanceof DynamicBlockEntity dynamic) || dynamic.contentId() == null
							|| !LittleChemistry.MOD_ID.equals(dynamic.contentId().getNamespace())
							|| !names.contains(dynamic.contentId().getPath())) {
						continue;
					}
					BlockState state = blockEntity.getBlockState();
					level.sendBlockUpdated(blockEntity.getBlockPos(), state, state, 0);
					count++;
				}
			}
		}
		return count;
	}

	/** Counters for {@code /lcbake stats}: frame time, meshing cost, baked geometry. */
	static final class BakeStats {
		/** LC quads in each section's current mesh, by section key. */
		static final Map<Long, Integer> SECTIONS = new ConcurrentHashMap<>();
		static final AtomicLong COMPILES_WITH_BLOCKS = new AtomicLong();
		static final AtomicLong COMPILE_NANOS_WITH_BLOCKS = new AtomicLong();
		static final AtomicLong COMPILES_PLAIN = new AtomicLong();
		static final AtomicLong COMPILE_NANOS_PLAIN = new AtomicLong();
		static final AtomicLong COMPILE_CPU_WITH_BLOCKS = new AtomicLong();
		static final AtomicLong COMPILE_CPU_PLAIN = new AtomicLong();
		private static final java.lang.management.ThreadMXBean THREADS =
				java.lang.management.ManagementFactory.getThreadMXBean();
		static final AtomicLong BLOCKS_EMITTED = new AtomicLong();
		static final AtomicLong BLOCKS_SKIPPED_FROM_RENDERER = new AtomicLong();
		private static final int FRAMES = 1200;
		private static final long[] FRAME_NANOS = new long[FRAMES];
		private static int frameIndex;
		private static int frameCount;
		private static long lastFrame;
		static volatile int rendererCellsThisFrame;
		private static int rendererCellsLastFrame;
		private static final ThreadLocal<long[]> COMPILE = ThreadLocal.withInitial(() -> new long[4]);

		private BakeStats() {
		}

		static void frame() {
			long now = System.nanoTime();
			if (lastFrame != 0) {
				FRAME_NANOS[frameIndex] = now - lastFrame;
				frameIndex = (frameIndex + 1) % FRAMES;
				frameCount = Math.min(FRAMES, frameCount + 1);
			}
			lastFrame = now;
			rendererCellsLastFrame = rendererCellsThisFrame;
			rendererCellsThisFrame = 0;
		}

		/** Section compile start (meshing thread). */
		static void compileStarted() {
			long[] compile = COMPILE.get();
			compile[0] = System.nanoTime();
			compile[1] = 0;
			compile[2] = 0;
			compile[3] = THREADS.getCurrentThreadCpuTime();
		}

		static void blockEntityCompiled() {
			COMPILE.get()[1]++;
		}

		static void quadsEmitted(int quads) {
			COMPILE.get()[2] += quads;
		}

		static void compileFinished(long sectionKey) {
			long[] compile = COMPILE.get();
			long nanos = System.nanoTime() - compile[0];
			long cpu = THREADS.getCurrentThreadCpuTime() - compile[3];
			if (compile[1] > 0) {
				COMPILES_WITH_BLOCKS.incrementAndGet();
				COMPILE_NANOS_WITH_BLOCKS.addAndGet(nanos);
				COMPILE_CPU_WITH_BLOCKS.addAndGet(cpu);
			} else {
				COMPILES_PLAIN.incrementAndGet();
				COMPILE_NANOS_PLAIN.addAndGet(nanos);
				COMPILE_CPU_PLAIN.addAndGet(cpu);
			}
			if (compile[2] > 0) SECTIONS.put(sectionKey, (int) compile[2]);
			else SECTIONS.remove(sectionKey);
		}

		static void reset() {
			COMPILES_WITH_BLOCKS.set(0);
			COMPILE_NANOS_WITH_BLOCKS.set(0);
			COMPILES_PLAIN.set(0);
			COMPILE_NANOS_PLAIN.set(0);
			COMPILE_CPU_WITH_BLOCKS.set(0);
			COMPILE_CPU_PLAIN.set(0);
			BLOCKS_EMITTED.set(0);
			BLOCKS_SKIPPED_FROM_RENDERER.set(0);
			frameCount = 0;
			frameIndex = 0;
			lastFrame = 0;
		}

		static List<String> report() {
			long[] frames = new long[frameCount];
			for (int index = 0; index < frameCount; index++) frames[index] = FRAME_NANOS[index];
			java.util.Arrays.sort(frames);
			double mean = 0;
			for (long frame : frames) mean += frame;
			mean = frames.length == 0 ? 0 : mean / frames.length / 1e6;
			double median = frames.length == 0 ? 0 : frames[frames.length / 2] / 1e6;
			double p95 = frames.length == 0 ? 0 : frames[Math.min(frames.length - 1, (int) (frames.length * 0.95))] / 1e6;
			long quads = 0;
			for (int value : SECTIONS.values()) quads += value;
			long withBlocks = COMPILES_WITH_BLOCKS.get();
			long plain = COMPILES_PLAIN.get();
			return List.of(
					String.format("mode=%s frames=%d mean=%.2fms median=%.2fms p95=%.2fms renderer_cells/frame=%d",
							enabled ? "baked" : "renderer", frames.length, mean, median, p95, rendererCellsLastFrame),
					String.format("compiles with LC=%d avg=%.3fms (cpu %.3fms), without=%d avg=%.3fms (cpu %.3fms); "
							+ "baked cells=%d, left out of renderer=%d", withBlocks,
							withBlocks == 0 ? 0 : COMPILE_NANOS_WITH_BLOCKS.get() / 1e6 / withBlocks,
							withBlocks == 0 ? 0 : COMPILE_CPU_WITH_BLOCKS.get() / 1e6 / withBlocks,
							plain, plain == 0 ? 0 : COMPILE_NANOS_PLAIN.get() / 1e6 / plain,
							plain == 0 ? 0 : COMPILE_CPU_PLAIN.get() / 1e6 / plain, BLOCKS_EMITTED.get(),
							BLOCKS_SKIPPED_FROM_RENDERER.get()),
					String.format("meshed LC quads=%d (%.1f MB vertex data in %d sections); atlas slots=%d using %.2f of "
							+ "%d Mpx, uploads last tick=%d, slots that did not fit=%d", quads, quads * 4 * 28 / 1e6,
							SECTIONS.size(), BakedBlockAtlas.slots(), BakedBlockAtlas.usedPixels() / 1e6,
							BakedBlockAtlas.PAGES * BakedBlockAtlas.PAGE_SIZE * BakedBlockAtlas.PAGE_SIZE / 1_000_000,
							BakedBlockAtlas.uploadsLastTick(), BakedBlockAtlas.failedAllocations()),
					String.format("plain flicker copies=%d, rewritten last tick=%d, total=%d",
							PlainFlickerTextures.flickeringSlots(), PlainFlickerTextures.writesLastTick(),
							PlainFlickerTextures.writesTotal()),
					String.format("heap used=%d MB", (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory())
							/ 1_000_000));
		}
	}
}
