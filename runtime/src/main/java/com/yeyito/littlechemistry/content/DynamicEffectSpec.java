package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * An invented status effect ("Quicksilver Poisoning", "Clockwork Haste"). Content of any kind may define up to
 * {@link DynamicAlchemy#MAX_EFFECTS}; the engine binds each to one of a fixed pool of registered effect carriers, so
 * {@code slot} is the engine's. {@code id} names it world-wide: {@code little_chemistry:<id>} works in {@code /effect},
 * food effects, potions, and {@code DynamicEffects} from any generated behavior.
 *
 * <p>{@code icon} is the 18x18 status icon the HUD and inventory draw (a 9x9 icon is drawn doubled). {@code particle}
 * is null for vanilla's swirl in {@code color}, a vanilla particle name, or {@code custom:<id>} of this content's
 * particles. {@code attributes} apply while active, times (amplifier + 1). Every {@code tickInterval} ticks the effect
 * changes health by {@code pulse} x (amplifier + 1) (positive heals, negative is magic damage that stops at half a heart
 * unless {@code lethal}) and calls {@code EffectTickBehavior}. An {@code instant} effect (like Instant Health) has no
 * duration: it applies one pulse and one tick when drunk or thrown, scaled by distance for splashes.</p>
 */
public record DynamicEffectSpec(
		String id,
		String displayName,
		DynamicEffectCategory category,
		int color,
		DynamicTextureSpec icon,
		String particle,
		List<DynamicEffectAttribute> attributes,
		int tickInterval,
		float pulse,
		boolean lethal,
		boolean instant,
		int slot,
		com.yeyito.littlechemistry.modifier.ModifierRules rules
) {
	public static final int SLOTS = 128;
	public static final int ICON_SIZE = 18;
	public static final int SMALL_ICON_SIZE = 9;
	public static final int MAX_ATTRIBUTES = 8;
	public static final int MAX_NAME_CHARS = 48;
	static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{0,47}");
	private static final Pattern CARRIER_NAME = Pattern.compile("(effect|potion)_[0-9]+");

	public DynamicEffectSpec {
		requireId(id, "Effect");
		displayName = requireName(displayName, "Effect");
		if (category == null) throw new IllegalArgumentException("Effect '" + id + "' needs a category");
		if (color < 0 || color > 0xFFFFFF) throw new IllegalArgumentException("Effect colour must be 0xRRGGBB");
		if (icon == null) throw new IllegalArgumentException("Effect '" + id + "' needs an 18x18 icon");
		if (!(icon.width() == ICON_SIZE && icon.height() == ICON_SIZE)
				&& !(icon.width() == SMALL_ICON_SIZE && icon.height() == SMALL_ICON_SIZE)) {
			throw new IllegalArgumentException("Effect icon must be 18x18 (or 9x9, drawn doubled); got "
					+ icon.width() + "x" + icon.height());
		}
		boolean visible = false;
		for (int pixel : icon.argb()) if (pixel >>> 24 != 0) visible = true;
		if (!visible) throw new IllegalArgumentException("Effect icon is fully transparent");
		if (particle != null) {
			particle = particle.strip();
			if (particle.isEmpty()) particle = null;
			else if (particle.startsWith("custom:")) {
				if (!particle.substring(7).matches("[a-z][a-z0-9_]{0,31}")) {
					throw new IllegalArgumentException("Invalid custom particle reference: " + particle);
				}
			} else DynamicParticleType.requireVanilla(particle);
		}
		attributes = attributes == null ? List.of() : List.copyOf(attributes);
		if (attributes.size() > MAX_ATTRIBUTES) {
			throw new IllegalArgumentException("An effect may change at most " + MAX_ATTRIBUTES + " attributes");
		}
		Set<String> seen = new HashSet<>();
		for (DynamicEffectAttribute attribute : attributes) {
			if (!seen.add(attribute.attribute())) {
				throw new IllegalArgumentException("Effect '" + id + "' changes " + attribute.attribute() + " twice");
			}
		}
		if (tickInterval < 1 || tickInterval > 1200) throw new IllegalArgumentException("Effect tickInterval must be 1-1200 ticks");
		if (!Float.isFinite(pulse) || Math.abs(pulse) > 100) throw new IllegalArgumentException("Effect pulse must be within +-100");
		if (slot < -1 || slot >= SLOTS) throw new IllegalArgumentException("Effect slot out of range");
		if (rules == null) rules = com.yeyito.littlechemistry.modifier.ModifierRules.NONE;
	}

	/** Compatibility constructor for effects without modifier rules. */
	public DynamicEffectSpec(String id, String displayName, DynamicEffectCategory category, int color,
			DynamicTextureSpec icon, String particle, List<DynamicEffectAttribute> attributes, int tickInterval,
			float pulse, boolean lethal, boolean instant, int slot) {
		this(id, displayName, category, color, icon, particle, attributes, tickInterval, pulse, lethal, instant, slot,
				null);
	}

	/**
	 * Adds the modifier rule vocabulary to this effect: stats and triggered rules that run while it is active, with
	 * (amplifier + 1) as the stack count (see {@code reference/contracts/modifiers.md}).
	 */
	public DynamicEffectSpec withRules(com.yeyito.littlechemistry.modifier.ModifierRules value) {
		return new DynamicEffectSpec(id, displayName, category, color, icon, particle, attributes, tickInterval, pulse,
				lethal, instant, slot, value);
	}

	public DynamicEffectSpec withRule(com.yeyito.littlechemistry.modifier.ModifierRule rule) {
		return withRules(rules.withRule(rule));
	}

	public DynamicEffectSpec withStat(com.yeyito.littlechemistry.modifier.ModifierStat stat) {
		return withRules(rules.withStat(stat));
	}

	static void requireId(String id, String subject) {
		if (id == null || !ID.matcher(id).matches()) {
			throw new IllegalArgumentException(subject + " id must match [a-z][a-z0-9_]{0,47}: " + id);
		}
		if (CARRIER_NAME.matcher(id).matches()) {
			throw new IllegalArgumentException(subject + " id '" + id + "' is reserved for engine carriers");
		}
	}

	static String requireName(String name, String subject) {
		if (name == null || name.isBlank()) throw new IllegalArgumentException(subject + " needs a display name");
		name = name.strip();
		if (name.length() > MAX_NAME_CHARS) {
			throw new IllegalArgumentException(subject + " display name is longer than " + MAX_NAME_CHARS + " characters");
		}
		for (int index = 0; index < name.length(); index++) {
			char character = name.charAt(index);
			if (character == '%' || character == '§' || Character.isISOControl(character)) {
				throw new IllegalArgumentException(subject + " display name may not contain %, section signs, or control characters");
			}
		}
		return name;
	}

	/** A harmful effect with the vanilla swirl in its colour, ticking once a second. */
	public static DynamicEffectSpec harmful(String id, String displayName, int color, DynamicTextureSpec icon) {
		return new DynamicEffectSpec(id, displayName, DynamicEffectCategory.HARMFUL, color, icon, null, List.of(), 20, 0,
				false, false, -1);
	}

	public static DynamicEffectSpec beneficial(String id, String displayName, int color, DynamicTextureSpec icon) {
		return new DynamicEffectSpec(id, displayName, DynamicEffectCategory.BENEFICIAL, color, icon, null, List.of(), 20,
				0, false, false, -1);
	}

	public static DynamicEffectSpec neutral(String id, String displayName, int color, DynamicTextureSpec icon) {
		return new DynamicEffectSpec(id, displayName, DynamicEffectCategory.NEUTRAL, color, icon, null, List.of(), 20, 0,
				false, false, -1);
	}

	/** {@code null} (vanilla swirl in the effect colour), a vanilla particle name such as {@code "flame"}, or {@code "custom:<id>"}. */
	public DynamicEffectSpec withParticle(String value) {
		return new DynamicEffectSpec(id, displayName, category, color, icon, value, attributes, tickInterval, pulse, lethal,
				instant, slot, rules);
	}

	/** Adds an attribute modifier: {@code amount} x (amplifier + 1) with operation add_value, add_multiplied_base, or add_multiplied_total. */
	public DynamicEffectSpec withAttribute(String attribute, double amount, String operation) {
		List<DynamicEffectAttribute> next = new ArrayList<>(attributes);
		next.add(new DynamicEffectAttribute(attribute, amount, operation));
		return new DynamicEffectSpec(id, displayName, category, color, icon, particle, next, tickInterval, pulse, lethal,
				instant, slot, rules);
	}

	/** How often (ticks) the health pulse applies and {@code EffectTickBehavior.effectTick} runs. */
	public DynamicEffectSpec withTickInterval(int ticks) {
		return new DynamicEffectSpec(id, displayName, category, color, icon, particle, attributes, ticks, pulse, lethal,
				instant, slot, rules);
	}

	/**
	 * Health change per tick interval, times (amplifier + 1): positive heals, negative is magic damage. Poison-like
	 * damage stops at half a heart; {@code lethal} lets it kill, like Wither.
	 */
	public DynamicEffectSpec withPulse(float health, boolean lethal) {
		return new DynamicEffectSpec(id, displayName, category, color, icon, particle, attributes, tickInterval, health,
				lethal, instant, slot, rules);
	}

	/** Makes this an instant effect (like Instant Health): one pulse and one effectTick, no duration. */
	public DynamicEffectSpec asInstant() {
		return new DynamicEffectSpec(id, displayName, category, color, icon, particle, attributes, tickInterval, pulse,
				lethal, true, slot, rules);
	}

	public DynamicEffectSpec withSlot(int value) {
		return new DynamicEffectSpec(id, displayName, category, color, icon, particle, attributes, tickInterval, pulse,
				lethal, instant, value, rules);
	}

	/** The icon as 18x18 ARGB pixels (a 9x9 icon doubled). */
	public int[] iconPixels() {
		int[] source = icon.argb();
		if (icon.width() == ICON_SIZE) return source;
		int[] result = new int[ICON_SIZE * ICON_SIZE];
		for (int y = 0; y < ICON_SIZE; y++) {
			for (int x = 0; x < ICON_SIZE; x++) result[y * ICON_SIZE + x] = source[(y / 2) * SMALL_ICON_SIZE + x / 2];
		}
		return result;
	}
}
