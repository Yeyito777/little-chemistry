package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicPlayerForm;
import com.yeyito.littlechemistry.content.DynamicPlayerPose;
import com.yeyito.littlechemistry.content.DynamicPlayerShape;
import com.yeyito.littlechemistry.content.DynamicRig;
import com.yeyito.littlechemistry.content.DynamicRigMesh;
import com.yeyito.littlechemistry.content.DynamicRigPose;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.joml.Matrix4f;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * A player form as the game draws it: the posed player (mannequin) with its body add-ons following the posed parts,
 * from four sides at rest and mid-motion; the first-person hands; and the transformation shape at its hitbox size.
 * Poses are layered on a transcription of vanilla's player animation exactly as {@code PlayerFormRendering} does.
 */
final class PlayerFormPreview {
	static final String ADDONS = "addons";
	private static final String HITBOX = "hitbox";
	private static final String[] PART_NAMES = {"head", "body", "right_arm", "left_arm", "right_leg", "left_leg"};
	/** Rest pivots of the six parts in entity-model pixels. */
	private static final float[][] PIVOTS = {{0, 0, 0}, {0, 0, 0}, {-5, 2, 0}, {5, 2, 0}, {-1.9F, 12, 0}, {1.9F, 12, 0}};
	static final String REST_POSE = "standing still on the ground: idle 1, on_ground 1, form_time 10 s, everything else 0";
	static final String MOVING_POSE = "mid-stride (walk 1, walk_amount 1, speed 4, vanilla arm and leg swing), "
			+ "time 0.6 s, attack 0.5, head_yaw 20, head_pitch 10, using 1, use_time 0.75 s, gliding 1, flying 1, "
			+ "sprinting 1, form_time 1 s, every state.* 1";

	private PlayerFormPreview() {
	}

	static List<ContentPreview.Sheet> write(DynamicPlayerForm form, Path directory, int cell) throws IOException {
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		if (form.pose() != null || form.addOns() != null || form.scale() != 1) {
			PreviewRenderer.sheet(body(form, false), PreviewRenderer.ENTITY_VIEWS, cell, 2)
					.writePng(directory.resolve("player.png"));
			sheets.add(new ContentPreview.Sheet("player.png", "the player with this form on (plain mannequin, scale "
					+ form.scale() + "): front, right side, back, three-quarter; " + REST_POSE));
			PreviewRenderer.sheet(body(form, true), PreviewRenderer.ENTITY_VIEWS, cell, 2)
					.writePng(directory.resolve("player-moving.png"));
			sheets.add(new ContentPreview.Sheet("player-moving.png", "the same views " + MOVING_POSE));
		}
		DynamicPlayerPose pose = form.pose();
		if (pose != null && (pose.hasFirstPerson() || pose.firstPersonArms() != DynamicPlayerPose.FirstPersonArms.VANILLA)
				|| form.shape() != null) {
			PreviewImage rest = PreviewRenderer.renderPerspective(firstPerson(form, false), cell * 16 / 9, cell, 70,
					PreviewImage.BACKGROUND);
			rest.label("first person, at rest", 6, 6);
			PreviewImage moving = PreviewRenderer.renderPerspective(firstPerson(form, true), cell * 16 / 9, cell, 70,
					PreviewImage.BACKGROUND);
			moving.label("first person, moving", 6, 6);
			PreviewImage sheet = new PreviewImage(rest.width() * 2 + 4, rest.height(), 0xFF303030);
			sheet.blit(rest, 0, 0);
			sheet.blit(moving, rest.width() + 4, 0);
			sheet.writePng(directory.resolve("player-first-person.png"));
			sheets.add(new ContentPreview.Sheet("player-first-person.png", "bare first-person arms as the screen shows "
					+ "them with the hand channels applied (sticks mark where each hand holds its item), at rest and "
					+ "moving"));
		}
		if (form.shape() != null) {
			Shape shape = shape(form.shape());
			PreviewRenderer.sheet(shape.mesh, PreviewRenderer.ENTITY_VIEWS, cell, 2)
					.writePng(directory.resolve("player-shape.png"));
			sheets.add(new ContentPreview.Sheet("player-shape.png", shape.description));
		}
		return sheets;
	}

	/** The mannequin with each part posed as vanilla, then the form's pose, then add-ons following the parts. */
	static PreviewMesh body(DynamicPlayerForm form, boolean moving) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		float scale = form.scale();
		builder.scale(scale, scale, scale).entityModelSpace();
		builder.texture(ContentPreviewMeshes.mannequinTexture());
		float[][] parts = parts(form, moving, false);
		String m = ContentPreviewMeshes.MANNEQUIN;
		part(builder, parts[0], m, 0, 0, -4, -8, -4, 8, 8, 8, false);
		part(builder, parts[1], m, 16, 16, -4, 0, -2, 8, 12, 4, false);
		part(builder, parts[2], m, 40, 16, -3, -2, -2, 4, 12, 4, false);
		part(builder, parts[3], m, 40, 16, -1, -2, -2, 4, 12, 4, true);
		part(builder, parts[4], m, 0, 16, -2, 0, -2, 4, 12, 4, false);
		part(builder, parts[5], m, 0, 16, -2, 0, -2, 4, 12, 4, true);
		if (form.addOns() != null) {
			DynamicTextureSpec skin = form.addOnSkin().texture();
			builder.texture(ContentPreviewMeshes.texture(ADDONS, skin));
			addOns(builder, form, skin, sources(form.addOns().states().size(), moving, false), name -> {
				for (int index = 0; index < PART_NAMES.length; index++) {
					if (PART_NAMES[index].equals(name)) return matrix(parts[index]);
				}
				return null;
			});
		}
		return builder.build();
	}

	/** Rotation (radians) xyz, pivot xyz, scale xyz per part: vanilla's animation with the form's pose layered on. */
	static float[][] parts(DynamicPlayerForm form, boolean moving, boolean firstPerson) {
		float[][] parts = new float[6][9];
		for (int index = 0; index < 6; index++) {
			System.arraycopy(PIVOTS[index], 0, parts[index], 3, 3);
			parts[index][6] = parts[index][7] = parts[index][8] = 1;
		}
		if (moving) {
			// HumanoidModel.setupAnim at walk position 1, speed 1; head turned by head_yaw/head_pitch.
			float phase = 0.6662F;
			parts[2][0] = (float) Math.cos(phase + Math.PI);
			parts[3][0] = (float) Math.cos(phase);
			parts[4][0] = (float) Math.cos(phase) * 1.4F;
			parts[5][0] = (float) Math.cos(phase + Math.PI) * 1.4F;
			parts[0][0] = (float) Math.toRadians(10);
			parts[0][1] = (float) Math.toRadians(20);
		}
		DynamicPlayerPose pose = form.pose();
		if (pose == null) return parts;
		DynamicPlayerPose.Compiled compiled = pose.compile();
		float[] out = compiled.newOutput();
		compiled.evaluate(sources(pose.states().size(), moving, firstPerson), out);
		DynamicPlayerPose.Part[] names = DynamicPlayerPose.Part.values();
		for (int index = 0; index < 6; index++) compiled.layer(names[index], out, parts[index]);
		return parts;
	}

	/** Every source the preview poses use; see {@link #REST_POSE} and {@link #MOVING_POSE}. */
	static double[] sources(int states, boolean moving, boolean firstPerson) {
		double[] sources = new double[DynamicRigSource.COUNT + states];
		sources[DynamicRigSource.ON_GROUND.slot()] = 1;
		sources[DynamicRigSource.FIRST_PERSON.slot()] = firstPerson ? 1 : 0;
		if (!moving) {
			sources[DynamicRigSource.IDLE.slot()] = 1;
			sources[DynamicRigSource.FORM_TIME.slot()] = 10;
			return sources;
		}
		sources[DynamicRigSource.TIME.slot()] = 0.6;
		sources[DynamicRigSource.WALK.slot()] = 1;
		sources[DynamicRigSource.WALK_AMOUNT.slot()] = 1;
		sources[DynamicRigSource.SPEED.slot()] = 4;
		sources[DynamicRigSource.ATTACK.slot()] = 0.5;
		sources[DynamicRigSource.HEAD_YAW.slot()] = 20;
		sources[DynamicRigSource.HEAD_PITCH.slot()] = 10;
		sources[DynamicRigSource.USING.slot()] = 1;
		sources[DynamicRigSource.USE_TIME.slot()] = 0.75;
		sources[DynamicRigSource.GLIDING.slot()] = 1;
		sources[DynamicRigSource.FLYING.slot()] = 1;
		sources[DynamicRigSource.SPRINTING.slot()] = 1;
		sources[DynamicRigSource.FORM_TIME.slot()] = 1;
		for (int index = DynamicRigSource.COUNT; index < sources.length; index++) sources[index] = 1;
		return sources;
	}

	private static Matrix4f matrix(float[] part) {
		return new Matrix4f().translation(part[3], part[4], part[5]).rotateZYX(part[2], part[1], part[0])
				.scale(part[6], part[7], part[8]);
	}

	private static void part(PreviewMeshBuilder builder, float[] part, String texture, float u, float v, float x,
			float y, float z, float width, float height, float depth, boolean mirror) {
		builder.push().translate(part[3], part[4], part[5]).rotateZYX(part[2], part[1], part[0])
				.scale(part[6], part[7], part[8])
				.boxUv(texture, u, v, x, y, z, width, height, depth, 0, 0, 0, mirror).pop();
	}

	private static void addOns(PreviewMeshBuilder builder, DynamicPlayerForm form, DynamicTextureSpec skin,
			double[] stateSources, java.util.function.Function<String, Matrix4f> anchors) {
		DynamicRig rig = form.addOns();
		DynamicRigPose compiled = DynamicRigPose.compile(rig, DynamicRigSource.PLAYER);
		float[] pose = compiled.newPose();
		double[] sources = compiled.newSources();
		System.arraycopy(stateSources, 0, sources, 0, Math.min(sources.length, stateSources.length));
		compiled.evaluate(sources, pose);
		DynamicPlateExtrusion.Texels texels = new DynamicPlateExtrusion.Texels(skin.width(), skin.height(), skin.argb());
		for (DynamicRigMesh.Quad quad : DynamicRigMesh.bake(compiled, pose, skin.width(), skin.height(), anchors, texels)) {
			float[] uv = quad.uvs().clone();
			for (int index = 0; index < 8; index += 2) {
				uv[index] *= skin.width();
				uv[index + 1] *= skin.height();
			}
			builder.quad(quad.positions(), uv, ADDONS, !form.glowingBones().contains(quad.bone()));
		}
	}

	/**
	 * Camera space as {@code FirstPersonHandsAndItemsRenderer}: each hand's channel transform through the hand, then
	 * vanilla's bare-arm placement ({@code renderPlayerArm} at rest) or a stick where the held item sits.
	 */
	static PreviewMesh firstPerson(DynamicPlayerForm form, boolean moving) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		builder.texture(ContentPreviewMeshes.mannequinTexture());
		builder.texture(new PreviewTexture(HITBOX, 1, 1, new int[] {0xFF8A5A2B}));
		DynamicPlayerPose pose = form.pose();
		DynamicPlayerPose.FirstPersonArms arms = pose == null ? DynamicPlayerPose.FirstPersonArms.VANILLA
				: pose.firstPersonArms();
		if (form.shape() != null && arms == DynamicPlayerPose.FirstPersonArms.VANILLA) {
			arms = DynamicPlayerPose.FirstPersonArms.HIDDEN;
		}
		float[] out = null;
		DynamicPlayerPose.Compiled compiled = null;
		if (pose != null) {
			compiled = pose.compile();
			out = compiled.newOutput();
			compiled.evaluate(sources(pose.states().size(), moving, true), out);
		}
		for (int side = 0; side < 2; side++) {
			boolean right = side == 0;
			float invert = right ? 1 : -1;
			builder.push();
			if (compiled != null) {
				DynamicPlayerPose.Part part = right ? DynamicPlayerPose.Part.RIGHT_HAND : DynamicPlayerPose.Part.LEFT_HAND;
				if (compiled.touches(part)) {
					float weight = out[compiled.weightIndex()];
					int base = part.ordinal() * DynamicPlayerPose.Compiled.STRIDE;
					float px = invert * 0.56F * 16, py = -0.52F * 16, pz = -0.72F * 16;
					builder.translate(px + out[base + 3] * weight, py + out[base + 4] * weight, pz + out[base + 5] * weight)
							.rotateZYX(out[base + 2] * weight, out[base + 1] * weight, out[base] * weight)
							.scale(1 + (out[base + 6] - 1) * weight, 1 + (out[base + 7] - 1) * weight,
									1 + (out[base + 8] - 1) * weight)
							.translate(-px, -py, -pz);
				}
			}
			boolean drawArm = arms == DynamicPlayerPose.FirstPersonArms.BOTH
					|| arms == DynamicPlayerPose.FirstPersonArms.VANILLA && right;
			if (drawArm) {
				// renderPlayerArm with no swing: block-unit offsets scaled to pixels.
				builder.push().translate(invert * 0.64F * 16, -0.6F * 16, -0.72F * 16)
						.rotateZYX(0, (float) Math.toRadians(invert * 45), 0)
						.translate(invert * -16, 3.6F * 16, 3.5F * 16)
						.rotateZYX((float) Math.toRadians(invert * 120), 0, 0)
						.rotateZYX(0, 0, (float) Math.toRadians(200))
						.rotateZYX(0, (float) Math.toRadians(invert * -135), 0)
						.translate(invert * 5.6F * 16, 0, 0)
						.translate(invert * -5, 2, 0).rotateZYX(invert * 0.1F, 0, 0)
						.boxUv(ContentPreviewMeshes.MANNEQUIN, 40, 16, right ? -3 : -1, -2, -2, 4, 12, 4, 0, 0, 0, !right)
						.pop();
			} else {
				// The held item's grip point, as a stick pointing up and away.
				builder.push().translate(invert * 0.56F * 16, -0.52F * 16, -0.72F * 16)
						.rotateZYX(0, 0, (float) Math.toRadians(-30))
						.boxUv(HITBOX, 0, 0, -0.5F, 0, -0.5F, 1, 10, 1, 0, 0, 0, false).pop();
			}
			builder.pop();
		}
		return builder.build();
	}

	private record Shape(PreviewMesh mesh, String description) {
	}

	private static Shape shape(DynamicPlayerShape shape) {
		if (shape.model() != null) {
			return new Shape(ContentPreviewMeshes.entity(shape.model(), shape.width(), shape.height()),
					"the inline transformation model at its authored size (hitbox " + shape.width() + " x "
							+ shape.height() + " blocks): front, right side, back, three-quarter");
		}
		if (shape.generatedEntity()) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(shape.generatedEntityName());
			if (definition != null && definition.entity() != null && definition.entityModel() != null) {
				return new Shape(ContentPreviewMeshes.entity(definition.entityModel(), definition.entity().width(),
						definition.entity().height()), "the invented entity " + shape.generatedEntityName()
						+ " the player turns into, as it draws itself: front, right side, back, three-quarter");
			}
		}
		float[] size = hitbox(shape);
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		builder.texture(new PreviewTexture(HITBOX, 2, 2, new int[] {0xFF6FA35A, 0xFF5E8F4B, 0xFF5E8F4B, 0xFF6FA35A}));
		float w = size[0] * 16, h = size[1] * 16;
		builder.boxUv(HITBOX, 0, 0, -w / 2, 0, -w / 2, w, h, w, 0, 0, 0, false);
		return new Shape(builder.build(), "the transformed player's hitbox, " + size[0] + " x " + size[1]
				+ " blocks (eye at " + size[2] + "); in game Minecraft's own " + shape.entity()
				+ " model and animations draw there");
	}

	/** Width, height, eye height in blocks; the client and server derive the same in {@code PlayerFormRuntime}. */
	private static float[] hitbox(DynamicPlayerShape shape) {
		float width = shape.width(), height = shape.height(), eye = shape.eyeHeight();
		if (width <= 0 || height <= 0) {
			var id = net.minecraft.resources.Identifier.tryParse(shape.entity());
			var type = id == null ? null : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(id)
					.orElse(null);
			if (type != null) {
				if (width <= 0) width = type.getDimensions().width();
				if (height <= 0) height = type.getDimensions().height();
				if (eye <= 0) eye = type.getDimensions().eyeHeight();
			}
		}
		if (width <= 0) width = 0.6F;
		if (height <= 0) height = 1.8F;
		if (eye <= 0) eye = height * 0.85F;
		return new float[] {width, height, eye};
	}
}
