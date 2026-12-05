package com.yeyito.littlechemistry.content;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

/**
 * An indexed Minecraft humanoid equipment texture. Unlike an armor item's 16x16 inventory icon,
 * this 64x32 UV sheet is wrapped around the equipped armor model. It may carry alternate sheets named after
 * {@link DynamicHeldState} values: the worn piece shows the first whose value on the stack is non-zero (visor up, lit
 * runes), else this sheet.
 */
public record DynamicArmorDisplayTextureSpec(List<String> palette, List<String> rows, List<State> states) {
	public static final int WIDTH = 64;
	public static final int HEIGHT = 32;
	public static final int MAX_STATES = 8;

	/** An alternate sheet worn while held state {@code name} is non-zero; {@code hash} is its PNG's SHA-256. */
	public record State(String name, String hash, DynamicArmorDisplayTextureSpec sheet) {
		public State {
			if (name == null || !name.matches("[a-z][a-z0-9_]{0,31}")) {
				throw new IllegalArgumentException("Armor sheet state names must match [a-z][a-z0-9_]{0,31}, like held states");
			}
			if (sheet == null) throw new IllegalArgumentException("Armor sheet state '" + name + "' needs a sheet");
			if (!sheet.states().isEmpty()) {
				throw new IllegalArgumentException("Armor sheet state '" + name + "' cannot carry states of its own");
			}
			if (hash == null) {
				try {
					hash = DynamicTextureAsset.sha256(sheet.renderPng());
				} catch (IOException error) {
					throw new IllegalArgumentException("Armor sheet state '" + name + "' cannot be encoded", error);
				}
			} else if (!hash.matches("[a-f0-9]{64}")) {
				throw new IllegalArgumentException("Armor sheet state hash must be a SHA-256 hex digest");
			}
		}
	}

	public DynamicArmorDisplayTextureSpec(List<String> palette, List<String> rows) {
		this(palette, rows, List.of());
	}

	public DynamicArmorDisplayTextureSpec {
		palette = List.copyOf(palette);
		rows = List.copyOf(rows);
		states = states == null ? List.of() : List.copyOf(states);
		if (states.size() > MAX_STATES) {
			throw new IllegalArgumentException("An armor sheet may have at most " + MAX_STATES + " state sheets");
		}
		java.util.Set<String> names = new java.util.HashSet<>();
		for (State state : states) {
			if (!names.add(state.name())) {
				throw new IllegalArgumentException("Armor sheet state '" + state.name() + "' is declared twice");
			}
		}
		if (palette.isEmpty() || palette.size() > DynamicTextureSpec.MAX_COLORS) {
			throw new IllegalArgumentException("Armor display texture palette must contain 1-256 colors");
		}
		for (String color : palette) {
			if (color == null || !color.matches("[0-9A-Fa-f]{8}")) {
				throw new IllegalArgumentException("Armor display texture colors must use RRGGBBAA hexadecimal notation");
			}
		}
		if (rows.size() != HEIGHT) {
			throw new IllegalArgumentException("Armor display texture must contain exactly 32 rows");
		}
		int keyWidth = DynamicTextureSpec.keyWidth(palette.size());
		for (String row : rows) {
			if (row == null || row.length() != WIDTH * keyWidth) {
				throw new IllegalArgumentException("Every armor display texture row must contain exactly 64 palette keys"
						+ (keyWidth == 2 ? " of two hexadecimal digits" : ""));
			}
			for (int x = 0; x < WIDTH; x++) {
				int paletteIndex = DynamicTextureSpec.key(row, x, keyWidth);
				if (paletteIndex < 0 || paletteIndex >= palette.size()) {
					throw new IllegalArgumentException("Armor display texture row refers to an undefined palette key");
				}
			}
		}
	}

	/** Loads a 64x32 workspace PNG; see {@link DynamicTextureSpec#fromPng(String)}. */
	public static DynamicArmorDisplayTextureSpec fromPng(String workspacePath) throws IOException {
		return of(DynamicTextureSpec.fromPng(workspacePath));
	}

	/**
	 * This sheet plus an alternate worn while {@code DynamicHeldState} value {@code state} is non-zero; earlier states
	 * win when several are set. Behavior flips it on the server with {@code DynamicHeldState.set(stack, state, 1)}.
	 */
	public DynamicArmorDisplayTextureSpec withState(String state, DynamicArmorDisplayTextureSpec sheet) {
		List<State> next = new java.util.ArrayList<>(states);
		next.add(new State(state, null, sheet));
		return new DynamicArmorDisplayTextureSpec(palette, rows, next);
	}

	/** {@link #withState} reading the alternate sheet from a 64x32 workspace PNG. */
	public DynamicArmorDisplayTextureSpec withState(String state, String workspacePath) throws IOException {
		return withState(state, fromPng(workspacePath));
	}

	/** The first state whose value in {@code held} is non-zero, or null for the base sheet. */
	public State active(DynamicHeldState held) {
		if (states.isEmpty() || held == null || held.values().isEmpty()) return null;
		for (State state : states) {
			Float value = held.values().get(state.name());
			if (value != null && value != 0) return state;
		}
		return null;
	}

	public static DynamicArmorDisplayTextureSpec of(DynamicTextureSpec texture) {
		texture.requireDimensions(WIDTH, HEIGHT);
		return new DynamicArmorDisplayTextureSpec(texture.palette(), texture.rows());
	}

	/** Row-major ARGB pixels. */
	public int[] argb() {
		return new DynamicTextureSpec(palette, rows).argb();
	}

	public byte[] renderPng() throws IOException {
		BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_ARGB);
		image.setRGB(0, 0, WIDTH, HEIGHT, argb(), 0, WIDTH);
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		if (!ImageIO.write(image, "PNG", output)) {
			throw new IOException("The Java runtime has no PNG writer");
		}
		return output.toByteArray();
	}
}
