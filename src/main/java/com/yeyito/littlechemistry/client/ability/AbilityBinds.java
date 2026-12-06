package com.yeyito.littlechemistry.client.ability;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.ability.AbilityClientState;
import com.yeyito.littlechemistry.ability.AbilityIndex;
import com.yeyito.littlechemistry.ability.AbilityPlayerState;
import com.yeyito.littlechemistry.ability.AbilityPresence;
import com.yeyito.littlechemistry.ability.AbilityServer;
import com.yeyito.littlechemistry.ability.DynamicAbility;
import com.yeyito.littlechemistry.ability.DynamicAbilitySpec;
import com.yeyito.littlechemistry.ability.binds.AbilityBind;
import com.yeyito.littlechemistry.ability.binds.AbilityBindResolver;
import com.yeyito.littlechemistry.ability.binds.AbilityBindStore;
import com.yeyito.littlechemistry.client.ClientCatalogSync;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.network.AbilityInputPayload;
import com.yeyito.littlechemistry.network.AbilityKeyPayload;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Per-ability key bindings on the client. Each ability ({@code content:id}) has its own binding: by default the
 * Little Chemistry slot key its definition names (Ability 1-4 in Controls, Z/H/J/K unless rebound there; none for
 * use-only abilities), or whatever the player set in the Ability Keys screen (any key or mouse button, optionally
 * with Shift/Ctrl/Alt, or nothing). Bindings are saved per server in {@code config/little-chemistry/ability-binds.json}
 * and dropped when that server's catalog no longer has the ability.
 *
 * <p>A press in the world fires at most one ability: {@link AbilityBindResolver} picks it among the abilities the
 * player has right now, and the server gets that ability by name ({@link AbilityInputPayload}). Against a server
 * without per-ability input (6.1.0), the slot keys keep working as before and a rebound ability sends its default slot.</p>
 */
public final class AbilityBinds {
	private static final String FILE = "ability-binds.json";
	private static AbilityBindStore store;
	/** Pressed input name -> the ability that press fired, so the release reaches the same ability. */
	private static final Map<String, String> PRESSED = new HashMap<>();
	private static int revision;

	private AbilityBinds() {
	}

	/** Bumped on every binding change (screens and caches compare it). */
	public static int revision() {
		return revision;
	}

	static synchronized AbilityBindStore store() {
		if (store == null) store = load();
		return store;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("little-chemistry").resolve(FILE);
	}

	private static AbilityBindStore load() {
		Path path = path();
		try {
			if (Files.isRegularFile(path)) return AbilityBindStore.fromJson(Files.readString(path, StandardCharsets.UTF_8));
		} catch (Exception error) {
			LittleChemistry.LOGGER.warn("Could not read ability key bindings from {}", path, error);
		}
		return new AbilityBindStore();
	}

	private static void save() {
		revision++;
		Path path = path();
		try {
			Files.createDirectories(path.getParent());
			Path temporary = path.resolveSibling(FILE + ".tmp");
			Files.writeString(temporary, store().toJson(), StandardCharsets.UTF_8);
			Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException error) {
			LittleChemistry.LOGGER.warn("Could not save ability key bindings to {}", path, error);
		}
	}

	/** The catalog's server id, or null before a catalog arrived. */
	static String server() {
		UUID server = ClientCatalogSync.activeServer();
		return server == null ? null : server.toString();
	}

	/** Players may bind abilities that have a default key or fire on use; behavior-only ones stay internal. */
	public static boolean bindable(DynamicAbility ability) {
		return AbilityServer.bindable(ability);
	}

	/** The binding an ability has when the player never changed it. */
	public static AbilityBind defaultBind(DynamicAbility ability) {
		int slot = ability.key();
		if (slot < 1 || slot > AbilityClient.KEYS.length) return AbilityBind.UNBOUND;
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(AbilityClient.KEYS[slot - 1]);
		return key.equals(InputConstants.UNKNOWN) ? AbilityBind.UNBOUND : AbilityBind.of(key.getName());
	}

	/** The player's own binding, or null when it uses the default. */
	public static AbilityBind override(String ability) {
		String server = server();
		return server == null ? null : store().get(server, ability);
	}

	public static AbilityBind effective(AbilityIndex.AbilityEntry entry) {
		if (!bindable(entry.ability())) return AbilityBind.UNBOUND;
		AbilityBind own = override(entry.key());
		return own != null ? own : defaultBind(entry.ability());
	}

	public static boolean isDefault(AbilityIndex.AbilityEntry entry) {
		return override(entry.key()) == null;
	}

	public static void set(AbilityIndex.AbilityEntry entry, AbilityBind bind) {
		String server = server();
		if (server == null) return;
		release(entry.key());
		// Picking exactly the default binding returns to "default" so it follows the slot key in Controls.
		if (bind.equals(defaultBind(entry.ability()))) store().reset(server, entry.key());
		else store().set(server, entry.key(), bind);
		save();
	}

	public static void reset(AbilityIndex.AbilityEntry entry) {
		String server = server();
		if (server == null) return;
		release(entry.key());
		if (store().reset(server, entry.key())) save();
	}

	public static void resetAll() {
		String server = server();
		if (server == null) return;
		boolean changed = false;
		for (AbilityIndex.AbilityEntry entry : AbilityIndex.current().abilities()) {
			changed |= store().reset(server, entry.key());
		}
		releaseAll();
		if (changed) save();
	}

	/** The server's catalog changed: forget bindings of abilities it no longer has. */
	public static void catalogApplied(UUID server, List<DynamicContentDefinition> definitions) {
		if (server == null) return;
		Set<String> existing = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicAbilitySpec spec = definition.abilities();
			if (spec == null) continue;
			for (DynamicAbility ability : spec.abilities()) existing.add(definition.name() + ":" + ability.id());
		}
		synchronized (AbilityBinds.class) {
			if (store().prune(server.toString(), existing)) save();
		}
	}

	/** Every bindable ability's effective binding, in catalog order. */
	public static Map<String, AbilityBind> effectiveAll(AbilityIndex index) {
		Map<String, AbilityBind> binds = new LinkedHashMap<>();
		for (AbilityIndex.AbilityEntry entry : index.abilities()) {
			if (bindable(entry.ability())) binds.put(entry.key(), effective(entry));
		}
		return binds;
	}

	/** Vanilla and Little Chemistry key mappings on the same input (the four slot keys excepted: abilities stand for them). */
	public static List<Component> mappingClashes(AbilityBind bind) {
		if (bind.unbound()) return List.of();
		List<Component> names = new ArrayList<>();
		Minecraft client = Minecraft.getInstance();
		for (KeyMapping mapping : client.options.keyMappings) {
			if (isSlotKey(mapping) || mapping.isUnbound()) continue;
			if (KeyMappingHelper.getBoundKeyOf(mapping).getName().equals(bind.input())) {
				names.add(Component.translatable(mapping.getName()));
			}
		}
		return names;
	}

	private static boolean isSlotKey(KeyMapping mapping) {
		for (KeyMapping slot : AbilityClient.KEYS) {
			if (slot == mapping) return true;
		}
		return false;
	}

	/** Full label, e.g. {@code Shift + Z} or {@code Mouse Button 4}. */
	public static Component label(AbilityBind bind) {
		if (bind.unbound()) return InputConstants.UNKNOWN.getDisplayName();
		InputConstants.Key key = InputConstants.getKey(bind.input());
		return Component.literal(bind.modifierPrefix(false)).append(key.getDisplayName());
	}

	/** At most a few characters for the ability bar: {@code Z}, {@code ⇧Z}, {@code M4}. */
	public static String shortLabel(AbilityBind bind) {
		if (bind.unbound()) return "";
		InputConstants.Key key = InputConstants.getKey(bind.input());
		String base;
		if (key.getType() == InputConstants.Type.MOUSE) {
			base = "M" + key.getValue();
		} else {
			String name = key.getDisplayName().getString();
			base = name.length() <= 2 ? name.toUpperCase(Locale.ROOT) : name.substring(0, 1).toUpperCase(Locale.ROOT);
		}
		return bind.modifierPrefix(true) + base;
	}

	/** Minecraft modifier bits of the key or mouse event being handled now; -1 outside one. */
	private static int eventModifiers = -1;

	/** Called first for every key and mouse button event (with its own modifier bits). */
	public static void eventModifiers(int bits) {
		int held = 0;
		if ((bits & InputConstants.MOD_SHIFT) != 0) held |= AbilityBind.SHIFT;
		if ((bits & InputConstants.MOD_CONTROL) != 0) held |= AbilityBind.CTRL;
		if ((bits & InputConstants.MOD_ALT) != 0) held |= AbilityBind.ALT;
		eventModifiers = held;
	}

	/** Modifiers held with the current press: the event's own, else the keyboard's state now. */
	public static int heldModifiers() {
		if (eventModifiers >= 0) return eventModifiers;
		int held = 0;
		if (InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT)) {
			held |= AbilityBind.SHIFT;
		}
		if (InputConstants.isKeyDown(InputConstants.KEY_LCONTROL) || InputConstants.isKeyDown(InputConstants.KEY_RCONTROL)) {
			held |= AbilityBind.CTRL;
		}
		if (InputConstants.isKeyDown(InputConstants.KEY_LALT) || InputConstants.isKeyDown(InputConstants.KEY_RALT)) {
			held |= AbilityBind.ALT;
		}
		return held;
	}

	/** A key or mouse button went down in the world (from {@code KeyMapping.click}). */
	public static void pressed(InputConstants.Key key) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.gui.screen() != null || key.equals(InputConstants.UNKNOWN)) return;
		String input = key.getName();
		if (PRESSED.containsKey(input)) return;
		AbilityIndex index = AbilityIndex.current();
		if (index.isEmpty()) return;
		int held = heldModifiers();
		eventModifiers = -1;
		List<AbilityIndex.AbilityEntry> matching = new ArrayList<>();
		for (AbilityIndex.AbilityEntry entry : index.abilities()) {
			if (bindable(entry.ability()) && effective(entry).matches(input, held)) matching.add(entry);
		}
		if (matching.isEmpty()) return;
		AbilityPresence presence = AbilityPresence.of(client.player);
		AbilityPlayerState state = AbilityClientState.state();
		long now = AbilityClientState.now();
		List<AbilityBindResolver.Candidate> candidates = new ArrayList<>();
		Map<String, AbilityIndex.AbilityEntry> byKey = new HashMap<>();
		for (AbilityIndex.AbilityEntry entry : matching) {
			if (!AbilityServer.active(entry, presence, state, now)) continue;
			byKey.put(entry.key(), entry);
			candidates.add(new AbilityBindResolver.Candidate(entry.key(), effective(entry),
					AbilityServer.priority(entry, presence), index.abilities().indexOf(entry), ready(index, entry, state, now)));
		}
		AbilityBindResolver.Candidate pick = AbilityBindResolver.pick(candidates, input, held);
		if (pick == null) return;
		PRESSED.put(input, pick.ability());
		send(byKey.get(pick.ability()), true);
	}

	/** A key or mouse button went up (from {@code KeyMapping.set}). */
	public static void released(InputConstants.Key key) {
		String ability = PRESSED.remove(key.getName());
		if (ability != null) sendRelease(ability);
	}

	/** Every key was released (a screen opened, focus lost, disconnect). */
	public static void releaseAll() {
		if (PRESSED.isEmpty()) return;
		List<String> abilities = new ArrayList<>(PRESSED.values());
		PRESSED.clear();
		for (String ability : abilities) sendRelease(ability);
	}

	/** Disconnect: nothing to tell the server. */
	static void forgetPressed() {
		PRESSED.clear();
	}

	private static void release(String ability) {
		if (PRESSED.values().removeIf(ability::equals)) sendRelease(ability);
	}

	private static void sendRelease(String ability) {
		AbilityIndex.AbilityEntry entry = AbilityIndex.current().ability(ability);
		if (entry != null) send(entry, false);
		else {
			AbilityClientState.setAbilityHeld(ability, false);
			if (ClientPlayNetworking.canSend(AbilityInputPayload.TYPE)) {
				ClientPlayNetworking.send(AbilityInputPayload.ability(ability, false));
			}
		}
	}

	private static boolean ready(AbilityIndex index, AbilityIndex.AbilityEntry entry, AbilityPlayerState state, long now) {
		if (state.cooldownRemaining(entry.key(), now) > 0) return false;
		for (var cost : entry.ability().costs().entrySet()) {
			String meterKey = DynamicAbilitySpec.qualify(entry.owner().name(), cost.getKey());
			AbilityIndex.MeterEntry meter = index.meter(meterKey);
			if (meter == null || state.meter(meterKey, meter.meter()) + 1.0E-9 < cost.getValue()) return false;
		}
		return true;
	}

	private static void send(AbilityIndex.AbilityEntry entry, boolean down) {
		AbilityClientState.setAbilityHeld(entry.key(), down);
		if (ClientPlayNetworking.canSend(AbilityInputPayload.TYPE)) {
			ClientPlayNetworking.send(AbilityInputPayload.ability(entry.key(), down));
			return;
		}
		// A 6.1.0 server only knows slots. The slot keys themselves still send their slot (AbilityClient), so only an
		// ability the player moved to another input sends its default slot here.
		int slot = entry.ability().key();
		if (slot > 0 && !isDefault(entry) && ClientPlayNetworking.canSend(AbilityKeyPayload.TYPE)) {
			ClientPlayNetworking.send(new AbilityKeyPayload(slot, down));
		}
	}

	/** Whether the server takes per-ability input (otherwise slot keys are sent as in 6.1.0). */
	static boolean perAbilityServer() {
		return ClientPlayNetworking.canSend(AbilityInputPayload.TYPE);
	}
}
