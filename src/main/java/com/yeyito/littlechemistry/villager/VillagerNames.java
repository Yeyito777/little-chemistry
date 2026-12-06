package com.yeyito.littlechemistry.villager;

import java.util.Map;

/** Stable generated first names for unnamed villagers: the same UUID always gives the same name, flavoured by biome. */
public final class VillagerNames {
	private static final String[] COMMON = {"Alma", "Bram", "Cora", "Dunstan", "Edda", "Fenn", "Greta", "Hollis", "Ines",
			"Jory", "Kestrel", "Lotte", "Mabel", "Nils", "Odo", "Pell", "Quill", "Rosalind", "Sten", "Tilda", "Ulric",
			"Vera", "Wendel", "Yara", "Zeb", "Ada", "Barnaby", "Clem", "Dora", "Ewan", "Flora", "Gideon", "Hattie",
			"Ivo", "Juniper", "Kit", "Linus", "Marta", "Ned", "Olive", "Percival", "Rhea", "Silas", "Thea", "Wilma"};
	private static final Map<String, String[]> BY_TYPE = Map.of(
			"desert", new String[]{"Amun", "Basira", "Darab", "Farida", "Hakim", "Idris", "Jamila", "Kasim", "Layla",
					"Nadir", "Omar", "Rania", "Samir", "Tariq", "Zahra"},
			"snow", new String[]{"Aksel", "Brynja", "Eirik", "Frida", "Gunnar", "Hild", "Ingrid", "Kari", "Leif",
					"Magnus", "Runa", "Sigrid", "Torvald", "Ylva", "Asta"},
			"taiga", new String[]{"Anya", "Boris", "Dasha", "Fyodor", "Galina", "Ivan", "Katya", "Lev", "Mila",
					"Oleg", "Pavel", "Sasha", "Vanya", "Yuri", "Zoya"},
			"jungle", new String[]{"Ayla", "Cacao", "Inti", "Itzel", "Kawa", "Luma", "Mayu", "Nayra", "Paco", "Quilla",
					"Rimac", "Suyai", "Tupa", "Yaku", "Zuri"},
			"savanna", new String[]{"Abeni", "Bako", "Chike", "Dumi", "Eshe", "Femi", "Imani", "Jabari", "Kofi",
					"Lerato", "Mosi", "Nia", "Sefu", "Thandi", "Zola"},
			"swamp", new String[]{"Agatha", "Bog", "Cyrus", "Delphine", "Ebb", "Fennimore", "Gert", "Hob", "Isolde",
					"Marsh", "Nettle", "Orrin", "Peat", "Rush", "Wort"},
			"wanderer", new String[]{"Ambrose", "Calloway", "Dariel", "Esk", "Fitch", "Gale", "Harrow", "Jasper",
					"Lark", "Mordecai", "Rook", "Sable", "Tamsin", "Vell", "Wick"});

	private VillagerNames() {
	}

	/** The name for a villager with this seed (UUID bits) living in a village of this type. */
	public static String name(long seed, String type) {
		long mixed = mix(seed);
		String[] local = BY_TYPE.get(type);
		boolean useLocal = local != null && Math.floorMod(mixed, 3L) != 0;
		String[] names = useLocal ? local : COMMON;
		return names[(int) Math.floorMod(mixed >>> 8, (long) names.length)];
	}

	private static long mix(long value) {
		value ^= value >>> 33;
		value *= 0xff51afd7ed558ccdL;
		value ^= value >>> 33;
		value *= 0xc4ceb9fe1a85ec53L;
		return value ^ value >>> 33;
	}
}
