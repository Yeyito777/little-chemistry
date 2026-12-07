package com.yeyito.littlechemistry.live.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fStack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.util.Deque;

/**
 * Restores the HUD's pose and scissor stacks after a generated drawer threw between a push and its pop. Without it the
 * rest of the HUD (other features, and vanilla elements drawn after them) would be drawn shifted, scaled, or clipped
 * for the rest of the frame. The depths are private, so they are read once through handles; if a game version renames
 * them, only the pose matrix itself is restored.
 */
final class HudDrawState {
	private static final MethodHandle POSE_DEPTH = handle(Matrix3x2fStack.class, "curr");
	private static final MethodHandle SCISSOR_STACK = handle(GuiGraphicsExtractor.class, "scissorStack");
	private static final MethodHandle SCISSOR_DEQUE = scissorDeque();

	private HudDrawState() {
	}

	record Mark(int poseDepth, Matrix3x2f pose, int scissorDepth) {
	}

	static Mark mark(GuiGraphicsExtractor graphics) {
		Matrix3x2fStack pose = graphics.pose();
		return new Mark(poseDepth(pose), new Matrix3x2f(pose), scissorDepth(graphics));
	}

	static boolean balanced(GuiGraphicsExtractor graphics, Mark mark) {
		Matrix3x2fStack pose = graphics.pose();
		return poseDepth(pose) == mark.poseDepth && scissorDepth(graphics) == mark.scissorDepth
				&& mark.pose.equals(pose, 0.0f);
	}

	static void restore(GuiGraphicsExtractor graphics, Mark mark) {
		Matrix3x2fStack pose = graphics.pose();
		int depth = poseDepth(pose);
		if (mark.poseDepth >= 0 && depth >= 0) {
			for (int extra = depth - mark.poseDepth; extra > 0; extra--) pose.popMatrix();
		}
		pose.set(mark.pose);
		int scissors = scissorDepth(graphics);
		if (mark.scissorDepth >= 0 && scissors >= 0) {
			for (int extra = scissors - mark.scissorDepth; extra > 0; extra--) graphics.disableScissor();
		}
	}

	static int poseDepth(Matrix3x2fStack pose) {
		if (POSE_DEPTH == null) return -1;
		try {
			return (int) POSE_DEPTH.invoke(pose);
		} catch (Throwable unavailable) {
			return -1;
		}
	}

	static int scissorDepth(GuiGraphicsExtractor graphics) {
		if (SCISSOR_STACK == null || SCISSOR_DEQUE == null) return -1;
		try {
			Object stack = SCISSOR_STACK.invoke(graphics);
			return stack == null ? -1 : ((Deque<?>) SCISSOR_DEQUE.invoke(stack)).size();
		} catch (Throwable unavailable) {
			return -1;
		}
	}

	private static MethodHandle handle(Class<?> owner, String field) {
		try {
			var reflected = owner.getDeclaredField(field);
			reflected.setAccessible(true);
			return MethodHandles.lookup().unreflectGetter(reflected).asType(
					java.lang.invoke.MethodType.methodType(reflected.getType().isPrimitive() ? reflected.getType() : Object.class, owner));
		} catch (ReflectiveOperationException | RuntimeException missing) {
			return null;
		}
	}

	private static MethodHandle scissorDeque() {
		try {
			Class<?> stack = Class.forName(GuiGraphicsExtractor.class.getName() + "$ScissorStack", false,
					GuiGraphicsExtractor.class.getClassLoader());
			var reflected = stack.getDeclaredField("stack");
			reflected.setAccessible(true);
			return MethodHandles.lookup().unreflectGetter(reflected)
					.asType(java.lang.invoke.MethodType.methodType(Object.class, Object.class));
		} catch (ReflectiveOperationException | RuntimeException missing) {
			return null;
		}
	}
}
