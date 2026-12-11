package com.yeyito.littlechemistry.ai.preview;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Runs the cube tool's strict checks ({@code check}: z-fighting, stretched texels, uvs past the edge, bad files;
 * {@code lint}: texel density and texture style against vanilla) on a {@link CubeProject}. cube is optional: a host
 * names it with {@code -Dlittlechemistry.cube=PATH} or {@code LITTLECHEMISTRY_CUBE}, else {@code cube} on the PATH is
 * used; without it the project is still written and only these checks are skipped.
 */
public final class CubeCheck {
	private static final long TIMEOUT_SECONDS = 60;
	private static final int MAX_LINES = 40;

	private CubeCheck() {
	}

	public record Findings(String check, List<String> problems, String lint, List<String> lintFlags) {
	}

	/** The cube executable, or null when this host has none. */
	public static Path binary() {
		String configured = System.getProperty("littlechemistry.cube");
		if (configured == null || configured.isBlank()) configured = System.getenv("LITTLECHEMISTRY_CUBE");
		if (configured != null && !configured.isBlank()) {
			Path path = Path.of(configured.strip());
			return Files.isExecutable(path) ? path : null;
		}
		String search = System.getenv("PATH");
		if (search == null) return null;
		for (String directory : search.split(java.io.File.pathSeparator)) {
			if (directory.isBlank()) continue;
			Path candidate = Path.of(directory, "cube");
			if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) return candidate;
		}
		return null;
	}

	/** Checks and lints the project's namespace; problems keep cube's own wording, minus the file prefix. */
	public static Findings run(Path binary, Path project) throws IOException, InterruptedException {
		List<String> check = cube(binary, project, "check", CubeProject.NAMESPACE);
		String checkSummary = check.isEmpty() ? "" : check.getFirst();
		List<String> problems = new ArrayList<>();
		for (String line : check) {
			if (!line.startsWith("warn") && !line.startsWith("error")) continue;
			if (line.contains("no items/") || line.contains("lang/")) continue;
			problems.add(line.replaceFirst("^(warn|error)\\s+" + CubeProject.NAMESPACE + "/[a-z]+/[a-z0-9_]+\\.json: ",
					"$1: "));
		}
		List<String> lint = cube(binary, project, "lint", "project", CubeProject.NAMESPACE);
		String lintSummary = lint.isEmpty() ? "" : lint.getFirst();
		List<String> flags = new ArrayList<>();
		java.util.Set<String> seen = new java.util.HashSet<>();
		for (int index = 0; index < lint.size(); index++) {
			String line = lint.get(index);
			if (line.startsWith("  " + CubeProject.NAMESPACE + ":") && line.contains("px/block")) {
				// visual-state models repeat the base model's geometry: one line per element and scale
				String geometry = line.strip().replaceFirst("^\\S+ ", "").replaceFirst("\\] \\S+: ", "] ");
				if (seen.add(geometry)) flags.add(line.strip());
			} else if (line.startsWith(CubeProject.NAMESPACE + ":") && line.contains(" check ")) {
				String why = index + 1 < lint.size() ? lint.get(index + 1).strip() : "";
				flags.add(line.replaceAll("\\s+", " ").strip() + (why.isEmpty() || why.startsWith("nearest") ? ""
						: " -- " + why));
			}
		}
		return new Findings(checkSummary, cap(problems), lintSummary, cap(flags));
	}

	private static List<String> cap(List<String> lines) {
		if (lines.size() <= MAX_LINES) return List.copyOf(lines);
		List<String> capped = new ArrayList<>(lines.subList(0, MAX_LINES));
		capped.add("... " + (lines.size() - MAX_LINES) + " more");
		return List.copyOf(capped);
	}

	private static List<String> cube(Path binary, Path project, String... command) throws IOException,
			InterruptedException {
		List<String> arguments = new ArrayList<>(List.of(binary.toString(), "run", "--project", project.toString()));
		arguments.addAll(List.of(command));
		Process process = new ProcessBuilder(arguments).directory(project.toFile()).redirectErrorStream(true)
				.redirectInput(ProcessBuilder.Redirect.from(new java.io.File("/dev/null"))).start();
		byte[] output;
		try (var stream = process.getInputStream()) {
			output = stream.readAllBytes();
		}
		if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
			process.destroyForcibly();
			throw new IOException("cube " + String.join(" ", command) + " did not finish in " + TIMEOUT_SECONDS + " s");
		}
		return new String(output, StandardCharsets.UTF_8).lines().toList();
	}
}
