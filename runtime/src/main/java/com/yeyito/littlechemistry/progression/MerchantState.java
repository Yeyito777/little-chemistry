package com.yeyito.littlechemistry.progression;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What Little Chemistry did to one villager or wandering trader, saved with the entity: the offers it added (trade
 * key to the offer's item signature, so a deleted invention's offer is found and removed later even when its items no
 * longer exist), the profession its offers were computed for, and which chance-based wandering offers were rolled.
 */
public final class MerchantState {
	public static final Codec<MerchantState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("added", Map.of()).forGetter(state -> state.added),
			Codec.STRING.optionalFieldOf("profession", "").forGetter(state -> state.profession),
			Codec.STRING.listOf().optionalFieldOf("rolled", List.of()).forGetter(state -> List.copyOf(state.rolled)))
			.apply(instance, MerchantState::new));

	final Map<String, String> added;
	String profession;
	final Set<String> rolled;

	public MerchantState() {
		this(Map.of(), "", List.of());
	}

	private MerchantState(Map<String, String> added, String profession, List<String> rolled) {
		this.added = new HashMap<>(added);
		this.profession = profession;
		this.rolled = new HashSet<>(rolled);
	}
}
