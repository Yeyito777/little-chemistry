package com.yeyito.littlechemistry.client.hud;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.ability.AbilityIndex;
import com.yeyito.littlechemistry.ability.DynamicAbilitySpec;
import com.yeyito.littlechemistry.ability.DynamicHudElement;
import com.yeyito.littlechemistry.ability.HudPainter;
import com.yeyito.littlechemistry.ability.layout.HudLayoutStore;
import com.yeyito.littlechemistry.ability.layout.HudPlacement;
import com.yeyito.littlechemistry.ability.layout.HudRect;
import com.yeyito.littlechemistry.client.ClientCatalogSync;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The player's HUD layout on the client: where they moved, scaled or hid each Little Chemistry HUD element (generated
 * meters, bars, labels, icons; the ability bar; the vehicle line), saved per server in
 * {@code config/little-chemistry/hud-layout.json} and dropped when the server's catalog no longer has the element.
 * Without a layout for the current server the HUD draws exactly as before (no arranger at all).
 */
public final class HudLayouts {
	private static final String FILE = "hud-layout.json";
	private static HudLayoutStore store;
	private static final Map<DynamicHudElement, String> KEYS = new IdentityHashMap<>();
	private static AbilityIndex keysFor;
	/** Boxes drawn this frame while the editor is open. */
	private static final List<Drawn> DRAWN = new ArrayList<>();
	private static final List<Drawn> LAST_FRAME = new ArrayList<>();
	private static boolean editing;
	private static boolean extraPushed;
	private static UUID serverId;
	private static String serverKey;
	private static final Arranger ARRANGER = new Arranger();

	private HudLayouts() {
	}

	/** One element as drawn: {@code owner} is the content name, or null for Little Chemistry's own parts. */
	public record Drawn(String key, String owner, HudRect box, int naturalWidth, int naturalHeight, boolean hidden) {
	}

	static synchronized HudLayoutStore store() {
		if (store == null) store = load();
		return store;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("little-chemistry").resolve(FILE);
	}

	private static HudLayoutStore load() {
		Path path = path();
		try {
			if (Files.isRegularFile(path)) return HudLayoutStore.fromJson(Files.readString(path, StandardCharsets.UTF_8));
		} catch (Exception error) {
			LittleChemistry.LOGGER.warn("Could not read the HUD layout from {}", path, error);
		}
		return new HudLayoutStore();
	}

	static synchronized void save() {
		Path path = path();
		try {
			Files.createDirectories(path.getParent());
			Path temporary = path.resolveSibling(FILE + ".tmp");
			Files.writeString(temporary, store().toJson(), StandardCharsets.UTF_8);
			Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException error) {
			LittleChemistry.LOGGER.warn("Could not save the HUD layout to {}", path, error);
		}
	}

	/** The catalog's server id, or null before a catalog arrived. */
	static String server() {
		UUID server = ClientCatalogSync.activeServer();
		if (server == null) return null;
		if (!server.equals(serverId)) {
			serverKey = server.toString();
			serverId = server;
		}
		return serverKey;
	}

	static HudPlacement placement(String key) {
		String server = server();
		return server == null ? null : store().get(server, key);
	}

	static void set(String key, HudPlacement placement) {
		String server = server();
		if (server != null) store().set(server, key, placement);
	}

	static void reset(String key) {
		String server = server();
		if (server != null && store().reset(server, key)) save();
	}

	static void resetAll() {
		String server = server();
		if (server != null && store().resetAll(server)) save();
	}

	static void setEditing(boolean value) {
		editing = value;
		DRAWN.clear();
		LAST_FRAME.clear();
	}

	public static boolean editing() {
		return editing;
	}

	/** What the HUD drew in the last complete frame (the editor's hit boxes). */
	static List<Drawn> drawn() {
		return LAST_FRAME;
	}

	/** The HUD finished this frame (the editor draws after it): its boxes become the editor's. */
	static List<Drawn> frameDone() {
		LAST_FRAME.clear();
		LAST_FRAME.addAll(DRAWN);
		DRAWN.clear();
		return LAST_FRAME;
	}

	/** The arranger for this frame's HUD, or null when this server has no layout and nothing is being edited. */

	public static HudPainter.Arranger arranger() {
		if (editing) {
			ARRANGER.placements = null;
			return ARRANGER;
		}
		String server = server();
		Map<String, HudPlacement> placements = server == null ? Map.of() : store().placements(server);
		if (placements.isEmpty()) return null;
		ARRANGER.placements = placements;
		return ARRANGER;
	}

	/** The layout key of a generated HUD piece (content + its index in that content's HUD list), or null. */
	public static String key(HudPainter.Piece piece) {
		if (piece == null) return HudLayoutStore.ABILITY_BAR;
		AbilityIndex index = AbilityIndex.current();
		if (keysFor != index) {
			KEYS.clear();
			keysFor = index;
		}
		String key = KEYS.get(piece.element());
		if (key == null) {
			DynamicContentDefinition definition = index.owner(piece.owner());
			if (definition == null || definition.abilities() == null) return null;
			List<DynamicHudElement> hud = definition.abilities().hud();
			for (int i = 0; i < hud.size(); i++) {
				if (hud.get(i) == piece.element()) {
					key = HudLayoutStore.elementKey(piece.owner(), i, piece.element().kind().serializedName());
					break;
				}
			}
			if (key == null) return null;
			KEYS.put(piece.element(), key);
		}
		return key;
	}

	/** Every element key the catalog defines (for pruning). */
	static Set<String> keys(List<DynamicContentDefinition> definitions) {
		Set<String> keys = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicAbilitySpec spec = definition.abilities();
			if (spec == null) continue;
			List<DynamicHudElement> hud = spec.hud();
			for (int i = 0; i < hud.size(); i++) {
				keys.add(HudLayoutStore.elementKey(definition.name(), i, hud.get(i).kind().serializedName()));
			}
		}
		return keys;
	}

	/** The server's catalog changed: forget layouts of elements it no longer has. */
	public static void catalogApplied(UUID server, List<DynamicContentDefinition> definitions) {
		if (server == null) return;
		Set<String> existing = keys(definitions);
		synchronized (HudLayouts.class) {
			if (store().prune(server.toString(), existing)) save();
		}
	}

	/**
	 * Starts drawing one of Little Chemistry's own HUD parts whose natural box is {@code natural}: moves and scales the
	 * drawing to where the player put it. Returns false when the part is hidden (draw nothing, no {@link #end}).
	 */
	public static boolean begin(GuiGraphicsExtractor graphics, String key, HudRect natural) {
		extraPushed = false;
		HudPlacement placement = editing || arranger() != null ? placement(key) : null;
		boolean hidden = placement != null && placement.hidden();
		if (hidden && !editing) return false;
		HudRect box = natural;
		if (placement != null && placement.moved()) {
			box = placement.resolve(natural.w(), natural.h(), graphics.guiWidth(), graphics.guiHeight());
			float scale = box.w() / (float) natural.w();
			graphics.pose().pushMatrix();
			graphics.pose().translate(box.x(), box.y());
			graphics.pose().scale(scale, scale);
			graphics.pose().translate(-natural.x(), -natural.y());
			extraPushed = true;
		}
		if (editing) DRAWN.add(new Drawn(key, null, box, natural.w(), natural.h(), hidden));
		return true;
	}

	public static void end(GuiGraphicsExtractor graphics) {
		if (extraPushed) graphics.pose().popMatrix();
		extraPushed = false;
	}

	private static final class Arranger implements HudPainter.Arranger {
		/** This frame's placements; null while editing (they change under the editor, so read them live). */
		private Map<String, HudPlacement> placements;

		private HudPlacement placement(HudPainter.Piece piece) {
			String key = key(piece);
			if (key == null) return null;
			return placements != null ? placements.get(key) : HudLayouts.placement(key);
		}

		@Override
		public HudRect placed(HudPainter.Piece piece, int w, int h, int width, int height) {
			HudPlacement placement = placement(piece);
			return placement == null || !placement.moved() ? null : placement.resolve(w, h, width, height);
		}

		@Override
		public boolean hidden(HudPainter.Piece piece) {
			HudPlacement placement = placement(piece);
			return placement != null && placement.hidden();
		}

		@Override
		public boolean editing() {
			return editing;
		}

		@Override
		public void drawn(HudPainter.Piece piece, HudRect box, int naturalWidth, int naturalHeight, boolean hidden) {
			String key = key(piece);
			if (key != null) DRAWN.add(new Drawn(key, piece == null ? null : piece.owner(), box, naturalWidth, naturalHeight,
					hidden));
		}
	}
}
