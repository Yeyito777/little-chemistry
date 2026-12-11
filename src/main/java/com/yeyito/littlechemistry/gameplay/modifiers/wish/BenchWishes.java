package com.yeyito.littlechemistry.gameplay.modifiers.wish;

import com.yeyito.littlechemistry.crafting.judge.JudgeView;
import com.yeyito.littlechemistry.crafting.judge.JudgeNetworking;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.LittleChemistryHost;
import com.yeyito.littlechemistry.ai.generation.CraftRequestSection;
import com.yeyito.littlechemistry.ai.judge.CraftJudging;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.crafting.CraftJudgeFlow;
import com.yeyito.littlechemistry.crafting.judge.JudgeHooks;
import com.yeyito.littlechemistry.crafting.judge.JudgeItems;
import com.yeyito.littlechemistry.crafting.judge.JudgeRequest;
import com.yeyito.littlechemistry.crafting.judge.JudgeText;
import com.yeyito.littlechemistry.crafting.judge.Judgement;
import com.yeyito.littlechemistry.crafting.judge.JudgementStore;
import com.yeyito.littlechemistry.gameplay.modifiers.LcModifiers;
import com.yeyito.littlechemistry.gameplay.modifiers.ModifierEssenceItem;
import com.yeyito.littlechemistry.host.RuntimeGeneration;
import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.Modifiers;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wishes at the Tinker's Bench: the player types a modifier they want ("lifesteal") and offers what they hold. The
 * crafting judge grants an Essence of an existing modifier, approves a new one (an AI job whose item defines the
 * modifier; the player gets its Essence), or refuses naming what to offer. The offering is used up on a grant or a
 * build and given back if the build fails. Empty hands: the judge only says what the wish would take.
 */
public final class BenchWishes {
	public static final String STATION = LittleChemistry.MOD_ID + ":tinkers_bench";
	static final String GRANT_PREFIX = "modifier:";
	private static final int MAX_ESSENCES = 3;
	private static final int MODIFIER_LINES = 40;
	private static final Set<UUID> BUSY = ConcurrentHashMap.newKeySet();
	private static boolean initialized;

	private BenchWishes() {
	}

	public static synchronized void initialize() {
		if (initialized) return;
		initialized = true;
		PayloadTypeRegistry.serverboundPlay().register(BenchWishPayload.TYPE, BenchWishPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(BenchWishPayload.TYPE, (payload, context) ->
				context.server().execute(() -> wish(context.player(), payload.pos(), payload.text())));
		JudgeHooks.grantResolver((request, item) -> STATION.equals(request.stationKey()) ? modifierGrant(item) : null);
		JudgeHooks.verdictFilter((request, proposed) -> {
			if (proposed == null || !STATION.equals(request.stationKey())) return proposed;
			if (proposed.verdict() == Judgement.Verdict.BUILD) {
				DynamicModifierSpec existing = byName(proposed.name());
				if (existing != null) return Judgement.grant(GRANT_PREFIX + existing.id(), 1, proposed.reason());
			}
			if (proposed.verdict() == Judgement.Verdict.GRANT && !proposed.item().startsWith(GRANT_PREFIX)) {
				return Judgement.refuse("The Tinker's Bench works modifiers into gear, not items: wish for a modifier "
						+ "(a quality like lifesteal or sharpness).", List.of());
			}
			return proposed;
		});
	}

	/** {@code modifier:<id>} when {@code item} names an existing modifier (by id, with or without the prefix). */
	static @Nullable String modifierGrant(String item) {
		String id = item.startsWith(GRANT_PREFIX) ? item.substring(GRANT_PREFIX.length()) : item;
		DynamicModifierSpec spec = Modifiers.spec(id.strip());
		if (spec == null) spec = byName(id);
		return spec == null ? null : GRANT_PREFIX + spec.id();
	}

	static @Nullable DynamicModifierSpec byName(String name) {
		String key = JudgeText.requestKey(name);
		if (key.isEmpty()) return null;
		for (DynamicModifierSpec spec : Modifiers.all()) {
			if (JudgeText.requestKey(spec.name()).equals(key) || JudgeText.requestKey(spec.id().replace('_', ' ')).equals(key)) {
				return spec;
			}
		}
		return null;
	}

	// --- one wish ---

	/**
	 * The judge view id of the bench wish (no menu has a negative id): the wish screen shows it, and the client puts
	 * it in chat when the screen was closed meanwhile.
	 */
	public static final int VIEW_ID = -1;

	private static void show(ServerPlayer player, JudgeView view) {
		JudgeNetworking.sendView(player, VIEW_ID, view);
	}

	static void wish(ServerPlayer player, BlockPos pos, String raw) {
		ServerLevel level = player.level();
		if (!level.isLoaded(pos) || !level.getBlockState(pos).is(LcModifiers.BENCH)
				|| player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(pos)) > 8 * 8) {
			player.sendSystemMessage(error("Stand at the Tinker's Bench to make a wish."));
			return;
		}
		String text = JudgeText.request(raw);
		List<ItemStack> offering = offering(player);
		if (text.isEmpty()) {
			player.sendSystemMessage(error("Say what you wish for (a modifier, like lifesteal)."));
			return;
		}
		if (!CraftJudgeFlow.enabled()) {
			player.sendSystemMessage(error("Wishes need the crafting judge, which is off on this server."));
			return;
		}
		if (!BUSY.add(player.getUUID())) {
			player.sendSystemMessage(error("Your last wish is still being weighed."));
			return;
		}
		JudgeRequest request = request(player, pos, text, offering);
		show(player, JudgeView.judging(text));
		CraftJudging.judge(level.getServer(), request).whenComplete((outcome, failure) -> {
			BUSY.remove(player.getUUID());
			if (failure != null) {
				show(player, JudgeView.failed(text, "The judge could not answer: " + failure.getMessage()));
				return;
			}
			Judgement judgement = offering.isEmpty() ? CraftJudgeFlow.advice(outcome.judgement()) : outcome.judgement();
			switch (judgement.verdict()) {
				case GRANT -> grant(player, text, offering, judgement);
				case BUILD -> build(player, request, offering, judgement);
				case REFUSE -> show(player, JudgeView.of(text, judgement));
			}
		});
	}

	static List<ItemStack> offering(ServerPlayer player) {
		List<ItemStack> offering = new ArrayList<>();
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = player.getItemInHand(hand);
			if (!held.isEmpty() && !held.is(LcModifiers.BENCH_ITEM)) offering.add(held.copy());
		}
		return offering;
	}

	static JudgeRequest request(ServerPlayer player, BlockPos pos, String text, List<ItemStack> offering) {
		JsonObject station = new JsonObject();
		station.addProperty("about", "Works named modifiers (qualities like Vampiric, Sharp, Glassy) into gear through "
				+ "Essences. A wish here asks for an Essence of a modifier; the whole offering is used up.");
		JsonObject extra = new JsonObject();
		extra.addProperty("wish", "modifier");
		extra.addProperty("offeringUsedUp", true);
		if (offering.isEmpty()) extra.addProperty("emptyGrid", true);
		extra.add("modifiers", modifiers(text));
		List<String> names = new ArrayList<>();
		for (int index = 0; index < offering.size(); index++) names.add(index == 0 ? "offering" : "offering_" + (index + 1));
		StringBuilder counts = new StringBuilder();
		for (ItemStack stack : offering) counts.append(counts.isEmpty() ? "" : ",").append(stack.getCount());
		String itemsKey = JudgeItems.key(offering, 0) + "|n:" + counts;
		return new JudgeRequest(LittleChemistryHost.host().namespace(), STATION, "Tinker's Bench",
				com.yeyito.littlechemistry.crafting.judge.JudgeHooks.station(player.level(), pos, STATION, offering, station),
				JudgeItems.describe(offering, 0, names), itemsKey, text, player.getUUID(), extra, offering);
	}

	/** Existing modifiers for the judge: those sharing a word with the wish first. */
	static JsonArray modifiers(String text) {
		Set<String> words = new HashSet<>(List.of(JudgeText.requestKey(text).split(" ")));
		List<DynamicModifierSpec> all = new ArrayList<>(Modifiers.all());
		all.sort(Comparator.comparingInt((DynamicModifierSpec spec) -> -overlap(spec, words)).thenComparing(DynamicModifierSpec::id));
		JsonArray array = new JsonArray();
		for (DynamicModifierSpec spec : all.subList(0, Math.min(MODIFIER_LINES, all.size()))) {
			JsonObject json = new JsonObject();
			json.addProperty("grant", GRANT_PREFIX + spec.id());
			json.addProperty("name", spec.name());
			json.addProperty("polarity", spec.polarity().name().toLowerCase(Locale.ROOT));
			json.addProperty("does", JudgeText.line(String.join(" ", spec.lines()), 160));
			array.add(json);
		}
		return array;
	}

	private static int overlap(DynamicModifierSpec spec, Set<String> words) {
		int score = 0;
		for (String word : JudgeText.requestKey(spec.name() + " " + spec.id().replace('_', ' ') + " "
				+ String.join(" ", spec.lines())).split(" ")) {
			if (word.length() >= 3 && words.contains(word)) score++;
		}
		return score;
	}

	// --- outcomes ---

	private static void grant(ServerPlayer player, String text, List<ItemStack> offering, Judgement judgement) {
		String id = judgement.item().substring(GRANT_PREFIX.length());
		DynamicModifierSpec spec = Modifiers.spec(id);
		if (spec == null) {
			player.sendSystemMessage(error("That modifier has faded; wish again."));
			return;
		}
		if (!take(player, offering)) return;
		ItemStack essence = ModifierEssenceItem.of(LcModifiers.ESSENCE, spec)
				.copyWithCount(Math.max(1, Math.min(MAX_ESSENCES, judgement.count())));
		Component name = essence.getHoverName();
		int count = essence.getCount();
		give(player, essence);
		show(player, new JudgeView(JudgeView.State.GRANTED, text, "Granted: " + name.getString() + (count > 1 ? " ×" + count : ""),
				judgement.reason(), List.of()));
	}

	private static void build(ServerPlayer player, JudgeRequest request, List<ItemStack> offering, Judgement judgement) {
		if (!take(player, offering)) return;
		String carrier = carrierName(judgement.name());
		JsonObject section = CraftRequestSection.inventingModifier(CraftRequestSection.of(request.request(),
				judgement.name(), judgement.brief(), null));
		UUID requester = player.getUUID();
		var server = player.level().getServer();
		show(player, new JudgeView(JudgeView.State.BUILDING, request.request(), "Inventing " + judgement.name(),
				judgement.reason(), List.of()));
		boolean started = RuntimeGeneration.create(LittleChemistryHost.host(), DynamicContentType.ITEM, carrier)
				.brief("The emblem of a new modifier, \"" + judgement.name() + "\": " + judgement.brief())
				.craftRequest(section)
				.requester(requester)
				.onCommitted(definition -> committed(server, request, judgement, requester, offering, definition))
				.onFailed(reason -> refund(server, requester, offering, reason))
				.start(server);
		if (!started) refund(server, requester, offering, "the job could not start");
	}

	private static void committed(net.minecraft.server.MinecraftServer server, JudgeRequest request, Judgement judgement,
			UUID requester, List<ItemStack> offering, DynamicContentDefinition definition) {
		DynamicModifierSpec made = definition.alchemy() == null || definition.alchemy().modifiers().isEmpty() ? null
				: Modifiers.spec(definition.alchemy().modifiers().getFirst().id());
		ServerPlayer player = server.getPlayerList().getPlayer(requester);
		if (made == null) {
			refund(server, requester, offering, "it made no modifier");
			return;
		}
		JudgementStore store = CraftJudging.store(server);
		if (store != null) store.replace(request.key(), Judgement.grant(GRANT_PREFIX + made.id(), 1, judgement.reason()));
		ItemStack essence = ModifierEssenceItem.of(LcModifiers.ESSENCE, made);
		if (player == null) {
			LittleChemistry.LOGGER.info("Wish {} made modifier {} while its player was away", request.request(), made.id());
			return;
		}
		Component name = essence.getHoverName();
		give(player, essence);
		player.sendSystemMessage(prefix().append(Component.literal("Your wish took shape: ").withStyle(ChatFormatting.GREEN))
				.append(name));
	}

	/** "Lifesteal" -> "Lifesteal Sigil": the catalogue item that owns the new modifier. */
	public static String carrierName(String name) {
		String base = name == null || name.isBlank() ? "Wish" : name.strip();
		return base.toLowerCase(Locale.ROOT).endsWith("sigil") ? base : base + " Sigil";
	}

	/** Takes the offering from the player's hands; false (and the player told) when it changed meanwhile. */
	static boolean take(ServerPlayer player, List<ItemStack> offering) {
		List<ItemStack> held = new ArrayList<>();
		for (InteractionHand hand : InteractionHand.values()) held.add(player.getItemInHand(hand));
		List<ItemStack> claimed = new ArrayList<>();
		for (ItemStack wanted : offering) {
			ItemStack match = null;
			for (ItemStack stack : held) {
				if (!claimed.contains(stack) && ItemStack.isSameItemSameComponents(stack, wanted)
						&& stack.getCount() >= wanted.getCount()) {
					match = stack;
					break;
				}
			}
			if (match == null) {
				player.sendSystemMessage(error("Your offering changed while the bench weighed it; wish again."));
				return false;
			}
			claimed.add(match);
		}
		if (player.isCreative()) return true;
		for (int index = 0; index < offering.size(); index++) claimed.get(index).shrink(offering.get(index).getCount());
		player.containerMenu.broadcastChanges();
		return true;
	}

	private static void refund(net.minecraft.server.MinecraftServer server, UUID requester, List<ItemStack> offering,
			String reason) {
		ServerPlayer player = server.getPlayerList().getPlayer(requester);
		if (player == null) return;
		if (!player.isCreative()) for (ItemStack stack : offering) give(player, stack.copy());
		player.sendSystemMessage(error("The wish did not take (" + reason + "); your offering is returned."));
	}

	/** Gives {@code stack} (it is emptied: read anything you need from it first). */
	private static void give(ServerPlayer player, ItemStack stack) {
		player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
	}

	private static MutableComponent prefix() {
		return Component.literal("[Little Chemistry] ").withStyle(ChatFormatting.GOLD);
	}

	private static MutableComponent error(String text) {
		return prefix().append(Component.literal(text).withStyle(ChatFormatting.RED));
	}
}
