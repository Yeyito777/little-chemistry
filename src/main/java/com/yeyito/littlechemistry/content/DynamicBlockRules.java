package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * World rules of a generated block that vanilla keeps per block type: fire (Minecraft's own ignite/burn odds: planks
 * 5/20, logs 5/5, wool 30/60, leaves 30/60, hay 60/20, vines 15/100), whether lava next to it sets it alight,
 * placement rules, and the lowest tool tier that mines it for drops. Blocks are not flammable unless they say so.
 */
public record DynamicBlockRules(
		int igniteOdds,
		int burnOdds,
		boolean lavaIgnites,
		DynamicBlockPlacement placement,
		DynamicBreakingPower miningTier,
		DynamicPlainBlock plain
) {
	public static final DynamicBlockRules DEFAULT = new DynamicBlockRules(0, 0, false, null, DynamicBreakingPower.NONE);

	/** Compatibility constructor for rules created before plain blocks. */
	public DynamicBlockRules(int igniteOdds, int burnOdds, boolean lavaIgnites, DynamicBlockPlacement placement,
			DynamicBreakingPower miningTier) {
		this(igniteOdds, burnOdds, lavaIgnites, placement, miningTier, null);
	}
	public static final int MAX_ODDS = 100;

	public DynamicBlockRules {
		if (miningTier == null) miningTier = DynamicBreakingPower.NONE;
		if (igniteOdds < 0 || igniteOdds > MAX_ODDS || burnOdds < 0 || burnOdds > MAX_ODDS) {
			ValidationProblems.report("Block ignite and burn odds must be between 0 and " + MAX_ODDS
					+ " (planks 5/20, wool 30/60, hay 60/20)");
		}
		if (burnOdds > 0 && igniteOdds == 0) {
			ValidationProblems.report("A block that burns away (burnOdds > 0) also needs igniteOdds > 0 so fire can catch on it");
		}
	}

	public boolean flammable() {
		return igniteOdds > 0;
	}

	DynamicBlockRules withFlammability(int ignite, int burn, boolean lava) {
		return new DynamicBlockRules(ignite, burn, lava, placement, miningTier, plain);
	}

	DynamicBlockRules withPlacement(DynamicBlockPlacement value) {
		return new DynamicBlockRules(igniteOdds, burnOdds, lavaIgnites, value, miningTier, plain);
	}

	DynamicBlockRules withMiningTier(DynamicBreakingPower value) {
		return new DynamicBlockRules(igniteOdds, burnOdds, lavaIgnites, placement, value, plain);
	}

	DynamicBlockRules withPlain(DynamicPlainBlock value) {
		return new DynamicBlockRules(igniteOdds, burnOdds, lavaIgnites, placement, miningTier, value);
	}

	/** Mining tiers by strength; gold mines like wood and copper like stone, as in vanilla. */
	public static int tierLevel(DynamicBreakingPower power) {
		return switch (power) {
			case NONE -> 0;
			case WOOD, GOLD -> 1;
			case STONE, COPPER -> 2;
			case IRON -> 3;
			case DIAMOND -> 4;
			case NETHERITE -> 5;
		};
	}

	/** Adds the non-default rules to a catalog block object. */
	static void encodeInto(JsonObject block, DynamicBlockRules rules) {
		if (rules == null) return;
		if (rules.igniteOdds > 0 || rules.burnOdds > 0 || rules.lavaIgnites) {
			JsonObject fire = new JsonObject();
			fire.addProperty("ignite", rules.igniteOdds);
			fire.addProperty("burn", rules.burnOdds);
			fire.addProperty("lava", rules.lavaIgnites);
			block.add("fire", fire);
		}
		if (rules.placement != null) {
			JsonObject placement = new JsonObject();
			JsonArray attach = new JsonArray();
			rules.placement.attach().forEach(face -> attach.add(face.serializedName()));
			placement.add("attach", attach);
			placement.addProperty("rotation", rules.placement.rotation().serializedName());
			JsonArray supports = new JsonArray();
			rules.placement.supports().forEach(supports::add);
			placement.add("supports", supports);
			if (rules.placement.replaceable()) placement.addProperty("replaceable", true);
			block.add("placement", placement);
		}
		if (rules.miningTier != DynamicBreakingPower.NONE) block.addProperty("miningTier", rules.miningTier.serializedName());
		if (rules.plain != null) block.add("plain", rules.plain.encode());
	}

	static DynamicBlockRules decode(JsonObject block) {
		int ignite = 0, burn = 0;
		boolean lava = false;
		if (block.get("fire") instanceof JsonObject fire) {
			ignite = fire.has("ignite") ? fire.get("ignite").getAsInt() : 0;
			burn = fire.has("burn") ? fire.get("burn").getAsInt() : 0;
			lava = fire.has("lava") && fire.get("lava").getAsBoolean();
		}
		DynamicBlockPlacement placement = null;
		if (block.get("placement") instanceof JsonObject encoded) {
			List<DynamicBlockAttach> attach = new ArrayList<>();
			for (JsonElement face : encoded.getAsJsonArray("attach")) attach.add(DynamicBlockAttach.parse(face.getAsString()));
			List<String> supports = new ArrayList<>();
			if (encoded.get("supports") instanceof JsonArray array) array.forEach(value -> supports.add(value.getAsString()));
			placement = new DynamicBlockPlacement(attach,
					encoded.has("rotation") ? DynamicBlockRotation.parse(encoded.get("rotation").getAsString())
							: DynamicBlockRotation.NONE,
					supports, encoded.has("replaceable") && encoded.get("replaceable").getAsBoolean());
		}
		DynamicBreakingPower tier = block.has("miningTier")
				? DynamicBreakingPower.parse(block.get("miningTier").getAsString()) : DynamicBreakingPower.NONE;
		DynamicPlainBlock plain = block.get("plain") instanceof JsonObject encoded ? DynamicPlainBlock.decode(encoded) : null;
		if (ignite == 0 && burn == 0 && !lava && placement == null && tier == DynamicBreakingPower.NONE && plain == null) {
			return DEFAULT;
		}
		return new DynamicBlockRules(ignite, burn, lava, placement, tier, plain);
	}
}
