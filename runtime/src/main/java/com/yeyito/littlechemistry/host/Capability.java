package com.yeyito.littlechemistry.host;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * What a host lets the AI make. The first group are result kinds (what one generation job produces); the rest are
 * optional capabilities any result may add. Each maps to the authoring contract(s) the model reads, so a host's jobs
 * see only the contracts it allows, and {@code verify} refuses results that use anything else.
 */
public enum Capability {
	ITEM(List.of("item:ordinary"), "item.md"),
	BLOCK(List.of("block:ordinary"), "block.md"),
	STORAGE(List.of("item:storage", "block:storage"), "storage.md"),
	PROJECTILE_WEAPON(List.of("item:projectile_weapon"), "projectile-weapon.md"),
	FLUID(List.of("item:fluid"), "fluid.md"),
	ENCHANTMENT(List.of("item:enchantment"), "enchantment.md"),
	WORKSTATION(List.of("workstation:workstation"), "workstation.md"),
	ARMOR(List.of("helmet:armor", "chestplate:armor", "leggings:armor", "boots:armor"), "armor.md"),
	ENTITY(List.of("entity:entity"), "entity.md"),
	/** Answering a recipe with an item that already exists instead of inventing one (recipe jobs). */
	REUSE_EXISTING(List.of("existing"), "existing.md", "alternates.md"),

	/** Java that hooks any Minecraft method of the running game. */
	LIVE("live.md"),
	SOUNDS("sounds.md"),
	EFFECTS("effects.md"),
	PLAYERS("players.md"),
	SCREENS("screens.md"),
	SCREEN_FX("screen-fx.md"),
	RENDER_FX("renderfx.md"),
	CREATURES("creatures.md"),
	/** Characters players talk to: the NPC chat, its Talk key and {@code lcnpc} commands. */
	NPC("npc.md"),
	WORLDGEN("worldgen.md"),
	/** Generated dimensions (realms), their rules, links and arrival. */
	REALM("dimension.md"),
	/** Per-realm atmosphere: sound beds, stingers, fog, darkness, music. */
	AMBIENCE("atmosphere.md"),
	/** Realm terrain from generated Java chunk generators. */
	LEVEL_GENERATOR("levelgen.md"),
	WEATHER("weather.md"),
	/** Villager trades and professions, loot, advancements. */
	PROGRESSION("progression.md"),
	/** Quests and chains on top of {@link #PROGRESSION}: the quest log, its key and the quest commands. */
	QUESTS("quests.md"),
	TRAITS("traits.md"),
	/** Named modifiers on mobs, players, and items, and rule vocabulary for effects. */
	MODIFIERS("modifiers.md"),
	TRANSPORT("transport.md"),
	/** Plain generated blocks with named states (cheap, pooled, generator-addressable). */
	PLAIN_BLOCK("plain-blocks.md"),
	CONNECTIONS("connections.md"),
	BLOCK_RIG("block-rig.md"),
	ART("art.md"),
	/** Checking models and textures with the cube tool (preview writes them as a resource pack). */
	CUBE("cube.md"),
	HELD_MODEL("held-model.md"),
	PARTICLES("particles.md"),
	ABILITIES("abilities.md");

	private final List<String> results;
	private final List<String> contracts;

	Capability(List<String> results, String... contracts) {
		this.results = results;
		this.contracts = List.of(contracts);
	}

	Capability(String contract) {
		this(List.of(), contract);
	}

	/** {@code kind:capability} result selections this enables (e.g. {@code block:storage}); empty for add-ons. */
	public List<String> results() {
		return results;
	}

	/** Contract files ({@code reference/contracts/<file>}) this enables. */
	public List<String> contracts() {
		return contracts;
	}

	public boolean resultKind() {
		return !results.isEmpty();
	}

	/** Everything: what Little Chemistry offers. */
	public static Set<Capability> all() {
		return EnumSet.allOf(Capability.class);
	}

	/** Every optional add-on, without result kinds. */
	public static Set<Capability> addOns() {
		EnumSet<Capability> addOns = EnumSet.noneOf(Capability.class);
		for (Capability capability : values()) if (!capability.resultKind()) addOns.add(capability);
		return addOns;
	}
}
