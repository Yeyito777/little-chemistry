package com.yeyito.littlechemistry.screen;

/**
 * The look generated screens draw with when they don't choose colours themselves. {@link #VANILLA} is the game's
 * grey container look; a host may register its own look with {@link #useForHost}, which a screen spec opts into with
 * {@code DynamicScreenSpec.withTheme("host")}, and which the host may make the default for newly generated screens
 * (they then opt out with {@code withTheme("vanilla")}). Explicit widget colours always win: the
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
	private static volatile boolean hostByDefault;

	/** The host's look for screens that ask for {@code "host"}; null resets to {@link #VANILLA}. */
	public static void useForHost(ScreenTheme theme) {
		useForHost(theme, false);
	}

	/**
	 * The host's look, and whether newly generated screens use it unless they ask for {@code "vanilla"}. Content
	 * generated before (no theme saved) keeps the vanilla look either way.
	 */
	public static void useForHost(ScreenTheme theme, boolean defaultForNewScreens) {
		host = theme == null ? VANILLA : theme;
		hostByDefault = defaultForNewScreens && theme != null;
	}

	/** The theme id a newly generated spec without one gets: {@code "host"} when the host asked for it, else null. */
	public static String defaultForNew() {
		return hostByDefault ? HOST : null;
	}

	public static ScreenTheme host() {
		return host;
	}

	/** The theme a spec names: {@code "host"} is the host's, anything else (or null) is vanilla. */
	public static ScreenTheme named(String id) {
		return HOST.equals(id) ? host : VANILLA;
	}

	/** null (not chosen), {@code "vanilla"} (chosen on purpose) or {@code "host"}. */
	public static String checkId(String id) {
		if (id == null || id.equals(VANILLA_ID) || id.equals(HOST)) return id;
		throw new IllegalArgumentException("Screen theme must be \"vanilla\" or \"host\": " + id);
	}

	/** {@code argb}, unless it is the vanilla default {@code vanillaDefault}, in which case this theme's {@code value}. */
	public static int pick(int argb, int vanillaDefault, int value) {
		return argb == vanillaDefault ? value : argb;
	}
}
