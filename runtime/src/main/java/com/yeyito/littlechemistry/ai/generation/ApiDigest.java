package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.content.DynamicContentType;

import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A compact signature digest of the Little Chemistry types one result kind is built from: definition records with
 * their components, enums with their constants, builder/API helpers, and the callbacks that kind may implement. It is
 * generated from the running classes, so it never drifts. Jobs used to decompile the mod's own records (Live 73 times,
 * DynamicItemProperties 66) before writing a line.
 */
final class ApiDigest {
	private static final String ROOT_PACKAGE = "com.yeyito.littlechemistry.";
	private static final int MAX_CHARS = 16_000;
	private static final int MAX_ENUM_CONSTANTS = 40;
	private static final Map<String, String> CACHE = new ConcurrentHashMap<>();
	/** Per-kind specs: reachable from the shared builder, but only the chosen kind's belong in its digest. */
	private static final Set<String> KIND_SPECS = Set.of("DynamicItemProperties", "DynamicBlockProperties",
			"DynamicBlockModel", "DynamicWorkstationSpec", "DynamicStorageSpec", "DynamicEntityProperties",
			"DynamicEntityModel", "DynamicArmorProperties", "DynamicArmorDisplayTextureSpec", "DynamicArmorGeometry",
			"DynamicItemVisuals", "DynamicProjectileWeaponSpec", "DynamicHeldModel", "DynamicHeldView", "DynamicHeldState",
			"DynamicFluidSpec", "DynamicEffectSpec", "DynamicPotionSpec", "DynamicAlchemy", "DynamicModifierSpec", "DynamicSound", "SoundRecipe", "DynamicPlayerForm",
			"DynamicPlayerPose", "DynamicPlayerShape", "DynamicAbilitySpec", "DynamicEnchantmentSpec", "DynamicWorldgenSpec",
			"DynamicRenderFx", "DynamicBlockConnections", "DynamicTransportSpec", "DynamicFxSpec", "DynamicLightSpec",
			"DynamicScreenEffect", "DynamicFxTrigger", "DynamicFxOverlay",
			"DynamicCreatureSpec", "DynamicBossSpec", "DynamicBossPhase", "DynamicMinions", "DynamicTamingSpec",
			"DynamicBreedingSpec", "DynamicMountSpec", "DynamicItemMatcher",
			"DynamicWeatherSpec", "DynamicScreenSpec", "DynamicProgressionSpec", "DynamicDimensionSpec",
			"DynamicArtSpec", "DynamicPaintingSpec", "DynamicBannerPatternSpec",
			"DynamicNpcSpec", "DynamicNpcTrade", "DynamicNpcGift", "DynamicNpcStack");

	private ApiDigest() {
	}

	/** The digest for a validated {@code kind:capability} pair, e.g. {@code item:ordinary} or {@code workstation:workstation}. */
	static String forResult(String kind, String capability, DynamicContentType type) {
		return CACHE.computeIfAbsent(kind + ":" + capability, ignored -> build(kind, capability, type));
	}

	private static String build(String kind, String capability, DynamicContentType type) {
		List<String> roots = new ArrayList<>(List.of(
				"com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder",
				"com.yeyito.littlechemistry.content.DynamicTextureSpec",
				"com.yeyito.littlechemistry.content.DynamicRarity"));
		switch (type) {
			case ITEM -> {
				roots.add("com.yeyito.littlechemistry.content.DynamicItemProperties");
				roots.add("com.yeyito.littlechemistry.content.DynamicItemUse");
				roots.add("com.yeyito.littlechemistry.content.DynamicItemBar");
				roots.add("com.yeyito.littlechemistry.content.DynamicItemTags");
				roots.add("com.yeyito.littlechemistry.behavior.DynamicItemUsingContext");
				roots.add("com.yeyito.littlechemistry.content.DynamicHeldModel");
				roots.add("com.yeyito.littlechemistry.content.DynamicHeldView");
				roots.add("com.yeyito.littlechemistry.content.DynamicHeldState");
				roots.add("com.yeyito.littlechemistry.art.DynamicPaintingSpec");
				roots.add("com.yeyito.littlechemistry.art.DynamicBannerPatternSpec");
			}
			case BLOCK -> {
				roots.add("com.yeyito.littlechemistry.content.DynamicBlockProperties");
				roots.add("com.yeyito.littlechemistry.content.DynamicBlockModel");
				roots.add("com.yeyito.littlechemistry.transport.DynamicBlockConnections");
				roots.add("com.yeyito.littlechemistry.transport.DynamicTransportSpec");
				roots.add("com.yeyito.littlechemistry.behavior.DynamicTransportContext");
				roots.add("com.yeyito.littlechemistry.transport.Transport");
			}
			case ARMOR -> {
				roots.add("com.yeyito.littlechemistry.content.DynamicArmorProperties");
				roots.add("com.yeyito.littlechemistry.content.DynamicArmorDisplayTextureSpec");
				roots.add("com.yeyito.littlechemistry.content.DynamicArmorGeometry");
				roots.add("com.yeyito.littlechemistry.content.DynamicItemTags");
			}
			case ENTITY -> {
				roots.add("com.yeyito.littlechemistry.content.DynamicEntityProperties");
				roots.add("com.yeyito.littlechemistry.content.DynamicEntityModel");
			}
		}
		if (kind.equals("workstation")) roots.add("com.yeyito.littlechemistry.content.DynamicWorkstationSpec");
		if (capability.equals("storage")) roots.add("com.yeyito.littlechemistry.content.DynamicStorageSpec");
		if (capability.equals("fluid")) roots.add("com.yeyito.littlechemistry.content.DynamicFluidSpec");
		if (capability.equals("enchantment")) {
			roots.add("com.yeyito.littlechemistry.content.DynamicEnchantmentSpec");
			roots.add("com.yeyito.littlechemistry.behavior.DynamicEnchantmentContext");
		}
		if (capability.equals("projectile_weapon")) {
			roots.add("com.yeyito.littlechemistry.content.DynamicItemVisuals");
			roots.add("com.yeyito.littlechemistry.content.DynamicProjectileWeaponSpec");
		}
		for (DynamicBehaviorCapability callback : DynamicBehaviorCapability.values()) {
			if (callback == DynamicBehaviorCapability.LIVE || callback == DynamicBehaviorCapability.ABILITY
					|| callback == DynamicBehaviorCapability.SCREEN) continue;
			if (!applies(type, kind, capability, callback)) continue;
			roots.add(callback.interfaceClass().getName());
		}
		roots.add("com.yeyito.littlechemistry.ai.generation.GeneratedContentApi");
		return digest("Signatures for " + kind + " (" + capability + ")", roots);
	}

	/** Invented effects and potions: specs, effect callbacks, and the DynamicEffects helpers, appended to effects.md. */
	static String effects() {
		return CACHE.computeIfAbsent("effects", ignored -> digest("Effect and potion API signatures", List.of(
				"com.yeyito.littlechemistry.content.DynamicEffectSpec", "com.yeyito.littlechemistry.content.DynamicPotionSpec",
				"com.yeyito.littlechemistry.content.DynamicPotionEffect",
				"com.yeyito.littlechemistry.content.DynamicBrewingRecipe",
				"com.yeyito.littlechemistry.behavior.DynamicEffectContext",
				"com.yeyito.littlechemistry.behavior.EffectTickBehavior",
				"com.yeyito.littlechemistry.behavior.EffectStartedBehavior",
				"com.yeyito.littlechemistry.behavior.EffectEndedBehavior",
				"com.yeyito.littlechemistry.behavior.EffectHurtBehavior",
				"com.yeyito.littlechemistry.behavior.EffectAttackBehavior",
				"com.yeyito.littlechemistry.effect.DynamicEffects")));
	}

	/** The live-feature API (Live, Hook, HookCall, ClientLive), appended to live.md. */
	static String live() {
		return CACHE.computeIfAbsent("live", ignored -> digest("Live API signatures", List.of(
				"com.yeyito.littlechemistry.live.Live", "com.yeyito.littlechemistry.live.Hook",
				"com.yeyito.littlechemistry.live.HookCall", "com.yeyito.littlechemistry.live.TimeField",
				"com.yeyito.littlechemistry.live.client.ClientLive")));
	}

	/** The talking-NPC persona API, appended to npc.md. */
	static String npc() {
		return CACHE.computeIfAbsent("npc", ignored -> digest("NPC API signatures", List.of(
				"com.yeyito.littlechemistry.npc.DynamicNpcSpec", "com.yeyito.littlechemistry.npc.DynamicNpcTrade",
				"com.yeyito.littlechemistry.npc.DynamicNpcGift", "com.yeyito.littlechemistry.npc.DynamicNpcStack")));
	}

	/** The natural-occurrence API, appended to worldgen.md. */
	static String worldgen() {
		return CACHE.computeIfAbsent("worldgen", ignored -> digest("Worldgen API signatures", List.of(
				"com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec",
				"com.yeyito.littlechemistry.behavior.PlantGrowthBehavior")));
	}

	/** The invented-dimension API, appended to dimension.md. */
	static String dimension() {
		return CACHE.computeIfAbsent("dimension", ignored -> digest("Dimension API signatures", List.of(
				"com.yeyito.littlechemistry.dimension.DynamicDimensionSpec",
				"com.yeyito.littlechemistry.dimension.DynamicDimensions",
				"com.yeyito.littlechemistry.dimension.DynamicRealmArrival",
				"com.yeyito.littlechemistry.dimension.DynamicRealmRules",
				"com.yeyito.littlechemistry.dimension.RealmLink",
				"com.yeyito.littlechemistry.dimension.RealmExit",
				"com.yeyito.littlechemistry.dimension.RealmCondition",
				"com.yeyito.littlechemistry.dimension.Realms")));
	}

	/** Realm atmospheres (sound beds, stingers, look, music, transitions), appended to atmosphere.md. */
	static String atmosphere() {
		return CACHE.computeIfAbsent("atmosphere", ignored -> digest("Atmosphere API signatures", List.of(
				"com.yeyito.littlechemistry.ambience.DynamicAtmosphere",
				"com.yeyito.littlechemistry.ambience.AmbienceLayer",
				"com.yeyito.littlechemistry.ambience.AmbienceStinger",
				"com.yeyito.littlechemistry.ambience.AmbienceCondition",
				"com.yeyito.littlechemistry.ambience.AtmosphereLook",
				"com.yeyito.littlechemistry.ambience.AtmosphereMusic",
				"com.yeyito.littlechemistry.ambience.AtmosphereTransition",
				"com.yeyito.littlechemistry.ambience.Atmospheres")));
	}

	/** Generated-level API (generators, canvas, pieces, layout helpers), appended to levelgen.md. */
	static String levelgen() {
		return CACHE.computeIfAbsent("levelgen", ignored -> digest("Level generation API signatures", List.of(
				"com.yeyito.littlechemistry.levelgen.LevelGenerator", "com.yeyito.littlechemistry.levelgen.LevelCanvas",
				"com.yeyito.littlechemistry.levelgen.LevelBlock", "com.yeyito.littlechemistry.levelgen.LevelSetup",
				"com.yeyito.littlechemistry.levelgen.LevelPiece", "com.yeyito.littlechemistry.levelgen.LevelLoot",
				"com.yeyito.littlechemistry.levelgen.LevelMarker", "com.yeyito.littlechemistry.levelgen.LevelMarkers",
				"com.yeyito.littlechemistry.levelgen.LevelNoise", "com.yeyito.littlechemistry.levelgen.LevelGrid",
				"com.yeyito.littlechemistry.levelgen.LevelRooms", "com.yeyito.littlechemistry.levelgen.LevelMaze",
				"com.yeyito.littlechemistry.levelgen.LevelMemo", "com.yeyito.littlechemistry.dimension.DynamicRealmTerrain")));
	}

	/** The progression API (trades, professions, loot, advancements), appended to progression.md. */
	static String progression() {
		return CACHE.computeIfAbsent("progression", ignored -> digest("Progression API signatures", List.of(
				"com.yeyito.littlechemistry.progression.DynamicProgressionSpec", "com.yeyito.littlechemistry.progression.DynamicTrade",
				"com.yeyito.littlechemistry.progression.DynamicProfession", "com.yeyito.littlechemistry.progression.DynamicLoot",
				"com.yeyito.littlechemistry.progression.DynamicAdvancement", "com.yeyito.littlechemistry.progression.DynamicObjective",
				"com.yeyito.littlechemistry.progression.Progression")));
	}

	/** The quest API, appended to quests.md. */
	static String quests() {
		return CACHE.computeIfAbsent("quests", ignored -> digest("Quest API signatures", List.of(
				"com.yeyito.littlechemistry.progression.DynamicQuest",
				"com.yeyito.littlechemistry.progression.DynamicQuestStart")));
	}

	/** Invented weather and sky objects, appended to weather.md. */
	static String weather() {
		return CACHE.computeIfAbsent("weather", ignored -> digest("Weather API signatures", List.of(
				"com.yeyito.littlechemistry.weather.DynamicWeatherSpec",
				"com.yeyito.littlechemistry.weather.DynamicWeatherEvent",
				"com.yeyito.littlechemistry.weather.DynamicPrecipitation",
				"com.yeyito.littlechemistry.weather.DynamicSkyTint",
				"com.yeyito.littlechemistry.weather.DynamicSkyObject",
				"com.yeyito.littlechemistry.weather.DynamicWeather",
				"com.yeyito.littlechemistry.behavior.DynamicWeatherContext",
				"com.yeyito.littlechemistry.behavior.WeatherTickBehavior",
				"com.yeyito.littlechemistry.behavior.WeatherStartedBehavior",
				"com.yeyito.littlechemistry.behavior.WeatherEndedBehavior",
				"com.yeyito.littlechemistry.behavior.WeatherExposureBehavior")));
	}

	/** The abilities/meters/HUD API, appended to abilities.md. */
	static String abilities() {
		return CACHE.computeIfAbsent("abilities", ignored -> digest("Ability API signatures", List.of(
				"com.yeyito.littlechemistry.ability.DynamicAbilitySpec", "com.yeyito.littlechemistry.ability.DynamicMeter",
				"com.yeyito.littlechemistry.ability.DynamicAbility", "com.yeyito.littlechemistry.ability.DynamicHudElement",
				"com.yeyito.littlechemistry.ability.Abilities", "com.yeyito.littlechemistry.behavior.AbilityBehavior",
				"com.yeyito.littlechemistry.behavior.DynamicAbilityContext")));
	}

	/** The screens/displays/books API, appended to screens.md. */
	static String screens() {
		return CACHE.computeIfAbsent("screens", ignored -> digest("Screen API signatures", List.of(
				"com.yeyito.littlechemistry.screen.DynamicScreenSpec", "com.yeyito.littlechemistry.screen.DynamicScreen",
				"com.yeyito.littlechemistry.screen.DynamicWidget", "com.yeyito.littlechemistry.screen.DynamicDisplay",
				"com.yeyito.littlechemistry.screen.DynamicBook", "com.yeyito.littlechemistry.screen.Screens",
				"com.yeyito.littlechemistry.behavior.ScreenBehavior",
				"com.yeyito.littlechemistry.behavior.DynamicScreenContext")));
	}

	/** The behavior sound API, appended to sounds.md. */
	static String sounds() {
		return CACHE.computeIfAbsent("sounds", ignored -> digest("Sound API signatures", List.of(
				"com.yeyito.littlechemistry.sound.DynamicSounds", "com.yeyito.littlechemistry.sound.DynamicSound",
				"com.yeyito.littlechemistry.sound.DynamicSoundRole")));
	}

	/** Creature mechanics (bosses, pets, breeding, mounts, styles), appended to creatures.md. */
	static String creatures() {
		return CACHE.computeIfAbsent("creatures", ignored -> digest("Creature API signatures", List.of(
				"com.yeyito.littlechemistry.creature.DynamicMovementStyle",
				"com.yeyito.littlechemistry.creature.DynamicBossSpec", "com.yeyito.littlechemistry.creature.DynamicBossPhase",
				"com.yeyito.littlechemistry.creature.DynamicMinions", "com.yeyito.littlechemistry.creature.DynamicTamingSpec",
				"com.yeyito.littlechemistry.creature.DynamicBreedingSpec",
				"com.yeyito.littlechemistry.creature.DynamicMountSpec",
				"com.yeyito.littlechemistry.behavior.CreatureEventBehavior",
				"com.yeyito.littlechemistry.behavior.DynamicCreatureEvent")));
	}

	/** The player-form API, appended to players.md. */
	static String players() {
		return CACHE.computeIfAbsent("players", ignored -> digest("Player form API signatures", List.of(
				"com.yeyito.littlechemistry.content.DynamicPlayerForm",
				"com.yeyito.littlechemistry.content.DynamicPlayerPose",
				"com.yeyito.littlechemistry.content.DynamicPlayerShape",
				"com.yeyito.littlechemistry.content.DynamicPlayerTrigger",
				"com.yeyito.littlechemistry.content.DynamicPlayerForms")));
	}

	/** Render-effect records and the beam API, appended to renderfx.md. */
	static String renderFx() {
		return CACHE.computeIfAbsent("renderfx", ignored -> digest("Render effects signatures", List.of(
				"com.yeyito.littlechemistry.content.DynamicRenderFx", "com.yeyito.littlechemistry.content.DynamicGlowLayer",
				"com.yeyito.littlechemistry.content.DynamicTextureAnimation",
				"com.yeyito.littlechemistry.content.DynamicBeamStyle", "com.yeyito.littlechemistry.renderfx.DynamicBeams",
				"com.yeyito.littlechemistry.renderfx.BeamEndpoint")));
	}

	static String digest(String title, List<String> roots) {
		StringBuilder digest = new StringBuilder("# " + title + "\n"
				+ "Generated from the running classes; types are simple names. Records list their canonical "
				+ "components, enums their constants, callbacks their single method.\n");
		Set<Class<?>> seen = new LinkedHashSet<>();
		Deque<Class<?>> queue = new ArrayDeque<>();
		for (String root : roots) {
			try {
				queue.add(Class.forName(root, false, ApiDigest.class.getClassLoader()));
			} catch (ClassNotFoundException | LinkageError absent) {
				// A type renamed by another change simply drops out of the digest.
			}
		}
		while (!queue.isEmpty() && digest.length() < MAX_CHARS) {
			Class<?> type0 = queue.removeFirst();
			if (KIND_SPECS.contains(type0.getSimpleName()) && !roots.contains(type0.getName())) continue;
			if (!seen.add(type0)) continue;
			try {
				String entry = describe(type0, queue);
				if (entry != null) digest.append('\n').append(entry);
			} catch (RuntimeException | LinkageError unloadable) {
				// A dedicated server refuses client classes (ClientLive's Minecraft parameters): leave that type out.
			}
		}
		if (digest.length() > MAX_CHARS) {
			digest.setLength(MAX_CHARS);
			digest.append("\n… (truncated; decompile the remaining types with class_source)");
		}
		return digest.toString();
	}

	private static boolean applies(DynamicContentType type, String kind, String capability,
			DynamicBehaviorCapability callback) {
		if (callback.name().startsWith("WORKSTATION") != kind.equals("workstation")) return false;
		if (callback.name().startsWith("PROJECTILE_") && callback != DynamicBehaviorCapability.PROJECTILE_HIT_BLOCK) {
			return capability.equals("projectile_weapon");
		}
		if (callback.name().startsWith("FLUID_")) return capability.equals("fluid");
		if (callback.name().startsWith("ENCHANTMENT_")) return capability.equals("enchantment");
		if (callback.name().startsWith("EFFECT_")) return false; // Listed in effects.md's own digest.
		if (callback == DynamicBehaviorCapability.MODIFIER_ACTION) return false; // Listed in modifiers.md's digest.
		if (callback == DynamicBehaviorCapability.PLANT_GROWTH) return false; // Listed in worldgen.md's own digest.
		if (capability.equals("fluid") && (callback == DynamicBehaviorCapability.USE_AIR
				|| callback == DynamicBehaviorCapability.USE_ON_BLOCK)) return false;
		try {
			WorkspaceGenerationVerifier.validateCapabilities(type, "public final class GeneratedBehaviorImpl implements "
					+ callback.qualifiedInterfaceName() + " {}");
			return true;
		} catch (IllegalArgumentException notForThisKind) {
			return false;
		}
	}

	private static String describe(Class<?> type, Deque<Class<?>> queue) {
		if (!Modifier.isPublic(type.getModifiers())) return null;
		StringBuilder text = new StringBuilder();
		if (type.isEnum()) {
			// Names come from the fields: initializing an enum such as DynamicMaterial pulls in game registries.
			List<String> constants = Arrays.stream(type.getDeclaredFields()).filter(Field::isEnumConstant)
					.map(Field::getName).toList();
			text.append("enum ").append(type.getSimpleName()).append(" { ");
			text.append(String.join(", ", constants.stream().limit(MAX_ENUM_CONSTANTS).toList()));
			if (constants.size() > MAX_ENUM_CONSTANTS) text.append(", …");
			text.append(" }");
			return text.toString();
		}
		if (type.isRecord()) {
			text.append("record ").append(type.getSimpleName()).append('(');
			List<String> components = new ArrayList<>();
			for (RecordComponent component : type.getRecordComponents()) {
				components.add(simple(component.getGenericType()) + " " + component.getName());
				enqueue(component.getGenericType(), queue);
			}
			text.append(String.join(", ", components)).append(')');
		} else if (type.isInterface()) {
			text.append("interface ").append(type.getSimpleName());
		} else {
			text.append("class ").append(type.getSimpleName());
		}
		List<String> members = new ArrayList<>();
		for (Field field : type.getDeclaredFields()) {
			int modifiers = field.getModifiers();
			if (Modifier.isPublic(modifiers) && Modifier.isStatic(modifiers) && Modifier.isFinal(modifiers)
					&& (field.getType().isPrimitive() || field.getType() == String.class)) {
				try {
					members.add(field.getName() + " = " + field.get(null));
				} catch (IllegalAccessException | LinkageError unavailable) {
					members.add(field.getName());
				}
			}
		}
		boolean recordType = type.isRecord();
		List<Executable> executables = new ArrayList<>();
		if (!recordType && !type.isInterface()) executables.addAll(Arrays.asList(type.getConstructors()));
		for (Method method : type.getDeclaredMethods()) {
			int modifiers = method.getModifiers();
			if (!Modifier.isPublic(modifiers) || method.isSynthetic() || method.isBridge()) continue;
			// Record accessors and Object methods add nothing; record statics (factories, presets) do.
			if (recordType && !Modifier.isStatic(modifiers)) continue;
			if (Set.of("equals", "hashCode", "toString").contains(method.getName())) continue;
			executables.add(method);
		}
		if (recordType) {
			// Extra public constructors are compatibility overloads; the canonical form above is the one to use.
			executables.sort(Comparator.comparing(Executable::getName));
		}
		for (Executable executable : executables) {
			members.add(signature(executable));
			for (Type parameter : executable.getGenericParameterTypes()) enqueue(parameter, queue);
			// Return types too: a callback's WorkstationRecipeRequest is as needed as its parameters.
			if (executable instanceof Method method) enqueue(method.getGenericReturnType(), queue);
		}
		if (!members.isEmpty()) text.append(" {\n  ").append(String.join("\n  ", members)).append("\n}");
		return text.toString();
	}

	private static void enqueue(Type type, Deque<Class<?>> queue) {
		if (type instanceof ParameterizedType parameterized) {
			enqueue(parameterized.getRawType(), queue);
			for (Type argument : parameterized.getActualTypeArguments()) enqueue(argument, queue);
		} else if (type instanceof Class<?> raw) {
			Class<?> element = raw.isArray() ? raw.getComponentType() : raw;
			if (element.getName().startsWith(ROOT_PACKAGE) && !element.getName().contains(".client.")
					&& !element.getSimpleName().equals("DynamicContentDefinition")) {
				queue.addLast(element);
			}
		}
	}

	private static String signature(Executable executable) {
		String parameters = String.join(", ", Arrays.stream(executable.getGenericParameterTypes())
				.map(ApiDigest::simple).toList());
		if (!(executable instanceof Method method)) return "new " + executable.getDeclaringClass().getSimpleName()
				+ "(" + parameters + ")";
		return (Modifier.isStatic(method.getModifiers()) ? "static " : "") + simple(method.getGenericReturnType()) + " "
				+ method.getName() + "(" + parameters + ")";
	}

	private static String simple(Type type) {
		return type.getTypeName().replaceAll("\\b[a-z][\\w]*\\.", "").replace('$', '.');
	}
}
