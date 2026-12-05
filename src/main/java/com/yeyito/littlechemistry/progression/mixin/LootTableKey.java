package com.yeyito.littlechemistry.progression.mixin;

/** The loot table's own id, remembered when the server looks it up by key. */
public interface LootTableKey {
	String littlechemistry$key();

	void littlechemistry$setKey(String key);
}
