package com.yeyito.littlechemistry;

import com.yeyito.littlechemistry.screen.ScreenTheme;

/**
 * Little Chemistry's look for generated screens: the dark station panel of the crafting table screen
 * (client/ui/StationStyle), flat slots and buttons, teal accent. New generated screens use it unless the model asks for
 * "vanilla"; content saved before keeps its look. Installed on both sides: the server renders previews for the model
 * with it.
 */
public final class LcScreenLook {
	public static final ScreenTheme THEME = new ScreenTheme(true,
			0xFF101216, // panel
			0xFF2A333D, // edge
			0xFFE6E8EC, // title
			0xFFE6E8EC, // text
			0xFF8A939E, // dim text
			0xFF4FE0C8, // accent
			0xFF15181E, // inset panels
			0xFF0A0B0E, // slot
			0xFF262C34, // slot edge
			0xFF236A60, // button
			0xFF2E8F80, // button hover
			0xFFE6E8EC, // button text
			0xFF1E232A, // track
			0xFF0A0B0E, // field
			0xFF2A333D); // field edge

	private LcScreenLook() {
	}

	public static void install() {
		ScreenTheme.useForHost(THEME, true);
	}
}
