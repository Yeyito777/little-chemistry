package com.yeyito.littlechemistry.behavior;

/**
 * Opt-in callback for generated screens (see {@code reference/contracts/screens.md}): the server calls it when a player
 * opens or closes one of this content's screens, clicks a button, moves a slider, flips a toggle, submits a text field,
 * or selects a list row, after the engine has written the widget's binding. Runs on the server thread only.
 */
public interface ScreenBehavior extends DynamicBehavior {
	void screenAction(DynamicScreenContext context);
}
