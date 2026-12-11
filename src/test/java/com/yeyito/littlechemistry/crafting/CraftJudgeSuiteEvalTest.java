package com.yeyito.littlechemistry.crafting;

import com.google.gson.GsonBuilder;
import com.yeyito.littlechemistry.ai.judge.ModelCraftJudge;
import com.yeyito.littlechemistry.crafting.judge.JudgeProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Runs the scripted judge suite through the real model (needs a running Exocortex): {@code LC_JUDGE_EVAL=<suite>}
 * (e.g. basic), optional {@code LC_JUDGE_MODEL}, {@code LC_JUDGE_EFFORT}, {@code LC_JUDGE_REPORT} (a JSON path).
 */
class CraftJudgeSuiteEvalTest {
	@Test
	@EnabledIfEnvironmentVariable(named = "LC_JUDGE_EVAL", matches = "[a-z0-9_-]+")
	void suiteAgreesWithExpectations() throws Exception {
		JudgeProfile profile = CraftJudgeFlow.profile().withModel(System.getenv("LC_JUDGE_MODEL"),
				System.getenv("LC_JUDGE_EFFORT"));
		List<CraftJudgeSuite.Result> results = CraftJudgeSuite.run(CraftJudgeSuite.load(System.getenv("LC_JUDGE_EVAL")),
				new ModelCraftJudge(profile, "little-chemistry"), 4, null);
		String report = CraftJudgeSuite.report(results);
		System.out.println("JUDGE SUITE (" + profile.model() + " " + profile.effort() + ")\n" + report);
		String out = System.getenv("LC_JUDGE_REPORT");
		if (out != null) {
			Files.writeString(Path.of(out), new GsonBuilder().setPrettyPrinting().create()
					.toJson(CraftJudgeSuite.reportJson(results, profile)) + "\n" + report);
		}
	}
}
