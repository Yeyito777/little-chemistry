package com.yeyito.littlechemistry.behavior;

/**
 * The player let go of use before a {@code DynamicItemUse} finished (a hold-forever use always ends here): release a
 * charge, stop a beam. A timed use that runs to completion calls {@code FinishUsingBehavior} instead.
 */
public interface ItemReleaseBehavior extends DynamicBehavior {
	void itemReleased(DynamicItemUsingContext context);
}
