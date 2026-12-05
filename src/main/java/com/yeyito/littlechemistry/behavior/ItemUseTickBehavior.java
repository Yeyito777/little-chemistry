package com.yeyito.littlechemistry.behavior;

/** Server tick while the player holds use on a generated item whose stack has a {@code DynamicItemUse} component. */
public interface ItemUseTickBehavior extends DynamicBehavior {
	void itemUseTick(DynamicItemUsingContext context);
}
