package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonObject;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Seams other engine parts and hosts plug into the judge with (server thread). A station system describes stations
 * (tier, depth caps, ladder) and enforces its caps on every verdict; a host adds its own context (known
 * requirements, seeded hints) to the requests it judges.
 */
public final class JudgeHooks {
	private static final List<StationContextProvider> STATION_CONTEXT = new CopyOnWriteArrayList<>();
	private static final List<VerdictFilter> FILTERS = new CopyOnWriteArrayList<>();
	private static final List<GrantResolver> GRANTS = new CopyOnWriteArrayList<>();

	private JudgeHooks() {
	}

	/** Adds station facts ({@code station} object of the judge's context); later providers win on equal fields. */
	public static void stationContext(StationContextProvider provider) {
		STATION_CONTEXT.add(provider);
	}

	/**
	 * Adds a filter that sees every verdict before it is used (also stored ones): return {@code proposed} to keep it
	 * or another judgement to replace it (e.g. a refusal above a station's depth cap). Called once with a null
	 * {@code proposed} before the judge runs: a non-null return is then final and the judge is not asked.
	 */
	public static void verdictFilter(VerdictFilter filter) {
		FILTERS.add(filter);
	}

	/**
	 * Lets a host grant things that are not items (e.g. {@code modifier:lifesteal} at a modifier bench): return the
	 * canonical grant string when this request may grant {@code item}, else null. A claimed grant is kept as is; the
	 * host's own flow turns it into whatever it gives.
	 */
	public static void grantResolver(GrantResolver resolver) {
		GRANTS.add(resolver);
	}

	public static @Nullable String grantable(JudgeRequest request, String item) {
		if (item == null || item.isBlank()) return null;
		for (GrantResolver resolver : GRANTS) {
			try {
				String claimed = resolver.resolve(request, item.strip());
				if (claimed != null && !claimed.isBlank()) return claimed;
			} catch (RuntimeException failure) {
				org.slf4j.LoggerFactory.getLogger("little_chemistry/judge").warn("Grant resolver failed", failure);
			}
		}
		return null;
	}

	public static JsonObject station(@Nullable ServerLevel level, @Nullable BlockPos pos, String stationKey,
			List<ItemStack> inputs, JsonObject base) {
		JsonObject merged = base == null ? new JsonObject() : base.deepCopy();
		for (StationContextProvider provider : STATION_CONTEXT) {
			try {
				JsonObject extra = provider.describe(level, pos, stationKey, inputs);
				if (extra != null) extra.entrySet().forEach(entry -> merged.add(entry.getKey(), entry.getValue()));
			} catch (RuntimeException failure) {
				org.slf4j.LoggerFactory.getLogger("little_chemistry/judge").warn("Station context provider failed", failure);
			}
		}
		return merged;
	}

	public static @Nullable Judgement filter(JudgeRequest request, @Nullable Judgement proposed) {
		Judgement current = proposed;
		for (VerdictFilter filter : FILTERS) {
			try {
				Judgement filtered = filter.filter(request, current);
				if (proposed == null && filtered != null) return filtered;
				if (filtered != null) current = filtered;
			} catch (RuntimeException failure) {
				org.slf4j.LoggerFactory.getLogger("little_chemistry/judge").warn("Verdict filter failed", failure);
			}
		}
		return current;
	}

	@FunctionalInterface
	public interface StationContextProvider {
		/** {@code level}/{@code pos} are null for the 2x2 inventory grid ({@link JudgeRequest#HANDS}). */
		@Nullable JsonObject describe(@Nullable ServerLevel level, @Nullable BlockPos pos, String stationKey,
				List<ItemStack> inputs);
	}

	@FunctionalInterface
	public interface VerdictFilter {
		@Nullable Judgement filter(JudgeRequest request, @Nullable Judgement proposed);
	}

	@FunctionalInterface
	public interface GrantResolver {
		@Nullable String resolve(JudgeRequest request, String item);
	}
}
