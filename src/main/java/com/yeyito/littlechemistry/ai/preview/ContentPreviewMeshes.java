package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicArmorDisplayTextureSpec;
import com.yeyito.littlechemistry.content.DynamicArmorGeometry;
import com.yeyito.littlechemistry.content.DynamicArmorGeometryPart;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyCell;
import com.yeyito.littlechemistry.content.DynamicBlockAssemblyVariant;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicBlockUv;
import com.yeyito.littlechemistry.content.DynamicElementPlates;
import com.yeyito.littlechemistry.content.DynamicEntityModel;
import com.yeyito.littlechemistry.content.DynamicEntityVisualProfile;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicRig;
import com.yeyito.littlechemistry.content.DynamicRigMesh;
import com.yeyito.littlechemistry.content.DynamicBlockRig;
import com.yeyito.littlechemistry.content.DynamicRigPose;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Adapters from the current content formats into {@link PreviewMesh}. Each mirrors its client renderer
 * ({@code DynamicBlockModelRenderer}, {@code DynamicEntityRenderer}, {@code DynamicArmorModels}, vanilla
 * {@code HumanoidModel} armor) without touching client classes, so it works on a dedicated server.
 */
public final class ContentPreviewMeshes {
	private static final float PI = (float) Math.PI;
	static final String MANNEQUIN = "mannequin";

	private ContentPreviewMeshes() {
	}

	public static PreviewTexture texture(String id, DynamicTextureSpec texture) {
		return new PreviewTexture(id, texture.width(), texture.height(), texture.argb());
	}

	/**
	 * A placed block model in its own 0..16 space. {@code variant} (e.g. {@code active}, {@code open}) swaps each face
	 * texture {@code t} for {@code t_variant} where the model defines one, like the block entity renderer.
	 */
	public static PreviewMesh block(DynamicBlockShape shape, DynamicBlockModel model, DynamicBlockAssemblyVariant assembly,
			String variant) {
		return block(shape, model, assembly, variant, null);
	}

	/** {@code rigSources} poses the model's rig ({@link #blockMovingSources}); null draws its rest pose. */
	public static PreviewMesh block(DynamicBlockShape shape, DynamicBlockModel model, DynamicBlockAssemblyVariant assembly,
			String variant, double[] rigSources) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		for (DynamicBlockTexture texture : model.textures()) builder.texture(texture(texture.id(), texture.texture()));
		UnaryOperator<String> select = id -> variant != null && model.findTexture(id + "_" + variant) != null
				? id + "_" + variant : id;
		staticBlock(builder, shape, model, assembly, select);
		if (model.rig() != null) blockRig(builder, model.rig(), select.apply(model.rig().skin().id()), rigSources);
		return builder.build();
	}

	/**
	 * The block item: static model (every assembly cell) and rig at rest, scaled into one block when larger, like
	 * {@code DynamicBlockRigItemModel}.
	 */
	public static PreviewMesh blockItem(DynamicBlockShape shape, DynamicBlockModel model,
			DynamicBlockAssemblyVariant assembly) {
		if (model.rig() == null) return block(shape, model, assembly, null);
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		for (DynamicBlockTexture texture : model.textures()) builder.texture(texture(texture.id(), texture.texture()));
		float[] bounds = model.rig().restElementBounds();
		if (assembly == null) include(bounds, 0, 0, 0);
		else for (DynamicBlockAssemblyCell cell : assembly.cells()) include(bounds, cell.offsetX(), cell.offsetY(), cell.offsetZ());
		float extent = Math.max(bounds[3] - bounds[0], Math.max(bounds[4] - bounds[1], bounds[5] - bounds[2])) / 16F;
		if (extent > 1.001F) {
			float scale = 1 / extent;
			builder.translate(8, 8, 8).scale(scale, scale, scale)
					.translate(-(bounds[0] + bounds[3]) / 2, -(bounds[1] + bounds[4]) / 2, -(bounds[2] + bounds[5]) / 2);
		}
		staticBlock(builder, shape, model, assembly, UnaryOperator.identity());
		blockRig(builder, model.rig(), model.rig().skin().id(), null);
		return builder.build();
	}

	private static void include(float[] bounds, int x, int y, int z) {
		bounds[0] = Math.min(bounds[0], x * 16);
		bounds[1] = Math.min(bounds[1], y * 16);
		bounds[2] = Math.min(bounds[2], z * 16);
		bounds[3] = Math.max(bounds[3], x * 16 + 16);
		bounds[4] = Math.max(bounds[4], y * 16 + 16);
		bounds[5] = Math.max(bounds[5], z * 16 + 16);
	}

	/** Values block rig sources take in the moving preview; every {@code state.*} is 1 and each {@code spin.*} 0.6. */
	public static final String BLOCK_MOVING_POSE = "time 0.6 s, powered 1, signal 15, player_distance 2, opened 1, "
			+ "seed 0.5, day_time 0.25, every state.* 1 (eased fully), every spin.* 0.6";

	public static double[] blockMovingSources(DynamicBlockRig rig, double time) {
		DynamicRigPose compiled = DynamicRigPose.compile(rig.rig(), DynamicRigSource.BLOCK);
		double[] sources = compiled.newSources();
		sources[DynamicRigSource.TIME.slot()] = time;
		sources[DynamicRigSource.POWERED.slot()] = 1;
		sources[DynamicRigSource.SIGNAL.slot()] = 15;
		sources[DynamicRigSource.PLAYER_DISTANCE.slot()] = 2;
		sources[DynamicRigSource.OPENED.slot()] = 1;
		sources[DynamicRigSource.SEED.slot()] = 0.5;
		sources[DynamicRigSource.DAY_TIME.slot()] = 0.25;
		int states = rig.rig().states().size();
		for (int index = 0; index < states; index++) {
			sources[DynamicRigSource.COUNT + index] = 1;
			sources[DynamicRigSource.COUNT + states + index] = time;
		}
		return sources;
	}

	/** Rig space to element pixels: element = (8 - x, 16 - y, 8 + z), as {@code DynamicBlockEntityRenderer.rigSpace}. */
	private static void blockRig(PreviewMeshBuilder builder, DynamicBlockRig rig, String skin, double[] sources) {
		builder.push().transform(new float[] {-1, 0, 0, 8, 0, -1, 0, 16, 0, 0, 1, 8});
		int width = rig.skin().texture().width();
		int height = rig.skin().texture().height();
		DynamicRigPose compiled = DynamicRigPose.compile(rig.rig(), DynamicRigSource.BLOCK);
		float[] pose = compiled.newPose();
		compiled.evaluate(sources, pose);
		PreviewTexture sampled = builder.registered(skin);
		DynamicPlateExtrusion.Texels texels = sampled == null ? null
				: new DynamicPlateExtrusion.Texels(sampled.width(), sampled.height(), sampled.argb());
		for (DynamicRigMesh.Quad quad : DynamicRigMesh.bake(compiled, pose, width, height, anchor -> null, texels)) {
			float[] uv = quad.uvs().clone();
			for (int index = 0; index < 8; index += 2) {
				uv[index] *= width;
				uv[index + 1] *= height;
			}
			builder.quad(quad.positions(), uv, skin, true);
		}
		builder.pop();
	}

	private static void staticBlock(PreviewMeshBuilder builder, DynamicBlockShape shape, DynamicBlockModel model,
			DynamicBlockAssemblyVariant assembly, UnaryOperator<String> select) {
		if (assembly != null) {
			for (DynamicBlockAssemblyCell cell : assembly.cells()) {
				builder.push().translate(cell.offsetX() * 16, cell.offsetY() * 16, cell.offsetZ() * 16);
				for (DynamicBlockModelElement element : cell.elements()) element(builder, model, element, select);
				builder.pop();
			}
			return;
		}
		Map<Direction, DynamicBlockModelFace> faces = model.faces();
		switch (shape) {
			case SLAB -> cuboid(builder, model, faces, select, 0, 0, 0, 16, 8, 16);
			case TORCH -> cuboid(builder, model, faces, select, 7, 0, 7, 9, 10, 9);
			case FENCE -> {
				cuboid(builder, model, faces, select, 6, 0, 6, 10, 16, 10);
				for (float[] rail : new float[][] {{7, 0, 9, 8}, {7, 8, 9, 16}}) {
					cuboid(builder, model, faces, select, rail[0], 6, rail[1], rail[2], 9, rail[3]);
					cuboid(builder, model, faces, select, rail[0], 12, rail[1], rail[2], 15, rail[3]);
				}
			}
			case CROSS -> {
				float inset = 1.28F, opposite = 16 - inset;
				plane(builder, model, faces.get(Direction.SOUTH), select, inset, 0.032F, inset, opposite, 0.032F, opposite,
						opposite, 16, opposite, inset, 16, inset);
				plane(builder, model, faces.get(Direction.EAST), select, inset, 0.032F, opposite, opposite, 0.032F, inset,
						opposite, 16, inset, inset, 16, opposite);
			}
			case STAR -> {
				float inset = 0.64F, opposite = 16 - inset, middle = 8;
				plane(builder, model, faces.get(Direction.SOUTH), select, inset, 0.032F, middle, opposite, 0.032F, middle,
						opposite, 16, middle, inset, 16, middle);
				plane(builder, model, faces.get(Direction.EAST), select, middle, 0.032F, opposite, middle, 0.032F, inset,
						middle, 16, inset, middle, 16, opposite);
				plane(builder, model, faces.get(Direction.NORTH), select, inset, 0.032F, inset, opposite, 0.032F, opposite,
						opposite, 16, opposite, inset, 16, inset);
				plane(builder, model, faces.get(Direction.WEST), select, inset, 0.032F, opposite, opposite, 0.032F, inset,
						opposite, 16, inset, inset, 16, opposite);
			}
			case CUSTOM -> {
				for (DynamicBlockModelElement element : model.elements()) element(builder, model, element, select);
			}
			default -> cuboid(builder, model, faces, select, 0, 0, 0, 16, 16, 16);
		}
	}

	/**
	 * Values every rig source takes in the {@code moving} preview: mid-stride at full walking speed, ridden, on the
	 * ground, mid-swing, head turned, and every declared {@code state.<name>} at 1. Rest previews use the authored pose.
	 */
	public static final String MOVING_POSE = "time 0.6 s, walk 1 (38 deg of stride), walk_amount 1, idle 0, speed 4, "
			+ "on_ground 1, ridden 1, attack 0.5, head_yaw 20, head_pitch 10, sneaking 0, gliding 1, aggressive 1, "
			+ "day_time 0.25, every state.* 1";

	/** An entity at its logical size, feet at y=0, facing -Z; {@code width}/{@code height} are in blocks. */
	public static PreviewMesh entity(DynamicEntityModel model, float width, float height) {
		return entity(model, width, height, false);
	}

	/**
	 * {@code moving} poses a rig with {@link #MOVING_POSE} instead of its rest pose. Rigs render at their authored
	 * size (not the hitbox), like {@code DynamicRigEntityModels}.
	 */
	public static PreviewMesh entity(DynamicEntityModel model, float width, float height, boolean moving) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		for (DynamicBlockTexture texture : model.textures()) builder.texture(texture(texture.id(), texture.texture()));
		if (model.usesRig()) {
			rig(builder.entityModelSpace(), model.rig(), DynamicRigSource.ENTITY, model.vanillaTexture().id(),
					model.vanillaTexture().texture(), moving, anchor -> null);
			return builder.build();
		}
		if (!model.usesVanillaModel()) {
			// DynamicEntityRenderer: rotate to body yaw, scale the 0..16 cube to (width, height, width), centre on x/z.
			builder.scale(width, height, width).translate(-8, 0, -8);
			for (DynamicBlockModelElement element : model.elements()) {
				element(builder, model.geometry(), element, UnaryOperator.identity());
			}
			return builder.build();
		}
		DynamicEntityVisualProfile profile = model.profile();
		builder.scale(width / profile.nativeWidth(), height / profile.nativeHeight(), width / profile.nativeWidth())
				.entityModelSpace();
		vanillaProfile(builder, profile, model.primaryTexture().id());
		return builder.build();
	}

	/**
	 * Equipped armor on a plain player-sized mannequin, standing, facing -Z. Null geometry uses Minecraft's humanoid
	 * armor layer (outer 1.0 / inner 0.5 dilation); authored geometry replaces it, as in {@code DynamicArmorModels}.
	 */
	public static PreviewMesh armor(DynamicArmorSlot slot, DynamicArmorDisplayTextureSpec sheet,
			DynamicArmorGeometry geometry) {
		return armor(slot, sheet, geometry, false);
	}

	/** {@code moving} poses an armor rig's channels with {@link #MOVING_POSE} on the still mannequin. */
	public static PreviewMesh armor(DynamicArmorSlot slot, DynamicArmorDisplayTextureSpec sheet,
			DynamicArmorGeometry geometry, boolean moving) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder().entityModelSpace();
		builder.texture(mannequinTexture());
		humanoid(builder, MANNEQUIN, 0, false);
		builder.texture(new PreviewTexture("armor", DynamicArmorDisplayTextureSpec.WIDTH,
				DynamicArmorDisplayTextureSpec.HEIGHT, sheet.argb()));
		if (geometry == null) {
			vanillaArmor(builder, slot);
			return builder.build();
		}
		if (geometry.rig() != null) {
			String skin = "armor";
			DynamicTextureSpec skinTexture = null;
			if (geometry.skin() != null) {
				skin = geometry.skin().id();
				skinTexture = geometry.skin().texture();
				builder.texture(texture(skin, skinTexture));
			}
			// The anchors' rest offsets from HumanoidModel, as DynamicArmorModels builds them.
			rig(builder, geometry.rig(), DynamicRigSource.ARMOR, skin, skinTexture, moving, anchor -> switch (anchor) {
				case "right_arm" -> new Matrix4f().translation(-5, 2, 0);
				case "left_arm" -> new Matrix4f().translation(5, 2, 0);
				case "right_leg" -> new Matrix4f().translation(-1.9F, 12, 0);
				case "left_leg" -> new Matrix4f().translation(1.9F, 12, 0);
				default -> null;
			});
			return builder.build();
		}
		for (DynamicArmorGeometryPart part : geometry.parts()) {
			float[] anchor = switch (part.anchor()) {
				case HEAD, BODY -> new float[] {0, 0, 0};
				case RIGHT_ARM -> new float[] {-5, 2, 0};
				case LEFT_ARM -> new float[] {5, 2, 0};
				case RIGHT_LEG -> new float[] {-1.9F, 12, 0};
				case LEFT_LEG -> new float[] {1.9F, 12, 0};
			};
			builder.push().translate(anchor[0], anchor[1], anchor[2])
					.translate(part.pivotX(), part.pivotY(), part.pivotZ())
					.rotateZYX(radians(part.roll()), radians(part.yaw()), radians(part.pitch()))
					.boxUv("armor", part.textureU(), part.textureV(), part.x(), part.y(), part.z(),
							part.width(), part.height(), part.depth(),
							part.dilation(), part.dilation(), part.dilation(), part.mirror(), true)
					.pop();
		}
		return builder.build();
	}

	private static void vanillaArmor(PreviewMeshBuilder builder, DynamicArmorSlot slot) {
		switch (slot) {
			case HEAD -> {
				shapedBox(builder, "armor", 0, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, 1.0F, false);
				shapedBox(builder, "armor", 32, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, 1.5F, false);
			}
			case CHEST -> {
				shapedBox(builder, "armor", 16, 16, 0, 0, 0, -4, 0, -2, 8, 12, 4, 1.0F, false);
				shapedBox(builder, "armor", 40, 16, -5, 2, 0, -3, -2, -2, 4, 12, 4, 1.0F, false);
				shapedBox(builder, "armor", 40, 16, 5, 2, 0, -1, -2, -2, 4, 12, 4, 1.0F, true);
			}
			case LEGGINGS -> {
				shapedBox(builder, "armor", 16, 16, 0, 0, 0, -4, 0, -2, 8, 12, 4, 0.5F, false);
				shapedBox(builder, "armor", 0, 16, -1.9F, 12, 0, -2, 0, -2, 4, 12, 4, 0.4F, false);
				shapedBox(builder, "armor", 0, 16, 1.9F, 12, 0, -2, 0, -2, 4, 12, 4, 0.4F, true);
			}
			case BOOTS -> {
				shapedBox(builder, "armor", 0, 16, -1.9F, 12, 0, -2, 0, -2, 4, 12, 4, 0.9F, false);
				shapedBox(builder, "armor", 0, 16, 1.9F, 12, 0, -2, 0, -2, 4, 12, 4, 0.9F, true);
			}
		}
	}

	/** {@code HumanoidModel.createMesh}: head, hat, body, arms, legs. */
	private static void humanoid(PreviewMeshBuilder builder, String texture, float grow, boolean hat) {
		box(builder, texture, 0, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, grow, false);
		if (hat) box(builder, texture, 32, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, grow + 0.5F, false);
		box(builder, texture, 16, 16, 0, 0, 0, -4, 0, -2, 8, 12, 4, grow, false);
		box(builder, texture, 40, 16, -5, 2, 0, -3, -2, -2, 4, 12, 4, grow, false);
		box(builder, texture, 40, 16, 5, 2, 0, -1, -2, -2, 4, 12, 4, grow, true);
		box(builder, texture, 0, 16, -1.9F, 12, 0, -2, 0, -2, 4, 12, 4, grow, false);
		box(builder, texture, 0, 16, 1.9F, 12, 0, -2, 0, -2, 4, 12, 4, grow, true);
	}

	/** Bodies of the fixed animated profiles, transcribed from the 26.3 layer definitions, in their rest pose. */
	private static void vanillaProfile(PreviewMeshBuilder builder, DynamicEntityVisualProfile profile, String t) {
		switch (profile) {
			case ZOMBIE -> humanoid(builder, t, 0, true);
			case SKELETON -> {
				box(builder, t, 0, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, 0, false);
				box(builder, t, 32, 0, 0, 0, 0, -4, -8, -4, 8, 8, 8, 0.5F, false);
				box(builder, t, 16, 16, 0, 0, 0, -4, 0, -2, 8, 12, 4, 0, false);
				box(builder, t, 40, 16, -5, 2, 0, -1, -2, -1, 2, 12, 2, 0, false);
				box(builder, t, 40, 16, 5, 2, 0, -1, -2, -1, 2, 12, 2, 0, true);
				box(builder, t, 0, 16, -2, 12, 0, -1, 0, -1, 2, 12, 2, 0, false);
				box(builder, t, 0, 16, 2, 12, 0, -1, 0, -1, 2, 12, 2, 0, true);
			}
			case ENDERMAN -> {
				box(builder, t, 0, 0, 0, -13, 0, -4, -8, -4, 8, 8, 8, 0, false);
				box(builder, t, 0, 16, 0, -13, 0, -4, -8, -4, 8, 8, 8, -0.5F, false);
				box(builder, t, 32, 16, 0, -14, 0, -4, 0, -2, 8, 12, 4, 0, false);
				box(builder, t, 56, 0, -5, -12, 0, -1, -2, -1, 2, 30, 2, 0, false);
				box(builder, t, 56, 0, 5, -12, 0, -1, -2, -1, 2, 30, 2, 0, true);
				box(builder, t, 56, 0, -2, -5, 0, -1, 0, -1, 2, 30, 2, 0, false);
				box(builder, t, 56, 0, 2, -5, 0, -1, 0, -1, 2, 30, 2, 0, true);
			}
			case COW -> {
				box(builder, t, 0, 0, 0, 4, -8, -4, -4, -6, 8, 8, 6, 0, false);
				box(builder, t, 1, 33, 0, 4, -8, -3, 1, -7, 6, 3, 1, 0, false);
				box(builder, t, 22, 0, 0, 4, -8, -5, -5, -5, 1, 3, 1, 0, false);
				box(builder, t, 22, 0, 0, 4, -8, 4, -5, -5, 1, 3, 1, 0, false);
				builder.push().translate(0, 5, 2).rotateZYX(0, 0, PI / 2);
				builder.boxUv(t, 18, 4, -6, -10, -7, 12, 18, 10, 0, 0, 0, false);
				builder.boxUv(t, 52, 0, -2, 2, -8, 4, 6, 1, 0, 0, 0, false);
				builder.pop();
				box(builder, t, 0, 16, -4, 12, 7, -2, 0, -2, 4, 12, 4, 0, false);
				box(builder, t, 0, 16, 4, 12, 7, -2, 0, -2, 4, 12, 4, 0, true);
				box(builder, t, 0, 16, -4, 12, -5, -2, 0, -2, 4, 12, 4, 0, false);
				box(builder, t, 0, 16, 4, 12, -5, -2, 0, -2, 4, 12, 4, 0, true);
			}
			case PIG -> {
				box(builder, t, 0, 0, 0, 12, -6, -4, -4, -8, 8, 8, 8, 0, false);
				box(builder, t, 16, 16, 0, 12, -6, -2, 0, -9, 4, 3, 1, 0, false);
				builder.push().translate(0, 11, 2).rotateZYX(0, 0, PI / 2)
						.boxUv(t, 28, 8, -5, -10, -7, 10, 16, 8, 0, 0, 0, false).pop();
				box(builder, t, 0, 16, -3, 18, 7, -2, 0, -2, 4, 6, 4, 0, false);
				box(builder, t, 0, 16, 3, 18, 7, -2, 0, -2, 4, 6, 4, 0, true);
				box(builder, t, 0, 16, -3, 18, -5, -2, 0, -2, 4, 6, 4, 0, false);
				box(builder, t, 0, 16, 3, 18, -5, -2, 0, -2, 4, 6, 4, 0, true);
			}
			case SPIDER -> {
				box(builder, t, 32, 4, 0, 15, -3, -4, -4, -8, 8, 8, 8, 0, false);
				box(builder, t, 0, 0, 0, 15, 0, -3, -3, -3, 6, 6, 6, 0, false);
				box(builder, t, 0, 12, 0, 15, 9, -5, -4, -6, 10, 8, 12, 0, false);
				float[][] legs = {{2, PI / 4, PI / 4}, {1, PI / 8, 0.58119464F}, {0, -PI / 8, 0.58119464F},
						{-1, -PI / 4, PI / 4}};
				for (float[] leg : legs) {
					builder.push().translate(-4, 15, leg[0]).rotateZYX(-leg[2], leg[1], 0)
							.boxUv(t, 18, 0, -15, -1, -1, 16, 2, 2, 0, 0, 0, false).pop();
					builder.push().translate(4, 15, leg[0]).rotateZYX(leg[2], -leg[1], 0)
							.boxUv(t, 18, 0, -1, -1, -1, 16, 2, 2, 0, 0, 0, true).pop();
				}
			}
			case CREEPER -> {
				box(builder, t, 0, 0, 0, 6, 0, -4, -8, -4, 8, 8, 8, 0, false);
				box(builder, t, 16, 16, 0, 6, 0, -4, 0, -2, 8, 12, 4, 0, false);
				for (float[] leg : new float[][] {{-2, 4}, {2, 4}, {-2, -4}, {2, -4}}) {
					box(builder, t, 0, 16, leg[0], 18, leg[1], -2, 0, -2, 4, 6, 4, 0, false);
				}
			}
			case BLAZE -> {
				box(builder, t, 0, 0, 0, 0, 0, -4, -4, -4, 8, 8, 8, 0, false);
				float angle = 0;
				for (int index = 0; index < 12; index++) {
					float radius = index < 4 ? 9 : index < 8 ? 7 : 5;
					if (index == 4) angle = PI / 4;
					if (index == 8) angle = 0.47123894F;
					float y = index < 4 ? -2 + (float) Math.cos(index * 2 * 0.25F)
							: index < 8 ? 2 + (float) Math.cos(index * 2 * 0.25F) : 11 + (float) Math.cos(index * 1.5F * 0.5F);
					box(builder, t, 0, 16, (float) Math.cos(angle) * radius, y, (float) Math.sin(angle) * radius,
							0, 0, 0, 2, 8, 2, 0, false);
					angle += PI / 2;
				}
			}
			case COD -> {
				box(builder, t, 0, 0, 0, 22, 0, -1, -2, 0, 2, 4, 7, 0, false);
				box(builder, t, 11, 0, 0, 22, 0, -1, -2, -3, 2, 4, 3, 0, false);
				box(builder, t, 0, 0, 0, 22, -3, -1, -2, -1, 2, 3, 1, 0, false);
				builder.push().translate(-1, 23, 0).rotateZYX(-PI / 4, 0, 0)
						.boxUv(t, 22, 1, -2, 0, -1, 2, 0, 2, 0, 0, 0, false).pop();
				builder.push().translate(1, 23, 0).rotateZYX(PI / 4, 0, 0)
						.boxUv(t, 22, 4, 0, 0, -1, 2, 0, 2, 0, 0, 0, false).pop();
				box(builder, t, 22, 3, 0, 22, 7, 0, -2, 0, 0, 4, 4, 0, false);
				box(builder, t, 20, -6, 0, 20, 0, 0, -1, -1, 0, 1, 6, 0, false);
			}
			case CUSTOM -> throw new IllegalArgumentException("Custom entity models are not a vanilla profile");
		}
	}

	private static void box(PreviewMeshBuilder builder, String texture, float u, float v,
			float pivotX, float pivotY, float pivotZ, float x, float y, float z, float width, float height, float depth,
			float grow, boolean mirror) {
		builder.push().translate(pivotX, pivotY, pivotZ)
				.boxUv(texture, u, v, x, y, z, width, height, depth, grow, grow, grow, mirror).pop();
	}

	/** A vanilla armor box with an LC sheet, shaped as {@code DynamicArmorModels} rebuilds Minecraft's armor model. */
	private static void shapedBox(PreviewMeshBuilder builder, String texture, float u, float v,
			float pivotX, float pivotY, float pivotZ, float x, float y, float z, float width, float height, float depth,
			float grow, boolean mirror) {
		builder.push().translate(pivotX, pivotY, pivotZ)
				.boxUv(texture, u, v, x, y, z, width, height, depth, grow, grow, grow, mirror, true).pop();
	}

	/**
	 * A rig baked by {@link DynamicRigMesh}, the side-independent twin of the client's ModelParts, into the builder's
	 * current entity-model space. A null {@code skinTexture} means the 64x32 armor sheet.
	 */
	private static void rig(PreviewMeshBuilder builder, DynamicRig rig, Set<DynamicRigSource> allowed, String skin,
			DynamicTextureSpec skinTexture, boolean moving, java.util.function.Function<String, Matrix4f> anchors) {
		int width = skinTexture == null ? DynamicArmorDisplayTextureSpec.WIDTH : skinTexture.width();
		int height = skinTexture == null ? DynamicArmorDisplayTextureSpec.HEIGHT : skinTexture.height();
		DynamicRigPose compiled = DynamicRigPose.compile(rig, allowed);
		float[] pose = compiled.newPose();
		compiled.evaluate(moving ? movingSources(compiled) : null, pose);
		PreviewTexture sampled = builder.registered(skin);
		DynamicPlateExtrusion.Texels texels = sampled == null ? null
				: new DynamicPlateExtrusion.Texels(sampled.width(), sampled.height(), sampled.argb());
		for (DynamicRigMesh.Quad quad : DynamicRigMesh.bake(compiled, pose, width, height, anchors, texels)) {
			float[] uv = quad.uvs().clone();
			for (int index = 0; index < 8; index += 2) {
				uv[index] *= width;
				uv[index + 1] *= height;
			}
			builder.quad(quad.positions(), uv, skin, true);
		}
	}

	static double[] movingSources(DynamicRigPose compiled) {
		double[] sources = compiled.newSources();
		sources[DynamicRigSource.TIME.slot()] = 0.6;
		sources[DynamicRigSource.WALK.slot()] = 1;
		sources[DynamicRigSource.WALK_AMOUNT.slot()] = 1;
		sources[DynamicRigSource.SPEED.slot()] = 4;
		sources[DynamicRigSource.ON_GROUND.slot()] = 1;
		sources[DynamicRigSource.RIDDEN.slot()] = 1;
		sources[DynamicRigSource.ATTACK.slot()] = 0.5;
		sources[DynamicRigSource.HEAD_YAW.slot()] = 20;
		sources[DynamicRigSource.HEAD_PITCH.slot()] = 10;
		sources[DynamicRigSource.GLIDING.slot()] = 1;
		sources[DynamicRigSource.AGGRESSIVE.slot()] = 1;
		sources[DynamicRigSource.DAY_TIME.slot()] = 0.25;
		for (int index = DynamicRigSource.COUNT; index < sources.length; index++) sources[index] = 1;
		return sources;
	}

	private static void element(PreviewMeshBuilder builder, DynamicBlockModel model, DynamicBlockModelElement element,
			UnaryOperator<String> select) {
		if (element.rotation() != null) {
			// DynamicBlockModelRenderer applies the vanilla element rotation in block units; same matrix in pixels.
			Matrix4f m = element.rotation().transform();
			builder.push().transform(new float[] {m.m00(), m.m10(), m.m20(), m.m30() * 16,
					m.m01(), m.m11(), m.m21(), m.m31() * 16, m.m02(), m.m12(), m.m22(), m.m32() * 16});
		}
		DynamicPlateExtrusion.Plate<Direction> plate = DynamicElementPlates.plate(element, id -> {
			DynamicBlockTexture texture = model.findTexture(id);
			return texture == null ? null : texture.texture();
		});
		if (plate == null) {
			cuboid(builder, model, element.faces(), select, element.fromX(), element.fromY(), element.fromZ(),
					element.toX(), element.toY(), element.toZ());
		} else {
			// DynamicBlockModelRenderer.element: the kept faces where they now lie, then walls in their source's texture.
			for (var kept : plate.kept()) {
				Direction direction = kept.tag();
				DynamicBlockUv auto = DynamicElementPlates.autoUv(direction, element.fromX(), element.fromY(),
						element.fromZ(), element.toX(), element.toY(), element.toZ());
				face(builder, model, element.faces().get(direction), select, kept.positions(),
						auto.u0(), auto.v0(), auto.u1(), auto.v1());
			}
			for (DynamicPlateExtrusion.Wall<Direction> wall : plate.walls()) {
				String id = select.apply(element.faces().get(wall.source()).texture());
				DynamicTextureSpec texture = model.texture(id).texture();
				float u = wall.u() * texture.width();
				float v = wall.v() * texture.height();
				builder.quad(wall.positions(), new float[] {u, v, u, v, u, v, u, v}, id, true);
			}
		}
		if (element.rotation() != null) builder.pop();
	}

	/** {@code DynamicBlockModelRenderer.cuboid}: same corners, same default cuboid-coordinate UV crops. */
	private static void cuboid(PreviewMeshBuilder builder, DynamicBlockModel model,
			Map<Direction, DynamicBlockModelFace> faces, UnaryOperator<String> select,
			float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		face(builder, model, faces.get(Direction.SOUTH), select,
				new float[] {minX, minY, maxZ, maxX, minY, maxZ, maxX, maxY, maxZ, minX, maxY, maxZ},
				minX, 16 - maxY, maxX, 16 - minY);
		face(builder, model, faces.get(Direction.NORTH), select,
				new float[] {maxX, minY, minZ, minX, minY, minZ, minX, maxY, minZ, maxX, maxY, minZ},
				16 - maxX, 16 - maxY, 16 - minX, 16 - minY);
		face(builder, model, faces.get(Direction.EAST), select,
				new float[] {maxX, minY, maxZ, maxX, minY, minZ, maxX, maxY, minZ, maxX, maxY, maxZ},
				16 - maxZ, 16 - maxY, 16 - minZ, 16 - minY);
		face(builder, model, faces.get(Direction.WEST), select,
				new float[] {minX, minY, minZ, minX, minY, maxZ, minX, maxY, maxZ, minX, maxY, minZ},
				minZ, 16 - maxY, maxZ, 16 - minY);
		face(builder, model, faces.get(Direction.UP), select,
				new float[] {minX, maxY, maxZ, maxX, maxY, maxZ, maxX, maxY, minZ, minX, maxY, minZ},
				minX, minZ, maxX, maxZ);
		face(builder, model, faces.get(Direction.DOWN), select,
				new float[] {minX, minY, minZ, maxX, minY, minZ, maxX, minY, maxZ, minX, minY, maxZ},
				minX, 16 - maxZ, maxX, 16 - minZ);
	}

	private static void plane(PreviewMeshBuilder builder, DynamicBlockModel model, DynamicBlockModelFace face,
			UnaryOperator<String> select, float... xyz) {
		face(builder, model, face, select, xyz, 0, 0, 16, 16);
	}

	private static void face(PreviewMeshBuilder builder, DynamicBlockModel model, DynamicBlockModelFace face,
			UnaryOperator<String> select, float[] xyz, float autoU0, float autoV0, float autoU1, float autoV1) {
		if (face == null) return;
		String id = select.apply(face.texture());
		DynamicTextureSpec texture = model.texture(id).texture();
		DynamicBlockUv uv = face.uv() == null ? DynamicBlockUv.auto(autoU0, autoV0, autoU1, autoV1) : face.uv();
		float su = texture.width() / 16F, sv = texture.height() / 16F;
		float u0 = uv.u0() * su, v0 = uv.v0() * sv, u1 = uv.u1() * su, v1 = uv.v1() * sv;
		builder.quad(xyz, new float[] {u0, v1, u1, v1, u1, v0, u0, v0}, id, true);
	}

	/** Plain light-grey figure with eyes on the head's front, so armor reads against it and facing is obvious. */
	static PreviewTexture mannequinTexture() {
		int[] pixels = new int[64 * 64];
		java.util.Arrays.fill(pixels, 0xFFB9B3A8);
		for (int x : new int[] {9, 10, 13, 14}) pixels[12 * 64 + x] = 0xFF2A2A2E;
		return new PreviewTexture(MANNEQUIN, 64, 64, pixels);
	}

	private static float radians(float degrees) {
		return (float) Math.toRadians(degrees);
	}

	/**
	 * A generated fluid as it would sit in a world: a 3x3 pool of source blocks in a stone rim, an opening in the east
	 * rim through which a stream runs out and falls two blocks onto lower ground, where it spreads by the fluid's own
	 * drop-off. Faces use frame 0 of the tinted still (surface of sources) and flowing (stream, fall, spread) textures,
	 * as chunk meshing does; glowing fluids are drawn unshaded.
	 */
	public static PreviewMesh fluidPool(DynamicFluidSpec spec) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		builder.texture(new PreviewTexture("stone", 16, 16, stone(0x7D7D7D)));
		builder.texture(new PreviewTexture("ground", 16, 16, stone(0x6A6A62)));
		builder.texture(new PreviewTexture("still", DynamicFluidSpec.STILL_SIZE, DynamicFluidSpec.STILL_SIZE,
				spec.stillPixels().getFirst()));
		builder.texture(new PreviewTexture("flow", DynamicFluidSpec.FLOW_SIZE, DynamicFluidSpec.FLOW_SIZE,
				spec.flowPixels().getFirst()));
		boolean shade = spec.lightLevel() < 8;
		float source = 8 / 9F * 16;
		float low = -32;
		// Upper ground under the pool and rim, the cliff, and the lower ground.
		tiles(builder, "stone", true, -16, 0, -16, 1, 0, 0, 0, 0, 1, 80, 80);
		tiles(builder, "stone", true, 64, low, -16, 0, 0, 1, 0, 1, 0, 80, 32);
		tiles(builder, "ground", true, 64, low, -16, 1, 0, 0, 0, 0, 1, 64, 80);
		// Rim, one block high, open at the middle of the east side.
		box(builder, -16, 0, -16, 0, 16, 64);
		box(builder, 0, 0, -16, 48, 16, 0);
		box(builder, 0, 0, 48, 48, 16, 64);
		box(builder, 48, 0, -16, 64, 16, 16);
		box(builder, 48, 0, 32, 64, 16, 64);
		// Pool surface.
		for (int x = 0; x < 48; x += 16) for (int z = 0; z < 48; z += 16) {
			builder.quad(new float[] {x, source, z, x, source, z + 16, x + 16, source, z + 16, x + 16, source, z},
					new float[] {0, 0, 0, 16, 16, 16, 16, 0}, "still", shade);
		}
		// Stream through the opening, sloping toward the edge.
		float edge = Math.max(2, (8 - spec.dropOff()) / 9F * 16);
		builder.quad(new float[] {48, source, 16, 48, source, 32, 64, edge, 32, 64, edge, 16},
				new float[] {8, 8, 24, 8, 24, 24, 8, 24}, "flow", shade);
		// The fall: a falling column from the stream down to the lower ground.
		float top = edge;
		builder.quad(new float[] {64, top, 16, 64, top, 32, 80, top, 32, 80, top, 16},
				new float[] {8, 8, 24, 8, 24, 24, 8, 24}, "flow", shade);
		column(builder, 80, low, 16, 0, 0, 1, top, shade);
		column(builder, 64, low, 16, 1, 0, 0, top, shade);
		column(builder, 64, low, 32, 1, 0, 0, top, shade);
		// The spread on the lower ground: cells 3x3 east of the cliff with the fall at (0, 1).
		float[][] height = new float[3][3];
		for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
			int distance = i + Math.abs(j - 1);
			int amount = distance == 0 ? 8 : 8 - distance * spec.dropOff();
			height[i][j] = distance == 0 ? 16 : amount <= 0 ? -1 : amount / 9F * 16;
		}
		for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) {
			if (height[i][j] < 0 || i == 0 && j == 1) continue;
			float x = 64 + i * 16;
			float z = j * 16;
			float h00 = corner(height, i, j) + low;
			float h01 = corner(height, i, j + 1) + low;
			float h11 = corner(height, i + 1, j + 1) + low;
			float h10 = corner(height, i + 1, j) + low;
			builder.quad(new float[] {x, h00, z, x, h01, z + 16, x + 16, h11, z + 16, x + 16, h10, z},
					new float[] {8, 8, 24, 8, 24, 24, 8, 24}, "flow", shade);
			if (i == 2 || height[i + 1][j] < 0) side(builder, x + 16, z, 0, 1, low, h10, h11, shade);
			if (j == 0 || height[i][j - 1] < 0) side(builder, x, z, 1, 0, low, h00, h10, shade);
			if (j == 2 || height[i][j + 1] < 0) side(builder, x, z + 16, 1, 0, low, h01, h11, shade);
		}
		return builder.build();
	}

	/** Height of a corner of the spread grid: the tallest neighbouring cell, as the falling column fills its corners. */
	private static float corner(float[][] height, int cornerI, int cornerJ) {
		float sum = 0;
		int count = 0;
		for (int i = cornerI - 1; i <= cornerI; i++) for (int j = cornerJ - 1; j <= cornerJ; j++) {
			if (i < 0 || j < 0 || i > 2 || j > 2 || height[i][j] < 0) continue;
			if (height[i][j] >= 16) return 16;
			sum += height[i][j];
			count++;
		}
		return count == 0 ? 0 : sum / count;
	}

	private static void side(PreviewMeshBuilder builder, float x, float z, float dx, float dz, float bottom, float h0,
			float h1, boolean shade) {
		builder.quad(new float[] {x, bottom, z, x + dx * 16, bottom, z + dz * 16, x + dx * 16, h1, z + dz * 16, x, h0, z},
				new float[] {8, 24, 24, 24, 24, 8 + 16 * (1 - (h1 - bottom) / 16), 8, 8 + 16 * (1 - (h0 - bottom) / 16)},
				"flow", shade);
	}

	/** One vertical 16-wide face of the falling column, tiled downward from {@code top}. */
	private static void column(PreviewMeshBuilder builder, float x, float bottom, float z, float dx, float dy, float dz,
			float top, boolean shade) {
		for (float y = top; y > bottom; y -= 16) {
			float y0 = Math.max(bottom, y - 16);
			builder.quad(new float[] {x, y0, z, x + dx * 16, y0, z + dz * 16, x + dx * 16, y, z + dz * 16, x, y, z},
					new float[] {8, 8 + (y - y0), 24, 8 + (y - y0), 24, 8, 8, 8}, "flow", shade);
		}
	}

	/** A stone box with every face tiled per block. */
	private static void box(PreviewMeshBuilder builder, float x0, float y0, float z0, float x1, float y1, float z1) {
		tiles(builder, "stone", true, x0, y1, z0, 1, 0, 0, 0, 0, 1, x1 - x0, z1 - z0);
		tiles(builder, "stone", true, x0, y0, z0, 1, 0, 0, 0, 1, 0, x1 - x0, y1 - y0);
		tiles(builder, "stone", true, x0, y0, z1, 1, 0, 0, 0, 1, 0, x1 - x0, y1 - y0);
		tiles(builder, "stone", true, x0, y0, z0, 0, 0, 1, 0, 1, 0, z1 - z0, y1 - y0);
		tiles(builder, "stone", true, x1, y0, z0, 0, 0, 1, 0, 1, 0, z1 - z0, y1 - y0);
	}

	/** A rectangle from (x,y,z) along unit axes a and b, split into 16-pixel tiles. */
	private static void tiles(PreviewMeshBuilder builder, String texture, boolean shade, float x, float y, float z,
			float ax, float ay, float az, float bx, float by, float bz, float lengthA, float lengthB) {
		for (float a = 0; a < lengthA; a += 16) for (float b = 0; b < lengthB; b += 16) {
			float a1 = Math.min(lengthA, a + 16);
			float b1 = Math.min(lengthB, b + 16);
			float[] xyz = new float[12];
			float[][] corners = {{a, b}, {a1, b}, {a1, b1}, {a, b1}};
			for (int corner = 0; corner < 4; corner++) {
				xyz[corner * 3] = x + ax * corners[corner][0] + bx * corners[corner][1];
				xyz[corner * 3 + 1] = y + ay * corners[corner][0] + by * corners[corner][1];
				xyz[corner * 3 + 2] = z + az * corners[corner][0] + bz * corners[corner][1];
			}
			builder.quad(xyz, new float[] {0, 16, a1 - a, 16, a1 - a, 16 - (b1 - b), 0, 16 - (b1 - b)}, texture, shade);
		}
	}

	/** A plain mottled stone texture for the basin. */
	private static int[] stone(int rgb) {
		int[] pixels = new int[256];
		for (int index = 0; index < pixels.length; index++) {
			int hash = index * 0x9E3779B1;
			hash ^= hash >>> 15;
			int delta = (hash & 15) - 8;
			int r = Math.clamp((rgb >> 16 & 0xFF) + delta, 0, 255);
			int g = Math.clamp((rgb >> 8 & 0xFF) + delta, 0, 255);
			int b = Math.clamp((rgb & 0xFF) + delta, 0, 255);
			pixels[index] = 0xFF000000 | r << 16 | g << 8 | b;
		}
		return pixels;
	}
}
