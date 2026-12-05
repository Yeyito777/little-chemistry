package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.enchantment.DynamicEnchantments;
import com.yeyito.littlechemistry.enchantment.RegistryRebinding;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.PaintingVariantTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.painting.Painting;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Invented paintings and banner patterns. Both are data-driven registries that a client receives once at join, so a
 * fixed pool of carriers ships as datapack entries: painting variants {@code little_chemistry:art_0..127} and banner
 * patterns {@code little_chemistry:pattern_0..63}. The synchronized catalog binds each invented painting or pattern to
 * its carrier on the server and on every client:
 *
 * <ul>
 * <li>A painting carrier's holder value is swapped for a {@link PaintingVariant} with the invention's size, title, and
 * author, and placeable ones join {@code #minecraft:placeable}; painting entities, saves, the {@code painting/variant}
 * item component, tooltips, and vanilla's random placement then just work. Clients draw the front from the invention's
 * own runtime texture at its exact resolution ({@code PaintingArtRenderer}).</li>
 * <li>A banner pattern carrier keeps its datapack value; its reserved banner and shield atlas sprites
 * ({@code little_chemistry:entity/banner|shield/pattern_<n>}) receive the invention's mask on every client, so banners,
 * shields, the loom preview, and maps draw it through vanilla's own renderers. The content item is the loom's
 * pattern item for it, and tooltips use its name.</li>
 * </ul>
 *
 * <p>A freed carrier gets its inert datapack value back: loaded paintings of it are dropped as plain paintings at once
 * and any loaded later remove themselves; banner layers of a freed pattern draw nothing until the slot is reused, which
 * happens oldest-first.</p>
 */
public final class DynamicArt {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(LittleChemistry.MOD_ID);
	public static final String PAINTING_PREFIX = "art_";
	public static final String PATTERN_PREFIX = "pattern_";
	private static final List<ResourceKey<PaintingVariant>> PAINTING_KEYS;
	private static final List<ResourceKey<BannerPattern>> PATTERN_KEYS;

	static {
		List<ResourceKey<PaintingVariant>> paintings = new ArrayList<>();
		for (int slot = 0; slot < DynamicPaintingSpec.SLOTS; slot++) {
			paintings.add(ResourceKey.create(Registries.PAINTING_VARIANT, id(PAINTING_PREFIX + slot)));
		}
		PAINTING_KEYS = List.copyOf(paintings);
		List<ResourceKey<BannerPattern>> patterns = new ArrayList<>();
		for (int slot = 0; slot < DynamicBannerPatternSpec.SLOTS; slot++) {
			patterns.add(ResourceKey.create(Registries.BANNER_PATTERN, id(PATTERN_PREFIX + slot)));
		}
		PATTERN_KEYS = List.copyOf(patterns);
	}

	public record PaintingBinding(DynamicContentDefinition definition, DynamicPaintingSpec spec) {
	}

	public record PatternBinding(DynamicContentDefinition definition, DynamicBannerPatternSpec spec) {
	}

	private record Bindings(PaintingBinding[] paintings, PatternBinding[] patterns) {
		static final Bindings EMPTY = new Bindings(new PaintingBinding[DynamicPaintingSpec.SLOTS],
				new PatternBinding[DynamicBannerPatternSpec.SLOTS]);
	}

	private static volatile Bindings bindings = Bindings.EMPTY;
	private static final Side SERVER = new Side("server");
	private static final Side CLIENT = new Side("client");
	private static volatile @Nullable MinecraftServer server;
	private static volatile DynamicEnchantments.@Nullable ClientTarget client;

	private DynamicArt() {
	}

	/** {@code little_chemistry:<path>} without loading the mod class (unit tests run without its bootstrap). */
	private static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(LittleChemistry.MOD_ID, path);
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(started -> {
			server = started;
			SERVER.reset();
		});
		ServerLifecycleEvents.SERVER_STARTED.register(DynamicArt::applyServer);
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			if (server == stopped) {
				server = null;
				SERVER.reset();
			}
		});
	}

	public static void setClientTarget(DynamicEnchantments.@Nullable ClientTarget target) {
		client = target;
		CLIENT.reset();
	}

	public static void clientDisconnected() {
		CLIENT.reset();
	}

	public static ResourceKey<PaintingVariant> paintingKey(int slot) {
		return PAINTING_KEYS.get(slot);
	}

	public static ResourceKey<BannerPattern> patternKey(int slot) {
		return PATTERN_KEYS.get(slot);
	}

	/** Called whenever this process's visible catalog changes. */
	public static void rebind(Collection<DynamicContentDefinition> definitions) {
		PaintingBinding[] paintings = new PaintingBinding[DynamicPaintingSpec.SLOTS];
		PatternBinding[] patterns = new PatternBinding[DynamicBannerPatternSpec.SLOTS];
		for (DynamicContentDefinition definition : definitions) {
			DynamicArtSpec art = definition.art();
			if (art == null) continue;
			for (DynamicPaintingSpec painting : art.paintings()) {
				if (painting.slot() >= 0) paintings[painting.slot()] = new PaintingBinding(definition, painting);
			}
			for (DynamicBannerPatternSpec pattern : art.patterns()) {
				if (pattern.slot() >= 0) patterns[pattern.slot()] = new PatternBinding(definition, pattern);
			}
		}
		bindings = new Bindings(paintings, patterns);
		MinecraftServer currentServer = server;
		if (currentServer != null) {
			if (currentServer.isSameThread()) applyServer(currentServer);
			else currentServer.execute(() -> applyServer(currentServer));
		}
		DynamicEnchantments.ClientTarget currentClient = client;
		if (currentClient != null) {
			if (currentClient.isSameThread()) applyClient(currentClient);
			else currentClient.execute(() -> applyClient(currentClient));
		}
	}

	private static void applyServer(MinecraftServer target) {
		if (server != target) return;
		SERVER.apply(target.registryAccess(), bindings);
	}

	/** Binds a client connection's registry to the current catalog (also after it reconnects). */
	public static void applyClient(DynamicEnchantments.ClientTarget target) {
		RegistryAccess access = target.registryAccess();
		if (access == null) return;
		// An integrated server may share its registries with its own client; the server side already bound them.
		if (access.lookupOrThrow(Registries.PAINTING_VARIANT) == SERVER.registry) return;
		CLIENT.apply(access, bindings);
	}

	/** Binds the given registries directly (tests: no running server). */
	static void bindForTest(RegistryAccess access, Collection<DynamicContentDefinition> definitions) {
		rebind(definitions);
		SERVER.apply(access, bindings);
	}

	public static @Nullable PaintingBinding painting(int slot) {
		return slot < 0 || slot >= DynamicPaintingSpec.SLOTS ? null : bindings.paintings()[slot];
	}

	public static @Nullable PatternBinding pattern(int slot) {
		return slot < 0 || slot >= DynamicBannerPatternSpec.SLOTS ? null : bindings.patterns()[slot];
	}

	/** The carrier slot an asset id names ({@code little_chemistry:art_<n>}), or -1. */
	public static int paintingSlot(Identifier assetId) {
		return carrierSlot(assetId, PAINTING_PREFIX, DynamicPaintingSpec.SLOTS);
	}

	/** The carrier slot a banner pattern asset id names ({@code little_chemistry:pattern_<n>}), or -1. */
	public static int patternSlot(Identifier assetId) {
		return carrierSlot(assetId, PATTERN_PREFIX, DynamicBannerPatternSpec.SLOTS);
	}

	static int carrierSlot(Identifier assetId, String prefix, int slots) {
		if (assetId == null || !LittleChemistry.MOD_ID.equals(assetId.getNamespace())) return -1;
		String path = assetId.getPath();
		if (!path.startsWith(prefix) || path.length() == prefix.length() || path.length() > prefix.length() + 3) return -1;
		int slot = 0;
		for (int index = prefix.length(); index < path.length(); index++) {
			char digit = path.charAt(index);
			if (digit < '0' || digit > '9') return -1;
			slot = slot * 10 + digit - '0';
		}
		return slot < slots ? slot : -1;
	}

	/** A carrier painting whose slot is bound to nothing: an old entity of a deleted invention. */
	public static boolean isUnboundCarrier(PaintingVariant variant) {
		int slot = paintingSlot(variant.assetId());
		return slot >= 0 && painting(slot) == null;
	}

	/** The value a bound painting carrier takes: the invention's size, title, and author. */
	static PaintingVariant variant(DynamicPaintingSpec spec) {
		Identifier asset = id(PAINTING_PREFIX + spec.slot());
		return new PaintingVariant(spec.width(), spec.height(), asset,
				Optional.of(Component.literal(spec.title()).withStyle(ChatFormatting.YELLOW)),
				spec.author().isEmpty() ? Optional.empty()
						: Optional.of(Component.literal(spec.author()).withStyle(ChatFormatting.GRAY)));
	}

	// ---- Paintings in play ----

	/**
	 * Places one of the item's paintings on the clicked wall, like a vanilla painting item: the largest that fits,
	 * a random one among equals. Returns null when the item has no paintings.
	 */
	public static @Nullable InteractionResult useOn(UseOnContext context, @Nullable DynamicContentDefinition definition,
			ItemStack stack) {
		if (definition == null || definition.art() == null || definition.art().paintings().isEmpty()) return null;
		Direction face = context.getClickedFace();
		if (face.getAxis().isVertical()) return InteractionResult.PASS;
		BlockPos position = context.getClickedPos().relative(face);
		Player player = context.getPlayer();
		Level level = context.getLevel();
		if (player != null && (player.level().isOutsideBuildHeight(position) || !player.mayUseItemAt(position, face, stack))) {
			return InteractionResult.FAIL;
		}
		var registry = level.registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT);
		List<Painting> fitting = new ArrayList<>();
		int largest = 0;
		for (DynamicPaintingSpec spec : definition.art().paintings()) {
			if (spec.slot() < 0) continue;
			Holder<PaintingVariant> holder = registry.get(paintingKey(spec.slot())).orElse(null);
			if (holder == null) continue;
			Painting candidate = new Painting(level, position, face, holder);
			if (!candidate.survives()) continue;
			int area = holder.value().area();
			if (area > largest) {
				fitting.clear();
				largest = area;
			}
			if (area == largest) fitting.add(candidate);
		}
		if (fitting.isEmpty()) return InteractionResult.CONSUME;
		Painting painting = fitting.get(level.getRandom().nextInt(fitting.size()));
		if (!level.isClientSide()) {
			painting.playPlacementSound();
			level.gameEvent(player, GameEvent.ENTITY_PLACE, painting.position());
			level.addFreshEntity(painting);
		}
		stack.consume(1, player);
		return InteractionResult.SUCCESS;
	}

	/** The stack a broken or picked painting gives: the invention's own item for a bound carrier, else null. */
	public static @Nullable ItemStack itemFor(PaintingVariant variant) {
		PaintingBinding binding = painting(paintingSlot(variant.assetId()));
		if (binding == null) return null;
		DynamicContentDefinition current = DynamicContentCatalog.find(binding.definition().name());
		return current == null ? null : DynamicContentObjects.createStack(current);
	}

	/** Drops every loaded painting whose carrier was just freed (as a plain painting) and removes it. */
	public static void purgeUnbound(@Nullable MinecraftServer target) {
		if (target == null) return;
		int removed = 0;
		for (ServerLevel level : target.getAllLevels()) {
			List<Painting> stale = new ArrayList<>();
			for (Entity entity : level.getAllEntities()) {
				if (entity instanceof Painting painting && isUnboundCarrier(painting.getVariant().value())) stale.add(painting);
			}
			for (Painting painting : stale) {
				removeUnbound(level, painting);
				removed++;
			}
		}
		if (removed > 0) LOGGER.info("Removed {} loaded paintings of deleted inventions", removed);
	}

	/** Drops a plain painting where a painting of a freed carrier hung, and removes it. */
	public static void removeUnbound(ServerLevel level, Painting painting) {
		painting.spawnAtLocation(level, new ItemStack(Items.PAINTING));
		painting.discard();
	}

	// ---- Banner patterns in play ----

	/** Whether a stack is the loom's pattern item for at least one bound invented pattern. */
	public static boolean isPatternItem(ItemStack stack) {
		if (DynamicContentObjects.CONTENT_ID == null || stack.isEmpty() || !stack.has(DynamicContentObjects.CONTENT_ID)) {
			return false;
		}
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition == null || definition.art() == null) return false;
		for (DynamicBannerPatternSpec pattern : definition.art().patterns()) if (pattern(pattern.slot()) != null) return true;
		return false;
	}

	/** The pattern holders a pattern item offers in the loom, or null when it is not an invented pattern item. */
	public static @Nullable List<Holder<BannerPattern>> patternsOf(ItemStack stack, HolderGetter<BannerPattern> getter) {
		if (!isPatternItem(stack)) return null;
		List<Holder<BannerPattern>> holders = new ArrayList<>();
		for (DynamicBannerPatternSpec pattern : DynamicContentObjects.definition(stack).art().patterns()) {
			if (pattern(pattern.slot()) == null) continue;
			getter.get(patternKey(pattern.slot())).ifPresent(holders::add);
		}
		return holders;
	}

	/** The tooltip line of a banner layer of an invented pattern ("Red Coiled Dragon"), or null for any other. */
	public static @Nullable MutableComponent layerName(Holder<BannerPattern> pattern, DyeColor color) {
		int slot = patternSlot(pattern.value().assetId());
		if (slot < 0) return null;
		PatternBinding binding = pattern(slot);
		String name = binding == null ? "Faded Pattern" : binding.spec().name();
		return Component.translatable("color.minecraft." + color.getName()).append(" " + name);
	}

	/** {@link #layerName} from the loom screen's translation key {@code <translation_key>.<color>}. */
	public static @Nullable MutableComponent layerNameFromKey(String key) {
		String prefix = "block." + LittleChemistry.MOD_ID + ".banner." + PATTERN_PREFIX;
		if (!key.startsWith(prefix)) return null;
		int dot = key.indexOf('.', prefix.length());
		if (dot < 0) return null;
		int slot = carrierSlot(id(PATTERN_PREFIX + key.substring(prefix.length(), dot)), PATTERN_PREFIX,
				DynamicBannerPatternSpec.SLOTS);
		if (slot < 0) return null;
		DyeColor color = DyeColor.byName(key.substring(dot + 1), DyeColor.WHITE);
		PatternBinding binding = pattern(slot);
		String name = binding == null ? "Faded Pattern" : binding.spec().name();
		return Component.translatable("color.minecraft." + color.getName()).append(" " + name);
	}

	/** Per-side binding state: the painting registry it bound and the carriers' datapack values. */
	private static final class Side {
		private final String name;
		private @Nullable Registry<PaintingVariant> registry;
		private final PaintingVariant[] originals = new PaintingVariant[DynamicPaintingSpec.SLOTS];
		private final DynamicPaintingSpec[] boundSpecs = new DynamicPaintingSpec[DynamicPaintingSpec.SLOTS];
		private boolean warnedMissing;

		Side(String name) {
			this.name = name;
		}

		synchronized void reset() {
			registry = null;
			java.util.Arrays.fill(originals, null);
			java.util.Arrays.fill(boundSpecs, null);
		}

		synchronized void apply(RegistryAccess access, Bindings next) {
			Registry<PaintingVariant> current = access.lookupOrThrow(Registries.PAINTING_VARIANT);
			if (current != registry) {
				reset();
				registry = current;
				for (int slot = 0; slot < DynamicPaintingSpec.SLOTS; slot++) {
					originals[slot] = current.get(PAINTING_KEYS.get(slot)).map(Holder.Reference::value).orElse(null);
				}
				if (originals[0] == null && !warnedMissing) {
					warnedMissing = true;
					LOGGER.error("The {} painting registry has no Little Chemistry carriers; invented paintings are "
							+ "unavailable (is the mod's datapack disabled?)", name);
				}
			}
			if (originals[0] == null) return;
			boolean changed = false;
			List<Holder<PaintingVariant>> placeable = new ArrayList<>();
			for (int slot = 0; slot < DynamicPaintingSpec.SLOTS; slot++) {
				PaintingBinding binding = next.paintings()[slot];
				DynamicPaintingSpec spec = binding == null ? null : binding.spec();
				Holder.Reference<PaintingVariant> holder = current.get(PAINTING_KEYS.get(slot)).orElse(null);
				if (holder == null) continue;
				if (spec != null && spec.placeable()) placeable.add(holder);
				if (java.util.Objects.equals(spec, boundSpecs[slot])) continue;
				RegistryRebinding.swapValue(current, holder, spec == null ? originals[slot] : variant(spec));
				boundSpecs[slot] = spec;
				changed = true;
			}
			if (!changed) return;
			rebindPlaceable(current, placeable);
			LOGGER.info("Bound {} invented paintings on the {}", java.util.Arrays.stream(boundSpecs)
					.filter(java.util.Objects::nonNull).count(), name);
		}
	}

	private static void rebindPlaceable(Registry<PaintingVariant> registry, List<Holder<PaintingVariant>> placeable) {
		TagKey<PaintingVariant> tag = PaintingVariantTags.PLACEABLE;
		var named = registry.get(tag).orElse(null);
		if (named == null) return;
		List<Holder<PaintingVariant>> contents = new ArrayList<>();
		for (Holder<PaintingVariant> holder : named) {
			if (holder.unwrapKey().map(key -> paintingSlot(key.identifier()) < 0).orElse(true)) contents.add(holder);
		}
		contents.addAll(placeable);
		RegistryRebinding.bindTag(named, contents);
		RegistryRebinding.refreshHolderTags(registry);
	}
}
