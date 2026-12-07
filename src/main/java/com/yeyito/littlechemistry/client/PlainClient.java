package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.plain.PlainBlocks;
import com.yeyito.littlechemistry.plain.PlainCarrierBlock;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.SingleVariant;
import net.minecraft.client.renderer.block.dispatch.Variant;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Client side of plain blocks: every carrier state gets the empty generated-block model (no blockstate files for the
 * {@code PlainBlocks.SLOTS} carriers) wrapped as a {@link PlainBlockModel}, and loaded sections holding carriers whose
 * binding or art changed are re-meshed after each catalog change.
 */
public final class PlainClient {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("little_chemistry/plain");
	private static DynamicContentDefinition[] seen = new DynamicContentDefinition[0];

	private PlainClient() {
	}

	public static void initialize() {
		ModelLoadingPlugin.register(context -> {
			BlockStateModel.UnbakedRoot root = new SingleVariant.Unbaked(new Variant(
					Identifier.fromNamespaceAndPath(PlainBlocks.NAMESPACE, "block/dynamic_block"))).asRoot();
			for (PlainCarrierBlock carrier : PlainBlocks.carriers()) {
				context.registerBlockStateResolver(carrier, resolver -> {
					for (BlockState state : carrier.getStateDefinition().getPossibleStates()) resolver.setModel(state, root);
				});
			}
			Map<BlockStateModel, PlainBlockModel> wrapped = new IdentityHashMap<>();
			context.modifyBlockModelAfterBake().register((model, bake) -> {
				if (!(bake.state().getBlock() instanceof PlainCarrierBlock)) return model;
				synchronized (wrapped) {
					return wrapped.computeIfAbsent(model, PlainBlockModel::new);
				}
			});
		});
		ClientDisconnect.register((Minecraft client) -> seen = new DynamicContentDefinition[0]);
	}

	/**
	 * After the baked atlas followed a catalog change: re-mesh sections holding carriers bound to another definition
	 * than before, or to one of {@code changedNames} (its art or slots moved).
	 */
	static void catalogChanged(Minecraft client, Set<String> changedNames) {
		BitSet dirty = new BitSet(PlainBlocks.SLOTS);
		DynamicContentDefinition[] now = new DynamicContentDefinition[PlainBlocks.SLOTS];
		for (int slot = 0; slot < PlainBlocks.SLOTS; slot++) {
			now[slot] = PlainBlocks.bound(slot);
			DynamicContentDefinition before = slot < seen.length ? seen[slot] : null;
			if (before != now[slot] || now[slot] != null && changedNames.contains(now[slot].name())) dirty.set(slot);
		}
		seen = now;
		if (dirty.isEmpty()) return;
		ClientLevel level = client.level;
		if (level == null || client.player == null) return;
		int centerX = SectionPos.blockToSectionCoord(client.player.getBlockX());
		int centerZ = SectionPos.blockToSectionCoord(client.player.getBlockZ());
		int radius = client.options.getEffectiveRenderDistance() + 1;
		int sections = 0;
		for (int chunkX = centerX - radius; chunkX <= centerX + radius; chunkX++) {
			for (int chunkZ = centerZ - radius; chunkZ <= centerZ + radius; chunkZ++) {
				LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, false);
				if (chunk == null) continue;
				LevelChunkSection[] all = chunk.getSections();
				for (int index = 0; index < all.length; index++) {
					LevelChunkSection section = all[index];
					if (section == null || section.hasOnlyAir() || !section.maybeHas(state ->
							state.getBlock() instanceof PlainCarrierBlock carrier && dirty.get(carrier.slot()))) continue;
					level.setSectionDirtyWithNeighbors(chunkX, chunk.getSectionYFromSectionIndex(index), chunkZ);
					sections++;
				}
			}
		}
		if (sections > 0) LOGGER.debug("Plain blocks: re-meshed {} sections for {} carriers", sections, dirty.cardinality());
	}
}
