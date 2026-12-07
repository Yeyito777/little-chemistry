package com.yeyito.littlechemistry.behavior;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import java.lang.invoke.CallSite;
import java.lang.invoke.ConstantCallSite;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets generated code use private, package-private, and protected members of game and mod classes directly
 * ({@code display.setTransformation(t)}, {@code itemEntity.target}), without reflection boilerplate.
 *
 * <p>Code that compiles normally is untouched. When the only obstacle is member visibility, the source is compiled
 * again against a view of the class path whose fields and methods are public ({@link #widen}); the emitted bytecode then
 * names members it may not touch at run time, so each such field or method instruction becomes an
 * {@code invokedynamic} with the same stack effect, linked once by {@link #bootstrap} to a direct method handle through
 * {@link MethodHandles#privateLookupIn}. After linking the call costs the same as the original instruction.
 * Constructors, class visibility and final fields keep the language rules.</p>
 */
public final class PrivateAccess {
	/** How much of the class path a compile pass sees as public. */
	enum Level {
		/** Ordinary Java rules. */
		NONE,
		/** Private and package-private fields and methods are public; protected ones stay protected. */
		PRIVATE,
		/** Also protected ones (a protected override in generated code may then clash, so {@link #PRIVATE} is the fallback). */
		ALL
	}

	static final int GET_FIELD = 0;
	static final int PUT_FIELD = 1;
	static final int GET_STATIC = 2;
	static final int PUT_STATIC = 3;
	static final int INVOKE_VIRTUAL = 4;
	static final int INVOKE_STATIC = 5;

	private static final String BOOTSTRAP_OWNER = Type.getInternalName(PrivateAccess.class);
	private static final Handle BOOTSTRAP = new Handle(Opcodes.H_INVOKESTATIC, BOOTSTRAP_OWNER, "bootstrap",
			MethodType.methodType(CallSite.class, MethodHandles.Lookup.class, String.class, MethodType.class,
					String.class, int.class).toMethodDescriptorString(), false);
	private static final int MAX_WIDENED = 8_192;
	private static final Map<String, byte[]> WIDENED_ALL = new ConcurrentHashMap<>();
	private static final Map<String, byte[]> WIDENED_PRIVATE = new ConcurrentHashMap<>();

	private PrivateAccess() {
	}

	// ---- Compile side ----

	/** True when a failed pass reported a member it could not see, so a widened pass may succeed. */
	static boolean visibilityFailure(List<? extends Diagnostic<? extends JavaFileObject>> diagnostics) {
		for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics) {
			if (diagnostic.getKind() != Diagnostic.Kind.ERROR) continue;
			String message = diagnostic.getMessage(java.util.Locale.ROOT);
			if (message != null && message.contains("is not visible") && !message.startsWith("The type ")
					&& !message.startsWith("The constructor ")) {
				return true;
			}
		}
		return false;
	}

	/** Errors of a pass, as comparable text (line and message), to tell real errors from ones widening introduced. */
	static Set<String> errorKeys(List<? extends Diagnostic<? extends JavaFileObject>> diagnostics) {
		Set<String> keys = new HashSet<>();
		for (Diagnostic<? extends JavaFileObject> diagnostic : diagnostics) {
			if (diagnostic.getKind() != Diagnostic.Kind.ERROR) continue;
			keys.add((diagnostic.getSource() == null ? "" : diagnostic.getSource().getName()) + ":"
					+ diagnostic.getLineNumber() + ":" + diagnostic.getMessage(java.util.Locale.ROOT));
		}
		return keys;
	}

	/** The class file as the compiler sees it at {@code level}: fields and methods (not constructors) made public. */
	static byte[] widen(String className, byte[] bytes, Level level) {
		if (level == Level.NONE || bytes == null) return bytes;
		Map<String, byte[]> cache = level == Level.ALL ? WIDENED_ALL : WIDENED_PRIVATE;
		byte[] cached = cache.get(className);
		if (cached != null) return cached;
		byte[] widened;
		try {
			widened = widenBytes(bytes, level);
		} catch (RuntimeException unreadable) {
			return bytes;
		}
		if (cache.size() < MAX_WIDENED) cache.put(className, widened);
		return widened;
	}

	static byte[] widenBytes(byte[] bytes, Level level) {
		ClassReader reader = new ClassReader(bytes);
		if ((reader.getAccess() & Opcodes.ACC_INTERFACE) != 0) return bytes;
		ClassWriter writer = new ClassWriter(0);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
				return super.visitField(widenAccess(access, level), name, descriptor, signature, value);
			}

			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
					String[] exceptions) {
				boolean special = name.equals("<init>") || name.equals("<clinit>")
						|| (access & (Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) != 0;
				return super.visitMethod(special ? access : widenAccess(access, level), name, descriptor, signature,
						exceptions);
			}
		}, ClassReader.SKIP_CODE);
		return writer.toByteArray();
	}

	private static int widenAccess(int access, Level level) {
		boolean isProtected = (access & Opcodes.ACC_PROTECTED) != 0;
		if ((access & Opcodes.ACC_PUBLIC) != 0 || isProtected && level != Level.ALL) return access;
		return (access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
	}

	/**
	 * Rewrites every field and method instruction in the generated classes whose target the class may not access at
	 * run time into an {@code invokedynamic} bound by {@link #bootstrap}. Classes that need nothing are returned as is.
	 */
	static Map<String, byte[]> rewrite(Map<String, byte[]> classFiles, ClassLoader gameLoader) {
		Map<String, Generated> generated = new HashMap<>();
		for (byte[] bytes : classFiles.values()) {
			Generated info = Generated.read(bytes);
			generated.put(info.name, info);
		}
		Resolver resolver = new Resolver(gameLoader, generated);
		Map<String, byte[]> result = new HashMap<>();
		for (Map.Entry<String, byte[]> entry : classFiles.entrySet()) {
			result.put(entry.getKey(), rewriteClass(entry.getValue(), resolver));
		}
		return Map.copyOf(result);
	}

	/** What a generated class declares, so references through it (this.x on an inherited member) resolve correctly. */
	private record Generated(String name, String superName, Set<String> members) {
		static Generated read(byte[] bytes) {
			ClassReader reader = new ClassReader(bytes);
			Set<String> members = new HashSet<>();
			reader.accept(new ClassVisitor(Opcodes.ASM9) {
				@Override
				public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
					members.add(name + ":" + descriptor);
					return null;
				}

				@Override
				public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
						String[] exceptions) {
					members.add(name + descriptor);
					return null;
				}
			}, ClassReader.SKIP_CODE);
			return new Generated(reader.getClassName(), reader.getSuperName(), members);
		}
	}

	private static byte[] rewriteClass(byte[] bytes, Resolver resolver) {
		ClassReader reader = new ClassReader(bytes);
		String self = reader.getClassName();
		String superName = reader.getSuperName();
		boolean[] changed = new boolean[1];
		ClassWriter writer = new ClassWriter(reader, 0);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
					String[] exceptions) {
				MethodVisitor next = super.visitMethod(access, name, descriptor, signature, exceptions);
				return new MethodVisitor(Opcodes.ASM9, next) {
					@Override
					public void visitFieldInsn(int opcode, String owner, String fieldName, String fieldDescriptor) {
						if (resolver.fieldNeedsAccess(self, superName, opcode, owner, fieldName, fieldDescriptor)) {
							changed[0] = true;
							Type type = Type.getType(fieldDescriptor);
							Type ownerType = Type.getObjectType(owner);
							switch (opcode) {
								case Opcodes.GETFIELD -> indy(fieldName, Type.getMethodDescriptor(type, ownerType), owner, GET_FIELD);
								case Opcodes.PUTFIELD -> indy(fieldName, Type.getMethodDescriptor(Type.VOID_TYPE, ownerType, type), owner, PUT_FIELD);
								case Opcodes.GETSTATIC -> indy(fieldName, Type.getMethodDescriptor(type), owner, GET_STATIC);
								default -> indy(fieldName, Type.getMethodDescriptor(Type.VOID_TYPE, type), owner, PUT_STATIC);
							}
							return;
						}
						super.visitFieldInsn(opcode, owner, fieldName, fieldDescriptor);
					}

					@Override
					public void visitMethodInsn(int opcode, String owner, String methodName, String methodDescriptor,
							boolean isInterface) {
						if (opcode != Opcodes.INVOKESPECIAL && resolver.methodNeedsAccess(self, superName, opcode, owner,
								methodName, methodDescriptor)) {
							changed[0] = true;
							if (opcode == Opcodes.INVOKESTATIC) {
								indy(methodName, methodDescriptor, owner, INVOKE_STATIC);
							} else {
								Type[] arguments = Type.getArgumentTypes(methodDescriptor);
								Type[] withReceiver = new Type[arguments.length + 1];
								withReceiver[0] = Type.getObjectType(owner);
								System.arraycopy(arguments, 0, withReceiver, 1, arguments.length);
								indy(methodName, Type.getMethodDescriptor(Type.getReturnType(methodDescriptor), withReceiver),
										owner, INVOKE_VIRTUAL);
							}
							return;
						}
						super.visitMethodInsn(opcode, owner, methodName, methodDescriptor, isInterface);
					}

					private void indy(String memberName, String descriptor, String owner, int kind) {
						super.visitInvokeDynamicInsn(memberName, descriptor, BOOTSTRAP, owner.replace('/', '.'), kind);
					}
				};
			}
		}, 0);
		return changed[0] ? writer.toByteArray() : bytes;
	}

	/** Decides, from the loaded classes, which member references the generated class may not use directly. */
	private static final class Resolver {
		private final ClassLoader loader;
		private final Map<String, Generated> generated;
		private final Map<String, Class<?>> classes = new HashMap<>();

		Resolver(ClassLoader loader, Map<String, Generated> generated) {
			this.loader = loader;
			this.generated = generated;
		}

		boolean fieldNeedsAccess(String self, String superName, int opcode, String owner, String name, String descriptor) {
			String gameOwner = gameOwner(owner, name + ":" + descriptor);
			if (gameOwner == null) return false;
			Class<?> ownerClass = load(gameOwner);
			if (ownerClass == null) return false;
			Field field = findField(ownerClass, name, descriptor);
			if (field == null) return false;
			boolean instance = opcode == Opcodes.GETFIELD || opcode == Opcodes.PUTFIELD;
			return inaccessible(field.getModifiers(), field.getDeclaringClass(), superName, owner, instance);
		}

		boolean methodNeedsAccess(String self, String superName, int opcode, String owner, String name, String descriptor) {
			String gameOwner = gameOwner(owner, name + descriptor);
			if (gameOwner == null) return false;
			Class<?> ownerClass = load(gameOwner);
			if (ownerClass == null) return false;
			Method method = findMethod(ownerClass, name, descriptor);
			if (method == null) return false;
			return inaccessible(method.getModifiers(), method.getDeclaringClass(), superName, owner,
					opcode != Opcodes.INVOKESTATIC);
		}

		/** The first game class to search for a member named through {@code owner}, or null if generated code declares it. */
		private String gameOwner(String owner, String member) {
			if (owner.startsWith("[")) return null;
			String current = owner;
			while (current != null && generated.containsKey(current)) {
				Generated info = generated.get(current);
				if (info.members.contains(member)) return null;
				current = info.superName;
			}
			return current;
		}

		private boolean inaccessible(int modifiers, Class<?> declaring, String superName, String owner, boolean instance) {
			if (Modifier.isPublic(modifiers)) return false;
			if (Modifier.isPrivate(modifiers)) return true;
			if (!Modifier.isProtected(modifiers)) return true; // Package-private: generated classes are never in its package.
			// Protected: legal only from a subclass of the declaring class and, for instance members, through a receiver
			// typed as generated code (a game-typed receiver such as another entity is not allowed).
			if (!subclassOf(superName, declaring)) return true;
			return instance && !generated.containsKey(owner);
		}

		private boolean subclassOf(String superName, Class<?> declaring) {
			String current = superName;
			while (current != null && generated.containsKey(current)) current = generated.get(current).superName;
			Class<?> type = current == null ? null : load(current);
			return type != null && declaring.isAssignableFrom(type);
		}

		private Class<?> load(String internalName) {
			return classes.computeIfAbsent(internalName, name -> {
				try {
					return Class.forName(name.replace('/', '.'), false, loader);
				} catch (ClassNotFoundException | LinkageError missing) {
					return null;
				}
			});
		}

		private static Field findField(Class<?> type, String name, String descriptor) {
			for (Class<?> current = type; current != null; current = current.getSuperclass()) {
				try {
					for (Field field : current.getDeclaredFields()) {
						if (field.getName().equals(name) && Type.getDescriptor(field.getType()).equals(descriptor)) return field;
					}
					for (Class<?> implemented : current.getInterfaces()) {
						Field found = findField(implemented, name, descriptor);
						if (found != null) return found;
					}
				} catch (LinkageError unreadable) {
					return null;
				}
			}
			return null;
		}

		private static Method findMethod(Class<?> type, String name, String descriptor) {
			try {
				for (Class<?> current = type; current != null; current = current.getSuperclass()) {
					for (Method method : current.getDeclaredMethods()) {
						if (method.getName().equals(name) && Type.getMethodDescriptor(method).equals(descriptor)) return method;
					}
				}
				for (Class<?> implemented : type.getInterfaces()) {
					Method found = findMethod(implemented, name, descriptor);
					if (found != null) return found;
				}
			} catch (LinkageError unreadable) {
				return null;
			}
			return null;
		}
	}

	// ---- Run time ----

	/**
	 * Links one rewritten member access. {@code owner} is the class the compiler named (the receiver's static type);
	 * the member may be declared by a superclass. Public so generated classes in any class loader can call it.
	 */
	public static CallSite bootstrap(MethodHandles.Lookup caller, String name, MethodType type, String owner, int kind)
			throws ReflectiveOperationException {
		Class<?> ownerClass = Class.forName(owner, false, caller.lookupClass().getClassLoader());
		MethodHandle handle = switch (kind) {
			case GET_FIELD -> {
				Class<?> declaring = fieldOwner(ownerClass, name, type.returnType());
				yield lookup(declaring).findGetter(declaring, name, type.returnType());
			}
			case PUT_FIELD -> {
				Class<?> declaring = fieldOwner(ownerClass, name, type.parameterType(1));
				yield lookup(declaring).findSetter(declaring, name, type.parameterType(1));
			}
			case GET_STATIC -> {
				Class<?> declaring = fieldOwner(ownerClass, name, type.returnType());
				yield lookup(declaring).findStaticGetter(declaring, name, type.returnType());
			}
			case PUT_STATIC -> {
				Class<?> declaring = fieldOwner(ownerClass, name, type.parameterType(0));
				yield lookup(declaring).findStaticSetter(declaring, name, type.parameterType(0));
			}
			case INVOKE_VIRTUAL -> {
				MethodType signature = type.dropParameterTypes(0, 1);
				Class<?> declaring = methodOwner(ownerClass, name, signature);
				yield lookup(declaring).findVirtual(declaring, name, signature);
			}
			case INVOKE_STATIC -> {
				Class<?> declaring = methodOwner(ownerClass, name, type);
				yield lookup(declaring).findStatic(declaring, name, type);
			}
			default -> throw new IllegalArgumentException("Unknown private access kind " + kind);
		};
		return new ConstantCallSite(handle.asType(type));
	}

	private static MethodHandles.Lookup lookup(Class<?> declaring) throws IllegalAccessException {
		return MethodHandles.privateLookupIn(declaring, MethodHandles.lookup());
	}

	private static Class<?> fieldOwner(Class<?> owner, String name, Class<?> fieldType) throws NoSuchFieldException {
		for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
			for (Field field : current.getDeclaredFields()) {
				if (field.getName().equals(name) && field.getType() == fieldType) return current;
			}
			for (Class<?> implemented : current.getInterfaces()) {
				for (Field field : implemented.getFields()) {
					if (field.getName().equals(name) && field.getType() == fieldType) return field.getDeclaringClass();
				}
			}
		}
		throw new NoSuchFieldException(owner.getName() + "." + name);
	}

	private static Class<?> methodOwner(Class<?> owner, String name, MethodType signature) throws NoSuchMethodException {
		for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
			for (Method method : current.getDeclaredMethods()) {
				if (method.getName().equals(name) && method.getReturnType() == signature.returnType()
						&& java.util.Arrays.equals(method.getParameterTypes(), signature.parameterArray())) {
					return current;
				}
			}
		}
		return owner; // Interface default or abstract method: resolve against the named type.
	}
}
