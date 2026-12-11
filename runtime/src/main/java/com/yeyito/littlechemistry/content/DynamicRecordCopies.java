package com.yeyito.littlechemistry.content;

import java.lang.reflect.RecordComponent;
import java.util.Map;

/** Copies of records with some components replaced by name, carrying every other field (present and future). */
final class DynamicRecordCopies {
	private DynamicRecordCopies() {
	}

	@SuppressWarnings("unchecked")
	static <T extends Record> T with(T record, Map<String, Object> replacements) {
		Class<T> type = (Class<T>) record.getClass();
		RecordComponent[] components = type.getRecordComponents();
		Object[] values = new Object[components.length];
		Class<?>[] types = new Class<?>[components.length];
		int used = 0;
		try {
			for (int index = 0; index < components.length; index++) {
				types[index] = components[index].getType();
				String name = components[index].getName();
				if (replacements.containsKey(name)) {
					values[index] = replacements.get(name);
					used++;
				} else {
					values[index] = components[index].getAccessor().invoke(record);
				}
			}
			if (used != replacements.size()) {
				throw new IllegalArgumentException(type.getSimpleName() + " has no component among " + replacements.keySet());
			}
			return type.getDeclaredConstructor(types).newInstance(values);
		} catch (java.lang.reflect.InvocationTargetException invalid) {
			Throwable cause = invalid.getCause();
			if (cause instanceof RuntimeException runtime) throw runtime;
			throw new IllegalStateException(cause);
		} catch (ReflectiveOperationException impossible) {
			throw new IllegalStateException("Could not copy " + type.getSimpleName(), impossible);
		}
	}
}
