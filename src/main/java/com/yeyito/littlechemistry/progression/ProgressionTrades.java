package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.component.DataComponentExactPredicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Invented trades on real villagers and wandering traders. Each merchant is reconciled with the current catalog
 * whenever a player is about to see its offers (right-click) and when a villager levels up: offers of trades that
 * still exist are kept with their uses, offers whose invention was deleted or changed are removed, and new trades the
 * villager has reached the level for are appended after vanilla's. Nothing runs per tick.
 */
public final class ProgressionTrades {
	public static final AttachmentType<MerchantState> STATE = AttachmentRegistry.<MerchantState>builder()
			.persistent(MerchantState.CODEC)
			.initializer(MerchantState::new)
			.buildAndRegister(LittleChemistry.id("merchant_progression"));

	private ProgressionTrades() {
	}

	public static void register() {
		// Class load registers the attachment.
	}

	/** The merchant's trade pool key: a vanilla profession id, the wandering trader, or {@code lc:<owner>}. */
	static String professionKey(AbstractVillager merchant) {
		if (merchant instanceof Villager villager) {
			VillagerData data = villager.getVillagerData();
			if (InventedProfessions.isInvented(data)) {
				String owner = InventedProfessions.owner(villager);
				return owner == null ? "" : ProgressionIndex.INVENTED_PREFIX + owner;
			}
			return data.profession().unwrapKey().map(key -> key.identifier().toString()).orElse("");
		}
		return DynamicTrade.WANDERING_TRADER;
	}

	/** Brings the merchant's invented offers in line with the catalog (server only). */
	public static void reconcile(AbstractVillager merchant) {
		if (merchant.level().isClientSide()) return;
		ProgressionIndex index = ProgressionIndex.current();
		MerchantState state = merchant.getAttached(STATE);
		if (index.isEmpty() && (state == null || state.added.isEmpty())) return;
		if (state == null) state = merchant.getAttachedOrCreate(STATE);
		String profession = professionKey(merchant);
		if (!profession.equals(state.profession)) {
			// Vanilla replaces a villager's offers when its profession changes; what we added went with them.
			if (merchant instanceof Villager) state.added.clear();
			state.profession = profession;
		}
		int level = merchant instanceof Villager villager ? villager.getVillagerData().level() : 5;
		List<ProgressionIndex.TradeEntry> desired = new ArrayList<>();
		for (ProgressionIndex.TradeEntry entry : index.trades(profession)) {
			if (entry.trade().level() > level) continue;
			if (entry.trade().wandering() && entry.trade().chance() < 1F && !state.added.containsKey(entry.key())) {
				if (state.rolled.contains(entry.key())) continue;
				state.rolled.add(entry.key());
				if (merchant.getRandom().nextFloat() >= entry.trade().chance()) continue;
			}
			desired.add(entry);
		}
		MerchantOffers offers = merchant.getOffers();
		Set<String> wanted = new HashSet<>();
		for (ProgressionIndex.TradeEntry entry : desired) wanted.add(entry.key());
		boolean changed = false;
		for (Iterator<Map.Entry<String, String>> iterator = state.added.entrySet().iterator(); iterator.hasNext(); ) {
			Map.Entry<String, String> added = iterator.next();
			if (wanted.contains(added.getKey())) continue;
			iterator.remove();
			for (int i = 0; i < offers.size(); i++) {
				if (signature(offers.get(i)).equals(added.getValue())) {
					offers.remove(i);
					changed = true;
					break;
				}
			}
		}
		state.rolled.removeIf(key -> index.trades(DynamicTrade.WANDERING_TRADER).stream().noneMatch(entry -> entry.key().equals(key)));
		for (ProgressionIndex.TradeEntry entry : desired) {
			if (state.added.containsKey(entry.key())) continue;
			MerchantOffer offer = offer(entry.trade(), entry.owner());
			if (offer == null) continue;
			offers.add(offer);
			state.added.put(entry.key(), signature(offer));
			changed = true;
		}
		if (changed) merchant.setAttached(STATE, state);
	}

	/** The offer a trade makes, or null when one of its items no longer exists. */
	public static @Nullable MerchantOffer offer(DynamicTrade trade, String owner) {
		ItemCost costA = cost(trade.cost(), owner, trade.costCount());
		ItemCost costB = trade.costB().isEmpty() ? null : cost(trade.costB(), owner, trade.costBCount());
		ItemStack result = ProgressionRefs.stack(trade.result(), owner, trade.resultCount());
		if (costA == null || !trade.costB().isEmpty() && costB == null || result.isEmpty()) return null;
		return new MerchantOffer(costA, Optional.ofNullable(costB), result, trade.maxUses(), trade.xp(), trade.priceMultiplier());
	}

	static @Nullable ItemCost cost(String reference, String owner, int count) {
		ItemStack stack = ProgressionRefs.stack(reference, owner, 1);
		if (stack.isEmpty()) return null;
		Identifier contentId = stack.get(DynamicContentObjects.CONTENT_ID);
		if (contentId == null) return new ItemCost(stack.getItem(), count);
		return new ItemCost(stack.typeHolder(), count, DataComponentExactPredicate.expect(DynamicContentObjects.CONTENT_ID, contentId));
	}

	/** Stable text identity of an offer's items: item id, content id, and count of each side. */
	static String signature(MerchantOffer offer) {
		return side(offer.getItemCostA().itemStack()) + "+" + offer.getItemCostB().map(cost -> side(cost.itemStack())).orElse("")
				+ ">" + side(offer.getResult());
	}

	private static String side(ItemStack stack) {
		Identifier contentId = DynamicContentObjects.CONTENT_ID == null ? null : stack.get(DynamicContentObjects.CONTENT_ID);
		return BuiltInRegistries.ITEM.getKey(stack.getItem()) + (contentId == null ? "" : "@" + contentId) + "x" + stack.getCount();
	}
}
