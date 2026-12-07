package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generation-time checks of a sound library: every recipe renders (within its CPU budget, not silent, finite) and
 * every literal sound a behavior passes to {@link DynamicSounds} exists. All problems are reported at once.
 */
public final class DynamicSoundVerifier {
	private static final Pattern CALL = Pattern.compile("DynamicSounds\\s*\\.\\s*(play|loop|stopLoop|exists|event)\\s*\\(");
	private static final Pattern LITERAL = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");

	private DynamicSoundVerifier() {
	}

	public static void verify(List<DynamicSound> sounds, String behaviorSource) {
		List<String> problems = new ArrayList<>();
		for (DynamicSound sound : sounds) {
			long started = System.nanoTime();
			try {
				SoundSynth.render(sound.recipe());
			} catch (RuntimeException failure) {
				problems.add("Sound " + sound.id() + " does not render: " + failure.getMessage());
				continue;
			}
			long millis = (System.nanoTime() - started) / 1_000_000;
			if (millis > 4_000) {
				problems.add(String.format(Locale.ROOT, "Sound %s took %d ms to render (cost %s); simplify it (fewer "
						+ "voices, notes, or repeats, or a shorter duration)", sound.id(), millis,
						SoundSynth.describeCost(sound.recipe())));
			}
		}
		Set<String> own = new LinkedHashSet<>();
		for (DynamicSound sound : sounds) own.add(sound.id());
		for (String reference : referencedSounds(behaviorSource)) {
			if (reference.contains(":")) continue;
			int slash = reference.indexOf('/');
			if (slash < 0) {
				if (!own.contains(reference)) {
					problems.add("Behavior plays sound \"" + reference + "\", which this result does not define"
							+ (own.isEmpty() ? " (it has no sounds)" : " (it has: " + String.join(", ", own) + ")"));
				}
				continue;
			}
			DynamicContentDefinition other = DynamicContentCatalog.find(reference.substring(0, slash));
			if (other == null || other.sound(reference.substring(slash + 1)) == null) {
				problems.add("Behavior plays sound \"" + reference + "\", but no existing result has that sound");
			}
		}
		if (!problems.isEmpty()) throw new IllegalArgumentException(String.join("\n", problems));
	}

	/** The first string literal of each {@code DynamicSounds.play/loop/stopLoop/exists/event(...)} call. */
	static List<String> referencedSounds(String source) {
		List<String> references = new ArrayList<>();
		if (source == null || source.isEmpty()) return references;
		Matcher call = CALL.matcher(source);
		while (call.find()) {
			int end = source.indexOf(';', call.end());
			if (end < 0) end = source.length();
			Matcher literal = LITERAL.matcher(source.substring(call.end(), end));
			if (literal.find()) references.add(literal.group(1));
		}
		return references;
	}
}
