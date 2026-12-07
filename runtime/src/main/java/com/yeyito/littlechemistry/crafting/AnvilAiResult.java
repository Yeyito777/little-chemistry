package com.yeyito.littlechemistry.crafting;

/**
 * An anvil menu a host extends with its own results: when the runtime refuses to combine two different generated items
 * (they share one carrier item, so vanilla would repair one with the other), the host may still offer its result.
 */
public interface AnvilAiResult {
	void littleChemistry$offerAiResult();
}
