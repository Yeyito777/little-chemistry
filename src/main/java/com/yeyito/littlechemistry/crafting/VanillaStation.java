package com.yeyito.littlechemistry.crafting;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.List;

/** The vanilla workstations, besides the crafting table and furnace, whose unknown inputs the AI can invent results for. */
public enum VanillaStation {
	BREWING("brewing", "Brewing Stand", Items.BREWING_STAND, List.of("reagent", "base"), 2, 1,
			"A brewing stand steeps one reagent into the bottle or object in its base slot for 20 seconds using blaze fuel. "
					+ "The reagent is spent and the base becomes the result, so the result is the base transformed by the reagent. "
					+ "Each base yields exactly one result."),
	ANVIL("anvil", "Anvil", Items.ANVIL, List.of("input", "addition"), 1, 64,
			"An anvil hammers, welds, or forges its input together with the optional addition at the cost of one experience level."),
	SMITHING("smithing", "Smithing Table", Items.SMITHING_TABLE, List.of("template", "base", "addition"), 1, 64,
			"A smithing table upgrades or reworks the base with the addition, guided by the template. Any slot may be empty."),
	GRINDSTONE("grindstone", "Grindstone", Items.GRINDSTONE, List.of("top", "bottom"), 1, 64,
			"A grindstone grinds, sharpens, polishes, strips, or mills its inputs against a spinning stone wheel."),
	LOOM("loom", "Loom", Items.LOOM, List.of("cloth", "dye", "pattern"), 1, 64,
			"A loom weaves its inputs: the cloth slot is the material woven, the dye slot colors it, and the pattern slot guides "
					+ "the weave. Any slot may be empty."),
	CARTOGRAPHY("cartography", "Cartography Table", Items.CARTOGRAPHY_TABLE, List.of("map", "material"), 1, 64,
			"A cartography table drafts, charts, copies, surveys, or inscribes its inputs into maps, plans, and instruments."),
	STONECUTTER("stonecutter", "Stonecutter", Items.STONECUTTER, List.of("input"), 1, 64,
			"A stonecutter precisely saws and carves one object into cut pieces."),
	ENCHANTING("enchanting", "Enchanting Table", Items.ENCHANTING_TABLE, List.of("item", "catalyst"), 1, 1,
			"An enchanting table imbues one item with magic drawn from the catalyst (normally lapis lazuli) at the cost of one "
					+ "experience level. The item becomes the result, so the result is an enchanted or awakened form of the item."),
	BLASTING("blasting", "Blast Furnace", Items.BLAST_FURNACE, List.of("ingredient"), 1, 64,
			"A blast furnace smelts its ingredient with intense, fast, metallurgical heat."),
	SMOKING("smoking", "Smoker", Items.SMOKER, List.of("ingredient"), 1, 64,
			"A smoker slowly cures and cooks its ingredient in hot smoke.");

	private final String id;
	private final String displayName;
	private final Item block;
	private final List<String> slots;
	private final int minimumInputs;
	private final int maximumOutput;
	private final String process;

	VanillaStation(String id, String displayName, Item block, List<String> slots, int minimumInputs, int maximumOutput,
			String process) {
		this.id = id;
		this.displayName = displayName;
		this.block = block;
		this.slots = slots;
		this.minimumInputs = minimumInputs;
		this.maximumOutput = maximumOutput;
		this.process = process;
	}

	public String id() {
		return id;
	}

	public String displayName() {
		return displayName;
	}

	/** The workstation's own item, shown in the recipe viewer. */
	public Item block() {
		return block;
	}

	/** Input slot names in recipe order. */
	public List<String> slots() {
		return slots;
	}

	public int minimumInputs() {
		return minimumInputs;
	}

	public int maximumOutput() {
		return maximumOutput;
	}

	public String process() {
		return process;
	}

	public static VanillaStation parse(String id) {
		for (VanillaStation station : values()) {
			if (station.id.equals(id)) return station;
		}
		throw new IllegalArgumentException("Unknown workstation: " + id);
	}
}
