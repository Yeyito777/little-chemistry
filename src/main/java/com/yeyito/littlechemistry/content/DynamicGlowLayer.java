package com.yeyito.littlechemistry.content;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An emissive layer drawn full-bright over one of the content's own textures wherever that texture is drawn: the icon
 * (inventory, hand, ground, frames), block faces, entity skins and models, worn armor, held-model skins. Its pixels are
 * painted over the base at full brightness, so only the glowing parts are opaque (eyes, runes, machine lights); clear
 * pixels leave the base as it is. It is the same size as its target.
 *
 * <p>{@code intensity} is an expression (the rig expression language: {@code sin} takes degrees) evaluated every frame
 * and clamped to 0..1; it scales the layer's opacity. Sources: {@code time} (seconds), {@code day_time} (0..1, 0 = noon,
 * 0.5 = midnight), {@code seed} (0..1, fixed per entity, block, or stack so copies do not pulse in step) and
 * {@code state.<name>}: a stack's {@code DynamicHeldState}, a block's {@code DynamicBlockState} (numbers or
 * true/false), or an entity's {@code DynamicEntityState}. Start from {@link #over} and refine with {@link #pulsing},
 * {@link #whenState} or {@link #withIntensity}.</p>
 *
 * @param target    SHA-256 of the texture this layer glows over (set by {@link #over})
 * @param texture   the glow pixels, the target's size
 * @param intensity 0..1 opacity expression, "1" for always on
 */
public record DynamicGlowLayer(String target, DynamicTextureSpec texture, String intensity) {
	public static final String[] SOURCES = {"time", "day_time", "seed"};
	public static final int SOURCE_COUNT = SOURCES.length;
	public static final int MAX_STATES = 8;
	private static final Pattern STATE = Pattern.compile("state\\.([a-z][a-z0-9_]{0,31})");

	public DynamicGlowLayer {
		if (target == null || !target.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Glow layer target hash is invalid");
		if (texture == null) throw new IllegalArgumentException("Glow layer needs a texture");
		intensity = intensity == null || intensity.isBlank() ? "1" : intensity.strip();
		parse(intensity, stateNames(intensity));
		boolean visible = false;
		for (int pixel : texture.argb()) {
			if ((pixel >>> 24) != 0) {
				visible = true;
				break;
			}
		}
		if (!visible) ValidationProblems.report("A glow layer has no visible pixel: paint the glowing parts opaque");
	}

	/** Glows over {@code base} (an icon, block face, skin, or held-model skin) with {@code glow}'s pixels. */
	public static DynamicGlowLayer over(DynamicTextureSpec base, DynamicTextureSpec glow) {
		if (base.width() != glow.width() || base.height() != glow.height()) {
			throw new IllegalArgumentException("A glow layer must match its texture's size: " + base.width() + "x"
					+ base.height() + ", not " + glow.width() + "x" + glow.height());
		}
		return new DynamicGlowLayer(hash(base), glow, "1");
	}

	/** Glows over a 64x32 worn armor sheet. */
	public static DynamicGlowLayer over(DynamicArmorDisplayTextureSpec base, DynamicTextureSpec glow) {
		glow.requireDimensions(DynamicArmorDisplayTextureSpec.WIDTH, DynamicArmorDisplayTextureSpec.HEIGHT);
		return new DynamicGlowLayer(hash(base), glow, "1");
	}

	/** Glows over a model texture (block face, entity skin, held-model skin, armor rig skin). */
	public static DynamicGlowLayer over(DynamicBlockTexture base, DynamicTextureSpec glow) {
		DynamicGlowLayer layer = over(base.texture(), glow);
		return new DynamicGlowLayer(base.hash(), layer.texture(), "1");
	}

	public DynamicGlowLayer withIntensity(String expression) {
		return new DynamicGlowLayer(target, texture, expression);
	}

	/** Breathes between {@code minimum} and full once every {@code periodSeconds}, each copy at its own phase. */
	public DynamicGlowLayer pulsing(double periodSeconds, double minimum) {
		if (!(periodSeconds > 0.05 && periodSeconds <= 600)) throw new IllegalArgumentException("Pulse period must be 0.05-600 s");
		double low = Math.clamp(minimum, 0.0, 1.0);
		String pulse = String.format(java.util.Locale.ROOT, "lerp(%.4f, 1, 0.5 + 0.5 * sin((time / %.4f + seed) * 360))",
				low, periodSeconds);
		return withIntensity(intensity.equals("1") ? pulse : "(" + intensity + ") * " + pulse);
	}

	/** Lit only while {@code state.<name>} is non-zero (scaled by its value when it is a fraction). */
	public DynamicGlowLayer whenState(String name) {
		if (name == null || !name.matches("[a-z][a-z0-9_]{0,31}")) throw new IllegalArgumentException("Invalid state name: " + name);
		String gate = "clamp(state." + name + ", 0, 1)";
		return withIntensity(intensity.equals("1") ? gate : "(" + intensity + ") * " + gate);
	}

	/** The {@code state.<name>} names the intensity reads, in order of first use. */
	public Set<String> stateNames() {
		return stateNames(intensity);
	}

	public boolean constant() {
		return parse(intensity, stateNames(intensity)).isConstant();
	}

	/** Parses against {@code time}, {@code day_time}, {@code seed} and then {@code states} in order. */
	public static DynamicRigExpression parse(String expression, Set<String> states) {
		java.util.List<String> ordered = java.util.List.copyOf(states);
		try {
			return DynamicRigExpression.parse(expression, name -> {
				for (int index = 0; index < SOURCES.length; index++) if (SOURCES[index].equals(name)) return index;
				if (name.startsWith("state.")) {
					int index = ordered.indexOf(name.substring(6));
					return index < 0 ? -1 : SOURCE_COUNT + index;
				}
				return -1;
			});
		} catch (IllegalArgumentException error) {
			throw new IllegalArgumentException("Glow intensity: " + error.getMessage()
					+ " (sources: time, day_time, seed, state.<name>)", error);
		}
	}

	static Set<String> stateNames(String expression) {
		Set<String> names = new LinkedHashSet<>();
		Matcher matcher = STATE.matcher(expression);
		while (matcher.find()) names.add(matcher.group(1));
		if (names.size() > MAX_STATES) throw new IllegalArgumentException("A glow reads at most " + MAX_STATES + " states");
		return names;
	}

	static String hash(DynamicTextureSpec texture) {
		try {
			return DynamicTextureAsset.sha256(texture.renderPng());
		} catch (IOException error) {
			throw new IllegalArgumentException("Could not encode texture", error);
		}
	}

	static String hash(DynamicArmorDisplayTextureSpec texture) {
		try {
			return DynamicTextureAsset.sha256(texture.renderPng());
		} catch (IOException error) {
			throw new IllegalArgumentException("Could not encode texture", error);
		}
	}
}
