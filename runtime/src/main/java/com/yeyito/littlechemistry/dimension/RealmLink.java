package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

/**
 * A way between two levels: leaving {@code from} through {@code exit} (when {@code condition} holds) arrives in
 * {@code to} by {@code arrival}. A two-way link also goes back: through {@code backExit} in {@code to} (a portal exit
 * builds its return portal by itself), arriving by {@code backArrival} (default: where the traveller came from).
 *
 * <p>Level ids: {@code self} (in a realm's own links: that realm), a realm id ({@code crystal_cavern} or
 * {@code little_chemistry:crystal_cavern}), or any dimension id ({@code minecraft:overworld}).</p>
 *
 * @param id unique link id ([a-z0-9_]{1,64}; spec links are stored as {@code <realm>/<id>})
 */
public record RealmLink(String id, String from, RealmExit exit, String to, DynamicRealmArrival arrival,
		RealmCondition condition, boolean twoWay, @Nullable RealmExit backExit, @Nullable DynamicRealmArrival backArrival) {
	public RealmLink {
		if (id == null || !id.matches("[a-z0-9_]{1,64}(/[a-z0-9_]{1,64})?")) {
			ValidationProblems.report("Link id must be [a-z0-9_]{1,64}: " + id);
			id = "link";
		}
		from = level(from, "link source");
		to = level(to, "link destination");
		if (exit == null) exit = RealmExit.api();
		if (arrival == null) arrival = DynamicRealmArrival.safe();
		if (condition == null) condition = RealmCondition.ALWAYS;
		if (!twoWay) {
			backExit = null;
			backArrival = null;
		}
		if (backExit != null && backExit.kind() == RealmExit.Kind.PORTAL) {
			ValidationProblems.report("A back exit cannot be a portal (a two-way portal link builds its return portal)");
		}
		if (from.equals(to) && exit.kind() != RealmExit.Kind.API && arrival.kind() == DynamicRealmArrival.Kind.RETURN) {
			ValidationProblems.report("A link inside one level cannot arrive by RETURN");
		}
	}

	/** A one-way link (add {@link #twoWay} for the way back). */
	public static RealmLink of(String id, String from, RealmExit exit, String to, DynamicRealmArrival arrival) {
		return new RealmLink(id, from, exit, to, arrival, RealmCondition.ALWAYS, false, null, null);
	}

	/** Also goes back: through {@code back} in the destination (null for a portal exit's return portal). */
	public RealmLink twoWay(@Nullable RealmExit back, @Nullable DynamicRealmArrival arrivalBack) {
		return new RealmLink(id, from, exit, to, arrival, condition, true, back,
				arrivalBack == null ? DynamicRealmArrival.returnPoint() : arrivalBack);
	}

	public RealmLink when(RealmCondition value) {
		return new RealmLink(id, from, exit, to, arrival, value, twoWay, backExit, backArrival);
	}

	public RealmLink withId(String value) {
		return new RealmLink(value, from, exit, to, arrival, condition, twoWay, backExit, backArrival);
	}

	/** Normalizes a level reference: self, a realm id (into the engine namespace), or a namespaced dimension id. */
	static String level(@Nullable String raw, String what) {
		if (raw == null || raw.isBlank()) {
			ValidationProblems.report(what + " is empty");
			return "self";
		}
		String value = raw.strip().toLowerCase(java.util.Locale.ROOT);
		if (value.equals("self")) return value;
		if (value.startsWith("content:")) value = value.substring("content:".length());
		if (!value.contains(":")) value = RealmFiles.NAMESPACE + ":" + value;
		if (!value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
			ValidationProblems.report("Invalid level id in " + what + ": " + raw);
			return "minecraft:overworld";
		}
		return value;
	}

	/** {@code self} resolved against the realm that declares the link. */
	RealmLink resolve(String realmLevel, String ownerPrefix) {
		String resolvedFrom = from.equals("self") ? realmLevel : from;
		String resolvedTo = to.equals("self") ? realmLevel : to;
		RealmExit resolvedExit = exit;
		if (exit.portal() != null && ownerPrefix != null) {
			DynamicRealmPortal portal = exit.portal();
			String self = "content:" + ownerPrefix;
			resolvedExit = RealmExit.portal(new DynamicRealmPortal(portal.frame().equals("self") ? self : portal.frame(),
					portal.activation().equals("self") ? self : portal.activation(), portal.consume(), portal.color(),
					portal.particle(), portal.sound(), portal.delayTicks()));
		}
		RealmCondition resolvedCondition = condition;
		if ("self".equals(condition.item()) && ownerPrefix != null) {
			resolvedCondition = condition.holding("content:" + ownerPrefix, condition.consume());
		}
		return new RealmLink(ownerPrefix == null ? id : ownerPrefix + "/" + id, resolvedFrom, resolvedExit, resolvedTo,
				arrival, resolvedCondition, twoWay, backExit, backArrival);
	}
}
