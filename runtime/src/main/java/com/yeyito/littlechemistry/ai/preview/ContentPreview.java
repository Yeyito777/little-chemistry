package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.content.DynamicItemTexture;
import com.yeyito.littlechemistry.content.DynamicParticleDefinition;
import com.yeyito.littlechemistry.content.DynamicParticleFrame;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Renders every visual of one generated content as labelled PNG contact sheets the model can Read. */
public final class ContentPreview {
	private static final int VIEW_CELL = 320;
	private static final int ICON_CELL = 288;
	private static final int SLOT_GREY = 0xFF8B8B8B;
	private static final int INVENTORY_GREY = 0xFFC6C6C6;
	private static final List<PreviewRenderer.View> FLUID_VIEWS = List.of(
			new PreviewRenderer.View("north+east above", 45, 30), new PreviewRenderer.View("south+east above", 135, 30),
			new PreviewRenderer.View("from above", 45, 70), new PreviewRenderer.View("east, level", 90, 5));

	private ContentPreview() {
	}

	public record Sheet(String file, String shows) {
	}

	/** Writes the sheets into {@code directory} (replacing earlier ones) and describes each. */
	public static List<Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		return write(content, directory, contract -> true);
	}

	/**
	 * As above for a host: sheets of a capability whose contract ({@code npc.md}, {@code quests.md}) the host does not
	 * offer are left out.
	 */
	public static List<Sheet> write(GeneratedContentSpec content, Path directory,
			java.util.function.Predicate<String> offered) throws IOException {
		Files.createDirectories(directory);
		try (var old = Files.list(directory)) {
			for (Path file : old.filter(path -> path.toString().endsWith(".png") || path.toString().endsWith(".wav"))
					.toList()) Files.deleteIfExists(file);
		}
		List<Sheet> sheets = new ArrayList<>();
		if (content.block() != null && content.blockModel() != null) {
			blockItem(content).writePng(directory.resolve("item.png"));
			sheets.add(new Sheet("item.png", "the block item as the inventory draws it (the block model at the "
					+ "inventory angle), enlarged and on a slot at 2x 3x 4x"));
		} else if (content.texture() != null) {
			item(content).writePng(directory.resolve("item.png"));
			sheets.add(new Sheet("item.png", "inventory icon (" + content.texture().width() + "x"
					+ content.texture().height() + ") enlarged (checkerboard = transparent), in a slot at GUI scale 2, 3, "
					+ "and 4 (an icon of any size fills the slot), and any item state frames"));
		}
		if (content.item() != null && content.itemVisuals().heldModel() != null) {
			var held = content.itemVisuals().heldModel();
			var type = content.item().heldType();
			HeldPreview.sheet(held, type, content.texture(), false, VIEW_CELL).writePng(directory.resolve("held.png"));
			sheets.add(new Sheet("held.png", "the 3D held model where the game draws it with the " + type.serializedName()
					+ " held type's placement (plus your display overrides): first person in the right hand, third "
					+ "person (F5) from the front and the right side on a mannequin, on the ground, in an item frame, "
					+ "and the inventory slot" + (held.guiModel() ? " (3D)" : " (the flat icon)")));
			if (!held.rig().animations().isEmpty()) {
				HeldPreview.sheet(held, type, content.texture(), true, VIEW_CELL)
						.writePng(directory.resolve("held-using.png"));
				sheets.add(new Sheet("held-using.png", "first and third person with every animation channel at "
						+ HeldPreview.USING_POSE));
			}
		}
		if (content.block() != null && content.blockModel() != null) {
			var assembly = content.block().assembly() == null ? null : content.block().assembly().initialVariant();
			PreviewRenderer.sheet(ContentPreviewMeshes.block(content.block().shape(), content.blockModel(), assembly, null),
					PreviewRenderer.BLOCK_VIEWS, VIEW_CELL, 2).writePng(directory.resolve("block.png"));
			sheets.add(new Sheet("block.png", "placed block from four angles"
					+ (content.blockModel().rig() != null ? " (moving parts at rest)" : "")));
			var rig = content.blockModel().rig();
			if (rig != null && !rig.rig().animations().isEmpty()) {
				PreviewRenderer.sheet(ContentPreviewMeshes.block(content.block().shape(), content.blockModel(), assembly,
						null, ContentPreviewMeshes.blockMovingSources(rig, 0.6)), PreviewRenderer.BLOCK_VIEWS, VIEW_CELL, 2)
						.writePng(directory.resolve("block-moving.png"));
				sheets.add(new Sheet("block-moving.png", "the same views with the rig mid-animation: "
						+ ContentPreviewMeshes.BLOCK_MOVING_POSE));
				List<PreviewRenderer.View> views = new ArrayList<>();
				List<PreviewImage> frames = new ArrayList<>();
				for (double time : new double[] {0, 0.25, 0.5, 0.75}) {
					PreviewRenderer.View view = new PreviewRenderer.View("time " + time + " s", 45, 30);
					views.add(view);
					frames.add(PreviewRenderer.sheet(ContentPreviewMeshes.block(content.block().shape(),
							content.blockModel(), assembly, null, ContentPreviewMeshes.blockMovingSources(rig, time)),
							List.of(view), VIEW_CELL, 1));
				}
				PreviewImage.grid(frames, 4).writePng(directory.resolve("block-motion.png"));
				sheets.add(new Sheet("block-motion.png", "north+east view at time 0, 0.25, 0.5 and 0.75 s with the other "
						+ "sources as in block-moving.png (spin.* equals time), to check direction and speed"));
			}
			List<String> variants = variants(content.blockModel());
			if (!variants.isEmpty() || content.block().assembly() != null
					&& content.block().assembly().variants().size() > 1) {
				states(content, variants).writePng(directory.resolve("block-states.png"));
				sheets.add(new Sheet("block-states.png", "each visual state texture variant and assembly geometry "
						+ "variant from the north+east angle"));
			}
		}
		PlainPreview.write(content, directory, sheets);
		sheets.addAll(BlockRulesPreview.write(content, directory));
		TransportPreview.write(content, directory, sheets);
		if (content.entity() != null && content.entityModel() != null) {
			PreviewRenderer.sheet(ContentPreviewMeshes.entity(content.entityModel(), content.entity().width(),
					content.entity().height()), PreviewRenderer.ENTITY_VIEWS, VIEW_CELL, 2)
					.writePng(directory.resolve("entity.png"));
			sheets.add(new Sheet("entity.png", "entity at its real size: front (the way it walks), right side, back, "
					+ "three-quarter"));
			if (content.entityModel().usesRig() && !content.entityModel().rig().animations().isEmpty()) {
				PreviewRenderer.sheet(ContentPreviewMeshes.entity(content.entityModel(), content.entity().width(),
						content.entity().height(), true), PreviewRenderer.ENTITY_VIEWS, VIEW_CELL, 2)
						.writePng(directory.resolve("entity-moving.png"));
				sheets.add(new Sheet("entity-moving.png", "the same views with every animation channel evaluated at "
						+ ContentPreviewMeshes.MOVING_POSE));
			}
		}
		if (content.armor() != null && content.armorDisplayTexture() != null) {
			PreviewRenderer.sheet(ContentPreviewMeshes.armor(content.armor().slot(), content.armorDisplayTexture(),
					content.armorGeometry()), PreviewRenderer.ENTITY_VIEWS, VIEW_CELL, 2)
					.writePng(directory.resolve("armor.png"));
			sheets.add(new Sheet("armor.png", "armor worn by a plain player-sized mannequin: front, right side, back, "
					+ "three-quarter"));
			if (content.armorGeometry() != null && content.armorGeometry().rig() != null
					&& !content.armorGeometry().rig().animations().isEmpty()) {
				PreviewRenderer.sheet(ContentPreviewMeshes.armor(content.armor().slot(), content.armorDisplayTexture(),
						content.armorGeometry(), true), PreviewRenderer.ENTITY_VIEWS, VIEW_CELL, 2)
						.writePng(directory.resolve("armor-moving.png"));
				sheets.add(new Sheet("armor-moving.png", "the same views with the rig's channels evaluated at "
						+ ContentPreviewMeshes.MOVING_POSE + " (the mannequin itself stays still)"));
			}
			for (var state : content.armorDisplayTexture().states()) {
				String file = "armor-state-" + state.name() + ".png";
				PreviewRenderer.sheet(ContentPreviewMeshes.armor(content.armor().slot(), state.sheet(),
						content.armorGeometry()), PreviewRenderer.ENTITY_VIEWS, VIEW_CELL, 2)
						.writePng(directory.resolve(file));
				sheets.add(new Sheet(file, "the same views wearing the sheet shown while state." + state.name()
						+ " is non-zero"));
			}
		}
		if (content.fluid() != null) {
			PreviewRenderer.sheet(ContentPreviewMeshes.fluidPool(content.fluid()), FLUID_VIEWS, VIEW_CELL, 2)
					.writePng(directory.resolve("fluid.png"));
			sheets.add(new Sheet("fluid.png", "the fluid placed: a 3x3 pool of sources in a stone rim, a stream "
					+ "running out of the east opening and falling two blocks, then spreading by its drop-off "
					+ "(frame 0, tint applied)"));
			fluidFrames(content.fluid()).writePng(directory.resolve("fluid-frames.png"));
			sheets.add(new Sheet("fluid-frames.png", "tinted still frames (surface of sources) and flowing frames "
					+ "(streams and falls), enlarged"));
		}
		if (offered.test("modifiers.md")) ModifierPreview.write(content.alchemy(), directory, sheets);
		if (content.alchemy() != null && !(content.alchemy().effects().isEmpty() && content.alchemy().potions().isEmpty())) {
			EffectPreview.sheet(content.alchemy()).writePng(directory.resolve("effects.png"));
			sheets.add(new Sheet("effects.png", "each invented effect's icon enlarged, at 1x and 4x in the HUD square, "
					+ "and in the inventory effect row (frames approximate vanilla's, icon pixels exact), with its colour, "
					+ "attributes, and pulse; each potion's drinkable, splash, and lingering bottles and tipped arrow in "
					+ "its exact liquid colour (bottle shapes approximate), effects, and brewing recipes"));
		}
		if (content.playerForm() != null) sheets.addAll(PlayerFormPreview.write(content.playerForm(), directory, VIEW_CELL));
		if (!content.fx().isEmpty()) sheets.addAll(ScreenFxPreview.write(content.fx(), directory));
		if (offered.test("npc.md")) sheets.addAll(NpcPreview.write(content, directory));
		if (content.abilities() != null) {
			AbilityHudPreview.sheet(content.abilities(), content.texture()).writePng(directory.resolve("hud.png"));
			sheets.add(new Sheet("hud.png", "the HUD on a 427x240 game screen at 2x (hotbar, hearts, food, crosshair for "
					+ "reference): every HUD piece regardless of `when`, and the ability bar right of the hotbar with key "
					+ "letters at the default bindings; top: meters at 70% and the first ability recharging, bottom: "
					+ "meters at 15% with unaffordable abilities tinted red. Sample values; the text font is approximate"));
		}
		sheets.addAll(ScreenPreview.write(content, directory));
		sheets.addAll(StationWorkPreview.write(content, directory));
		if (content.enchantment() != null) sheets.addAll(EnchantmentPreview.write(content, directory));
		if (content.art() != null) sheets.addAll(ArtPreview.write(content, directory));
		sheets.addAll(WorldgenPreview.write(content, directory));
		sheets.addAll(ProgressionPreview.write(content, directory, offered.test("quests.md")));
		String[] traits = com.yeyito.littlechemistry.trait.TraitPreview.write(content, directory);
		if (traits != null) sheets.add(new Sheet(traits[0], traits[1]));
		sheets.addAll(CreaturePreview.write(content, directory));
		sheets.addAll(WeatherPreview.write(content, directory));
		sheets.addAll(DimensionPreview.write(content, directory));
		if (!content.customParticles().isEmpty()) {
			particles(content.customParticles()).writePng(directory.resolve("particles.png"));
			sheets.add(new Sheet("particles.png", "custom particle frames enlarged"));
		}
		for (com.yeyito.littlechemistry.sound.DynamicSound sound : content.sounds()) {
			String file = "sound_" + sound.id() + ".png";
			try {
				var result = com.yeyito.littlechemistry.sound.SoundPreview.write(sound, directory);
				sheets.add(new Sheet(file, "sound \"" + sound.id() + "\": waveform with loudness, spectrogram (log "
						+ "frequency, the loudest pitch traced, onsets ticked), and the audio as " + "sound_" + sound.id()
						+ ".wav. Report:\n" + result.text()));
			} catch (IllegalArgumentException invalid) {
				sheets.add(new Sheet(file, "sound \"" + sound.id() + "\" could not be rendered: " + invalid.getMessage()));
			}
		}
		sheets.addAll(RenderFxPreview.write(content, directory));
		return sheets;
	}

	private static PreviewImage item(GeneratedContentSpec content) {
		List<PreviewImage> cells = new ArrayList<>();
		cells.add(iconCell("icon", content.texture()));
		PreviewImage slot = new PreviewImage(ICON_CELL, ICON_CELL, INVENTORY_GREY);
		int y = 30;
		for (int scale : new int[] {2, 3, 4}) {
			int size = 16 * scale;
			int x = (ICON_CELL - size) / 2;
			slot.fill(x - scale, y - scale, size + 2 * scale, size + 2 * scale, SLOT_GREY);
			ArtPreview.fit(slot, ContentPreviewMeshes.texture("icon", content.texture()), x, y, size);
			y += size + 24;
		}
		slot.label("in slot 2x 3x 4x", 6, 6);
		cells.add(slot);
		for (DynamicItemTexture state : content.itemVisuals().states()) cells.add(iconCell(state.id(), state.texture()));
		return PreviewImage.grid(cells, Math.min(4, cells.size()));
	}

	/** Block items render their block model in slots, at Minecraft's GUI angle and 0.625 scale. */
	private static PreviewImage blockItem(GeneratedContentSpec content) {
		var assembly = content.block().assembly() == null ? null : content.block().assembly().initialVariant();
		PreviewMesh mesh = content.blockModel().rig() == null
				? ContentPreviewMeshes.block(content.block().shape(), content.blockModel(), assembly, null)
				: ContentPreviewMeshes.blockItem(content.block().shape(), content.blockModel(), assembly);
		PreviewRenderer.View view = PreviewRenderer.BLOCK_GUI_VIEW;
		float[][] camera = PreviewRenderer.camera(view);
		float centerX = 8 * (camera[0][0] + camera[0][1] + camera[0][2]);
		float centerY = 8 * (camera[1][0] + camera[1][1] + camera[1][2]);
		List<PreviewImage> cells = new ArrayList<>();
		PreviewImage large = PreviewRenderer.render(mesh, view, ICON_CELL, ICON_CELL, 0.625F * (ICON_CELL - 32) / 16F,
				centerX, centerY);
		large.label("inventory icon", 6, 6);
		cells.add(large);
		PreviewImage slot = new PreviewImage(ICON_CELL, ICON_CELL, INVENTORY_GREY);
		int y = 30;
		for (int scale : new int[] {2, 3, 4}) {
			int size = 16 * scale;
			int x = (ICON_CELL - size) / 2;
			slot.fill(x - scale, y - scale, size + 2 * scale, size + 2 * scale, SLOT_GREY);
			slot.blit(PreviewRenderer.render(mesh, view, size, size, 0.625F * scale, centerX, centerY, SLOT_GREY), x, y);
			y += size + 24;
		}
		slot.label("in slot 2x 3x 4x", 6, 6);
		cells.add(slot);
		return PreviewImage.grid(cells, 2);
	}

	private static PreviewImage iconCell(String label, DynamicTextureSpec texture) {
		return iconCell(label, ContentPreviewMeshes.texture(label, texture));
	}

	private static PreviewImage iconCell(String label, PreviewTexture texture) {
		PreviewImage cell = new PreviewImage(ICON_CELL, ICON_CELL, PreviewImage.BACKGROUND);
		int texel = Math.max(1, (ICON_CELL - 32) / Math.max(texture.width(), texture.height()));
		cell.texture(texture, (ICON_CELL - texture.width() * texel) / 2,
				(ICON_CELL - texture.height() * texel) / 2 + 8, texel, true);
		cell.label(label, 6, 6);
		return cell;
	}

	private static PreviewImage states(GeneratedContentSpec content, List<String> variants) {
		var assembly = content.block().assembly();
		List<PreviewRenderer.View> views = new ArrayList<>();
		List<PreviewMesh> meshes = new ArrayList<>();
		meshes.add(ContentPreviewMeshes.block(content.block().shape(), content.blockModel(),
				assembly == null ? null : assembly.initialVariant(), null));
		views.add(new PreviewRenderer.View(assembly == null ? "base" : "base " + assembly.initialVariant().id(), 45, 30));
		for (String variant : variants) {
			meshes.add(ContentPreviewMeshes.block(content.block().shape(), content.blockModel(),
					assembly == null ? null : assembly.initialVariant(), variant));
			views.add(new PreviewRenderer.View(variant, 45, 30));
		}
		if (assembly != null) for (int index = 1; index < assembly.variants().size(); index++) {
			meshes.add(ContentPreviewMeshes.block(content.block().shape(), content.blockModel(),
					assembly.variant(index), null));
			views.add(new PreviewRenderer.View("geometry " + assembly.variant(index).id(), 45, 30));
		}
		List<PreviewImage> cells = new ArrayList<>();
		for (int index = 0; index < meshes.size(); index++) {
			cells.add(PreviewRenderer.sheet(meshes.get(index), List.of(views.get(index)), VIEW_CELL, 1));
		}
		return PreviewImage.grid(cells, Math.min(3, cells.size()));
	}

	/** Texture-state suffixes present in the model: {@code t_state} next to a face texture {@code t}. */
	static List<String> variants(DynamicBlockModel model) {
		Set<String> result = new LinkedHashSet<>();
		for (String base : model.referencedTextureIds()) {
			for (DynamicBlockTexture texture : model.textures()) {
				if (texture.id().startsWith(base + "_") && !model.referencedTextureIds().contains(texture.id())) result.add(texture.id().substring(base.length() + 1));
			}
		}
		return result.stream().sorted().limit(8).toList();
	}

	private static PreviewImage fluidFrames(DynamicFluidSpec fluid) {
		List<PreviewImage> cells = new ArrayList<>();
		List<int[]> still = fluid.stillPixels();
		for (int index = 0; index < Math.min(8, still.size()); index++) {
			cells.add(iconCell("still " + index, new PreviewTexture("still", DynamicFluidSpec.STILL_SIZE,
					DynamicFluidSpec.STILL_SIZE, still.get(index))));
		}
		List<int[]> flow = fluid.flowPixels();
		int step = Math.max(1, flow.size() / 4);
		for (int index = 0; index < flow.size() && cells.size() < 12; index += step) {
			cells.add(iconCell((fluid.flowing().isEmpty() ? "derived flow " : "flow ") + index, new PreviewTexture(
					"flow", DynamicFluidSpec.FLOW_SIZE, DynamicFluidSpec.FLOW_SIZE, flow.get(index))));
		}
		return PreviewImage.grid(cells, Math.min(4, cells.size()));
	}

	private static PreviewImage particles(List<DynamicParticleDefinition> particles) {
		List<PreviewImage> cells = new ArrayList<>();
		for (DynamicParticleDefinition particle : particles) {
			int frame = 0;
			for (DynamicParticleFrame texture : particle.frames()) {
				cells.add(iconCell(particle.id() + " " + frame++, texture.texture()));
			}
		}
		return PreviewImage.grid(cells, Math.min(4, cells.size()));
	}
}
