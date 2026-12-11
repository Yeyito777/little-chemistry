package com.yeyito.littlechemistry.screen;

/**
 * The look generated screens draw with when they don't choose colours themselves. {@link #VANILLA} is the game's
 * grey container look (and every screen's default); a host may register its own look with {@link #useForHost}, which
 * a screen spec opts into with {@code DynamicScreenSpec.withTheme("host")}. Explicit widget colours always win: the
 * theme only replaces the factory defaults.
 *
 * <p>{@code flat} draws slots, buttons and fields as flat fills in these colours instead of the vanilla sprites.</p>
 */
public record ScreenTheme(
		boolean flat,
		int panel,
		int edge,
		int title,
		int text,
		int dimText,
		int accent,
		int inset,
		int slot,
		int slotEdge,
		int button,
		int buttonHover,
		int buttonText,
		int track,
		int field,
		int fieldEdge
) {
	/** The game's own container look; what every widget's default colours were written for. */
	public static final ScreenTheme VANILLA = new ScreenTheme(false, 0xFFC6C6C6, 0xFF101010, 0xFF404040, 0xFF404040,
			0xFF707070, 0xFF3AC23A, 0xFF8B8B8B, 0xFF8B8B8B, 0xFF373737, 0xFF6F6F6F, 0xFF8F8F8F, 0xFFFFFFFF, 0xFF373737,
			0xFF000000, 0xFFA0A0A0);

	public static final String HOST = "host";
	public static final String VANILLA_ID = "vanilla";

	private static volatile ScreenTheme host = VANILLA;

	/** The host's look for screens that ask for {@code "host"}; null resets to {@link #VANILLA}. */
	public static void useForHost(ScreenTheme theme) {
		host = theme == null ? VANILLA : theme;
	}

	public static ScreenTheme host() {
		return host;
	}

	/** The theme a spec names: {@code "host"} is the host's, anything else (or null) is vanilla. */
	public static ScreenTheme named(String id) {
		return HOST.equals(id) ? host : VANILLA;
	}

	public static String checkId(String id) {
		if (id == null || id.equals(VANILLA_ID)) return null;
		if (!id.equals(HOST)) throw new IllegalArgumentException("Screen theme must be \"vanilla\" or \"host\": " + id);
		return id;
	}

	/** {@code argb}, unless it is the vanilla default {@code vanillaDefault}, in which case this theme's {@code value}. */
	public static int pick(int argb, int vanillaDefault, int value) {
		return argb == vanillaDefault ? value : argb;
	}
}
