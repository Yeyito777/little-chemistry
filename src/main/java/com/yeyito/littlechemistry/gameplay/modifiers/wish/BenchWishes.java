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
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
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
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Wishes at the Tinker's Bench: the player types a modifier they want ("lifesteal") and offers what they hold. The
 * crafting judge grants an Essence of an existing modifier, approves a new one (an AI job whose item defines the
 * modifier; the player gets its Essence), or refuses naming what to offer. A grant or build names its exact cost from
 * what the player holds; the player sees it and clicks Accept, and only that cost is taken (given back if the build
 * fails). Empty hands: the judge only says what the wish would take.
 */
public final class BenchWishes {
	public static final String STATION = LittleChemistry.MOD_ID + ":tinkers_bench";
	static final String GRANT_PREFIX = "modifier:";
	private static final int MAX_ESSENCES = 3;
	private static final int MODIFIER_LINES = 40;
	private static final Set<UUID> BUSY = ConcurrentHashMap.newKeySet();
	private static final long OFFER_MILLIS = 120_000L;
	private static final Map<UUID, Offer> OFFERS = new ConcurrentHashMap<>();

	/** A priced verdict waiting for the player's Accept. */
	record Offer(BlockPos pos, JudgeRequest request, Judgement judgement, long expires) {
	}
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
				if (existing != null) {
					return Judgement.grant(GRANT_PREFIX + existing.id(), 1, proposed.reason()).withCost(proposed.cost());
				}
			}
			if (proposed.verdict() == Judgement.Verdict.GRANT && !proposed.item().startsWith(GRANT_PREFIX)) {
				return Judgement.refuse("The Tinker's Bench works modifiers into gear, not items: wish for a modifier "
						+ "(a quality like lifesteal or sharpness).", List.of());
			}
			return proposed;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> dispatcher.register(
				Commands.literal("littlechemistry").then(Commands.literal("wish").then(Commands.literal("accept")
						.executes(context -> {
							ServerPlayer player = context.getSource().getPlayerOrException();
							accept(player);
							return 1;
						})))));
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
			if (judgement.refused()) {
				OFFERS.remove(player.getUUID());
				show(player, JudgeView.of(text, judgement));
				return;
			}
			if (judgement.cost().isEmpty()) {
				show(player, JudgeView.failed(text, "The bench could not put a price on that; wish again."));
				return;
			}
			OFFERS.put(player.getUUID(), new Offer(pos, request, judgement, System.currentTimeMillis() + OFFER_MILLIS));
			show(player, offerView(text, judgement, offering));
			player.sendSystemMessage(offerMessage(judgement, offering));
		});
	}

	private static MutableComponent offerMessage(Judgement judgement, List<ItemStack> offering) {
		String what = judgement.verdict() == Judgement.Verdict.GRANT
				? essenceName(judgement.item()) + (judgement.count() > 1 ? " ×" + judgement.count() : "")
				: "a new modifier, " + judgement.name();
		MutableComponent text = prefix().append(Component.literal(what).withStyle(ChatFormatting.GREEN))
				.append(Component.literal(" for " + costText(judgement.cost(), offering) + ". ").withStyle(ChatFormatting.WHITE));
		if (!judgement.reason().isEmpty()) text.append(Component.literal(judgement.reason() + " ").withStyle(ChatFormatting.GRAY));
		return text.append(Component.literal("[Accept]").withStyle(style -> style.withColor(ChatFormatting.AQUA)
				.withUnderlined(true).withClickEvent(new ClickEvent.RunCommand("/littlechemistry wish accept"))));
	}

	/**
	 * The priced answer before anything is taken: {@link JudgeView.State#READY}, headline what it gives and for what,
	 * the cost lines as needs (existing items, with icons). Accept runs {@code /littlechemistry wish accept}.
	 */
	static JudgeView offerView(String text, Judgement judgement, List<ItemStack> offering) {
		String what = judgement.verdict() == Judgement.Verdict.GRANT
				? essenceName(judgement.item()) + (judgement.count() > 1 ? " ×" + judgement.count() : "")
				: "New modifier: " + judgement.name();
		List<JudgeView.Need> cost = new ArrayList<>();
		for (Judgement.Cost line : judgement.cost()) {
			ItemStack icon = ItemStack.EMPTY;
			for (ItemStack stack : offering) {
				if (JudgeItems.id(stack).equals(line.item())) {
					icon = stack.copyWithCount(Math.min(line.count(), stack.getMaxStackSize()));
					break;
				}
			}
			String name = costText(List.of(line), offering);
			cost.add(new JudgeView.Need(com.yeyito.littlechemistry.crafting.judge.Requirement.Kind.INGREDIENT,
					name, true, icon, null, "Taken when you accept"));
		}
		return new JudgeView(JudgeView.State.READY, text, what + " for " + costText(judgement.cost(), offering),
				judgement.reason(), cost);
	}

	private static String essenceName(String grant) {
		DynamicModifierSpec spec = grant.startsWith(GRANT_PREFIX) ? Modifiers.spec(grant.substring(GRANT_PREFIX.length())) : null;
		return "Essence of " + (spec == null ? grant : spec.name());
	}

	/** "2 Ghast Tear + 4 Redstone Dust", named from the offered stacks. */
	static String costText(List<Judgement.Cost> cost, List<ItemStack> offering) {
		List<String> parts = new ArrayList<>();
		for (Judgement.Cost line : cost) {
			String name = line.item();
			for (ItemStack stack : offering) {
				if (JudgeItems.id(stack).equals(line.item())) {
					String shown = stack.getHoverName().getString();
					if (!shown.isBlank()) name = shown;
					break;
				}
			}
			parts.add(line.count() + " " + name);
		}
		return String.join(" + ", parts);
	}

	/** The player clicked Accept: take exactly the cost from their hands, then grant or start the build. */
	static void accept(ServerPlayer player) {
		Offer offer = OFFERS.remove(player.getUUID());
		if (offer == null || offer.expires() < System.currentTimeMillis()) {
			player.sendSystemMessage(error("No wish is waiting; make it again at the bench."));
			return;
		}
		if (!player.level().isLoaded(offer.pos()) || !player.level().getBlockState(offer.pos()).is(LcModifiers.BENCH)
				|| player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(offer.pos())) > 8 * 8) {
			player.sendSystemMessage(error("Stand at the Tinker's Bench to accept."));
			return;
		}
		List<ItemStack> hands = new ArrayList<>();
		for (InteractionHand hand : InteractionHand.values()) hands.add(player.getItemInHand(hand));
		List<ItemStack> paid = takeCost(hands, offer.judgement().cost(), !player.isCreative());
		if (paid == null) {
			show(player, JudgeView.failed(offer.request().request(), "Your hands no longer hold "
					+ costText(offer.judgement().cost(), offer.request().inputs()) + "; wish again."));
			return;
		}
		player.containerMenu.broadcastChanges();
		if (offer.judgement().verdict() == Judgement.Verdict.GRANT) grant(player, offer.request().request(), offer.judgement());
		else build(player, offer.request(), paid, offer.judgement());
	}

	/**
	 * Takes exactly {@code cost} out of {@code hands} (matched by item id; stacks shrink in place when {@code consume}).
	 * Returns copies of what was taken, or null (and nothing taken) when the hands do not cover it.
	 */
	static @Nullable List<ItemStack> takeCost(List<ItemStack> hands, List<Judgement.Cost> cost, boolean consume) {
		Map<String, Integer> wanted = new java.util.LinkedHashMap<>();
		for (Judgement.Cost line : cost) wanted.merge(line.item(), line.count(), Integer::sum);
		for (Map.Entry<String, Integer> entry : wanted.entrySet()) {
			int held = 0;
			for (ItemStack stack : hands) if (!stack.isEmpty() && JudgeItems.id(stack).equals(entry.getKey())) held += stack.getCount();
			if (held < entry.getValue()) return null;
		}
		List<ItemStack> taken = new ArrayList<>();
		for (Map.Entry<String, Integer> entry : wanted.entrySet()) {
			int left = entry.getValue();
			for (ItemStack stack : hands) {
				if (left == 0) break;
				if (stack.isEmpty() || !JudgeItems.id(stack).equals(entry.getKey())) continue;
				int part = Math.min(left, stack.getCount());
				taken.add(stack.copyWithCount(part));
				if (consume) stack.shrink(part);
				left -= part;
			}
		}
		return taken;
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
		if (offering.isEmpty()) extra.addProperty("emptyGrid", true);
		else extra.addProperty(JudgeRequest.COST_FROM_ITEMS, true);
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

	private static void grant(ServerPlayer player, String text, Judgement judgement) {
		String id = judgement.item().substring(GRANT_PREFIX.length());
		DynamicModifierSpec spec = Modifiers.spec(id);
		if (spec == null) {
			player.sendSystemMessage(error("That modifier has faded; wish again."));
			return;
		}
		ItemStack essence = ModifierEssenceItem.of(LcModifiers.ESSENCE, spec)
				.copyWithCount(Math.max(1, Math.min(MAX_ESSENCES, judgement.count())));
		Component name = essence.getHoverName();
		int count = essence.getCount();
		give(player, essence);
		show(player, new JudgeView(JudgeView.State.GRANTED, text, "Granted: " + name.getString() + (count > 1 ? " ×" + count : ""),
				judgement.reason(), List.of()));
	}

	private static void build(ServerPlayer player, JudgeRequest request, List<ItemStack> offering, Judgement judgement) {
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
		if (store != null) store.replace(request.key(), Judgement.grant(GRANT_PREFIX + made.id(), 1, judgement.reason())
				.withCost(judgement.cost()));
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

	private static void refund(net.minecraft.server.MinecraftServer server, UUID requester, List<ItemStack> offering,
			String reason) {
		ServerPlayer player = server.getPlayerList().getPlayer(requester);
		if (player == null) return;
		if (!player.isCreative()) for (ItemStack stack : offering) give(player, stack.copy());
		player.sendSystemMessage(error("The wish did not take (" + reason + "); what you paid is returned."));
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
