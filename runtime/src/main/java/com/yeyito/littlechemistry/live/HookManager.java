package com.yeyito.littlechemistry.live;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.lang.instrument.UnmodifiableClassException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Resolves hook targets from class files and keeps the JVM's method bodies in sync with the registered handlers. */
public final class HookManager {
	private static final HookTransformer TRANSFORMER = new HookTransformer();
	private static final Set<String> PENDING = new LinkedHashSet<>();
	private static boolean installed;
	/** Classes retransformed so far; tests use it to prove a republish left bytecode alone. */
	private static long retransformed;

	private HookManager() {
	}

	/** The class loader Minecraft and this mod share (Fabric's Knot loader in the game). */
	static ClassLoader gameLoader() {
		return HookManager.class.getClassLoader();
	}

	/**
	 * Finds concrete method bodies by binary class name and method name, optionally narrowed by JVM descriptor.
	 * Throws {@link IllegalArgumentException} with suggestions when nothing matches.
	 */
	public static List<HookTarget> resolve(String className, String methodName, String descriptor) {
		if (className == null || className.isBlank()) throw new IllegalArgumentException("Hook class name is blank");
		if (methodName == null || methodName.isBlank()) throw new IllegalArgumentException("Hook method name is blank");
		String internal = className.strip().replace('.', '/');
		for (String forbidden : new String[] {"java/", "javax/", "jdk/", "sun/", "com/sun/",
				"com/yeyito/littlechemistry/live/", "org/objectweb/asm/", "org/spongepowered/"}) {
			if (internal.startsWith(forbidden)) {
				throw new IllegalArgumentException("Cannot hook " + className + ": JDK, ASM, Mixin, and the live hook "
						+ "runtime itself are not hookable; hook the Minecraft method that calls it instead");
			}
		}
		List<DeclaredMethod> declared = declaredMethods(internal);
		if (declared == null) {
			throw new IllegalArgumentException("Unknown class " + className
					+ " (use the binary name, for example net.minecraft.world.entity.LivingEntity or "
					+ "net.minecraft.world.entity.Entity$RemovalReason)");
		}
		List<HookTarget> matches = new ArrayList<>();
		List<String> abstractMatches = new ArrayList<>();
		Map<String, Integer> sameNameCount = new LinkedHashMap<>();
		for (DeclaredMethod method : declared) {
			if (!method.name.equals(methodName)) continue;
			sameNameCount.merge(method.descriptor, 1, Integer::sum);
			if (descriptor != null && !descriptor.equals(method.descriptor)) continue;
			if ((method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
				abstractMatches.add(method.descriptor);
			} else if (!method.name.equals("<clinit>")) {
				matches.add(new HookTarget(internal, method.name, method.descriptor));
			}
		}
		if (!matches.isEmpty()) return List.copyOf(matches);
		if (!abstractMatches.isEmpty()) {
			throw new IllegalArgumentException(className + "." + methodName + " has no body (abstract or native); hook "
					+ "the concrete override in the implementing class instead");
		}
		if (!sameNameCount.isEmpty()) {
			throw new IllegalArgumentException("No " + className + "." + methodName + " with descriptor " + descriptor
					+ "; available: " + String.join(", ", sameNameCount.keySet()));
		}
		String declaring = declaringSuperclass(internal, methodName);
		throw new IllegalArgumentException(className + " declares no method named " + methodName
				+ (declaring != null ? "; it inherits it from " + declaring.replace('/', '.') + ", so hook that class and "
						+ "check call.self() is a " + className.strip()
						: " (inherited methods must be hooked on the class that declares the body)"));
	}

	private record DeclaredMethod(int access, String name, String descriptor) {
	}

	/** Declared methods by internal class name; hooks of a 500-feature catalog re-read the same classes hundreds of times. */
	private static final Map<String, List<DeclaredMethod>> DECLARED = new java.util.concurrent.ConcurrentHashMap<>();
	private static final List<DeclaredMethod> MISSING = List.of();

	private static List<DeclaredMethod> declaredMethods(String internal) {
		List<DeclaredMethod> cached = DECLARED.get(internal);
		if (cached != null) return cached == MISSING ? null : cached;
		byte[] bytes = classBytes(internal);
		if (bytes == null) {
			DECLARED.put(internal, MISSING);
			return null;
		}
		List<DeclaredMethod> methods = new ArrayList<>();
		String[] superName = new String[1];
		new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
			@Override
			public void visit(int version, int access, String name, String signature, String superClass,
					String[] interfaces) {
				superName[0] = superClass;
			}

			@Override
			public MethodVisitor visitMethod(int access, String name, String methodDescriptor, String signature,
					String[] exceptions) {
				methods.add(new DeclaredMethod(access, name, methodDescriptor));
				return null;
			}
		}, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
		if (superName[0] != null) methods.add(new DeclaredMethod(-1, "<super>", superName[0]));
		List<DeclaredMethod> result = List.copyOf(methods);
		DECLARED.put(internal, result);
		return result;
	}

	/** The nearest superclass declaring a body named {@code methodName}, for an actionable error. */
	private static String declaringSuperclass(String internal, String methodName) {
		String current = internal;
		for (int depth = 0; depth < 32 && current != null; depth++) {
			List<DeclaredMethod> methods = declaredMethods(current);
			if (methods == null) return null;
			String next = null;
			for (DeclaredMethod method : methods) {
				if (method.access == -1) next = method.descriptor;
				else if (depth > 0 && method.name.equals(methodName)
						&& (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) == 0) {
					return current;
				}
			}
			current = next;
		}
		return null;
	}

	static boolean classExists(String className) {
		return classBytes(className.replace('.', '/')) != null;
	}

	private static byte[] classBytes(String internalName) {
		try (InputStream input = gameLoader().getResourceAsStream(internalName + ".class")) {
			return input == null ? null : input.readAllBytes();
		} catch (IOException error) {
			return null;
		}
	}

	/** Attaches a handler; the method body is patched on the next {@link #flush()}. */
	static synchronized void attach(HookTarget target, boolean before, HookOwner owner, HookHandler handler) {
		attach(target, before, owner, handler, false);
	}

	static synchronized void attach(HookTarget target, boolean before, HookOwner owner, HookHandler handler,
			boolean anyThread) {
		int id = LiveHooks.allocate(target);
		LiveHooks.add(id, before, owner, handler, anyThread);
		TRANSFORMER.request(target, id);
		if (!TRANSFORMER.isInstrumented(target)) PENDING.add(target.owner());
	}

	/** Removes an owner's handlers and restores the original bytecode of methods no feature hooks any more. */
	static synchronized void detach(HookOwner owner) {
		for (HookTarget target : LiveHooks.removeOwner(owner)) {
			TRANSFORMER.withdraw(target);
			PENDING.add(target.owner());
		}
	}

	/** Defines or retransforms every class whose hook set changed, in one JVM safepoint where possible. */
	static synchronized void flush() {
		if (PENDING.isEmpty()) return;
		List<String> owners = new ArrayList<>();
		for (String owner : PENDING) {
			if (!TRANSFORMER.upToDate(owner)) owners.add(owner);
		}
		PENDING.clear();
		// Each retransform is a JVM safepoint of ~100 ms on a full game; skip classes it would leave unchanged.
		if (owners.isEmpty()) return;
		Instrumentation instrumentation = install();
		long scanStart = System.nanoTime();
		List<Class<?>> loaded = new ArrayList<>();
		Map<String, Class<?>> loadedByName = new LinkedHashMap<>();
		for (Class<?> type : instrumentation.getAllLoadedClasses()) {
			if (type.getClassLoader() == gameLoader() || type.getClassLoader() == null
					|| type.getClassLoader() == ClassLoader.getPlatformClassLoader()) {
				loadedByName.putIfAbsent(type.getName().replace('.', '/'), type);
			}
		}
		for (String owner : owners) {
			Class<?> type = loadedByName.get(owner);
			if (type != null) {
				if (!instrumentation.isModifiableClass(type)) {
					throw new IllegalStateException(owner.replace('/', '.') + " cannot be modified by the JVM");
				}
				loaded.add(type);
			}
		}
		long patchStart = System.nanoTime();
		long rewriteBefore = TRANSFORMER.rewriteNanos.get();
		try {
			if (!loaded.isEmpty()) {
				instrumentation.retransformClasses(loaded.toArray(Class<?>[]::new));
				retransformed += loaded.size();
				LiveLog.LOGGER.info("Patched {} classes in {} ms (bytecode {} ms, finding them {} ms): {}", loaded.size(),
						(System.nanoTime() - patchStart) / 1_000_000,
						(TRANSFORMER.rewriteNanos.get() - rewriteBefore) / 1_000_000, (patchStart - scanStart) / 1_000_000,
						loaded.size() <= 4 ? loaded.stream().map(Class::getSimpleName).toList() : "");
			}
		} catch (UnmodifiableClassException | RuntimeException | LinkageError error) {
			throw new IllegalStateException("Could not patch " + loaded + ": " + error.getMessage(), error);
		}
		for (String owner : owners) {
			String failure = TRANSFORMER.failure(owner);
			if (failure != null) {
				throw new IllegalStateException("Could not patch " + owner.replace('/', '.') + ": " + failure);
			}
		}
		// Classes not yet loaded are instrumented by the transformer when the game first loads them.
	}

	static synchronized long retransformedClasses() {
		return retransformed;
	}

	/** Flushes after removals, where a failure must not stop the remaining features from being reconciled. */
	static void flushQuietly() {
		try {
			flush();
		} catch (RuntimeException error) {
			LiveLog.LOGGER.warn("Could not restore unhooked methods: {}", error.getMessage());
		}
	}

	private static Instrumentation install() {
		Instrumentation instrumentation = LiveInstrumentation.get();
		if (!installed) {
			instrumentation.addTransformer(TRANSFORMER, true);
			installed = true;
		}
		return instrumentation;
	}

	/** Attaches early so the first invention does not pay the attach cost; failures are logged, not fatal. */
	public static void warmUp() {
		Thread thread = new Thread(() -> {
			try {
				synchronized (HookManager.class) {
					install();
				}
			} catch (RuntimeException error) {
				LiveLog.LOGGER.warn("Live hooks are unavailable: {}", error.getMessage());
			}
		}, "Little Chemistry live attach");
		thread.setDaemon(true);
		thread.start();
	}
}
