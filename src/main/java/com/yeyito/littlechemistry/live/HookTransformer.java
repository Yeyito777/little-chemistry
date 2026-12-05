package com.yeyito.littlechemistry.live;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.commons.AdviceAdapter;
import org.objectweb.asm.commons.Method;

import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Injects {@link LiveHooks} calls into requested method bodies, both when a class is first defined and when it is
 * retransformed. Retransformation only rewrites method bodies, which every standard HotSpot JVM supports live.
 */
final class HookTransformer implements ClassFileTransformer {
	private static final Type HOOKS = Type.getType(LiveHooks.class);
	private static final Type OBJECT = Type.getType(Object.class);
	private static final Type OBJECT_ARRAY = Type.getType(Object[].class);
	private static final Method ENTER = Method.getMethod("Object enter(int, Object, Object[])");
	private static final Method EXIT = Method.getMethod("Object exit(int, Object, Object[], Object)");

	/** Internal class name -> method key (name + descriptor) -> hook slot id. */
	private final Map<String, Map<String, Integer>> requested = new ConcurrentHashMap<>();
	/** Internal class name -> method keys actually present in the class as currently defined. */
	private final Map<String, Set<String>> instrumented = new ConcurrentHashMap<>();
	private final Map<String, String> failures = new ConcurrentHashMap<>();

	void request(HookTarget target, int id) {
		requested.computeIfAbsent(target.owner(), ignored -> new ConcurrentHashMap<>()).put(target.key(), id);
	}

	void withdraw(HookTarget target) {
		Map<String, Integer> methods = requested.get(target.owner());
		if (methods == null) return;
		methods.remove(target.key());
		if (methods.isEmpty()) requested.remove(target.owner());
	}

	boolean isInstrumented(HookTarget target) {
		Set<String> methods = instrumented.get(target.owner());
		return methods != null && methods.contains(target.key());
	}

	/**
	 * True when the class as currently defined already carries exactly the requested hooks. Slot ids are stable per
	 * target, so a feature republished with the same targets (a repair or restore) needs no retransform at all.
	 */
	boolean upToDate(String internalName) {
		if (failures.containsKey(internalName)) return false;
		Map<String, Integer> methods = requested.get(internalName);
		Set<String> wanted = methods == null ? Set.of() : methods.keySet();
		Set<String> present = instrumented.getOrDefault(internalName, Set.of());
		return present.size() == wanted.size() && present.containsAll(wanted);
	}

	String failure(String internalName) {
		return failures.get(internalName);
	}

	/** Time spent rewriting bytecode during retransforms (the rest of a patch is the JVM's own work). */
	final java.util.concurrent.atomic.AtomicLong rewriteNanos = new java.util.concurrent.atomic.AtomicLong();

	@Override
	public byte[] transform(ClassLoader loader, String className, Class<?> redefined, ProtectionDomain domain,
			byte[] bytes) {
		if (className == null) return null;
		Map<String, Integer> methods = requested.get(className);
		if (methods == null || methods.isEmpty()) {
			// A retransform that withdrew every hook restores the original body.
			if (redefined != null) instrumented.remove(className);
			return null;
		}
		long started = System.nanoTime();
		try {
			Map<String, Integer> snapshot = Map.copyOf(methods);
			byte[] result = instrument(loader, bytes, snapshot);
			if (redefined != null) rewriteNanos.addAndGet(System.nanoTime() - started);
			instrumented.put(className, ConcurrentHashMap.newKeySet());
			instrumented.get(className).addAll(snapshot.keySet());
			failures.remove(className);
			return result;
		} catch (Throwable failure) {
			failures.put(className, failure.getClass().getSimpleName() + ": " + failure.getMessage());
			return null;
		}
	}

	static byte[] instrument(ClassLoader loader, byte[] bytes, Map<String, Integer> methods) {
		ClassReader reader = new ClassReader(bytes);
		ClassWriter writer = new HierarchyWriter(reader, loader);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
					String[] exceptions) {
				MethodVisitor visitor = super.visitMethod(access, name, descriptor, signature, exceptions);
				Integer id = methods.get(name + descriptor);
				if (id == null || (access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
						|| name.equals("<clinit>")) {
					return visitor;
				}
				return new Injector(visitor, access, name, descriptor, id);
			}
		}, ClassReader.SKIP_FRAMES);
		return writer.toByteArray();
	}

	private static final class Injector extends AdviceAdapter {
		private final int id;
		private final boolean isStatic;
		private final boolean isConstructor;
		private final Type returnType;
		private final Type[] argumentTypes;
		private int argumentsLocal = -1;
		private int resultLocal = -1;

		Injector(MethodVisitor visitor, int access, String name, String descriptor, int id) {
			super(Opcodes.ASM9, visitor, access, name, descriptor);
			this.id = id;
			this.isStatic = (access & Opcodes.ACC_STATIC) != 0;
			this.isConstructor = name.equals("<init>");
			this.returnType = Type.getReturnType(descriptor);
			this.argumentTypes = Type.getArgumentTypes(descriptor);
		}

		private void loadSelf() {
			if (isStatic) visitInsn(Opcodes.ACONST_NULL);
			else loadThis();
		}

		@Override
		protected void onMethodEnter() {
			loadArgArray();
			argumentsLocal = newLocal(OBJECT_ARRAY);
			storeLocal(argumentsLocal);
			resultLocal = newLocal(OBJECT);
			push(id);
			loadSelf();
			loadLocal(argumentsLocal);
			invokeStatic(HOOKS, ENTER);
			if (isConstructor) {
				pop();
			} else {
				// [result] -> continue when result == CONTINUE, otherwise return it without running the body.
				Label cancelled = newLabel();
				Label proceed = newLabel();
				dup();
				getStatic(HOOKS, "CONTINUE", OBJECT);
				ifCmp(OBJECT, NE, cancelled);
				pop();
				goTo(proceed);
				mark(cancelled);
				if (returnType.getSort() == Type.VOID) {
					pop();
					mv.visitInsn(Opcodes.RETURN);
				} else {
					unboxLenient(returnType);
					mv.visitInsn(returnType.getOpcode(Opcodes.IRETURN));
				}
				mark(proceed);
			}
			for (int index = 0; index < argumentTypes.length; index++) {
				loadLocal(argumentsLocal);
				push(index);
				arrayLoad(OBJECT);
				unboxLenient(argumentTypes[index]);
				storeArg(index);
			}
		}

		@Override
		protected void onMethodExit(int opcode) {
			if (opcode == Opcodes.ATHROW || argumentsLocal < 0) return;
			if (opcode == Opcodes.RETURN) {
				push(id);
				loadSelf();
				loadLocal(argumentsLocal);
				visitInsn(Opcodes.ACONST_NULL);
				invokeStatic(HOOKS, EXIT);
				pop();
				return;
			}
			box(returnType);
			storeLocal(resultLocal);
			push(id);
			loadSelf();
			loadLocal(argumentsLocal);
			loadLocal(resultLocal);
			invokeStatic(HOOKS, EXIT);
			unboxLenient(returnType);
		}

		private void unboxLenient(Type type) {
			switch (type.getSort()) {
				case Type.BOOLEAN -> invokeStatic(HOOKS, Method.getMethod("boolean asBoolean(Object)"));
				case Type.BYTE -> invokeStatic(HOOKS, Method.getMethod("byte asByte(Object)"));
				case Type.CHAR -> invokeStatic(HOOKS, Method.getMethod("char asChar(Object)"));
				case Type.SHORT -> invokeStatic(HOOKS, Method.getMethod("short asShort(Object)"));
				case Type.INT -> invokeStatic(HOOKS, Method.getMethod("int asInt(Object)"));
				case Type.LONG -> invokeStatic(HOOKS, Method.getMethod("long asLong(Object)"));
				case Type.FLOAT -> invokeStatic(HOOKS, Method.getMethod("float asFloat(Object)"));
				case Type.DOUBLE -> invokeStatic(HOOKS, Method.getMethod("double asDouble(Object)"));
				case Type.VOID -> {
				}
				default -> {
					if (!type.equals(OBJECT)) checkCast(type);
				}
			}
		}
	}

	/** Computes frames from class-file resources so the transformer never loads classes while one is being defined. */
	static final class HierarchyWriter extends ClassWriter {
		private static final Map<String, ClassHeader> HEADERS = new ConcurrentHashMap<>();
		private final ClassLoader loader;

		HierarchyWriter(ClassReader reader, ClassLoader loader) {
			super(reader, ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
			this.loader = loader;
		}

		@Override
		protected ClassLoader getClassLoader() {
			return loader == null ? ClassLoader.getSystemClassLoader() : loader;
		}

		@Override
		protected String getCommonSuperClass(String first, String second) {
			if (first.equals(second)) return first;
			ClassHeader a = header(first);
			ClassHeader b = header(second);
			if (a == null || b == null || a.isInterface || b.isInterface) return "java/lang/Object";
			if (isSubclass(second, first)) return first;
			if (isSubclass(first, second)) return second;
			String candidate = a.superName;
			while (candidate != null) {
				if (isSubclass(second, candidate)) return candidate;
				ClassHeader header = header(candidate);
				candidate = header == null ? null : header.superName;
			}
			return "java/lang/Object";
		}

		private boolean isSubclass(String type, String ancestor) {
			String current = type;
			for (int depth = 0; current != null && depth < 64; depth++) {
				if (current.equals(ancestor)) return true;
				ClassHeader header = header(current);
				current = header == null ? null : header.superName;
			}
			return false;
		}

		private ClassHeader header(String internalName) {
			ClassHeader cached = HEADERS.get(internalName);
			if (cached != null) return cached;
			ClassLoader resolver = getClassLoader();
			try (InputStream input = resolver.getResourceAsStream(internalName + ".class")) {
				InputStream source = input != null ? input
						: ClassLoader.getSystemResourceAsStream(internalName + ".class");
				if (source == null) return null;
				try (source) {
					ClassReader reader = new ClassReader(source);
					ClassHeader header = new ClassHeader(reader.getSuperName(),
							(reader.getAccess() & Opcodes.ACC_INTERFACE) != 0);
					HEADERS.put(internalName, header);
					return header;
				}
			} catch (IOException error) {
				return null;
			}
		}

		private record ClassHeader(String superName, boolean isInterface) {
		}
	}
}
