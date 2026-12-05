package com.yeyito.littlechemistry.live;

import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LiveContentHooksTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void stackAndTooltipHandlersRunForTheirContentUntilDisabled() {
		LiveFeatureContext context = new LiveFeatureContext("hooks_fixture", false);
		List<String> seen = new ArrayList<>();
		context.onStackCreated(stack -> seen.add("created " + stack.getCount()));
		context.tooltip((stack, lines, advanced) -> lines.accept(Component.literal("Water: 2 / 3" + (advanced ? "!" : ""))));
		context.tooltip((stack, lines, advanced) -> { throw new IllegalStateException("bad line"); });

		LiveContentHooks.stackCreated("hooks_fixture", ItemStack.EMPTY);
		LiveContentHooks.stackCreated("other_content", ItemStack.EMPTY);
		List<Component> lines = new ArrayList<>();
		LiveContentHooks.tooltip("hooks_fixture", ItemStack.EMPTY, lines::add, true);
		assertEquals(List.of("created 0"), seen);
		// The throwing tooltip is reported and skipped; the good line stays.
		assertEquals(1, lines.size());
		assertEquals("Water: 2 / 3!", lines.getFirst().getString());

		context.disable();
		LiveContentHooks.stackCreated("hooks_fixture", ItemStack.EMPTY);
		lines.clear();
		LiveContentHooks.tooltip("hooks_fixture", ItemStack.EMPTY, lines::add, false);
		assertEquals(1, seen.size());
		assertTrue(lines.isEmpty());
	}

	@Test
	void validationRunsRegisterNothing() {
		LiveFeatureContext context = new LiveFeatureContext("hooks_validation", true);
		List<String> seen = new ArrayList<>();
		context.onStackCreated(stack -> seen.add("x"));
		LiveContentHooks.stackCreated("hooks_validation", ItemStack.EMPTY);
		assertTrue(seen.isEmpty());
	}
}
