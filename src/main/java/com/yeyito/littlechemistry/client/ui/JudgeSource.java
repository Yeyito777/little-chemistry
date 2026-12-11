package com.yeyito.littlechemistry.client.ui;

import com.yeyito.littlechemistry.client.judge.JudgeClient;
import com.yeyito.littlechemistry.crafting.judge.GoalView;
import com.yeyito.littlechemistry.crafting.judge.JudgeView;
import net.minecraft.world.inventory.AbstractContainerMenu;

import java.util.ArrayList;
import java.util.List;

/** The judge's verdicts, goals and request box for the panel, from the runtime's {@link JudgeClient}. */
final class JudgeSource implements CraftPanel.Source {
	@Override
	public CraftPanel.Verdict verdict(AbstractContainerMenu menu) {
		return verdict(JudgeClient.view(menu.containerId));
	}

	/** A judge view as the panel's verdict (null stays null). */
	static CraftPanel.Verdict verdict(JudgeView view) {
		if (view == null) return null;
		List<CraftPanel.Need> needs = new ArrayList<>();
		for (JudgeView.Need need : view.needs()) {
			needs.add(new CraftPanel.Need(CraftPanel.NeedKind.valueOf(need.kind().name()), need.label(), need.exists(),
					need.icon(), need.goalId().isEmpty() ? null : need.goalId(), need.description()));
		}
		return new CraftPanel.Verdict(CraftPanel.VerdictState.valueOf(view.state().name()), view.request(),
				view.headline(), view.reason(), needs);
	}

	@Override
	public List<CraftPanel.Goal> goals() {
		List<GoalView> views = JudgeClient.goals();
		List<CraftPanel.Goal> goals = new ArrayList<>(views.size());
		for (GoalView goal : views) {
			goals.add(new CraftPanel.Goal(goal.id(), goal.name(), goal.description(), goal.station(), goal.made(),
					goal.mine(), goal.icon(), goal.neededFor()));
		}
		return goals;
	}

	@Override
	public void sendRequest(AbstractContainerMenu menu, String text) {
		JudgeClient.sendRequest(menu.containerId, text);
	}

	@Override
	public void draft(AbstractContainerMenu menu, String text) {
		JudgeClient.setDraft(menu.containerId, text);
	}

	@Override
	public boolean acceptsRequests() {
		return true;
	}
}
