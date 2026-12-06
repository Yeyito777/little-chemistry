package com.yeyito.littlechemistry.content;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Definition edits for workstation families: relinking a workstation and dropping links to deleted content. */
public final class DynamicWorkstationFamilyEdits {
	private DynamicWorkstationFamilyEdits() {
	}

	/**
	 * The same definition with a different workstation spec. Built from the record's own components, so it carries every
	 * other field (present and future) unchanged.
	 */
	public static DynamicContentDefinition withWorkstation(DynamicContentDefinition definition,
			DynamicWorkstationSpec workstation) {
		if (definition.workstation() == null || workstation == null) {
			throw new IllegalArgumentException(definition.name() + " is not a workstation");
		}
		RecordComponent[] components = DynamicContentDefinition.class.getRecordComponents();
		Object[] values = new Object[components.length];
		Class<?>[] types = new Class<?>[components.length];
		try {
			for (int index = 0; index < components.length; index++) {
				types[index] = components[index].getType();
				values[index] = components[index].getName().equals("workstation")
						? workstation : components[index].getAccessor().invoke(definition);
			}
			return DynamicContentDefinition.class.getDeclaredConstructor(types).newInstance(values);
		} catch (java.lang.reflect.InvocationTargetException invalid) {
			Throwable cause = invalid.getCause();
			if (cause instanceof RuntimeException runtime) throw runtime;
			throw new IllegalStateException(cause);
		} catch (ReflectiveOperationException impossible) {
			throw new IllegalStateException("Could not copy definition " + definition.name(), impossible);
		}
	}

	/** {@code catalog} with every recipesFrom link to a {@code deleted} name removed; returns null when none changed. */
	public static Changed dropLinksTo(List<DynamicContentDefinition> catalog, Set<String> deleted) {
		List<DynamicContentDefinition> updated = new ArrayList<>(catalog.size());
		List<DynamicContentDefinition> changed = new ArrayList<>();
		for (DynamicContentDefinition definition : catalog) {
			DynamicWorkstationSpec workstation = definition.workstation();
			if (workstation != null && workstation.recipesFrom().stream()
					.anyMatch(parent -> deleted.contains(parent.workstation()))) {
				DynamicContentDefinition relinked = withWorkstation(definition, workstation.withRecipesFrom(
						workstation.recipesFrom().stream().filter(parent -> !deleted.contains(parent.workstation())).toList()));
				updated.add(relinked);
				changed.add(relinked);
			} else {
				updated.add(definition);
			}
		}
		return changed.isEmpty() ? null : new Changed(List.copyOf(updated), List.copyOf(changed));
	}

	public record Changed(List<DynamicContentDefinition> catalog, List<DynamicContentDefinition> changed) {
	}
}
