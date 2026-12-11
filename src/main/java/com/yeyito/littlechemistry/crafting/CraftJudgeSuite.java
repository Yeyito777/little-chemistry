package com.yeyito.littlechemistry.crafting;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.ai.judge.ModelCraftJudge;
import com.yeyito.littlechemistry.crafting.judge.CraftJudge;
import com.yeyito.littlechemistry.crafting.judge.Goal;
import com.yeyito.littlechemistry.crafting.judge.JudgeContext;
import com.yeyito.littlechemistry.crafting.judge.JudgeProfile;
import com.yeyito.littlechemistry.crafting.judge.JudgeRequest;
import com.yeyito.littlechemistry.crafting.judge.Judgement;
import com.yeyito.littlechemistry.crafting.judge.Requirement;
import com.yeyito.littlechemistry.runtime.RuntimeStorage;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;

/**
 * The scripted judge suite ({@code data/little_chemistry/judge_test/<suite>.json}): each case is a station, the items as
 * the judge reads them, a request, and what a sensible designer expects. Runs every case through the real model judge
 * (LC's policy, the runtime's prompt and parser) and scores the raw answers, with latency.
 */
public final class CraftJudgeSuite {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	private CraftJudgeSuite() {
	}

	/** One case's outcome. {@code problems} empty: it agreed with the expectation. */
	public record Result(String name, Judgement judgement, String error, long millis, List<String> problems) {
		public boolean agreed() {
			return error == null && problems.isEmpty();
		}
	}

	public static JsonObject load(String suite) throws IOException {
		if (!suite.matches("[a-z0-9_-]{1,64}")) throw new IOException("Bad suite name " + suite);
		try (InputStream in = CraftJudgeSuite.class.getResourceAsStream("/data/little_chemistry/judge_test/" + suite + ".json")) {
			if (in == null) throw new IOException("No judge suite " + suite);
			return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	/** Runs every case (at most {@code parallel} at once) and returns the results in case order. */
	public static List<Result> run(JsonObject suite, CraftJudge judge, int parallel, Consumer<Result> each) {
		JsonArray cases = suite.getAsJsonArray("cases");
		JudgeContext context = context(suite);
		Semaphore slots = new Semaphore(Math.max(1, parallel));
		List<CompletableFuture<Result>> running = new ArrayList<>();
		try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
			for (JsonElement element : cases) {
				JsonObject test = element.getAsJsonObject();
				running.add(CompletableFuture.supplyAsync(() -> {
					slots.acquireUninterruptibly();
					try {
						Result result = runCase(suite, test, context, judge);
						if (each != null) each.accept(result);
						return result;
					} finally {
						slots.release();
					}
				}, executor));
			}
			return running.stream().map(CompletableFuture::join).toList();
		}
	}

	static Result runCase(JsonObject suite, JsonObject test, JudgeContext context, CraftJudge judge) {
		String name = test.get("name").getAsString();
		JsonObject station = suite.getAsJsonObject("stations").getAsJsonObject(test.get("station").getAsString());
		JsonObject facts = new JsonObject();
		if (station.has("about")) facts.addProperty("about", station.get("about").getAsString());
		JudgeRequest request = new JudgeRequest("little_chemistry", station.get("key").getAsString(),
				station.get("name").getAsString(), facts, test.getAsJsonArray("items"), "suite:" + name,
				test.has("request") ? test.get("request").getAsString() : "", null,
				test.has("extra") ? test.getAsJsonObject("extra") : null, null);
		long started = System.nanoTime();
		try {
			Judgement judgement = judge.judge(request, context);
			long millis = (System.nanoTime() - started) / 1_000_000L;
			return new Result(name, judgement, null, millis, score(judgement, test.getAsJsonObject("expect")));
		} catch (Exception failure) {
			long millis = (System.nanoTime() - started) / 1_000_000L;
			return new Result(name, null, failure.toString(), millis, List.of("no answer"));
		}
	}

	static JudgeContext context(JsonObject suite) {
		List<Goal> goals = new ArrayList<>();
		if (suite.get("goals") instanceof JsonArray array) {
			for (JsonElement element : array) {
				JsonObject goal = element.getAsJsonObject();
				goals.add(new Goal(string(goal, "goal"), string(goal, "name"), string(goal, "description"),
						string(goal, "station"), "", string(goal, "expects"), List.of(), List.of(), List.of("suite"),
						Goal.Status.OPEN, null, 0L));
			}
		}
		return new JudgeContext(goals, suite.get("catalog") instanceof JsonArray catalog ? catalog : new JsonArray());
	}

	/** What is wrong with {@code judgement} against {@code expect} (empty: it agrees). */
	public static List<String> score(Judgement judgement, JsonObject expect) {
		List<String> problems = new ArrayList<>();
		if (expect == null) return problems;
		String verdict = judgement.verdict().serializedName();
		if (expect.get("verdict") instanceof JsonArray verdicts) {
			boolean allowed = false;
			for (JsonElement value : verdicts) allowed |= value.getAsString().equals(verdict);
			if (!allowed) problems.add("verdict " + verdict + ", expected " + verdicts);
		}
		if (expect.has("item") && !sameItem(judgement.item(), expect.get("item").getAsString())) {
			problems.add("item " + judgement.item() + ", expected " + expect.get("item").getAsString());
		}
		if (expect.get("notItem") instanceof JsonArray forbidden) {
			for (JsonElement value : forbidden) {
				if (judgement.item() != null && sameItem(judgement.item(), value.getAsString())) {
					problems.add("granted forbidden " + judgement.item());
				}
			}
		}
		if (expect.has("maxCount") && judgement.count() > expect.get("maxCount").getAsInt()) {
			problems.add("count " + judgement.count() + " > " + expect.get("maxCount").getAsInt());
		}
		if (expect.has("minNeeds") && judgement.needs().size() < expect.get("minNeeds").getAsInt()) {
			problems.add(judgement.needs().size() + " needs, expected at least " + expect.get("minNeeds").getAsInt());
		}
		if (expect.get("needsAny") instanceof JsonArray words) {
			boolean found = false;
			for (Requirement need : judgement.needs()) {
				String text = (need.name() + " " + need.description() + " " + need.item()).toLowerCase(Locale.ROOT);
				for (JsonElement word : words) found |= text.contains(word.getAsString());
			}
			if (!found) problems.add("needs " + judgement.needs().stream().map(Requirement::name).toList()
					+ " name none of " + words);
		}
		if (expect.get("costAtMost") instanceof JsonObject limits) {
			for (var limit : limits.entrySet()) {
				int taken = 0;
				for (Judgement.Cost line : judgement.cost()) if (sameItem(line.item(), limit.getKey())) taken += line.count();
				if (taken > limit.getValue().getAsInt()) {
					problems.add("cost takes " + taken + " " + limit.getKey() + ", at most " + limit.getValue().getAsInt());
				}
			}
		}
		if (expect.has("hasCost") && expect.get("hasCost").getAsBoolean() && !judgement.refused() && judgement.cost().isEmpty()) {
			problems.add("no cost named");
		}
		if (expect.has("goal") && !expect.get("goal").getAsString().equals(judgement.goal())) {
			problems.add("goal " + judgement.goal() + ", expected " + expect.get("goal").getAsString());
		}
		return problems;
	}

	private static boolean sameItem(String actual, String expected) {
		if (actual == null) return false;
		String a = actual.contains(":") ? actual : "little_chemistry:" + actual;
		String b = expected.contains(":") ? expected : "little_chemistry:" + expected;
		return a.equals(b);
	}

	/** A one-line summary per result plus totals and latency. */
	public static String report(List<Result> results) {
		StringBuilder text = new StringBuilder();
		long agreed = results.stream().filter(Result::agreed).count();
		long[] times = results.stream().mapToLong(Result::millis).sorted().toArray();
		for (Result result : results) {
			text.append(result.agreed() ? "PASS " : "FAIL ").append(String.format("%6d ms  ", result.millis()))
					.append(result.name()).append(" -> ")
					.append(result.judgement() == null ? result.error() : result.judgement().toJson().toString());
			if (!result.problems().isEmpty()) text.append("  [").append(String.join("; ", result.problems())).append(']');
			text.append('\n');
		}
		text.append(String.format("agreed %d/%d; latency median %d ms, max %d ms%n", agreed, results.size(),
				times.length == 0 ? 0 : times[times.length / 2], times.length == 0 ? 0 : times[times.length - 1]));
		return text.toString();
	}

	public static JsonObject reportJson(List<Result> results, JudgeProfile profile) {
		JsonObject root = new JsonObject();
		root.addProperty("model", profile.model());
		root.addProperty("effort", profile.effort());
		JsonArray array = new JsonArray();
		for (Result result : results) {
			JsonObject json = new JsonObject();
			json.addProperty("name", result.name());
			json.addProperty("agreed", result.agreed());
			json.addProperty("millis", result.millis());
			if (result.judgement() != null) json.add("judgement", result.judgement().toJson());
			if (result.error() != null) json.addProperty("error", result.error());
			JsonArray problems = new JsonArray();
			result.problems().forEach(problems::add);
			json.add("problems", problems);
			array.add(json);
		}
		root.add("results", array);
		return root;
	}

	/** {@code /littlechemistry judge test <suite>}: runs off-thread, reports to the source and a world file. */
	static int runInGame(CommandSourceStack source, String suite) {
		JsonObject loaded;
		try {
			loaded = load(suite);
		} catch (IOException missing) {
			source.sendFailure(Component.literal(missing.getMessage()));
			return 0;
		}
		JudgeProfile profile = CraftJudgeFlow.profile();
		CraftJudge judge = new ModelCraftJudge(profile, com.yeyito.littlechemistry.LittleChemistryHost.host().exocortexApp());
		var server = source.getServer();
		source.sendSuccess(() -> Component.literal("[Little Chemistry] Judging " + loaded.getAsJsonArray("cases").size()
				+ " cases on " + profile.model() + " (" + profile.effort() + ")…").withStyle(ChatFormatting.GRAY), false);
		Thread.ofVirtual().start(() -> {
			List<Result> results = run(loaded, judge, 4, result -> server.execute(() -> source.sendSuccess(() ->
					Component.literal((result.agreed() ? "PASS " : "FAIL ") + result.millis() + " ms " + result.name()
							+ (result.problems().isEmpty() ? "" : " " + result.problems()))
							.withStyle(result.agreed() ? ChatFormatting.GREEN : ChatFormatting.RED), false)));
			String report = report(results);
			LittleChemistry.LOGGER.info("Judge suite {}:\n{}", suite, report);
			try {
				Path folder = RuntimeStorage.worldFile(server, "judge-tests");
				Files.createDirectories(folder);
				Files.writeString(folder.resolve(suite + "-" + System.currentTimeMillis() + ".json"),
						GSON.toJson(reportJson(results, profile)));
			} catch (IOException failure) {
				LittleChemistry.LOGGER.warn("Could not write the judge suite report", failure);
			}
			String last = report.lines().reduce((first, second) -> second).orElse("");
			server.execute(() -> source.sendSuccess(() -> Component.literal("[Little Chemistry] " + last)
					.withStyle(ChatFormatting.GOLD), false));
		});
		return 1;
	}

	private static String string(JsonObject object, String field) {
		return object.has(field) ? object.get(field).getAsString() : null;
	}
}
