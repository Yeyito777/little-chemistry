package com.yeyito.littlechemistry.levelgen;

import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

import java.util.ArrayList;
import java.util.List;

/** Vanilla structure templates as level pieces: blocks (structure voids unset, jigsaws as their final state), chest loot. */
final class LevelTemplates {
	private LevelTemplates() {
	}

	static LevelPiece piece(String template) {
		MinecraftServer server = LevelHost.server();
		if (server == null) throw new IllegalArgumentException("Vanilla structure templates need a running server");
		Identifier id = Identifier.tryParse(template == null ? "" : template.strip());
		if (id == null) throw new IllegalArgumentException("Invalid structure template id " + template);
		StructureTemplate found = server.getStructureTemplateManager().get(id).orElseThrow(() ->
				new IllegalArgumentException("No structure template " + template + " (e.g. minecraft:igloo/top, "
						+ "minecraft:village/plains/houses/plains_small_house_1)"));
		Vec3i size = found.getSize();
		if (size.getX() < 1 || size.getY() < 1 || size.getZ() < 1) throw new IllegalArgumentException("Structure template " + template + " is empty");
		LevelPiece piece = LevelPiece.size(size.getX(), size.getY(), size.getZ());
		CompoundTag saved = found.save(new CompoundTag());
		var blocks = server.registryAccess().lookupOrThrow(Registries.BLOCK);
		ListTag paletteTag = saved.getListOrEmpty("palette");
		if (paletteTag.isEmpty()) paletteTag = saved.getListOrEmpty("palettes").getListOrEmpty(0);
		List<String> palette = new ArrayList<>();
		for (int index = 0; index < paletteTag.size(); index++) {
			BlockState state = NbtUtils.readBlockState(blocks, paletteTag.getCompoundOrEmpty(index));
			palette.add(state.is(Blocks.STRUCTURE_VOID) ? null : BlockStateParser.serialize(state));
		}
		ListTag blockList = saved.getListOrEmpty("blocks");
		for (int index = 0; index < blockList.size(); index++) {
			CompoundTag block = blockList.getCompoundOrEmpty(index);
			ListTag pos = block.getListOrEmpty("pos");
			int x = pos.getIntOr(0, 0), y = pos.getIntOr(1, 0), z = pos.getIntOr(2, 0);
			int state = block.getIntOr("state", 0);
			if (state < 0 || state >= palette.size() || palette.get(state) == null) continue;
			String reference = palette.get(state);
			CompoundTag nbt = block.getCompoundOrEmpty("nbt");
			if (reference.startsWith("minecraft:jigsaw")) {
				reference = nbt.getStringOr("final_state", "minecraft:air");
				if (reference.equals("minecraft:structure_void")) continue;
			}
			String loot = nbt.getStringOr("LootTable", "");
			if (!loot.isEmpty()) piece.container(x, y, z, reference, loot);
			else piece.set(x, y, z, reference);
		}
		return piece;
	}
}
