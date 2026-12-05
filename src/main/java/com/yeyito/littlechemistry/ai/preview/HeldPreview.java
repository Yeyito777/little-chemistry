package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicHeldDisplay;
import com.yeyito.littlechemistry.content.DynamicHeldModel;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicRigMesh;
import com.yeyito.littlechemistry.content.DynamicRigPose;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.world.item.ItemDisplayContext;

import java.util.ArrayList;
import java.util.List;

/**
 * A held item model where the game draws it, through the same transform chain: Minecraft's first-person arm offset,
 * the humanoid hand ({@code ItemInHandLayer}), the item-entity and item-frame placements, and the GUI, each followed by
 * the context's display transform from {@link DynamicHeldDisplay} and the icon-to-item-space turn the client renderer
 * applies. Positions are pixels (16 = one block).
 */
final class HeldPreview {
	static final String SKIN = "held_skin";
	private static final String GROUND = "ground";
	private static final String FRAME = "frame";
	/** Values every item source takes in the "in use" preview. */
	static final String USING_POSE = "time 0.6 s, using 1, use_time 0.75 s, pull 0.75, attack 0.5, speed 4, on_ground 1, "
			+ "day_time 0.25, in_hand 1 (first_person 1 in first person), every state.* 1";

	private HeldPreview() {
	}

	/** First person (wide, as on a 16:9 screen) and the inventory slot, then third person, ground, and item frame. */
	static PreviewImage sheet(DynamicHeldModel model, DynamicHeldType type, DynamicTextureSpec icon, boolean using,
			int cell) {
		PreviewImage first = PreviewRenderer.renderPerspective(firstPerson(model, type, using), cell * 16 / 9, cell,
				70, PreviewImage.BACKGROUND);
		first.label("first person (right hand)", 6, 6);
		PreviewMesh third = thirdPerson(model, type, using);
		List<PreviewImage> top = new ArrayList<>(List.of(first));
		List<PreviewImage> bottom = new ArrayList<>();
		bottom.add(PreviewRenderer.sheet(third, List.of(new PreviewRenderer.View("third person (F5), front", 330, 12)),
				cell, 1));
		bottom.add(PreviewRenderer.sheet(third, List.of(new PreviewRenderer.View("third person, right side", 90, 8)),
				cell, 1));
		if (!using) {
			top.add(gui(model, type, icon, cell));
			bottom.add(PreviewRenderer.sheet(ground(model, type),
					List.of(new PreviewRenderer.View("on the ground", 35, 30)), cell, 1));
			bottom.add(PreviewRenderer.sheet(frame(model, type), List.of(new PreviewRenderer.View("item frame", 0, 0)),
					cell, 1));
		}
		return stack(row(top), row(bottom));
	}

	private static PreviewImage row(List<PreviewImage> cells) {
		int gap = 4;
		int width = cells.stream().mapToInt(PreviewImage::width).sum() + gap * (cells.size() - 1);
		int height = cells.stream().mapToInt(PreviewImage::height).max().orElse(1);
		PreviewImage row = new PreviewImage(width, height, 0xFF303030);
		int x = 0;
		for (PreviewImage cell : cells) {
			row.blit(cell, x, 0);
			x += cell.width() + gap;
		}
		return row;
	}

	private static PreviewImage stack(PreviewImage top, PreviewImage bottom) {
		PreviewImage sheet = new PreviewImage(Math.max(top.width(), bottom.width()), top.height() + 4 + bottom.height(),
				0xFF303030);
		sheet.blit(top, 0, 0);
		sheet.blit(bottom, 0, top.height() + 4);
		return sheet;
	}

	/** Camera space as {@code FirstPersonHandsAndItemsRenderer}: the right arm's item offset, then FIRST_PERSON_RIGHT_HAND. */
	static PreviewMesh firstPerson(DynamicHeldModel model, DynamicHeldType type, boolean using) {
		PreviewMeshBuilder builder = builder(model);
		builder.translate(0.56F * 16, -0.52F * 16, -0.72F * 16);
		item(builder, model, type, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, using);
		return builder.build();
	}

	/** A player-sized mannequin holding the item in its right hand in the vanilla ITEM arm pose, facing -Z. */
	static PreviewMesh thirdPerson(DynamicHeldModel model, DynamicHeldType type, boolean using) {
		PreviewMeshBuilder builder = builder(model).entityModelSpace();
		builder.texture(ContentPreviewMeshes.mannequinTexture());
		String m = ContentPreviewMeshes.MANNEQUIN;
		box(builder, m, 0, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, false);
		box(builder, m, 16, 16, 0, 0, 0, -4, 0, -2, 8, 12, 4, false);
		box(builder, m, 40, 16, 5, 2, 0, -1, -2, -2, 4, 12, 4, true);
		box(builder, m, 0, 16, -1.9F, 12, 0, -2, 0, -2, 4, 12, 4, false);
		box(builder, m, 0, 16, 1.9F, 12, 0, -2, 0, -2, 4, 12, 4, true);
		// HumanoidModel ITEM pose: the right arm raised by pi/10; ItemInHandLayer then turns into the hand.
		builder.push().translate(-5, 2, 0).rotateZYX(0, 0, (float) (-Math.PI / 10));
		builder.boxUv(m, 40, 16, -3, -2, -2, 4, 12, 4, 0, 0, 0, false);
		builder.rotateZYX(0, 0, (float) Math.toRadians(-90)).rotateZYX(0, (float) Math.PI, 0).translate(1, 2, -10);
		item(builder, model, type, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, using);
		builder.pop();
		return builder.build();
	}

	/** {@code ItemEntityRenderer}: resting one pixel above the floor (bob at its lowest), not spinning. */
	static PreviewMesh ground(DynamicHeldModel model, DynamicHeldType type) {
		PreviewMeshBuilder probe = builder(model);
		item(probe, model, type, ItemDisplayContext.GROUND, false);
		float minY = Float.MAX_VALUE;
		for (PreviewQuad quad : probe.build().quads()) {
			for (int corner = 0; corner < 4; corner++) minY = Math.min(minY, quad.xyz()[corner * 3 + 1]);
		}
		PreviewMeshBuilder builder = builder(model);
		builder.texture(new PreviewTexture(GROUND, 2, 2, new int[] {0xFF5E8F3A, 0xFF57853A, 0xFF57853A, 0xFF5E8F3A}));
		builder.quad(new float[] {-8, 0, -8, 8, 0, -8, 8, 0, 8, -8, 0, 8}, new float[] {0, 0, 2, 0, 2, 2, 0, 2},
				GROUND, true);
		builder.translate(0, 1 - minY, 0);
		item(builder, model, type, ItemDisplayContext.GROUND, false);
		return builder.build();
	}

	/** {@code ItemFrameRenderer}: half scale in front of the frame's backing, seen from the room. */
	static PreviewMesh frame(DynamicHeldModel model, DynamicHeldType type) {
		PreviewMeshBuilder builder = builder(model);
		builder.texture(new PreviewTexture(FRAME, 2, 2, new int[] {0xFF8A6A40, 0xFF7C5E38, 0xFF7C5E38, 0xFF8A6A40}));
		// The frame lies against a wall behind it (+Z) and the room is toward -Z, where the camera looks from.
		builder.quad(new float[] {-6, -6, 1, 6, -6, 1, 6, 6, 1, -6, 6, 1}, new float[] {0, 0, 2, 0, 2, 2, 0, 2}, FRAME, true);
		// The frame's own turn and FIXED's 180-degree yaw cancel: the room sees the icon's front, as in the slot.
		builder.scale(0.5F, 0.5F, 0.5F);
		item(builder, model, type, ItemDisplayContext.FIXED, false);
		return builder.build();
	}

	/** The inventory slot: the flat icon, or the GUI-transformed model for models that opt in. */
	static PreviewImage gui(DynamicHeldModel model, DynamicHeldType type, DynamicTextureSpec icon, int cell) {
		if (!model.guiModel()) {
			PreviewImage image = new PreviewImage(cell, cell, 0xFF8B8B8B);
			int texel = Math.max(1, (cell - 64) / 16);
			ArtPreview.fit(image, ContentPreviewMeshes.texture("icon", icon), (cell - 16 * texel) / 2,
					(cell - 16 * texel) / 2 + 8, 16 * texel);
			image.label("inventory (flat icon)", 6, 6);
			return image;
		}
		PreviewMeshBuilder builder = builder(model);
		// GUI items are seen from item space +Z; the preview camera at yaw 0 sits on -Z.
		builder.rotateZYX(0, (float) Math.PI, 0);
		item(builder, model, type, ItemDisplayContext.GUI, false);
		PreviewMesh mesh = builder.build();
		PreviewRenderer.View view = new PreviewRenderer.View("inventory (3D)", 0, 0);
		// The slot is the 16x16 icon box: keep the game's framing instead of fitting the model.
		float scale = (cell - 64) / 16F;
		PreviewImage image = PreviewRenderer.render(mesh, view, cell, cell, scale, 0, 0, 0xFF8B8B8B);
		image.label("inventory (3D)", 6, 6);
		return image;
	}

	private static PreviewMeshBuilder builder(DynamicHeldModel model) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		builder.texture(ContentPreviewMeshes.texture(SKIN, model.skin().texture()));
		return builder;
	}

	/** {@code ItemTransform.apply} for the context, the client's icon-to-item turn, then the posed rig. */
	static void item(PreviewMeshBuilder builder, DynamicHeldModel model, DynamicHeldType type, ItemDisplayContext context,
			boolean using) {
		builder.push();
		DynamicHeldModel.Display display = DynamicHeldDisplay.resolve(type, model, context);
		if (display != null) {
			builder.translate(display.translationX(), display.translationY(), display.translationZ());
			builder.rotateZYX(0, 0, (float) Math.toRadians(display.rotationX()))
					.rotateZYX(0, (float) Math.toRadians(display.rotationY()), 0)
					.rotateZYX((float) Math.toRadians(display.rotationZ()), 0, 0)
					.scale(display.scaleX(), display.scaleY(), display.scaleZ());
		}
		builder.translate(-8, -8, -8);
		builder.translate(0, 16, 16).rotateZYX(0, 0, (float) Math.PI);
		int width = model.skin().texture().width();
		int height = model.skin().texture().height();
		DynamicRigPose compiled = DynamicRigPose.compile(model.rig(), DynamicRigSource.ITEM);
		float[] pose = compiled.newPose();
		compiled.evaluate(using ? usingSources(compiled, context) : null, pose);
		PreviewTexture skin = builder.registered(SKIN);
		DynamicPlateExtrusion.Texels texels = new DynamicPlateExtrusion.Texels(skin.width(), skin.height(), skin.argb());
		for (DynamicRigMesh.Quad quad : DynamicRigMesh.bake(compiled, pose, width, height, anchor -> null, texels)) {
			float[] uv = quad.uvs().clone();
			for (int index = 0; index < 8; index += 2) {
				uv[index] *= width;
				uv[index + 1] *= height;
			}
			boolean glowing = model.glowingBones().contains(quad.bone());
			builder.quad(quad.positions(), uv, SKIN, !glowing);
		}
		builder.pop();
	}

	static double[] usingSources(DynamicRigPose compiled, ItemDisplayContext context) {
		double[] sources = compiled.newSources();
		sources[DynamicRigSource.TIME.slot()] = 0.6;
		sources[DynamicRigSource.USING.slot()] = 1;
		sources[DynamicRigSource.USE_TIME.slot()] = 0.75;
		sources[DynamicRigSource.PULL.slot()] = 0.75;
		sources[DynamicRigSource.ATTACK.slot()] = 0.5;
		sources[DynamicRigSource.SPEED.slot()] = 4;
		sources[DynamicRigSource.ON_GROUND.slot()] = 1;
		sources[DynamicRigSource.DAY_TIME.slot()] = 0.25;
		sources[DynamicRigSource.IN_HAND.slot()] = 1;
		sources[DynamicRigSource.FIRST_PERSON.slot()] = context.firstPerson() ? 1 : 0;
		for (int index = DynamicRigSource.COUNT; index < sources.length; index++) sources[index] = 1;
		return sources;
	}

	private static void box(PreviewMeshBuilder builder, String texture, float u, float v, float pivotX, float pivotY,
			float pivotZ, float x, float y, float z, float width, float height, float depth, boolean mirror) {
		builder.push().translate(pivotX, pivotY, pivotZ)
				.boxUv(texture, u, v, x, y, z, width, height, depth, 0, 0, 0, mirror).pop();
	}
}
