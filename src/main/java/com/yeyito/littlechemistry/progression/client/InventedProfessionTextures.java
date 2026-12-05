package com.yeyito.littlechemistry.progression.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.progression.DynamicProfession;
import com.yeyito.littlechemistry.progression.ProgressionIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Robes for invented professions, painted at runtime onto the villager model's 64x64 layout (the knee-length jacket,
 * sleeves, and folded arms) in the profession's robe colour with a trim hem, front seam, and belt, and registered as
 * one texture per colour pair. Nothing is shipped or reloaded.
 */
public final class InventedProfessionTextures {
	private static final Map<Long, Identifier> REGISTERED = new HashMap<>();
	private static final DynamicProfession FALLBACK = DynamicProfession.of("Villager");

	private InventedProfessionTextures() {
	}

	/** The robe texture for a villager working for {@code owner} (a plain robe when unknown). */
	public static Identifier texture(@Nullable String owner) {
		DynamicProfession profession = owner == null ? null : ProgressionIndex.current().professions().get(owner);
		if (profession == null) profession = FALLBACK;
		long key = (long) profession.robeColor() << 24 | profession.trimColor();
		Identifier id = REGISTERED.get(key);
		if (id != null) return id;
		id = LittleChemistry.id("textures/entity/villager/profession/invented_" + Long.toHexString(key) + ".png");
		NativeImage image = new NativeImage(NativeImage.Format.RGBA, 64, 64, true);
		int[] pixels = com.yeyito.littlechemistry.progression.ProgressionRobe.paint(profession.robeColor(), profession.trimColor());
		for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) image.setPixel(x, y, pixels[y * 64 + x]);
		Identifier label = id;
		Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(label::toString, image));
		REGISTERED.put(key, id);
		return id;
	}

	static void clear(Minecraft client) {
		for (Identifier id : REGISTERED.values()) client.execute(() -> client.getTextureManager().release(id));
		REGISTERED.clear();
	}
}
