package com.yeyito.littlechemistry.screenfx;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * {@code verify} checks for screen effects and carried light beyond the records' own range checks: overlays that would
 * draw nothing or blind the player, played effects nothing plays, a state-driven light nothing switches on, and
 * literal effect ids passed to
 * {@link DynamicScreenFx} that this content does not define.
 */
public final class ScreenFxVerification {
	private static final Pattern CALL = Pattern.compile("\\bDynamicScreenFx\\s*\\.\\s*(play|playAround|stop|playLocal)\\s*\\(");
	private static final Pattern LITERAL = Pattern.compile("\"([^\"\\\\]*)\"");

	private ScreenFxVerification() {
	}

	public static void validate(DynamicFxSpec fx, String behaviorSource) {
		if (fx == null) fx = DynamicFxSpec.NONE;
		for (DynamicFxOverlay overlay : fx.overlays()) {
			int[] pixels = overlay.texture().argb();
			int visible = 0;
			for (int pixel : pixels) {
				int alpha = pixel >>> 24;
				if (alpha != 0) visible++;
			}
			if (visible == 0) {
				throw new IllegalArgumentException("Screen overlay '" + overlay.id() + "' is fully transparent");
			}
			int width = overlay.texture().width(), height = overlay.texture().height();
			int centre = 0, centreOpaque = 0;
			for (int y = height / 3; y < height * 2 / 3; y++) {
				for (int x = width / 3; x < width * 2 / 3; x++) {
					centre++;
					if ((pixels[y * width + x] >>> 24) >= 250) centreOpaque++;
				}
			}
			for (DynamicScreenEffect effect : fx.effects()) {
				if (!overlay.id().equals(effect.overlay()) || effect.overlayAlpha() < 0.75F) continue;
				if (centre > 0 && centreOpaque > centre * 0.6F) {
					throw new IllegalArgumentException("Screen overlay '" + overlay.id() + "' covers the middle of the "
							+ "screen opaquely at alpha " + effect.overlayAlpha() + "; players could not see. Keep the "
							+ "centre transparent or translucent, or lower the effect's overlay alpha below 0.75");
				}
			}
		}
		for (DynamicFxOverlay overlay : fx.overlays()) {
			if (fx.effects().stream().noneMatch(effect -> overlay.id().equals(effect.overlay()))) {
				throw new IllegalArgumentException("Screen overlay '" + overlay.id() + "' is not drawn by any effect");
			}
		}
		DynamicLightSpec light = fx.light();
		if (light != null && light.stateDriven()
				&& (behaviorSource == null || !behaviorSource.contains("\"" + light.state() + "\""))) {
			throw new IllegalArgumentException("Light follows state '" + light.state() + "' (whileState) but behavior "
					+ "never names it, so it would stay dark; set it with DynamicHeldState.set(stack, \"" + light.state()
					+ "\", value) (an entity: its state key), or drop whileState for a light that always shines");
		}
				List<String> referenced = referencedEffectIds(behaviorSource);
		boolean calls = behaviorSource != null && CALL.matcher(behaviorSource).find();
		for (String id : referenced) {
			DynamicScreenEffect effect = fx.effect(id);
			if (effect == null) {
				throw new IllegalArgumentException("Behavior plays undefined screen effect '" + id + "'; define it with "
						+ "DynamicScreenEffect.of(\"" + id + "\") in the factory's DynamicFxSpec");
			}
			if (effect.trigger().sustained()) {
				throw new IllegalArgumentException("Screen effect '" + id + "' runs while its state ("
						+ effect.trigger().serialized() + ") holds; behavior cannot play it. Drop the call or make "
						+ "it a played effect");
			}
		}
		for (DynamicScreenEffect effect : fx.effects()) {
			if (!effect.trigger().sustained() && !calls) {
				throw new IllegalArgumentException("Screen effect '" + effect.id() + "' is played by behavior, but "
						+ "GeneratedBehaviorImpl never calls DynamicScreenFx.play/playAround/playLocal; call it where "
						+ "the effect happens or give it a state trigger such as whileHeld()");
			}
		}
	}

	/** Literal effect ids in this content's own DynamicScreenFx calls (calls naming other content are skipped). */
	public static List<String> referencedEffectIds(String source) {
		List<String> ids = new ArrayList<>();
		if (source == null || source.isBlank()) return ids;
		Matcher calls = CALL.matcher(source);
		while (calls.find()) {
			List<String> arguments = arguments(source, calls.end());
			if (arguments == null) continue;
			String method = calls.group(1);
			String id;
			if (method.equals("playLocal")) {
				if (arguments.size() < 2) continue;
				id = literal(arguments.get(1));
			} else {
				if (arguments.size() < 3 || literal(arguments.get(1)) != null) continue;
				id = literal(arguments.get(2));
			}
			if (id != null) ids.add(id);
		}
		return ids;
	}

	private static String literal(String argument) {
		Matcher matcher = LITERAL.matcher(argument.strip());
		return matcher.matches() ? matcher.group(1) : null;
	}

	/** Top-level comma-separated arguments starting just after an opening parenthesis, or null if unbalanced. */
	private static List<String> arguments(String source, int start) {
		List<String> arguments = new ArrayList<>();
		int depth = 0;
		boolean string = false;
		boolean character = false;
		int begin = start;
		for (int index = start; index < source.length(); index++) {
			char c = source.charAt(index);
			if (string || character) {
				if (c == '\\') index++;
				else if (string && c == '"') string = false;
				else if (character && c == '\'') character = false;
				continue;
			}
			switch (c) {
				case '"' -> string = true;
				case '\'' -> character = true;
				case '(', '[', '{' -> depth++;
				case ')', ']', '}' -> {
					if (depth == 0) {
						if (index > begin || !arguments.isEmpty()) arguments.add(source.substring(begin, index));
						return arguments;
					}
					depth--;
				}
				case ',' -> {
					if (depth == 0) {
						arguments.add(source.substring(begin, index));
						begin = index + 1;
					}
				}
				default -> {
				}
			}
		}
		return null;
	}
}
