package com.yeyito.littlechemistry.behavior;

import org.junit.jupiter.api.Test;

import java.lang.classfile.ClassFile;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDescs;
import java.lang.constant.MethodTypeDesc;
import java.lang.reflect.AccessFlag;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A dedicated server has no client classes. Behavior that keeps client types in signatures, lambdas, or nested classes
 * reached only under {@code live.isClient()} must still load there; only the behavior class's own verification needs
 * them. The client class here is simply absent, as on a server.
 */
final class ClientOnlyLinkTest {
	private static final String SOURCE = "public final class GeneratedBehaviorImpl implements "
			+ "com.yeyito.littlechemistry.behavior.DynamicBehavior { public GeneratedBehaviorImpl() {} }";
	private static final ClassDesc BEHAVIOR = ClassDesc.of("GeneratedBehaviorImpl");
	private static final ClassDesc CLIENT_NESTED = ClassDesc.of("GeneratedBehaviorImpl$Client");
	private static final ClassDesc ABSENT_CLIENT = ClassDesc.of("net.minecraft.client.ZzAbsentOnServer");
	private static final ClassDesc ABSENT_SHARED = ClassDesc.of("net.minecraft.world.ZzAbsentEverywhere");
	private static final ClassDesc ENTITY = ClassDesc.of("net.minecraft.world.entity.Entity");

	@Test
	void clientTypedSignaturesAndNestedClientClassesLoadWithoutClientClasses() {
		byte[] behavior = behavior(ABSENT_CLIENT, false);
		byte[] nested = nestedNeedingToVerify(ABSENT_CLIENT);
		DynamicBehaviorCompiler.Compiled compiled = assertDoesNotThrow(() -> DynamicBehaviorCompiler.load(SOURCE,
				Map.of("GeneratedBehaviorImpl", behavior, "GeneratedBehaviorImpl$Client", nested)));
		assertNotNull(assertDoesNotThrow(() -> compiled.constructor().newInstance()));
	}

	@Test
	void theBehaviorClassItselfMustVerifyAndSaysHow() {
		IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
				() -> DynamicBehaviorCompiler.load(SOURCE, Map.of("GeneratedBehaviorImpl", behavior(ABSENT_CLIENT, true))));
		assertTrue(refused.getMessage().contains("net.minecraft.client.ZzAbsentOnServer is client-only"),
				refused.getMessage());
		assertTrue(refused.getMessage().contains("live.isClient()"), refused.getMessage());
	}

	@Test
	void missingSharedClassesStillFail() {
		assertThrows(IllegalArgumentException.class, () -> DynamicBehaviorCompiler.load(SOURCE,
				Map.of("GeneratedBehaviorImpl", behavior(ABSENT_SHARED, false))));
		assertThrows(IllegalArgumentException.class, () -> DynamicBehaviorCompiler.load(SOURCE, Map.of(
				"GeneratedBehaviorImpl", behavior(ABSENT_CLIENT, false),
				"GeneratedBehaviorImpl$Client", nestedNeedingToVerify(ABSENT_SHARED))));
	}

	@Test
	void recognizesBothServerFailureForms() {
		assertTrue(DynamicBehaviorCompiler.clientOnlyMissing(new NoClassDefFoundError("net/minecraft/client/Minecraft"))
				.equals("net.minecraft.client.Minecraft"));
		assertTrue(DynamicBehaviorCompiler.clientOnlyMissing(new NoClassDefFoundError("x").initCause(
				new ClassNotFoundException("Cannot load class com.mojang.blaze3d.vertex.PoseStack in environment type "
						+ "SERVER"))).equals("com.mojang.blaze3d.vertex.PoseStack"));
		assertNull(DynamicBehaviorCompiler.clientOnlyMissing(new NoClassDefFoundError("net/minecraft/world/Foo")));
	}

	/**
	 * GeneratedBehaviorImpl with a public constructor and a static method taking {@code absent} (like the synthetic
	 * method of {@code client().onTick(mc -> ...)}). With {@code verifyNeedsIt} the method also returns its argument as
	 * an Entity, which the JVM can only verify by loading the absent class.
	 */
	private static byte[] behavior(ClassDesc absent, boolean verifyNeedsIt) {
		return ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS).build(BEHAVIOR, type -> {
			type.withFlags(AccessFlag.PUBLIC, AccessFlag.FINAL, AccessFlag.SUPER)
					.withInterfaceSymbols(ClassDesc.of("com.yeyito.littlechemistry.behavior.DynamicBehavior"))
					.withMethodBody(ConstantDescs.INIT_NAME, ConstantDescs.MTD_void, ClassFile.ACC_PUBLIC, code -> code
							.aload(0).invokespecial(ConstantDescs.CD_Object, ConstantDescs.INIT_NAME, ConstantDescs.MTD_void)
							.return_())
					.withMethodBody("lambda$tick$0", MethodTypeDesc.of(ConstantDescs.CD_void, absent),
							ClassFile.ACC_PRIVATE | ClassFile.ACC_STATIC | ClassFile.ACC_SYNTHETIC, code -> code
									.aload(0).invokestatic(CLIENT_NESTED, "tick", MethodTypeDesc.of(ConstantDescs.CD_void, absent))
									.return_());
			if (verifyNeedsIt) {
				type.withMethodBody("asEntity", MethodTypeDesc.of(ENTITY, absent), ClassFile.ACC_STATIC,
						code -> code.aload(0).areturn());
			}
		});
	}

	/** A nested client class whose verification has to load {@code absent} (it returns one as an Entity). */
	private static byte[] nestedNeedingToVerify(ClassDesc absent) {
		return ClassFile.of(ClassFile.StackMapsOption.DROP_STACK_MAPS).build(CLIENT_NESTED, type -> type
				.withFlags(AccessFlag.FINAL, AccessFlag.SUPER)
				.withMethodBody("tick", MethodTypeDesc.of(ConstantDescs.CD_void, absent), ClassFile.ACC_STATIC,
						code -> code.return_())
				.withMethodBody("asEntity", MethodTypeDesc.of(ENTITY, absent), ClassFile.ACC_STATIC,
						code -> code.aload(0).areturn()));
	}
}
