package com.yeyito.littlechemistry.client.craft;

import com.yeyito.littlechemistry.client.judge.JudgeClient;
import com.yeyito.littlechemistry.crafting.judge.JudgeView;
import com.yeyito.littlechemistry.gameplay.modifiers.wish.BenchWishes;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/**
 * Stand-in until the UI lane's bench screen shows them: the bench's answers (judge views under
 * {@link BenchWishes#VIEW_ID}) as chat lines. The UI lane deletes this file and its registration.
 */
public final class BenchWishChat {
	private static JudgeView last;

	private BenchWishChat() {
	}

	public static void register() {
		JudgeClient.onChange(() -> Minecraft.getInstance().execute(BenchWishChat::changed));
	}

	private static void changed() {
		JudgeView view = JudgeClient.view(BenchWishes.VIEW_ID);
		// READY (the priced offer) already comes as a server chat line with [Accept].
		if (view == null || view == last || view.state() == JudgeView.State.JUDGING || view.state() == JudgeView.State.IDLE
				|| view.state() == JudgeView.State.READY) {
			return;
		}
		last = view;
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) return;
		ChatFormatting colour = switch (view.state()) {
			case REFUSED, FAILED -> ChatFormatting.RED;
			case READY -> ChatFormatting.WHITE;
			default -> ChatFormatting.GREEN;
		};
		MutableComponent line = Component.literal("[Little Chemistry] ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(view.headline()).withStyle(colour));
		if (!view.reason().isEmpty()) line.append(Component.literal(" " + view.reason()).withStyle(ChatFormatting.GRAY));
		if (view.state() == JudgeView.State.REFUSED && !view.needs().isEmpty()) {
			line.append(Component.literal(" Needs: ").withStyle(ChatFormatting.DARK_RED));
			for (int index = 0; index < view.needs().size(); index++) {
				JudgeView.Need need = view.needs().get(index);
				line.append(Component.literal((index > 0 ? ", " : "") + need.label() + (need.exists() ? "" : " (new)"))
						.withStyle(need.exists() ? ChatFormatting.WHITE : ChatFormatting.GOLD));
			}
		}
		client.player.sendSystemMessage(line);
	}
}
