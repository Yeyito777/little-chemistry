package com.yeyito.littlechemistry.behavior;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PrivateAccessTest {
	private static Object run(String source) throws Exception {
		DynamicBehaviorCompiler.Compiled compiled = DynamicBehaviorCompiler.compile(source);
		Method method = compiled.instantiate().getClass().getMethod("run");
		return method.invoke(null);
	}

	@Test
	void privateAndProtectedMembersAreUsableDirectly() throws Exception {
		Object result = run("""
				import com.yeyito.littlechemistry.livefixture.PrivateMembersFixture;
				public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				    public static String run() {
				        PrivateMembersFixture.Child fixture = new PrivateMembersFixture.Child();
				        fixture.secret += 5;                       // private field, inherited through Child
				        fixture.childOnly = fixture.twice(fixture.secret);
				        PrivateMembersFixture.label = PrivateMembersFixture.shout(PrivateMembersFixture.label);
				        fixture.packageCount++;
				        Runnable lambda = () -> fixture.secret = 1;  // inside a lambda body too
				        lambda.run();
				        return fixture.secret + " " + fixture.childOnly + " " + PrivateMembersFixture.label + " "
				                + fixture.packageCount + " " + fixture.guarded();
				    }
				}
				""");
		assertEquals("1 24 FIXTURE 2 guarded", result);
	}

	@Test
	void aProtectedOverrideStillCompilesNextToPrivateAccess() throws Exception {
		Object result = run("""
				import com.yeyito.littlechemistry.livefixture.PrivateMembersFixture;
				public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				    static final class Mine extends PrivateMembersFixture {
				        @Override protected String overridable() { return "mine"; }
				    }
				    public static String run() {
				        Mine mine = new Mine();
				        return mine.overridable() + " " + mine.secret;
				    }
				}
				""");
		assertEquals("mine 7", result);
	}

	@Test
	void plainCodeIsNotRewrittenAndPrivateConstructorsKeepTheRules() {
		DynamicBehaviorCompiler.Compiled plain = DynamicBehaviorCompiler.compile("""
				public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				}
				""");
		assertTrue(plain.classFiles().values().stream().noneMatch(bytes ->
				new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1).contains("PrivateAccess")));
		IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, () -> DynamicBehaviorCompiler.compile("""
				import com.yeyito.littlechemistry.livefixture.PrivateMembersFixture;
				public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				    public static Object run() { return new PrivateMembersFixture("x"); }
				}
				"""));
		assertTrue(failure.getMessage().contains("not visible"), failure.getMessage());
	}

	@Test
	void minecraftPrivateMembersCompileToBoundAccesses() {
		DynamicBehaviorCompiler.Compiled compiled = DynamicBehaviorCompiler.compile("""
				import net.minecraft.world.entity.Display;
				import net.minecraft.world.entity.Entity;
				import net.minecraft.world.entity.item.ItemEntity;
				public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				    static void glow(Display.BlockDisplay display, ItemEntity item, Entity entity) {
				        display.setViewRange(4F);
				        display.setGlowColorOverride(0xFF00FF);
				        display.setBlockState(net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
				        item.target = null;
				        entity.setSharedFlag(6, true);
				    }
				}
				""");
		String bytes = new String(compiled.classFiles().get(DynamicBehaviorCompiler.GENERATED_CLASS_NAME),
				java.nio.charset.StandardCharsets.ISO_8859_1);
		assertTrue(bytes.contains("com/yeyito/littlechemistry/behavior/PrivateAccess"), "accesses were not rewritten");
	}
}
