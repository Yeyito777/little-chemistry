package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Set;

/** Respawn targets of {@link DynamicRealmRules#respawn}: where a player who died in a level with rules comes back. */
public final class RealmRespawns {
	private RealmRespawns() {
	}

	/** The respawn of a dead {@code player} under its level's rules, or null for vanilla (bed, anchor, world spawn). */
	public static @Nullable TeleportTransition respawn(ServerPlayer player, TeleportTransition.PostTeleportTransition post) {
		if (!player.isDeadOrDying() || !(player.level() instanceof ServerLevel died)) return null;
		DynamicRealmRules rules = RealmRulesEngine.rules(died);
		if (rules == null || rules.respawn() == null) return null;
		try {
			return switch (rules.respawn()) {
				case "world_spawn" -> {
					ServerLevel overworld = died.getServer().overworld();
					BlockPos spawn = overworld.getRespawnData().pos();
					Vec3 feet = Vec3.atBottomCenterOf(overworld.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn));
					yield new TeleportTransition(overworld, feet, Vec3.ZERO, overworld.getRespawnData().yaw(), 0F, Set.of(), post);
				}
				case "here" -> at(player, died, died, rules.respawnAt());
				case "point" -> {
					ServerLevel target = died.getServer().getLevel(ResourceKey.create(Registries.DIMENSION,
							Identifier.parse(rules.respawnDimension())));
					yield target == null ? null : at(player, died, target, rules.respawnAt());
				}
				default -> null;
			};
		} catch (RuntimeException failure) {
			RealmFiles.LOGGER.warn("Realm respawn of {} failed; using the vanilla respawn", player.getScoreboardName(), failure);
			return null;
		}
	}

	private static TeleportTransition at(ServerPlayer player, ServerLevel died, ServerLevel target,
			@Nullable DynamicRealmArrival arrival) {
		DynamicContentDefinition realm = DynamicDimensions.realmOf(target);
		DynamicRealmArrival chosen = arrival != null ? arrival : realm != null ? realm.dimension().arrival() : DynamicRealmArrival.safe();
		if (chosen.kind() == DynamicRealmArrival.Kind.RETURN || chosen.kind() == DynamicRealmArrival.Kind.SPAWN) {
			chosen = DynamicRealmArrival.safe();
		}
		TeleportTransition transition = RealmTravel.transition(player, died, target, chosen, null);
		return transition != null ? transition : TeleportTransition.missingRespawnBlock(player, TeleportTransition.DO_NOTHING);
	}
}
