package com.yeyito.littlechemistry.ability.binds;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AbilityBindsTest {
	private static final String Z = "key.keyboard.z";
	private static final String X = "key.keyboard.x";
	private static final String MOUSE_4 = "key.mouse.4";

	private static AbilityBindResolver.Candidate candidate(String ability, AbilityBind bind, int priority, int order,
			boolean ready) {
		return new AbilityBindResolver.Candidate(ability, bind, priority, order, ready);
	}

	@Test
	void bindsRoundTripThroughTheirSavedForm() {
		for (AbilityBind bind : List.of(AbilityBind.of(Z), new AbilityBind(Z, AbilityBind.SHIFT),
				new AbilityBind(MOUSE_4, AbilityBind.CTRL | AbilityBind.ALT), AbilityBind.UNBOUND,
				new AbilityBind("key.keyboard.left.shift", AbilityBind.ALL_MODIFIERS))) {
			assertEquals(bind, AbilityBind.parse(bind.serialize()), bind.serialize());
		}
		assertEquals("shift+ctrl+key.keyboard.z", new AbilityBind(Z, AbilityBind.CTRL | AbilityBind.SHIFT).serialize());
		assertEquals("none", AbilityBind.UNBOUND.serialize());
		assertNull(AbilityBind.parse("z"));
		assertNull(AbilityBind.parse("shift+"));
		assertNull(AbilityBind.parse(null));
		assertNull(AbilityBind.parse("key.keyboard.z+key.keyboard.x"));
		assertTrue(new AbilityBind("", AbilityBind.SHIFT).unbound());
		assertEquals(0, new AbilityBind("", AbilityBind.SHIFT).modifiers());
	}

	@Test
	void aPressNeedsEveryRequiredModifierButToleratesExtraOnes() {
		AbilityBind plain = AbilityBind.of(Z);
		AbilityBind shifted = new AbilityBind(Z, AbilityBind.SHIFT);
		assertTrue(plain.matches(Z, 0));
		assertTrue(plain.matches(Z, AbilityBind.SHIFT), "sneaking must not stop a plain binding");
		assertFalse(plain.matches(X, 0));
		assertFalse(shifted.matches(Z, 0));
		assertTrue(shifted.matches(Z, AbilityBind.SHIFT | AbilityBind.CTRL));
		assertFalse(AbilityBind.UNBOUND.matches("", 0));
	}

	@Test
	void sharedKeyFiresExactlyOneAbilityByHandThenSourceThenCatalogOrder() {
		AbilityBind z = AbilityBind.of(Z);
		List<AbilityBindResolver.Candidate> candidates = List.of(
				candidate("crown:feast", z, 2, 0, true),          // worn
				candidate("staff:blast", z, 0, 5, true),          // main hand
				candidate("boots:stomp", z, 2, 1, true));         // worn, later in the catalog
		assertEquals("staff:blast", AbilityBindResolver.pick(candidates, Z, 0).ability());
		List<AbilityBindResolver.Candidate> worn = List.of(candidates.get(2), candidates.get(0));
		assertEquals("crown:feast", AbilityBindResolver.pick(worn, Z, 0).ability(), "ties go to catalog order");
	}

	@Test
	void aRechargingFirstChoicePassesThePressOnAndAllRechargingStillReportsTheFirst() {
		AbilityBind z = AbilityBind.of(Z);
		List<AbilityBindResolver.Candidate> candidates = List.of(candidate("a:one", z, 0, 0, false),
				candidate("b:two", z, 2, 1, true));
		assertEquals("b:two", AbilityBindResolver.pick(candidates, Z, 0).ability());
		List<AbilityBindResolver.Candidate> none = List.of(candidate("a:one", z, 0, 0, false),
				candidate("b:two", z, 2, 1, false));
		assertEquals("a:one", AbilityBindResolver.pick(none, Z, 0).ability());
	}

	@Test
	void theMostSpecificBindingWinsAndUnrelatedInputsNeverFire() {
		List<AbilityBindResolver.Candidate> candidates = List.of(candidate("staff:blast", AbilityBind.of(Z), 0, 0, true),
				candidate("ring:shield", new AbilityBind(Z, AbilityBind.SHIFT), 4, 1, true),
				candidate("boots:dash", AbilityBind.of(X), 0, 2, true));
		assertEquals("ring:shield", AbilityBindResolver.pick(candidates, Z, AbilityBind.SHIFT).ability());
		assertEquals("staff:blast", AbilityBindResolver.pick(candidates, Z, 0).ability());
		assertEquals("boots:dash", AbilityBindResolver.pick(candidates, X, AbilityBind.SHIFT).ability());
		assertNull(AbilityBindResolver.pick(candidates, MOUSE_4, 0));
		assertNull(AbilityBindResolver.pick(List.of(), Z, 0));
	}

	@Test
	void rebindingOneOfTwoAbilitiesOnTheSameDefaultKeySeparatesThem() {
		Map<String, AbilityBind> binds = new LinkedHashMap<>();
		binds.put("banquet_crown:banquet", AbilityBind.of(Z));
		binds.put("thermocouple_sabatons:ground_arc", AbilityBind.of(Z));
		assertEquals(List.of("thermocouple_sabatons:ground_arc"),
				AbilityBindResolver.clashes(binds).get("banquet_crown:banquet"));
		binds.put("thermocouple_sabatons:ground_arc", AbilityBind.of(MOUSE_4));
		assertTrue(AbilityBindResolver.clashes(binds).isEmpty());
		List<AbilityBindResolver.Candidate> both = List.of(
				candidate("banquet_crown:banquet", binds.get("banquet_crown:banquet"), 2, 0, true),
				candidate("thermocouple_sabatons:ground_arc", binds.get("thermocouple_sabatons:ground_arc"), 2, 1, true));
		assertEquals("banquet_crown:banquet", AbilityBindResolver.pick(both, Z, 0).ability());
		assertEquals("thermocouple_sabatons:ground_arc", AbilityBindResolver.pick(both, MOUSE_4, 0).ability());
	}

	@Test
	void clashesNeedTheSameInputAndModifiersAndIgnoreUnbound() {
		Map<String, AbilityBind> binds = new LinkedHashMap<>();
		binds.put("a:one", AbilityBind.of(Z));
		binds.put("b:two", new AbilityBind(Z, AbilityBind.SHIFT));
		binds.put("c:three", AbilityBind.UNBOUND);
		binds.put("d:four", AbilityBind.UNBOUND);
		binds.put("e:five", new AbilityBind(Z, AbilityBind.SHIFT));
		binds.put("f:six", AbilityBind.of(Z));
		binds.put("g:seven", AbilityBind.of(Z));
		Map<String, List<String>> clashes = AbilityBindResolver.clashes(binds);
		assertEquals(List.of("f:six", "g:seven"), clashes.get("a:one"));
		assertEquals(List.of("e:five"), clashes.get("b:two"));
		assertFalse(clashes.containsKey("c:three"));
		assertFalse(clashes.containsKey("d:four"));
	}

	@Test
	void storeKeepsServersApartResetsAndRoundTrips() {
		AbilityBindStore store = new AbilityBindStore();
		store.set("server-a", "crown:feast", AbilityBind.of(MOUSE_4));
		store.set("server-a", "boots:stomp", AbilityBind.UNBOUND);
		store.set("server-b", "crown:feast", new AbilityBind(X, AbilityBind.ALT));
		assertEquals(AbilityBind.of(MOUSE_4), store.get("server-a", "crown:feast"));
		assertEquals(new AbilityBind(X, AbilityBind.ALT), store.get("server-b", "crown:feast"));
		assertNull(store.get("server-c", "crown:feast"));
		AbilityBindStore loaded = AbilityBindStore.fromJson(store.toJson());
		assertEquals(store.overrides("server-a"), loaded.overrides("server-a"));
		assertEquals(store.overrides("server-b"), loaded.overrides("server-b"));
		assertEquals(AbilityBind.UNBOUND, loaded.get("server-a", "boots:stomp"), "a deliberate unbind survives a restart");
		assertTrue(loaded.reset("server-a", "crown:feast"));
		assertFalse(loaded.reset("server-a", "crown:feast"));
		assertNull(loaded.get("server-a", "crown:feast"));
		store.set("server-a", "crown:feast", null);
		assertNull(store.get("server-a", "crown:feast"));
	}

	@Test
	void deletedContentLosesItsBindingsOnlyOnItsOwnServer() {
		AbilityBindStore store = new AbilityBindStore();
		store.set("server-a", "crown:feast", AbilityBind.of(MOUSE_4));
		store.set("server-a", "boots:stomp", AbilityBind.of(X));
		store.set("server-b", "boots:stomp", AbilityBind.of(X));
		assertTrue(store.prune("server-a", Set.of("crown:feast")));
		assertFalse(store.prune("server-a", Set.of("crown:feast")));
		assertNull(store.get("server-a", "boots:stomp"));
		assertEquals(AbilityBind.of(MOUSE_4), store.get("server-a", "crown:feast"));
		assertEquals(AbilityBind.of(X), store.get("server-b", "boots:stomp"));
		assertTrue(store.prune("server-a", Set.of()));
		assertTrue(store.overrides("server-a").isEmpty());
		assertFalse(store.prune("server-missing", Set.of()));
	}

	@Test
	void malformedSavedBindingsAreSkipped() {
		String json = """
				{"version": 1, "servers": {
				  "s": {"a:one": "ctrl+key.keyboard.x", "bad": "key.keyboard.z", "b:two": "nonsense", "c:three": 4,
				        "d:four": "none"},
				  "t": "not an object"}}
				""";
		AbilityBindStore store = AbilityBindStore.fromJson(json);
		assertEquals(2, store.overrides("s").size());
		assertEquals(new AbilityBind(X, AbilityBind.CTRL), store.get("s", "a:one"));
		assertEquals(AbilityBind.UNBOUND, store.get("s", "d:four"));
		assertNull(store.get("s", "bad"));
		assertNull(store.get("s", "b:two"));
		assertNull(store.get("s", "c:three"));
		assertTrue(AbilityBindStore.fromJson("").overrides("s").isEmpty());
		assertTrue(AbilityBindStore.fromJson("[]").overrides("s").isEmpty());
	}
}
