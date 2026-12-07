package com.yeyito.littlechemistry.plain;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicPlainBlock;
import com.yeyito.littlechemistry.content.DynamicPlainFlicker;
import com.yeyito.littlechemistry.content.DynamicPlainState;
import com.yeyito.littlechemistry.content.DynamicRenderFx;
import com.yeyito.littlechemistry.content.DynamicStorageSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import com.yeyito.littlechemistry.transport.DynamicBlockConnections;
import com.yeyito.littlechemistry.transport.DynamicTransportSpec;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;

/**
 * What a plain block may be: everything that needs no per-block data and no per-frame drawing. Each problem names the
 * fix, so {@code verify} tells the model to drop {@code withPlain} or the feature.
 */
public final class PlainValidation {
	/** Callbacks that need a block entity or run every tick per block. */
	private static final Set<DynamicBehaviorCapability> UNSUPPORTED = Set.of(DynamicBehaviorCapability.BLOCK_TICK,
			DynamicBehaviorCapability.BLOCK_DROPS, DynamicBehaviorCapability.KEEP_CONTENTS,
			DynamicBehaviorCapability.TRANSPORT_TICK, DynamicBehaviorCapability.PLANT_GROWTH,
			DynamicBehaviorCapability.WORKSTATION, DynamicBehaviorCapability.WORKSTATION_TICK,
			DynamicBehaviorCapability.WORKSTATION_SLOT, DynamicBehaviorCapability.WORKSTATION_BUTTON,
			DynamicBehaviorCapability.WORKSTATION_AUTOMATION);

	private PlainValidation() {
	}

	public static void validateDefinition(DynamicContentType type, @Nullable DynamicBlockProperties block,
			@Nullable DynamicBlockModel model, @Nullable DynamicItemProperties item, @Nullable DynamicWorkstationSpec workstation,
			@Nullable DynamicStorageSpec storage, @Nullable DynamicBlockConnections connections,
			@Nullable DynamicTransportSpec transport, @Nullable DynamicRenderFx renderFx, @Nullable String behaviorSource) {
		DynamicPlainBlock plain = block == null ? null : block.plain();
		if (plain == null) return;
		String prefix = "A plain block (withPlain) ";
		if (type != DynamicContentType.BLOCK) {
			ValidationProblems.report(prefix + "must be a block result");
			return;
		}
		if (workstation != null) ValidationProblems.report(prefix + "cannot be a workstation: drop withPlain");
		if (storage != null) ValidationProblems.report(prefix + "cannot hold storage: drop withPlain");
		if (transport != null) ValidationProblems.report(prefix + "cannot carry energy, fluids, or items: drop withPlain");
		if (item != null && item.placement() != null) ValidationProblems.report(prefix + "is placed as a block, not as an item placement");
		if (block.assembly() != null) ValidationProblems.report(prefix + "is one cell: no DynamicBlockAssembly (use states with elements instead)");
		if (block.placement() != null) {
			ValidationProblems.report(prefix + "has no attach/support placement rules (withPlacement); it faces the player "
					+ "when directional, else north");
		}
		if (block.shape() == DynamicBlockShape.FENCE) {
			ValidationProblems.report(prefix + "cannot use shape fence; use shape custom with DynamicBlockConnections "
					+ "(rules same, solid, tag:, block:)");
		}
		if (block.comparatorPower() > 0) ValidationProblems.report(prefix + "has no comparator output");
		if (!block.particles().isEmpty()) {
			ValidationProblems.report(prefix + "has no ambient particle emitters; drop them or withPlain");
		}
		if (model != null && model.rig() != null) ValidationProblems.report(prefix + "has no moving rig; drop withPlain");
		if (renderFx != null && (!renderFx.glows().isEmpty() || !renderFx.beams().isEmpty())) {
			ValidationProblems.report(prefix + "has no glow layers or beams (drawn every frame); use an emissive state "
					+ "(DynamicPlainState.emissive(true)) and a DynamicPlainFlicker for flickering light");
		}
		if (model != null) {
			checkInside(prefix, model.elements());
			for (DynamicPlainState state : plain.states()) {
				if (state.elements() != null) {
					if (block.shape() != DynamicBlockShape.CUSTOM) {
						ValidationProblems.report(prefix + "state '" + state.name() + "' replaces elements, which needs shape custom");
					}
					checkInside(prefix, state.elements());
					checkTextures(prefix + "state '" + state.name() + "'", model, state.elements());
				}
				DynamicPlainFlicker flicker = state.flicker();
				if (flicker != null) {
					for (String id : flicker.textures()) {
						if (model.findTexture(id) == null) {
							ValidationProblems.report(prefix + "state '" + state.name() + "' flickers texture '" + id
									+ "', which the model lacks");
						}
					}
				}
			}
		}
		if (connections != null) {
			for (String rule : connections.connectTo()) {
				if (!rule.equals("same") && !rule.equals("solid") && !rule.startsWith("tag:") && !rule.startsWith("block:")) {
					ValidationProblems.report(prefix + "joins neighbours by rules same, solid, tag:<id>, or block:<id> only, "
							+ "not '" + rule + "'");
				}
			}
		}
		if (behaviorSource != null && !behaviorSource.isBlank()) {
			for (DynamicBehaviorCapability capability : DynamicBehaviorSource.capabilities(behaviorSource)) {
				if (UNSUPPORTED.contains(capability)) {
					ValidationProblems.report(prefix + "keeps no per-block data and is not ticked: it cannot implement "
							+ capability.name() + "; use scheduled or random ticks, and switch its states with "
							+ "PlainBlocks.set(level, pos, \"name\")");
				}
			}
			if (behaviorSource.contains("persistentState(") || behaviorSource.contains("DynamicBlockState")
					|| behaviorSource.contains("setGeneratedState") || behaviorSource.contains("DynamicCarrierBlock.LIGHT_LEVEL")) {
				ValidationProblems.report(prefix + "keeps no per-block data: no persistentState()/DynamicBlockState/"
						+ "LIGHT_LEVEL; give it named states and switch them with PlainBlocks.set(level, pos, \"name\") "
						+ "(read with PlainBlocks.get(level, pos))");
			}
		}
	}

	private static void checkInside(String prefix, List<DynamicBlockModelElement> elements) {
		for (DynamicBlockModelElement element : elements) {
			if (element.fromX() < 0 || element.fromY() < 0 || element.fromZ() < 0
					|| element.toX() > 16 || element.toY() > 16 || element.toZ() > 16) {
				ValidationProblems.report(prefix + "stays inside its own cell: element coordinates 0..16 only");
				return;
			}
		}
	}

	private static void checkTextures(String what, DynamicBlockModel model, List<DynamicBlockModelElement> elements) {
		for (DynamicBlockModelElement element : elements) {
			for (var face : element.faces().values()) {
				DynamicBlockTexture texture = model.findTexture(face.texture());
				if (texture == null) {
					ValidationProblems.report(what + " uses texture '" + face.texture() + "', which the model lacks "
							+ "(add it to the model's textures)");
					return;
				}
			}
		}
	}
}
