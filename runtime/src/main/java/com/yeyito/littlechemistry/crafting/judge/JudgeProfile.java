package com.yeyito.littlechemistry.crafting.judge;

/**
 * How a host's crafting requests are judged: its policy (the judge's system prompt: the host's game rules), the model
 * and effort (keep it fast: seconds), how many catalog lines and goals the judge reads, and an optional own
 * {@link CraftJudge} replacing the model. The runtime adds the answer format and the data framing to the policy.
 */
public record JudgeProfile(String policy, String model, String effort, int catalogLines, int goalLines,
		CraftJudge judge) {
	public static final String DEFAULT_MODEL = "claude-opus-5-5";
	public static final String DEFAULT_EFFORT = "low";
	/** A neutral policy for hosts that enable judging without writing one. */
	public static final String ENGINE_POLICY = """
			You judge crafting requests in a Minecraft game where new items can be invented. Be fair: a result is worth
			what was put in. Grant an existing item when the craft plainly makes one, build a new item when it is a fair
			new thing, and refuse when the inputs or the station cannot make what is asked, naming what is missing.""";

	public JudgeProfile {
		policy = policy == null || policy.isBlank() ? ENGINE_POLICY : policy.strip();
		model = model == null || model.isBlank() ? DEFAULT_MODEL : model;
		effort = effort == null || effort.isBlank() ? DEFAULT_EFFORT : effort;
		catalogLines = Math.max(0, Math.min(catalogLines <= 0 ? 120 : catalogLines, 1000));
		goalLines = Math.max(0, Math.min(goalLines <= 0 ? 24 : goalLines, 200));
	}

	public static JudgeProfile of(String policy) {
		return new JudgeProfile(policy, null, null, 0, 0, null);
	}

	public JudgeProfile withModel(String model, String effort) {
		return new JudgeProfile(policy, model, effort, catalogLines, goalLines, judge);
	}

	public JudgeProfile withJudge(CraftJudge judge) {
		return new JudgeProfile(policy, model, effort, catalogLines, goalLines, judge);
	}
}
