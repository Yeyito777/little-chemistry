package com.yeyito.littlechemistry.screen;

import java.util.List;
import java.util.Locale;

/**
 * Text or a picture shown in the world on a placed block or a generated entity: holograms, signs, monitors, labels.
 * Offsets are blocks from the host's centre (blocks) or feet (entities) in the host's own frame: +x to its right, +y
 * up, +z out of its front (the face a directional block faces; an entity's forward). A display on a block's front face
 * sits at z 0.501. Text is a template with live {binding} values (see {@link ScreenBinding}); the client lays it out
 * once per change and redraws the cached lines.
 */
public record DynamicDisplay(
		Kind kind,
		String text,
		List<String> frames,
		int frameTicks,
		double x,
		double y,
		double z,
		Facing facing,
		float yaw,
		float pitch,
		float scale,
		float width,
		float height,
		int color,
		int background,
		boolean shadow,
		boolean glow,
		boolean seeThrough,
		DynamicWidget.Align align,
		int lineWidth,
		int range,
		String when
) {
	public enum Kind {
		TEXT, IMAGE;

		public static Kind parse(String value) {
			try {
				return valueOf(value.toUpperCase(Locale.ROOT));
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Unknown display kind '" + value + "'");
			}
		}
	}

	/** BILLBOARD turns to face the viewer, VERTICAL turns only about the vertical axis, FIXED keeps the host's frame. */
	public enum Facing {
		BILLBOARD, VERTICAL, FIXED;

		public static Facing parse(String value) {
			try {
				return valueOf(value.toUpperCase(Locale.ROOT));
			} catch (RuntimeException error) {
				throw new IllegalArgumentException("Unknown display facing '" + value + "'");
			}
		}
	}

	public static final int MAX_IMAGE_SIZE = 128;

	public DynamicDisplay {
		if (kind == null) throw new IllegalArgumentException("A display kind is required");
		String where = "Display " + kind.name().toLowerCase(Locale.ROOT);
		if (kind == Kind.TEXT) {
			if (text == null || text.isEmpty() || text.length() > DynamicWidget.MAX_TEXT) {
				throw new IllegalArgumentException(where + " needs 1-" + DynamicWidget.MAX_TEXT + " characters of text");
			}
			text = text.replace("\r\n", "\n").replace('\r', '\n');
			if (text.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n')) {
				throw new IllegalArgumentException(where + " text contains control characters");
			}
			try {
				ScreenBinding.placeholders(text);
			} catch (IllegalArgumentException error) {
				throw new IllegalArgumentException(where + " text: " + error.getMessage());
			}
		}
		frames = frames == null ? List.of() : List.copyOf(frames);
		if (kind == Kind.IMAGE && frames.isEmpty()) throw new IllegalArgumentException(where + " needs a texture id");
		if (frames.size() > DynamicWidget.MAX_FRAMES) throw new IllegalArgumentException(where + " has too many frames");
		for (String frame : frames) {
			if (frame == null || !frame.matches(DynamicWidget.ID)) throw new IllegalArgumentException(where + " frame id is invalid");
		}
		if (frameTicks < 1 || frameTicks > 1_200) throw new IllegalArgumentException(where + " frameTicks must be 1-1200");
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
				|| Math.abs(x) > 4 || Math.abs(z) > 4 || y < -2 || y > 8) {
			throw new IllegalArgumentException(where + " offset must stay within 4 blocks sideways and -2..8 up");
		}
		if (facing == null) facing = Facing.BILLBOARD;
		if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) throw new IllegalArgumentException(where + " angles must be finite");
		if (!(scale >= 0.1F && scale <= 8)) throw new IllegalArgumentException(where + " scale must be 0.1-8");
		if (kind == Kind.IMAGE && !(width > 0 && width <= 8 && height > 0 && height <= 8)) {
			throw new IllegalArgumentException(where + " size must be 0-8 blocks each way");
		}
		align = align == null ? DynamicWidget.Align.CENTER : align;
		if (lineWidth < 20 || lineWidth > 1_000) throw new IllegalArgumentException(where + " lineWidth must be 20-1000 pixels");
		if (range < 4 || range > 128) throw new IllegalArgumentException(where + " range must be 4-128 blocks");
		if (when != null) {
			try {
				ScreenBinding.parse(when);
			} catch (IllegalArgumentException error) {
				throw new IllegalArgumentException(where + " when: " + error.getMessage());
			}
		}
	}

	/** Floating text; scale 1 is a vanilla text display (40 font pixels per block). */
	public static DynamicDisplay text(String template) {
		return new DynamicDisplay(Kind.TEXT, template, List.of(), 10, 0, 1.0, 0, Facing.BILLBOARD, 0, 0, 1, 1, 1,
				0xFFFFFFFF, 0x40000000, false, false, false, DynamicWidget.Align.CENTER, 200, 32, null);
	}

	/** A picture (a texture id declared on the spec, up to 128x128), 1x1 block by default; more ids animate. */
	public static DynamicDisplay image(String... textures) {
		return new DynamicDisplay(Kind.IMAGE, null, List.of(textures), 10, 0, 1.0, 0, Facing.BILLBOARD, 0, 0, 1, 1, 1,
				0xFFFFFFFF, 0, false, false, false, DynamicWidget.Align.CENTER, 200, 32, null);
	}

	public DynamicDisplay at(double dx, double dy, double dz) {
		return new DynamicDisplay(kind, text, frames, frameTicks, dx, dy, dz, facing, yaw, pitch, scale, width, height,
				color, background, shadow, glow, seeThrough, align, lineWidth, range, when);
	}

	/** Always faces the viewer (default). */
	public DynamicDisplay billboard() { return facing(Facing.BILLBOARD, 0, 0); }

	/** Turns about the vertical axis toward the viewer, staying upright. */
	public DynamicDisplay vertical() { return facing(Facing.VERTICAL, 0, 0); }

	/** Fixed in the host's frame: yaw 0 faces out of the front, 90 out of its left side; pitch tilts it back. */
	public DynamicDisplay fixed(float yawDegrees, float pitchDegrees) {
		return facing(Facing.FIXED, yawDegrees, pitchDegrees);
	}

	private DynamicDisplay facing(Facing value, float newYaw, float newPitch) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, value, newYaw, newPitch, scale, width, height,
				color, background, shadow, glow, seeThrough, align, lineWidth, range, when);
	}

	public DynamicDisplay withScale(float value) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, value, width, height,
				color, background, shadow, glow, seeThrough, align, lineWidth, range, when);
	}

	/** Image size in blocks. */
	public DynamicDisplay withSize(float w, float h) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, w, h,
				color, background, shadow, glow, seeThrough, align, lineWidth, range, when);
	}

	/** Text colour or image tint, ARGB. */
	public DynamicDisplay withColor(int argb) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				argb, background, shadow, glow, seeThrough, align, lineWidth, range, when);
	}

	/** Backing plate behind text, ARGB (default translucent black; 0 = none). */
	public DynamicDisplay withBackground(int argb) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, argb, shadow, glow, seeThrough, align, lineWidth, range, when);
	}

	public DynamicDisplay withShadow(boolean value) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, background, value, glow, seeThrough, align, lineWidth, range, when);
	}

	/** Full brightness regardless of light (screens, neon, holograms). */
	public DynamicDisplay withGlow(boolean value) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, background, shadow, value, seeThrough, align, lineWidth, range, when);
	}

	/** Visible through blocks (text only). */
	public DynamicDisplay withSeeThrough(boolean value) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, background, shadow, glow, value, align, lineWidth, range, when);
	}

	public DynamicDisplay withAlign(DynamicWidget.Align value) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, background, shadow, glow, seeThrough, value, lineWidth, range, when);
	}

	/** Wrap width in font pixels (default 200). */
	public DynamicDisplay withLineWidth(int value) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, background, shadow, glow, seeThrough, align, value, range, when);
	}

	/** Hidden beyond this many blocks (default 32). */
	public DynamicDisplay withRange(int blocks) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, background, shadow, glow, seeThrough, align, lineWidth, blocks, when);
	}

	/** Shown only while this binding is non-zero / non-empty. */
	public DynamicDisplay withWhen(String binding) {
		return new DynamicDisplay(kind, text, frames, frameTicks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, background, shadow, glow, seeThrough, align, lineWidth, range, binding);
	}

	public DynamicDisplay withFrameTicks(int ticks) {
		return new DynamicDisplay(kind, text, frames, ticks, x, y, z, facing, yaw, pitch, scale, width, height,
				color, background, shadow, glow, seeThrough, align, lineWidth, range, when);
	}

	/** Every binding the display reads. */
	public List<String> bindings() {
		java.util.LinkedHashSet<String> found = new java.util.LinkedHashSet<>();
		if (text != null) for (ScreenBinding.Placeholder placeholder : ScreenBinding.placeholders(text)) found.add(placeholder.binding());
		if (when != null) found.add(when);
		return List.copyOf(found);
	}
}
