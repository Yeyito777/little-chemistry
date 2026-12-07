package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicPlainBlock;
import com.yeyito.littlechemistry.content.DynamicPlainFlicker;
import com.yeyito.littlechemistry.content.DynamicPlainState;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Preview of a plain block ({@code withPlain}): every named state as placed (its textures, its own cuboids, its light,
 * collision and hardness in the label), and for flickering states the brightness frames the atlas cycles through and a
 * 10-second trace of each phase group, so the model can see whether a fluorescent tube looks like one.
 */
final class PlainPreview {
	private static final int VIEW_CELL = 320;
	private static final int ICON_CELL = 288;

	private PlainPreview() {
	}

	static void write(GeneratedContentSpec content, Path directory, List<ContentPreview.Sheet> sheets) throws IOException {
		DynamicBlockProperties block = content.block();
		DynamicBlockModel model = content.blockModel();
		DynamicPlainBlock plain = block == null ? null : block.plain();
		if (plain == null || model == null) return;
		List<PreviewImage> cells = new ArrayList<>();
		for (DynamicPlainState state : plain.states()) {
			DynamicBlockModel shown = state.elements() == null ? model
					: new DynamicBlockModel(model.textures(), model.particleTexture(), model.faces(), state.elements());
			DynamicBlockShape shape = state.elements() == null ? block.shape() : DynamicBlockShape.CUSTOM;
			String label = state.name() + " light " + state.lightFor(block)
					+ (state.emissiveFor(block) ? " glows" : "")
					+ (state.collision() != DynamicPlainState.Collision.MODEL ? " " + state.collision().serializedName() : "")
					+ (state.hardnessFor(block) < 0 ? " unbreakable" : "")
					+ (state.flicker() != null ? " " + state.flicker().pattern().serializedName() : "");
			// Above and below: a ceiling fixture's lit side faces down.
			cells.add(PreviewRenderer.sheet(ContentPreviewMeshes.block(shape, shown, null, state.name()),
					List.of(new PreviewRenderer.View(label, 45, 30), new PreviewRenderer.View("below", 45, -35)),
					VIEW_CELL, 2));
		}
		PreviewImage.grid(cells, Math.min(2, cells.size())).writePng(directory.resolve("plain-states.png"));
		sheets.add(new ContentPreview.Sheet("plain-states.png", "each named plain-block state as placed (first is the "
				+ "default) from above and below, labelled with its light level, glow, collision, hardness, and flicker"));
		for (DynamicPlainState state : plain.states()) {
			if (state.flicker() == null) continue;
			String file = "plain-flicker-" + state.name() + ".png";
			flicker(model, plain, state).writePng(directory.resolve(file));
			sheets.add(new ContentPreview.Sheet(file, "state " + state.name() + " flickering ("
					+ state.flicker().pattern().serializedName() + "): its flickering textures at brightness 100/75/50/25 % "
					+ "and the dimmest, then the brightness of each phase group over 10 seconds (white = full)"));
		}
	}

	private static PreviewImage flicker(DynamicBlockModel model, DynamicPlainBlock plain, DynamicPlainState state) {
		DynamicPlainFlicker flicker = state.flicker();
		Set<String> ids = new LinkedHashSet<>(flicker.textures());
		if (ids.isEmpty()) {
			for (String id : model.referencedTextureIds()) {
				DynamicBlockTexture on = texture(model, id, state.name());
				DynamicBlockTexture dark = flicker.darkState() == null ? null : texture(model, id, flicker.darkState());
				if (on != null && (dark == null || !dark.hash().equals(on.hash()))) ids.add(id);
			}
		}
		List<PreviewImage> rows = new ArrayList<>();
		float[] levels = {1.0F, 0.75F, 0.5F, 0.25F, 0.0F};
		for (String id : ids.stream().limit(3).toList()) {
			DynamicBlockTexture on = texture(model, id, state.name());
			if (on == null) continue;
			DynamicBlockTexture dark = flicker.darkState() == null ? null : texture(model, id, flicker.darkState());
			int[] darkPixels = dark == null || dark.texture().width() != on.texture().width()
					|| dark.texture().height() != on.texture().height() ? null : dark.texture().argb();
			List<PreviewImage> cells = new ArrayList<>();
			for (float level : levels) {
				float amount = flicker.minBrightness() + (1 - flicker.minBrightness()) * level;
				int[] pixels = DynamicPlainFlicker.blend(on.texture().argb(), darkPixels, amount);
				PreviewImage cell = new PreviewImage(ICON_CELL, ICON_CELL, PreviewImage.BACKGROUND);
				PreviewTexture texture = new PreviewTexture(id, on.texture().width(), on.texture().height(), pixels);
				int texel = Math.max(1, (ICON_CELL - 32) / Math.max(texture.width(), texture.height()));
				cell.texture(texture, (ICON_CELL - texture.width() * texel) / 2, (ICON_CELL - texture.height() * texel) / 2 + 8,
						texel, true);
				cell.label(id + " " + Math.round(amount * 100), 6, 6);
				cells.add(cell);
			}
			rows.add(PreviewImage.grid(cells, cells.size()));
		}
		int groups = flicker.groups();
		int width = ICON_CELL * levels.length;
		int laneHeight = 40;
		PreviewImage trace = new PreviewImage(width, 24 + groups * (laneHeight + 8), PreviewImage.BACKGROUND);
		trace.label("brightness over 10 s per group", 6, 4);
		for (int group = 0; group < groups; group++) {
			int top = 24 + group * (laneHeight + 8);
			trace.fill(0, top, width, laneHeight, 0xFF202020);
			for (int x = 0; x < width; x++) {
				double tick = x * 200.0 / width;
				float value = flicker.intensity(tick, group);
				int height = Math.max(1, Math.round(value * laneHeight));
				trace.fill(x, top + laneHeight - height, 1, height, 0xFFF0F0E0);
			}
		}
		rows.add(trace);
		return PreviewImage.grid(rows, 1);
	}

	private static DynamicBlockTexture texture(DynamicBlockModel model, String id, String state) {
		DynamicBlockTexture variant = model.findTexture(id + "_" + state);
		return variant != null ? variant : model.findTexture(id);
	}

}
