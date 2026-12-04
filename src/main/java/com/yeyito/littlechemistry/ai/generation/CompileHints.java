package com.yeyito.littlechemistry.ai.generation;

import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns "this member does not exist" compile errors into the members that do. Minecraft 26.3 renamed or reshaped many
 * members models remember (hurtMarked, drop, swing, playSound, Items.WHITE_WOOL); 143 of the audited compile errors
 * were such members, and each cost a decompile-and-grep round trip.
 */
final class CompileHints {
	private static final int MAX_HINTS = 6;
	private static final int MAX_MEMBERS = 8;
	private static final Pattern UNDEFINED_METHOD = Pattern.compile(
			"The method (\\w+)\\((.*?)\\) is undefined for the type (\\S+)");
	private static final Pattern NOT_APPLICABLE = Pattern.compile(
			"The method (\\w+)\\((.*?)\\) in the type (\\S+) is not applicable for the arguments");
	private static final Pattern UNDEFINED_CONSTRUCTOR = Pattern.compile("The constructor ([\\w.$]+)\\((.*?)\\) is undefined");
	private static final Pattern MISSING_FIELD = Pattern.compile("(\\w+) cannot be resolved or is not a field");
	private static final Pattern INVISIBLE_FIELD = Pattern.compile("The field ([\\w.$]+)\\.(\\w+) is not visible");
	private static final Pattern LINE_COLUMN = Pattern.compile("^Line (\\d+), column (\\d+): error: (.*)$");
	private static final Pattern RECEIVER_BEFORE = Pattern.compile("([A-Z][\\w$]*(?:\\.[A-Z][\\w$]*)*)\\s*\\.\\s*$");
	private static final Pattern EXPLICIT_IMPORT = Pattern.compile("(?m)^\\s*import\\s+([\\w.]+)\\s*;");
	private static final Pattern WILDCARD_IMPORT = Pattern.compile("(?m)^\\s*import\\s+([\\w.]+)\\.\\*\\s*;");

	private CompileHints() {
	}

	/** Hint lines for the errors in {@code compileMessage}; {@code source} resolves simple names and receivers. */
	static List<String> hints(String compileMessage, String source) {
		Set<String> hints = new LinkedHashSet<>();
		for (String line : compileMessage.split("\\R")) {
			if (hints.size() >= MAX_HINTS) break;
			String error = line.contains("error: ") ? line.substring(line.indexOf("error: ") + 7) : line;
			String hint = hint(error, line, source);
			if (hint != null) hints.add(hint);
		}
		return List.copyOf(hints);
	}

	private static String hint(String error, String line, String source) {
		Matcher matcher = NOT_APPLICABLE.matcher(error);
		if (matcher.find()) return methods(matcher.group(3), matcher.group(1), source);
		matcher = UNDEFINED_METHOD.matcher(error);
		if (matcher.find()) return methods(matcher.group(3), matcher.group(1), source);
		matcher = UNDEFINED_CONSTRUCTOR.matcher(error);
		if (matcher.find()) {
			Class<?> type = resolve(matcher.group(1), source);
			if (type == null) return null;
			List<String> constructors = Arrays.stream(type.getConstructors()).map(CompileHints::signature)
					.limit(MAX_MEMBERS).toList();
			return constructors.isEmpty() ? type.getSimpleName() + " has no public constructor; look for a static "
					+ "factory method" : "Constructors of " + type.getName() + ": " + String.join("; ", constructors);
		}
		matcher = INVISIBLE_FIELD.matcher(error);
		if (matcher.find()) {
			Class<?> type = resolve(matcher.group(1), source);
			return type == null ? null : accessors(type, matcher.group(2));
		}
		matcher = MISSING_FIELD.matcher(error);
		if (matcher.find()) {
			Class<?> type = receiver(line, source);
			return type == null ? null : fields(type, matcher.group(1));
		}
		return null;
	}

	private static String methods(String typeName, String name, String source) {
		Class<?> type = resolve(typeName, source);
		if (type == null) return null;
		List<Method> all = new ArrayList<>(Arrays.asList(type.getMethods()));
		for (Method method : type.getDeclaredMethods()) {
			if (Modifier.isProtected(method.getModifiers())) all.add(method);
		}
		List<String> sameName = all.stream().filter(method -> method.getName().equals(name))
				.map(CompileHints::signature).distinct().sorted().limit(MAX_MEMBERS).toList();
		if (!sameName.isEmpty()) {
			return type.getSimpleName() + "." + name + " overloads in 26.3: " + String.join("; ", sameName);
		}
		List<String> close = closest(all.stream().map(Method::getName).distinct().toList(), name);
		if (close.isEmpty()) return null;
		List<String> signatures = all.stream().filter(method -> close.contains(method.getName()))
				.sorted(Comparator.comparingInt(method -> close.indexOf(method.getName())))
				.map(CompileHints::signature).distinct().limit(MAX_MEMBERS).toList();
		return type.getSimpleName() + " has no " + name + "; closest: " + String.join("; ", signatures);
	}

	private static String fields(Class<?> type, String name) {
		List<Field> all = Arrays.asList(type.getFields());
		List<String> close = closest(all.stream().map(Field::getName).toList(), name);
		if (close.isEmpty()) return null;
		List<String> described = new ArrayList<>();
		for (String candidate : close) {
			for (Field field : all) {
				if (field.getName().equals(candidate)) {
					described.add(field.getName() + " (" + field.getGenericType().getTypeName()
							.replaceAll("\\b[a-z][\\w]*\\.", "") + ")");
					break;
				}
			}
		}
		return type.getSimpleName() + " has no field " + name + "; closest: " + String.join(", ", described);
	}

	private static String accessors(Class<?> type, String field) {
		String suffix = Character.toUpperCase(field.charAt(0)) + field.substring(1);
		List<String> found = Arrays.stream(type.getMethods())
				.filter(method -> method.getName().endsWith(suffix))
				.map(CompileHints::signature).distinct().sorted().limit(MAX_MEMBERS).toList();
		return found.isEmpty() ? null : type.getSimpleName() + "." + field + " is private; use " + String.join("; ", found);
	}

	/** Up to {@value MAX_MEMBERS} names nearest to {@code wanted}: shared words first, then edit distance. */
	static List<String> closest(List<String> names, String wanted) {
		String lower = wanted.toLowerCase(Locale.ROOT);
		List<String> words = Arrays.stream(lower.split("_|(?<=[a-z])(?=[A-Z])|(?<=[a-z])(?=[a-z][A-Z])"))
				.filter(word -> word.length() >= 3).toList();
		record Scored(String name, int score) {
		}
		List<Scored> scored = new ArrayList<>();
		for (String name : names) {
			String candidate = name.toLowerCase(Locale.ROOT);
			int distance = distance(candidate, lower);
			int shared = 0;
			for (String word : lower.split("_")) if (word.length() >= 3 && candidate.contains(word)) shared++;
			for (String word : words) if (candidate.contains(word)) shared++;
			if (shared == 0 && distance > Math.max(2, lower.length() / 3)) continue;
			scored.add(new Scored(name, distance - shared * 4));
		}
		return scored.stream().sorted(Comparator.comparingInt(Scored::score).thenComparing(Scored::name))
				.map(Scored::name).distinct().limit(MAX_MEMBERS).toList();
	}

	private static int distance(String left, String right) {
		int[] previous = new int[right.length() + 1];
		int[] current = new int[right.length() + 1];
		for (int column = 0; column <= right.length(); column++) previous[column] = column;
		for (int row = 1; row <= left.length(); row++) {
			current[0] = row;
			for (int column = 1; column <= right.length(); column++) {
				int cost = left.charAt(row - 1) == right.charAt(column - 1) ? 0 : 1;
				current[column] = Math.min(Math.min(current[column - 1] + 1, previous[column] + 1),
						previous[column - 1] + cost);
			}
			int[] swap = previous;
			previous = current;
			current = swap;
		}
		return previous[right.length()];
	}

	/** The capitalized receiver right before the failing member, e.g. {@code Items} in {@code Items.WHITE_WOOL}. */
	private static Class<?> receiver(String line, String source) {
		Matcher position = LINE_COLUMN.matcher(line.strip());
		if (!position.matches() || source == null) return null;
		String[] lines = source.split("\\R", -1);
		int lineNumber = Integer.parseInt(position.group(1));
		int column = Integer.parseInt(position.group(2));
		if (lineNumber < 1 || lineNumber > lines.length) return null;
		String text = lines[lineNumber - 1];
		int end = Math.min(Math.max(column - 1, 0), text.length());
		Matcher receiver = RECEIVER_BEFORE.matcher(text.substring(0, end));
		return receiver.find() ? resolve(receiver.group(1), source) : null;
	}

	/** Resolves a simple, nested, or qualified type name the way the failing source would. */
	static Class<?> resolve(String name, String source) {
		String plain = name.replaceAll("<.*", "");
		List<String> candidates = new ArrayList<>();
		if (plain.contains(".") && Character.isLowerCase(plain.charAt(0))) candidates.add(plain);
		String outer = plain.contains(".") ? plain.substring(0, plain.indexOf('.')) : plain;
		String nested = plain.contains(".") ? plain.substring(plain.indexOf('.')).replace('.', '$') : "";
		if (source != null) {
			Matcher explicit = EXPLICIT_IMPORT.matcher(source);
			while (explicit.find()) {
				if (explicit.group(1).endsWith("." + outer)) candidates.add(explicit.group(1) + nested);
			}
			Matcher wildcard = WILDCARD_IMPORT.matcher(source);
			while (wildcard.find()) candidates.add(wildcard.group(1) + "." + outer + nested);
		}
		candidates.add("java.lang." + outer + nested);
		candidates.addAll(JavaCodeInspector.qualifiedNamesFor(outer).stream().map(qualified -> qualified + nested).toList());
		ClassLoader loader = CompileHints.class.getClassLoader();
		for (String candidate : candidates) {
			try {
				return Class.forName(candidate, false, loader);
			} catch (ClassNotFoundException | LinkageError ignored) {
				// Try the next way the name could have resolved.
			}
		}
		return null;
	}

	private static String signature(Executable executable) {
		String parameters = String.join(", ", Arrays.stream(executable.getGenericParameterTypes())
				.map(type -> type.getTypeName().replaceAll("\\b[a-z][\\w]*\\.", "").replace('$', '.')).toList());
		if (executable instanceof Constructor<?>) return executable.getDeclaringClass().getSimpleName() + "(" + parameters + ")";
		Method method = (Method) executable;
		return (Modifier.isStatic(method.getModifiers()) ? "static " : "") + method.getName() + "(" + parameters + ") -> "
				+ method.getGenericReturnType().getTypeName().replaceAll("\\b[a-z][\\w]*\\.", "").replace('$', '.');
	}
}
