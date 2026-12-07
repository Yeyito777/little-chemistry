package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

/**
 * When a {@link RealmLink} lets a traveller through. Every field is optional; {@link #ALWAYS} lets players through.
 *
 * @param sneaking   true: only while sneaking; false: only while not sneaking; null: either
 * @param item       an item the traveller must hold (id or content:<name>), or null
 * @param consume    use one of {@code item} up
 * @param tag        a scoreboard tag the traveller must have ({@code /tag}), or null
 * @param chance     0-1 chance per attempt (1 = always)
 * @param cooldown   ticks before the same traveller may use this link again (0-72000)
 * @param entities   other entities (mobs, items, vehicles) travel too, through enter/touch exits (API calls take any)
 * @param check      name of a host-registered condition ({@code RealmLinks.registerCondition}), or null
 */
public record RealmCondition(@Nullable Boolean sneaking, @Nullable String item, boolean consume, @Nullable String tag,
		float chance, int cooldown, boolean entities, @Nullable String check) {
	public static final RealmCondition ALWAYS = new RealmCondition(null, null, false, null, 1F, 40, false, null);

	public RealmCondition {
		if (item != null && item.isBlank()) item = null;
		if (item != null) item = RealmText.id(item, "link item", true);
		if (item == null) consume = false;
		if (tag != null && tag.isBlank()) tag = null;
		if (check != null && check.isBlank()) check = null;
		if (!(chance >= 0 && chance <= 1)) ValidationProblems.report("Link chance must be 0-1");
		if (cooldown < 0 || cooldown > 72_000) ValidationProblems.report("Link cooldown must be 0-72000 ticks");
	}

	public RealmCondition whileSneaking(@Nullable Boolean value) {
		return new RealmCondition(value, item, consume, tag, chance, cooldown, entities, check);
	}

	public RealmCondition holding(String id, boolean useUp) {
		return new RealmCondition(sneaking, id, useUp, tag, chance, cooldown, entities, check);
	}

	public RealmCondition withTag(String value) {
		return new RealmCondition(sneaking, item, consume, value, chance, cooldown, entities, check);
	}

	public RealmCondition withChance(float value) {
		return new RealmCondition(sneaking, item, consume, tag, value, cooldown, entities, check);
	}

	public RealmCondition withCooldown(int ticks) {
		return new RealmCondition(sneaking, item, consume, tag, chance, ticks, entities, check);
	}

	public RealmCondition forEntities(boolean value) {
		return new RealmCondition(sneaking, item, consume, tag, chance, cooldown, value, check);
	}

	public RealmCondition withCheck(String name) {
		return new RealmCondition(sneaking, item, consume, tag, chance, cooldown, entities, name);
	}
}
