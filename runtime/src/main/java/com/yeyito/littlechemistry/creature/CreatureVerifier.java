package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.runtime.Engine;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicEntityMovement;
import com.yeyito.littlechemistry.content.DynamicRegistryAccess;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.sound.DynamicSound;
import com.yeyito.littlechemistry.worldgen.DynamicMobSpawn;
import com.yeyito.littlechemistry.worldgen.DynamicSpawnPlacement;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

import java.util.ArrayList;
import java.util.List;

/** {@code verify} checks of creature mechanics and vehicle fuel tags against the running game; all problems at once. */
public final class CreatureVerifier {
	private CreatureVerifier() {
	}

	public static void validate(GeneratedContentSpec generated, String ownName) {
		List<String> problems = problems(generated, ownName);
		if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("; ", problems));
	}

	static List<String> problems(GeneratedContentSpec generated, String ownName) {
		List<String> problems = new ArrayList<>();
		var entity = generated.entity();
		if (entity.vehicle() != null && entity.vehicle().fuel() != null) {
			for (Identifier tag : entity.vehicle().fuel().tags().keySet()) {
				if (BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, tag)).isEmpty()) {
					problems.add("Unknown vehicle fuel item tag #" + tag);
				}
			}
		}
		DynamicCreatureSpec spec = entity.creature();
		boolean isBoss = spec != null && spec.boss() != null;
		float max = com.yeyito.littlechemistry.content.DynamicEntityProperties.MAX_SIZE;
		if (!isBoss && (entity.width() > max || entity.height() > max)) {
			problems.add("Width and height are at most " + (int) max + " blocks (bosses up to 16: withBoss)");
		}
		if (spec == null) return problems;
		if (spec.taming() != null) items(spec.taming().items(), ownName, "Taming", problems);
		if (spec.breeding() != null) items(spec.breeding().items(), ownName, "Breeding", problems);
		if (spec.mount() != null && spec.mount().ownerOnly() && spec.taming() == null) {
			problems.add("An ownerOnly mount needs taming (withTaming) so it can have an owner");
		}
		var damageTypes = DynamicRegistryAccess.serverOrCurrent() == null ? null
				: DynamicRegistryAccess.serverOrCurrent().lookup(Registries.DAMAGE_TYPE).orElse(null);
		for (String key : spec.immuneTo()) {
			if (damageTypes == null) break;
			boolean tag = key.startsWith("#");
			Identifier id = Identifier.tryParse(tag ? key.substring(1) : key);
			if (id == null) continue;
			boolean known = tag ? damageTypes.get(TagKey.create(Registries.DAMAGE_TYPE, id)).isPresent()
					: damageTypes.get(ResourceKey.create(Registries.DAMAGE_TYPE, id)).isPresent();
			if (!known) problems.add("Unknown damage " + (tag ? "type tag " : "type ") + key);
		}
		if (spec.boss() != null) {
			DynamicBossSpec boss = spec.boss();
			List<String> music = new ArrayList<>();
			if (boss.music() != null) music.add(boss.music());
			for (DynamicBossPhase phase : boss.phases()) {
				if (phase.music() != null) music.add(phase.music());
				if (phase.minions() != null) minion(phase.minions().entity(), ownName, problems);
			}
			for (String reference : music) {
				if (DynamicBossSpec.VANILLA_MUSIC.equals(reference)) continue;
				DynamicSound sound = generated.sounds().stream().filter(s -> s.id().equals(reference)).findFirst()
						.orElse(null);
				if (sound == null) {
					problems.add("Boss music '" + reference + "' is not one of this entity's sounds (sounds.md) or \"boss\"");
				} else if (!sound.recipe().loop()) {
					problems.add("Boss music '" + reference + "' needs \"loop\": true");
				}
			}
		}
		if (generated.worldgen() != null && entity.movement() == DynamicEntityMovement.SWIMMING) {
			for (DynamicMobSpawn spawn : generated.worldgen().spawns()) {
				if (spawn.placement() != DynamicSpawnPlacement.WATER && entity.style() != DynamicMovementStyle.AMPHIBIOUS) {
					problems.add("A " + entity.style().serializedName() + " spawns in WATER, not "
							+ spawn.placement().serializedName());
				}
			}
		}
		return problems;
	}

	private static void items(List<DynamicItemMatcher> items, String ownName, String what, List<String> problems) {
		for (DynamicItemMatcher matcher : items) {
			String problem = matcher.problem(ownName);
			if (problem != null) problems.add(what + ": " + problem);
		}
	}

	private static void minion(Identifier id, String ownName, List<String> problems) {
		if (Engine.NAMESPACE.equals(id.getNamespace())) {
			if (id.getPath().equals(ownName)) {
				problems.add("A boss cannot summon itself as a minion");
				return;
			}
			var definition = DynamicContentCatalog.find(id.getPath());
			if (definition == null || definition.type() != DynamicContentType.ENTITY) {
				problems.add("Unknown minion " + id + " (use an existing invented entity or a vanilla mob id)");
			} else if (definition.entity().creature() != null && definition.entity().creature().boss() != null) {
				problems.add("Minion " + id + " is itself a boss");
			}
			return;
		}
		var type = BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
		if (type == null) {
			problems.add("Unknown minion entity " + id);
		} else if (!DefaultAttributes.hasSupplier(type) || !type.canSummon()) {
			problems.add("Minion " + id + " must be a summonable living mob");
		}
	}
}
