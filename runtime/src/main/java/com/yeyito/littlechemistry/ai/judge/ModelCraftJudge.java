package com.yeyito.littlechemistry.ai.judge;

import com.google.gson.JsonArray;
import com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent;
import com.yeyito.littlechemistry.crafting.judge.CraftJudge;
import com.yeyito.littlechemistry.crafting.judge.JudgeContext;
import com.yeyito.littlechemistry.crafting.judge.JudgeProfile;
import com.yeyito.littlechemistry.crafting.judge.JudgeRequest;
import com.yeyito.littlechemistry.crafting.judge.Judgement;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

/**
 * The default judge: one tool-less, unsaved Exocortex turn under the host's app with the host's policy. A reply that
 * is not a valid judgement is asked for once more.
 */
public final class ModelCraftJudge implements CraftJudge {
	private static final Duration TIME_LIMIT = Duration.ofSeconds(90);
	private final JudgeProfile profile;
	private final String app;

	public ModelCraftJudge(JudgeProfile profile, String app) {
		this.profile = profile;
		this.app = app;
	}

	@Override
	public Judgement judge(JudgeRequest request, JudgeContext context) throws IOException, InterruptedException {
		String system = JudgePrompt.system(profile);
		String user = JudgePrompt.user(request, context);
		IOException last = null;
		for (int attempt = 0; attempt < 2; attempt++) {
			String prompt = attempt == 0 ? user : user + "\n\nYour previous reply could not be read ("
					+ last.getMessage() + "). Reply with one valid JSON object in one of the shapes.";
			ExocortexAgent agent = new ExocortexAgent(new ExocortexAgent.Options("Crafting judge", system, null,
					List.of(), new JsonArray(), profile.model(), profile.effort(), "ephemeral", app, "none"),
					(name, input) -> ExocortexAgent.ToolOutput.error("No tools")).timeLimit(TIME_LIMIT);
			String answer = agent.run(prompt, () -> true, "", 0).finalText();
			try {
				Judgement judgement = JudgeAnswers.parse(answer);
				String costProblem = judgement.costProblem(request);
				if (costProblem != null) throw new IOException(costProblem);
				return judgement;
			} catch (IOException unreadable) {
				last = unreadable;
			}
		}
		throw last;
	}
}
