package com.yeyito.littlechemistry.modifier;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * The modifiers one entity or item stack carries, in the order they were added: the entity attachment and the stack
 * component {@code little_chemistry:modifiers} share this form. Ids of modifiers that no longer exist stay (inert)
 * until something rewrites the list, so content deleted and re-invented under the same id comes back.
 *
 * @param list each modifier once, with its stack count and the game time it ends at (-1 = permanent)
 */
public record ModifierData(List<Entry> list) {
	public static final int MAX_ENTRIES = 16;
	public static final ModifierData EMPTY = new ModifierData(List.of());

	public record Entry(String id, int stacks, long until) {
		public static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
				Codec.STRING.fieldOf("id").forGetter(Entry::id),
				Codec.INT.optionalFieldOf("stacks", 1).forGetter(Entry::stacks),
				Codec.LONG.optionalFieldOf("until", -1L).forGetter(Entry::until)
		).apply(instance, Entry::new));
		public static final StreamCodec<ByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
				ByteBufCodecs.STRING_UTF8, Entry::id,
				ByteBufCodecs.VAR_INT, Entry::stacks,
				ByteBufCodecs.VAR_LONG, Entry::until,
				Entry::new);

		public Entry {
			stacks = Math.max(1, Math.min(DynamicModifierSpec.MAX_STACKS, stacks));
		}

		public boolean permanent() {
			return until < 0;
		}
	}

	public static final Codec<ModifierData> CODEC = Entry.CODEC.listOf().xmap(ModifierData::new, ModifierData::list);
	public static final StreamCodec<ByteBuf, ModifierData> STREAM_CODEC =
			Entry.STREAM_CODEC.apply(ByteBufCodecs.list(MAX_ENTRIES)).map(ModifierData::new, ModifierData::list);

	public ModifierData {
		list = list == null ? List.of() : List.copyOf(list.size() > MAX_ENTRIES ? list.subList(0, MAX_ENTRIES) : list);
	}

	public boolean isEmpty() {
		return list.isEmpty();
	}

	public Entry get(String id) {
		for (Entry entry : list) if (entry.id().equals(id)) return entry;
		return null;
	}

	public int stacks(String id) {
		Entry entry = get(id);
		return entry == null ? 0 : entry.stacks();
	}

	/** This list with {@code id} set to {@code stacks} (replacing it in place, else appended), or removed at 0. */
	public ModifierData with(String id, int stacks, long until) {
		List<Entry> next = new ArrayList<>(list.size() + 1);
		boolean replaced = false;
		for (Entry entry : list) {
			if (entry.id().equals(id)) {
				replaced = true;
				if (stacks > 0) next.add(new Entry(id, stacks, until));
			} else next.add(entry);
		}
		if (!replaced && stacks > 0) {
			if (next.size() >= MAX_ENTRIES) return this;
			next.add(new Entry(id, stacks, until));
		}
		return new ModifierData(next);
	}

	public ModifierData without(Predicate<Entry> remove) {
		List<Entry> next = new ArrayList<>(list.size());
		for (Entry entry : list) if (!remove.test(entry)) next.add(entry);
		return next.size() == list.size() ? this : new ModifierData(next);
	}
}
