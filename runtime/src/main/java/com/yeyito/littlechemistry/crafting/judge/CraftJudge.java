package com.yeyito.littlechemistry.crafting.judge;

import java.io.IOException;

/**
 * Decides one craft request before anything is built. Runs off the server thread and should take seconds. The
 * runtime's default asks the host's model with the host's judge policy ({@link JudgeProfile}); a host may supply its
 * own (rules, a table, a different model).
 */
@FunctionalInterface
public interface CraftJudge {
	/**
	 * @param context what the judge may read besides the request: the open goals and catalog lines that matter here
	 */
	Judgement judge(JudgeRequest request, JudgeContext context) throws IOException, InterruptedException;
}
