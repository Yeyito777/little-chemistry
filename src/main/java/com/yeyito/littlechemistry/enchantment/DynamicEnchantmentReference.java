package com.yeyito.littlechemistry.enchantment;

import com.google.gson.GsonBuilder;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.enchantment.Enchantment;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Writes every vanilla enchantment as its datapack JSON under {@code reference/enchantments/} for the model to read. */
public final class DynamicEnchantmentReference {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(com.yeyito.littlechemistry.LittleChemistry.MOD_ID);
	private DynamicEnchantmentReference() {
	}

	public static void export(Path workspaceRoot) {
		RegistryAccess access = DynamicEnchantments.serverRegistries();
		if (access == null) return;
		Path directory = workspaceRoot.resolve("reference/enchantments");
		var gson = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
		var ops = RegistryOps.create(JsonOps.INSTANCE, access);
		try {
			Files.createDirectories(directory);
			for (var holder : access.lookupOrThrow(Registries.ENCHANTMENT).listElements().toList()) {
				if (DynamicEnchantments.slotOf(holder) >= 0) continue;
				var encoded = Enchantment.DIRECT_CODEC.encodeStart(ops, holder.value()).result();
				if (encoded.isEmpty()) continue;
				var id = holder.key().identifier();
				Files.writeString(directory.resolve(id.getNamespace() + "_" + id.getPath().replace('/', '_') + ".json"),
						gson.toJson(encoded.get()), StandardCharsets.UTF_8);
			}
		} catch (IOException | RuntimeException error) {
			LOGGER.warn("Could not export vanilla enchantment references", error);
		}
	}
}
