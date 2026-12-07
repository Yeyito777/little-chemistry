package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * A mob that spawns naturally in a realm, like vanilla biome spawns.
 *
 * @param entity   a vanilla entity id (minecraft:allay), {@code self} (this content, if it is an entity), or
 *                 {@code content:<name>} of a generated entity
 * @param weight   relative chance (1-100; vanilla zombie 95, cow 8)
 * @param minGroup smallest group (1-8)
 * @param maxGroup largest group (minGroup-8)
 */
public record DynamicRealmMob(String entity, int weight, int minGroup, int maxGroup) {
	public DynamicRealmMob {
		entity = RealmText.id(entity, "realm mob", true);
		if (weight < 1 || weight > 100) ValidationProblems.report("Realm mob " + entity + ": weight must be 1-100");
		if (minGroup < 1 || maxGroup > 8 || minGroup > maxGroup) {
			ValidationProblems.report("Realm mob " + entity + ": groups must satisfy 1 <= min <= max <= 8");
		}
	}

	public static DynamicRealmMob of(String entity, int weight, int minGroup, int maxGroup) {
		return new DynamicRealmMob(entity, weight, minGroup, maxGroup);
	}

	public boolean generated() {
		return entity.equals("self") || entity.startsWith("content:");
	}
}
