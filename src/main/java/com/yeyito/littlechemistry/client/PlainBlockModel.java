package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlainState;
import com.yeyito.littlechemistry.plain.PlainCarrierBlock;
import com.yeyito.littlechemistry.plain.PlainLooks;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperBlockStateModel;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.ShadeMode;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Chunk model of the plain carriers: the bound definition's look in the placed state (its named state's textures,
 * elements, emissive look, facing, and the connection parts toward its neighbours), emitted through the same baked
 * path as block-entity generated blocks ({@link BakedBlockModel#emit}), lit and ambient-occluded like vanilla quads.
 * Flickering textures draw from their phase group's atlas copy ({@link PlainFlickerTextures}).
 */
final class PlainBlockModel extends WrapperBlockStateModel {
	PlainBlockModel(BlockStateModel wrapped) {
		super(wrapped);
	}

	@Override
	public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state,
			RandomSource random, Predicate<@Nullable Direction> cullTest) {
		if (!BakedBlocks.enabled() || !BakedBlockAtlas.ready()) return;
		if (!(state.getBlock() instanceof PlainCarrierBlock carrier)) return;
		DynamicContentDefinition definition = carrier.definition();
		BakedBlocks.Plan plan = BakedBlocks.plan(definition);
		if (!plan.baked()) return;
		BlockGetter getter = level;
		boolean crack = false;
		if (level == BlockAndTintGetter.EMPTY) {
			// The crumbling pass draws the block being broken without a level: read its neighbours from the client.
			ClientLevel client = Minecraft.getInstance().level;
			if (client != null && client.getBlockState(pos) == state) getter = client;
			crack = true;
		}
		BakedBlocks.Look look = look(definition, state, getter, pos);
		if (look == null) return;
		int quads = BakedBlockModel.emit((positions, uvs, layer, emissive, axisAligned, side) -> {
			for (int corner = 0; corner < 4; corner++) {
				emitter.pos(corner, positions[corner * 3], positions[corner * 3 + 1], positions[corner * 3 + 2]);
				emitter.uv(corner, uvs[corner * 2], uvs[corner * 2 + 1]);
				emitter.color(corner, -1);
			}
			emitter.chunkLayer(layer);
			emitter.emissive(emissive);
			emitter.ambientOcclusion(emissive ? TriState.FALSE : TriState.DEFAULT);
			emitter.shadeMode(axisAligned ? ShadeMode.VANILLA : ShadeMode.ENHANCED);
			emitter.cullFace(null);
			emitter.nominalFace(side);
			emitter.emit();
		}, look, plan, getter, pos, state);
		if (crack) return;
		BakedBlocks.BakeStats.quadsEmitted(quads);
		BakedBlocks.BakeStats.BLOCKS_EMITTED.incrementAndGet();
	}

	static BakedBlocks.@Nullable Look look(DynamicContentDefinition definition, BlockState state, BlockGetter level,
			BlockPos pos) {
		DynamicBlockModel model = definition.blockModel();
		if (model == null || definition.block() == null || definition.block().plain() == null) return null;
		int index = state.getValue(PlainCarrierBlock.VARIANT);
		DynamicPlainState plain = definition.block().plain().state(index);
		if (plain == null) return null;
		List<DynamicBlockModelElement> elements = PlainLooks.elements(definition, plain, level, pos, state);
		DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(definition.block().shape(), model, elements,
				false, false, false, false);
		BakedBlocks.SlotKeys keys = null;
		if (plain.flicker() != null) {
			Set<String> flickering = PlainFlickerTextures.flickering(definition, index);
			int group = plain.flicker().group(pos.getX(), pos.getY(), pos.getZ());
			String name = definition.name();
			String stateName = plain.name();
			keys = (baseId, hash) -> {
				if (!flickering.contains(baseId)) return hash;
				String key = PlainFlickerTextures.key(hash, name, stateName, baseId, group);
				return BakedBlockAtlas.slot(key) == null ? hash : key;
			};
		}
		return new BakedBlocks.Look(definition, model, mesh, PlainLooks.orientation(definition, state), plain.name(),
				plain.emissiveFor(definition.block()), keys);
	}
}
