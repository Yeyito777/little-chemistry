package com.yeyito.littlechemistry.levelgen;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads a level generator from a behavior's compiled classes into a loader of its own: checks that the generator's
 * code (every generated class it reaches) is deterministic and shares no state, and injects {@link LevelBudget#tick()}
 * at every loop's back edge so a runaway loop is stopped instead of hanging a world-generation thread.
 */
final class LevelClasses {
	private static final String BUDGET = Type.getInternalName(LevelBudget.class);
	private static final String GENERATOR = Type.getInternalName(LevelGenerator.class);

	/** Classes and packages generator code may not touch: the world, threads, clocks, I/O, reflection. */
	private static final List<String> FORBIDDEN_OWNERS = List.of(
			"net/minecraft/server/", "net/minecraft/client/", "com/mojang/blaze3d/",
			"net/minecraft/world/level/Level", "net/minecraft/world/level/LevelAccessor",
			"net/minecraft/world/level/WorldGenLevel", "net/minecraft/world/level/LevelReader",
			"net/minecraft/world/level/CommonLevelAccessor", "net/minecraft/world/level/ServerLevelAccessor",
			"net/minecraft/world/level/chunk/", "net/minecraft/world/entity/",
			"com/yeyito/littlechemistry/dimension/DynamicDimensions", "com/yeyito/littlechemistry/live/",
			"java/lang/Thread", "java/util/concurrent/ThreadLocalRandom", "java/util/concurrent/Executor",
			"java/util/concurrent/ForkJoin", "java/util/concurrent/CompletableFuture", "java/lang/ThreadLocal",
			"java/lang/reflect/", "java/lang/invoke/MethodHandles", "java/io/", "java/nio/file/", "java/net/",
			"java/lang/Runtime", "java/lang/ProcessBuilder", "java/lang/ClassLoader", "java/time/",
			"java/security/SecureRandom");
	/** Allowed despite a forbidden prefix (Level* names in the level generation API itself are fine). */
	private static final List<String> ALLOWED_OWNERS = List.of("net/minecraft/world/level/LevelHeightAccessor",
			"java/util/RandomGenerator");
	private static final Set<String> FORBIDDEN_METHODS = Set.of(
			"java/lang/System.currentTimeMillis", "java/lang/System.nanoTime", "java/lang/System.identityHashCode",
			"java/lang/System.getenv", "java/lang/System.getProperty", "java/lang/System.exit", "java/lang/Math.random",
			"java/lang/StrictMath.random", "java/util/UUID.randomUUID", "net/minecraft/util/RandomSource.create",
			"java/lang/Object.wait", "java/lang/Object.notify", "java/lang/Object.notifyAll");

	private LevelClasses() {
	}

	/** A loaded generator class. */
	record Loaded(Class<? extends LevelGenerator> type, ClassLoader loader) {
		LevelGenerator instantiate() {
			try {
				Constructor<? extends LevelGenerator> constructor = type.getDeclaredConstructor();
				constructor.setAccessible(true);
				return constructor.newInstance();
			} catch (java.lang.reflect.InvocationTargetException failure) {
				Throwable cause = failure.getCause();
				if (cause instanceof RuntimeException runtime) throw runtime;
				if (cause instanceof Error error) throw error;
				throw new IllegalArgumentException("Level generator constructor failed: " + cause, cause);
			} catch (NoSuchMethodException missing) {
				throw new IllegalArgumentException(type.getSimpleName() + " needs a constructor without parameters");
			} catch (ReflectiveOperationException failure) {
				throw new IllegalArgumentException("Could not create " + type.getSimpleName() + ": " + failure, failure);
			}
		}
	}

	/**
	 * Finds generator {@code name} among {@code classFiles} (binary names: {@code GeneratedBehaviorImpl$Name},
	 * {@code Name}, {@code helpers.x.Name}), validates, instruments, and loads it.
	 */
	static Loaded load(Map<String, byte[]> classFiles, String name) {
		String found = find(classFiles, name);
		List<String> problems = validate(classFiles, found.replace('.', '/'));
		if (!problems.isEmpty()) {
			throw new IllegalArgumentException("Level generator " + name + " is not allowed:\n- " + String.join("\n- ", problems));
		}
		Map<String, byte[]> instrumented = new HashMap<>();
		classFiles.forEach((binary, bytes) -> instrumented.put(binary, instrument(bytes)));
		Loader loader = new Loader(LevelGenerator.class.getClassLoader(), instrumented);
		try {
			Class<?> type = Class.forName(found, true, loader);
			if (!LevelGenerator.class.isAssignableFrom(type)) {
				throw new IllegalArgumentException(name + " must implement com.yeyito.littlechemistry.levelgen.LevelGenerator");
			}
			if (Modifier.isAbstract(type.getModifiers()) || type.isInterface()) {
				throw new IllegalArgumentException(name + " must be a concrete class");
			}
			@SuppressWarnings("unchecked")
			Class<? extends LevelGenerator> generator = (Class<? extends LevelGenerator>) type;
			return new Loaded(generator, loader);
		} catch (ClassNotFoundException | LinkageError failure) {
			throw new IllegalArgumentException("Could not load level generator " + name + ": " + failure, failure);
		}
	}

	static String find(Map<String, byte[]> classFiles, String name) {
		for (String candidate : List.of("GeneratedBehaviorImpl$" + name, name)) {
			if (classFiles.containsKey(candidate)) return candidate;
		}
		for (String binary : classFiles.keySet()) {
			if (binary.endsWith("." + name) || binary.endsWith("$" + name)) return binary;
		}
		List<String> generators = new ArrayList<>();
		for (Map.Entry<String, byte[]> entry : classFiles.entrySet()) {
			ClassReader reader = new ClassReader(entry.getValue());
			if (List.of(reader.getInterfaces()).contains(GENERATOR)) generators.add(entry.getKey());
		}
		throw new IllegalArgumentException("No class " + name + " in the behavior source for DynamicRealmTerrain.generated(\""
				+ name + "\")" + (generators.isEmpty() ? "; declare e.g. `public static final class " + name
				+ " implements LevelGenerator` inside GeneratedBehaviorImpl" : "; classes implementing LevelGenerator: " + generators));
	}

	// ---- validation

	/** Problems with the generator class and every generated class its code reaches. */
	static List<String> validate(Map<String, byte[]> classFiles, String generator) {
		Map<String, byte[]> byInternal = new HashMap<>();
		classFiles.forEach((binary, bytes) -> byInternal.put(binary.replace('.', '/'), bytes));
		Map<String, ClassReader> readers = new HashMap<>();
		Set<String> enums = new HashSet<>();
		Set<String> records = new HashSet<>();
		byInternal.forEach((internal, bytes) -> {
			ClassReader reader = new ClassReader(bytes);
			readers.put(internal, reader);
			if ("java/lang/Enum".equals(reader.getSuperName())) enums.add(internal);
			if ("java/lang/Record".equals(reader.getSuperName())) records.add(internal);
		});
		Set<String> problems = new LinkedHashSet<>();
		Set<String> seen = new HashSet<>();
		ArrayDeque<String> queue = new ArrayDeque<>();
		queue.add(generator);
		seen.add(generator);
		while (!queue.isEmpty()) {
			String current = queue.poll();
			ClassReader reader = readers.get(current);
			if (reader == null) continue;
			String display = current.replace('/', '.');
			Set<String> references = new HashSet<>();
			if (reader.getSuperName() != null) references.add(reader.getSuperName());
			references.addAll(List.of(reader.getInterfaces()));
			reader.accept(new ClassVisitor(Opcodes.ASM9) {
				@Override
				public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
					if ((access & Opcodes.ACC_SYNTHETIC) != 0) return null;
					boolean isStatic = (access & Opcodes.ACC_STATIC) != 0;
					boolean isFinal = (access & Opcodes.ACC_FINAL) != 0;
					if (current.equals(generator) && !isStatic) {
						problems.add(display + " has the field " + name + ": one generator instance serves every chunk on many "
								+ "threads, so it holds no fields (use static final constants and local variables)");
					} else if (isStatic && !isFinal) {
						problems.add(display + "." + name + " is a static field that is not final: generator code may not keep "
								+ "state between chunks (make it a static final constant, a local, or use LevelMemo for caching)");
					} else if (isStatic && !constantType(descriptor, enums, records, current)) {
						problems.add(display + "." + name + " (" + Type.getType(descriptor).getClassName() + ") is a static constant "
								+ "of a mutable type: use primitives, String, arrays of those, List.of/Set.of/Map.of, records, or enums");
					}
					return null;
				}

				@Override
				public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
					String method = name;
					return new MethodVisitor(Opcodes.ASM9) {
						@Override
						public void visitFieldInsn(int opcode, String owner, String field, String fieldDescriptor) {
							references.add(owner);
							if (opcode == Opcodes.PUTSTATIC && !method.equals("<clinit>")) {
								problems.add(display + "." + method + " writes the static field " + field
										+ ": generator code may not keep state between chunks");
							}
							checkOwner(owner, display + "." + method + " uses " + owner.replace('/', '.') + "." + field);
						}

						@Override
						public void visitMethodInsn(int opcode, String owner, String called, String calledDescriptor, boolean isInterface) {
							references.add(owner);
							String target = owner + "." + called;
							if (called.equals("<init>") && calledDescriptor.equals("()V") && (owner.equals("java/util/Random")
									|| owner.equals("java/util/SplittableRandom"))) {
								problems.add(display + "." + method + " creates an unseeded " + owner.replace('/', '.')
										+ "; seed it from LevelNoise.hash(canvas.seed(), salt, x, z) or use LevelNoise directly");
							}
							if (FORBIDDEN_METHODS.contains(target)) {
								problems.add(display + "." + method + " calls " + target.replace('/', '.') + ", which is not deterministic; "
										+ "use LevelNoise with canvas.seed() for randomness");
							}
							checkOwner(owner, display + "." + method + " calls " + owner.replace('/', '.') + "." + called);
						}

						@Override
						public void visitTypeInsn(int opcode, String type) {
							references.add(type.startsWith("[") ? Type.getType(type).getElementType().getInternalName() : type);
							checkOwner(type, display + "." + method + " uses " + type.replace('/', '.'));
						}

						@Override
						public void visitLdcInsn(Object value) {
							if (value instanceof Type type && type.getSort() == Type.OBJECT) references.add(type.getInternalName());
						}

						@Override
						public void visitInvokeDynamicInsn(String indyName, String indyDescriptor, Handle bootstrap, Object... arguments) {
							for (Object argument : arguments) {
								if (argument instanceof Handle handle) {
									references.add(handle.getOwner());
									checkOwner(handle.getOwner(), display + "." + method + " refers to "
											+ handle.getOwner().replace('/', '.') + "." + handle.getName());
								}
							}
						}

						@Override
						public void visitMultiANewArrayInsn(String arrayDescriptor, int dimensions) {
							Type element = Type.getType(arrayDescriptor).getElementType();
							if (element.getSort() == Type.OBJECT) references.add(element.getInternalName());
						}
					};
				}

				private void checkOwner(String owner, String what) {
					String plain = owner.startsWith("[") ? Type.getType(owner).getElementType().getInternalName() : owner;
					for (String allowed : ALLOWED_OWNERS) if (plain.equals(allowed)) return;
					for (String forbidden : FORBIDDEN_OWNERS) {
						if (plain.startsWith(forbidden)) {
							problems.add(what + ": level generators may not touch the world, entities, threads, clocks, files, "
									+ "reflection, or unseeded randomness (" + forbidden.replace('/', '.') + "*)");
							return;
						}
					}
				}
			}, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
			for (String reference : references) {
				if (readers.containsKey(reference) && seen.add(reference)) queue.add(reference);
			}
		}
		return List.copyOf(problems);
	}

	private static boolean constantType(String descriptor, Set<String> enums, Set<String> records, String owner) {
		Type type = Type.getType(descriptor);
		if (type.getSort() == Type.ARRAY) type = type.getElementType();
		if (type.getSort() != Type.OBJECT) return true;
		String name = type.getInternalName();
		return name.equals("java/lang/String") || name.equals("java/util/List") || name.equals("java/util/Set")
				|| name.equals("java/util/Map") || name.startsWith("java/lang/") && List.of("Integer", "Long", "Double",
				"Float", "Short", "Byte", "Character", "Boolean").contains(name.substring("java/lang/".length()))
				|| enums.contains(name) || records.contains(name) || name.equals(owner) && enums.contains(owner)
				|| name.equals("com/yeyito/littlechemistry/levelgen/LevelLoot")
				|| name.equals("com/yeyito/littlechemistry/levelgen/LevelRooms")
				|| name.equals("com/yeyito/littlechemistry/levelgen/LevelMaze");
	}

	// ---- instrumentation

	/** Inserts {@code LevelBudget.tick()} before every backward jump and switch (loop back edges). */
	static byte[] instrument(byte[] bytes) {
		ClassReader reader = new ClassReader(bytes);
		ClassWriter writer = new ClassWriter(reader, 0);
		reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
			@Override
			public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
				MethodVisitor next = super.visitMethod(access, name, descriptor, signature, exceptions);
				return new MethodVisitor(Opcodes.ASM9, next) {
					private final Set<Label> seen = new HashSet<>();

					@Override
					public void visitLabel(Label label) {
						seen.add(label);
						super.visitLabel(label);
					}

					@Override
					public void visitJumpInsn(int opcode, Label label) {
						if (seen.contains(label)) super.visitMethodInsn(Opcodes.INVOKESTATIC, BUDGET, "tick", "()V", false);
						super.visitJumpInsn(opcode, label);
					}

					@Override
					public void visitTableSwitchInsn(int min, int max, Label fallback, Label... labels) {
						if (anySeen(fallback, labels)) super.visitMethodInsn(Opcodes.INVOKESTATIC, BUDGET, "tick", "()V", false);
						super.visitTableSwitchInsn(min, max, fallback, labels);
					}

					@Override
					public void visitLookupSwitchInsn(Label fallback, int[] keys, Label[] labels) {
						if (anySeen(fallback, labels)) super.visitMethodInsn(Opcodes.INVOKESTATIC, BUDGET, "tick", "()V", false);
						super.visitLookupSwitchInsn(fallback, keys, labels);
					}

					private boolean anySeen(Label fallback, Label[] labels) {
						if (seen.contains(fallback)) return true;
						for (Label label : labels) if (seen.contains(label)) return true;
						return false;
					}
				};
			}
		}, 0);
		return writer.toByteArray();
	}

	private static final class Loader extends ClassLoader {
		private final Map<String, byte[]> classFiles;

		Loader(ClassLoader parent, Map<String, byte[]> classFiles) {
			super(parent);
			this.classFiles = classFiles;
		}

		@Override
		protected Class<?> findClass(String name) throws ClassNotFoundException {
			byte[] bytes = classFiles.get(name);
			if (bytes == null) return super.findClass(name);
			return defineClass(name, bytes, 0, bytes.length);
		}

		@Override
		protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			if (!classFiles.containsKey(name)) return super.loadClass(name, resolve);
			Class<?> loaded = findLoadedClass(name);
			if (loaded == null) loaded = findClass(name);
			if (resolve) resolveClass(loaded);
			return loaded;
		}
	}
}
