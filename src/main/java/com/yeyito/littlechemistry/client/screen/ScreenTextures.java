package com.yeyito.littlechemistry.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * GPU copies of screen and display textures, uploaded on first use and released when the catalog is replaced (a
 * re-invented or deleted content's pictures never linger). Lookups are identity-keyed: one map read per draw.
 */
public final class ScreenTextures {
	private static final Map<DynamicTextureSpec, Identifier> TEXTURES = new IdentityHashMap<>();
	private static final Identifier MISSING = LittleChemistry.id("screen/missing");
	private static List<DynamicContentDefinition> catalog;
	private static int serial;

	private ScreenTextures() {
	}

	/** The texture's id, uploading it now if needed; null if it cannot be uploaded. */
	public static Identifier get(DynamicTextureSpec texture) {
		Minecraft client = Minecraft.getInstance();
		List<DynamicContentDefinition> current = DynamicContentCatalog.definitions();
		if (current != catalog) {
			clear(client);
			catalog = current;
		}
		Identifier id = TEXTURES.get(texture);
		if (id != null) return id == MISSING ? null : id;
		try {
			int[] argb = texture.argb();
			NativeImage image = new NativeImage(texture.width(), texture.height(), false);
			for (int y = 0; y < texture.height(); y++) {
				for (int x = 0; x < texture.width(); x++) image.setPixel(x, y, argb[y * texture.width() + x]);
			}
			id = LittleChemistry.id("screen/" + serial++);
			client.getTextureManager().register(id, new DynamicTexture(() -> "Little Chemistry screen", image));
			TEXTURES.put(texture, id);
			return id;
		} catch (RuntimeException error) {
			LittleChemistry.LOGGER.warn("Could not upload a screen texture", error);
			TEXTURES.put(texture, MISSING);
			return null;
		}
	}

	public static void clear(Minecraft client) {
		for (Identifier id : TEXTURES.values()) {
			if (id == MISSING) continue;
			try {
				client.getTextureManager().release(id);
			} catch (Throwable error) {
				LittleChemistry.LOGGER.warn("Could not release screen texture {}", id, error);
			}
		}
		TEXTURES.clear();
	}
}
