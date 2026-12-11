package com.yeyito.littlechemistry.client.judge;

import com.yeyito.littlechemistry.crafting.judge.GoalView;
import com.yeyito.littlechemistry.crafting.judge.JudgeText;
import com.yeyito.littlechemistry.crafting.judge.JudgeView;
import com.yeyito.littlechemistry.network.CraftGoalsPayload;
import com.yeyito.littlechemistry.network.CraftRequestPayload;
import com.yeyito.littlechemistry.network.CraftVerdictPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The client's copy of the judge's state for hosts' screens: the verdict of each open menu ({@link #view}), the world's
 * goals ({@link #goals}), and {@link #sendRequest} for the player's typed request. Listeners added with
 * {@link #onChange} run on the render thread after every update.
 */
public final class JudgeClient {
	private static final Map<Integer, JudgeView> VIEWS = new HashMap<>();
	private static final Map<Integer, String> DRAFTS = new HashMap<>();
	private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();
	private static List<GoalView> goals = List.of();
	private static boolean registered;

	private JudgeClient() {
	}

	public static synchronized void register() {
		if (registered) return;
		registered = true;
		ClientPlayNetworking.registerGlobalReceiver(CraftVerdictPayload.TYPE, (payload, context) -> {
			VIEWS.put(payload.containerId(), payload.view());
			changed();
		});
		ClientPlayNetworking.registerGlobalReceiver(CraftGoalsPayload.TYPE, (payload, context) -> {
			goals = payload.goals();
			changed();
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			VIEWS.clear();
			DRAFTS.clear();
			goals = List.of();
		});
	}

	/** The verdict state of the menu {@code containerId} (0: the inventory's 2x2 grid), or null when none. */
	public static @Nullable JudgeView view(int containerId) {
		return VIEWS.get(containerId);
	}

	/** Forgets a menu's verdict (its screen closed or its grid changed). */
	public static void clear(int containerId) {
		if (VIEWS.remove(containerId) != null) changed();
	}

	public static List<GoalView> goals() {
		return goals;
	}

	/**
	 * Remembers what the player is typing for a menu; the runtime sends it right before every Make Recipe click of
	 * that menu (any screen), so a host's text box only has to keep the draft current.
	 */
	public static void setDraft(int containerId, String text) {
		DRAFTS.put(containerId, text == null ? "" : text);
	}

	public static String draft(int containerId) {
		return DRAFTS.getOrDefault(containerId, "");
	}

	/** Sends the menu's draft (see {@link #setDraft}). */
	public static void sendDraft(int containerId) {
		sendRequest(containerId, draft(containerId));
	}

	/** Sends what the player typed for the open menu (e.g. on Enter); Make Recipe sends the draft by itself. */
	public static void sendRequest(int containerId, String text) {
		if (ClientPlayNetworking.canSend(CraftRequestPayload.TYPE)) {
			ClientPlayNetworking.send(new CraftRequestPayload(containerId, JudgeText.request(text)));
		}
	}

	public static void onChange(Runnable listener) {
		LISTENERS.add(listener);
	}

	private static void changed() {
		for (Runnable listener : LISTENERS) listener.run();
	}
}
