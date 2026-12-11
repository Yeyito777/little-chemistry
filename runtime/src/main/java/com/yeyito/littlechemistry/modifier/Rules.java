package com.yeyito.littlechemistry.modifier;

import java.util.LinkedHashMap;
import java.util.Map;

final class Rules {
	private Rules() {
	}

	static Map<String, String> pairs(String... pairs) {
		if (pairs.length % 2 != 0) throw new IllegalArgumentException("Arguments come in name/value pairs");
		Map<String, String> map = new LinkedHashMap<>();
		for (int index = 0; index < pairs.length; index += 2) map.put(pairs[index], pairs[index + 1]);
		return map;
	}
}
