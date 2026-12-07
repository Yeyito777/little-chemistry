package com.yeyito.littlechemistry.enchantment;

import it.unimi.dsi.fastutil.objects.Reference2IntMap;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.Map;

/**
 * The three package-private registry operations a carrier rebind needs, through cached method handles (Minecraft 26.3
 * runs unobfuscated, so the names are the runtime names). Rebinding is rare; none of this is on a hot path.
 */
public final class RegistryRebinding {
	private static final MethodHandle BIND_VALUE;
	private static final MethodHandle BIND_TAG;
	private static final MethodHandle REFRESH_TAGS;
	private static final MethodHandle BY_VALUE;
	private static final MethodHandle TO_ID;

	static {
		try {
			var reference = MethodHandles.privateLookupIn(Holder.Reference.class, MethodHandles.lookup());
			BIND_VALUE = reference.findVirtual(Holder.Reference.class, "bindValue",
					MethodType.methodType(void.class, Object.class));
			var named = MethodHandles.privateLookupIn(HolderSet.Named.class, MethodHandles.lookup());
			BIND_TAG = named.findVirtual(HolderSet.Named.class, "bind", MethodType.methodType(void.class, List.class));
			var registry = MethodHandles.privateLookupIn(MappedRegistry.class, MethodHandles.lookup());
			REFRESH_TAGS = registry.findVirtual(MappedRegistry.class, "refreshTagsInHolders", MethodType.methodType(void.class));
			BY_VALUE = registry.findGetter(MappedRegistry.class, "byValue", Map.class);
			TO_ID = registry.findGetter(MappedRegistry.class, "toId", Reference2IntMap.class);
		} catch (ReflectiveOperationException missing) {
			throw new ExceptionInInitializerError(missing);
		}
	}

	private RegistryRebinding() {
	}

	/** Points a carrier holder at a new value and keeps the registry's value-to-key and value-to-id maps right. */
	@SuppressWarnings("unchecked")
	public static <T> void swapValue(Registry<T> registry, Holder.Reference<T> holder, T next) {
		T old = holder.value();
		try {
			BIND_VALUE.invoke(holder, (Object) next);
			Map<Object, Object> byValue = (Map<Object, Object>) BY_VALUE.invoke((MappedRegistry<T>) registry);
			byValue.remove(old);
			byValue.put(next, holder);
			Reference2IntMap<Object> toId = (Reference2IntMap<Object>) TO_ID.invoke((MappedRegistry<T>) registry);
			int id = toId.removeInt(old);
			if (id >= 0) toId.put(next, id);
		} catch (Throwable error) {
			throw new IllegalStateException("Could not rebind " + holder.key(), error);
		}
	}

	public static <T> void bindTag(HolderSet.Named<T> tag, List<Holder<T>> contents) {
		try {
			BIND_TAG.invoke(tag, (List<?>) contents);
		} catch (Throwable error) {
			throw new IllegalStateException("Could not rebind tag " + tag.key(), error);
		}
	}

	public static void refreshHolderTags(Registry<?> registry) {
		try {
			REFRESH_TAGS.invoke((MappedRegistry<?>) registry);
		} catch (Throwable error) {
			throw new IllegalStateException("Could not refresh tags of " + registry.key(), error);
		}
	}
}
