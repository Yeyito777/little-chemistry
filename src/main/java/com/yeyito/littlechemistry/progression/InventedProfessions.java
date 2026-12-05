package com.yeyito.littlechemistry.progression;

import com.google.common.collect.ImmutableSet;
import com.mojang.serialization.Codec;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Invented villager professions. One real profession, {@code little_chemistry:invented}, carries all of them; which
 * invention a villager works for is an attachment saved with it and synced to clients (its name and robe). Job sites
 * are generated blocks, so unemployed villagers look for them themselves every 5 seconds (staggered per villager,
 * only while some invention defines a profession): the nearest unclaimed workstation within 16 blocks of the 3x3
 * chunks around them. A villager re-checks its site at the same pace and, like vanilla, a novice without trades
 * loses the job when the site is gone; deleting the invention retires all its villagers.
 */
public final class InventedProfessions {
	public static final ResourceKey<VillagerProfession> KEY = ResourceKey.create(Registries.VILLAGER_PROFESSION,
			LittleChemistry.id("invented"));
	public static final AttachmentType<String> OWNER = AttachmentRegistry.<String>builder()
			.persistent(Codec.STRING)
			.syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all())
			.buildAndRegister(LittleChemistry.id("invented_profession"));
	public static final AttachmentType<BlockPos> JOB_SITE = AttachmentRegistry.<BlockPos>builder()
			.persistent(BlockPos.CODEC)
			.buildAndRegister(LittleChemistry.id("invented_job_site"));
	static final int CHECK_TICKS = 100;
	private static final double RANGE = 16;
	private static final Map<GlobalPos, Claim> CLAIMS = new HashMap<>();
	private static final ThreadLocal<Boolean> RETIRING = ThreadLocal.withInitial(() -> false);

	private record Claim(UUID villager, long until) {
	}

	private InventedProfessions() {
	}

	public static void register() {
		Int2ObjectMap<ResourceKey<net.minecraft.world.item.trading.TradeSet>> noTrades = new Int2ObjectOpenHashMap<>();
		Registry.register(BuiltInRegistries.VILLAGER_PROFESSION, KEY, new VillagerProfession(
				Component.translatable("entity.little_chemistry.villager.invented"), poi -> false, poi -> false,
				ImmutableSet.of(), ImmutableSet.of(), null, noTrades));
	}

	public static boolean isInvented(VillagerData data) {
		return data.profession().is(KEY);
	}

	public static @Nullable String owner(Villager villager) {
		return villager.getAttached(OWNER);
	}

	/** The invented profession's name for a villager working for one, else null (vanilla names it). */
	public static @Nullable Component typeName(Villager villager) {
		if (!isInvented(villager.getVillagerData())) return null;
		String owner = owner(villager);
		DynamicProfession profession = owner == null ? null : ProgressionIndex.current().professions().get(owner);
		return profession == null ? null : Component.literal(profession.name());
	}

	/** Vanilla's novice reset must not fire for invented jobs, which have no vanilla job-site memory. */
	public static boolean blocksReset(Villager villager, VillagerData next) {
		if (RETIRING.get() || !isInvented(villager.getVillagerData()) || isInvented(next)) return false;
		if (!next.profession().is(VillagerProfession.NONE)) return false;
		String owner = owner(villager);
		return owner != null && ProgressionIndex.current().professions().containsKey(owner);
	}

	/** Per-villager server step; does real work once per {@link #CHECK_TICKS} for each villager. */
	public static void tick(Villager villager, ServerLevel level) {
		if ((villager.tickCount + villager.getId()) % CHECK_TICKS != 0) return;
		ProgressionIndex index = ProgressionIndex.current();
		VillagerData data = villager.getVillagerData();
		if (isInvented(data)) {
			check(villager, level, index);
		} else if (!index.professions().isEmpty() && data.profession().is(VillagerProfession.NONE) && !villager.isBaby()
				&& !villager.isSleeping()) {
			seek(villager, level, index);
		}
	}

	private static void check(Villager villager, ServerLevel level, ProgressionIndex index) {
		String owner = owner(villager);
		DynamicProfession profession = owner == null ? null : index.professions().get(owner);
		if (profession == null) {
			retire(villager, level, true);
			return;
		}
		BlockPos site = villager.getAttached(JOB_SITE);
		if (site == null) return;
		if (!level.isLoaded(site)) return;
		if (isWorkstation(level.getBlockEntity(site), owner, profession)) {
			CLAIMS.put(GlobalPos.of(level.dimension(), site), new Claim(villager.getUUID(), level.getGameTime() + CHECK_TICKS * 3L));
			return;
		}
		villager.removeAttached(JOB_SITE);
		if (villager.getVillagerXp() == 0 && villager.getVillagerData().level() <= 1) retire(villager, level, false);
	}

	private static boolean isWorkstation(@Nullable BlockEntity blockEntity, String owner, DynamicProfession profession) {
		if (!(blockEntity instanceof DynamicBlockEntity dynamic) || dynamic.contentId() == null) return false;
		String content = ProgressionRefs.contentName(profession.workstation(), owner);
		return dynamic.contentId().getPath().equals(content);
	}

	private static void seek(Villager villager, ServerLevel level, ProgressionIndex index) {
		BlockPos origin = villager.blockPosition();
		int chunkX = origin.getX() >> 4;
		int chunkZ = origin.getZ() >> 4;
		BlockPos best = null;
		String bestOwner = null;
		double bestDistance = RANGE * RANGE;
		long now = level.getGameTime();
		for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
			LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX + dx, chunkZ + dz);
			if (chunk == null) continue;
			for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
				if (!(blockEntity instanceof DynamicBlockEntity dynamic) || dynamic.contentId() == null) continue;
				var owners = index.professionsAt(dynamic.contentId().getPath());
				if (owners.isEmpty()) continue;
				BlockPos pos = blockEntity.getBlockPos();
				double distance = pos.distSqr(origin);
				if (distance >= bestDistance) continue;
				Claim claim = CLAIMS.get(GlobalPos.of(level.dimension(), pos));
				if (claim != null && claim.until() > now && !claim.villager().equals(villager.getUUID())) continue;
				best = pos.immutable();
				bestOwner = owners.get(0);
				bestDistance = distance;
			}
		}
		if (best == null) return;
		CLAIMS.put(GlobalPos.of(level.dimension(), best), new Claim(villager.getUUID(), now + CHECK_TICKS * 3L));
		villager.setAttached(OWNER, bestOwner);
		villager.setAttached(JOB_SITE, best);
		villager.setVillagerData(villager.getVillagerData().withProfession(level.registryAccess(), KEY));
		villager.refreshBrain(level);
		level.broadcastEntityEvent(villager, (byte) 14);
		ProgressionTrades.reconcile(villager);
	}

	/** Back to unemployed: on a lost novice job ({@code deleted == false}) or a deleted invention (also resets xp). */
	static void retire(Villager villager, ServerLevel level, boolean deleted) {
		RETIRING.set(true);
		try {
			villager.removeAttached(JOB_SITE);
			villager.removeAttached(OWNER);
			VillagerData data = villager.getVillagerData().withProfession(level.registryAccess(), VillagerProfession.NONE);
			villager.setVillagerData(deleted ? data.withLevel(1) : data);
			if (deleted) {
				villager.setVillagerXp(0);
				villager.setOffers(new MerchantOffers());
				villager.removeAttached(ProgressionTrades.STATE);
			}
			villager.refreshBrain(level);
		} finally {
			RETIRING.set(false);
		}
	}

	static void clearClaims() {
		CLAIMS.clear();
	}
}
