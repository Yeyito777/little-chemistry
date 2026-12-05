package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ability.DynamicAbility;
import com.yeyito.littlechemistry.ability.DynamicAbilitySpec;
import com.yeyito.littlechemistry.ability.DynamicHudElement;
import com.yeyito.littlechemistry.ability.DynamicMeter;
import com.yeyito.littlechemistry.ability.HudBinding;
import com.yeyito.littlechemistry.ability.HudPainter;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.List;

/**
 * Draws an invention's HUD pieces and ability bar on a mock game screen (427x240 GUI pixels at 2x, with the hotbar,
 * health and food rows, and crosshair for reference) through the same {@link HudPainter} the game uses. Two screens:
 * meters at 70% with the first ability recharging, and meters at 15% with abilities unaffordable.
 */
public final class AbilityHudPreview {
	public static final int GUI_WIDTH = 427;
	public static final int GUI_HEIGHT = 240;
	public static final int SCALE = 2;
	static final String SAMPLE_OWNER = "this";
	private static final String[] KEYS = {"", "Z", "H", "J", "K"};

	private AbilityHudPreview() {
	}

	public static PreviewImage sheet(DynamicAbilitySpec spec, DynamicTextureSpec icon) {
		List<PreviewImage> screens = new ArrayList<>();
		screens.add(screen(spec, icon, 0.7, 0.45, "meters 70% / first ability recharging"));
		screens.add(screen(spec, icon, 0.15, 0.0, "meters 15% / costs unaffordable"));
		return PreviewImage.grid(screens, 1);
	}

	static PreviewImage screen(DynamicAbilitySpec spec, DynamicTextureSpec icon, double level, double cooldown,
			String caption) {
		PreviewImage image = new PreviewImage(GUI_WIDTH * SCALE, GUI_HEIGHT * SCALE, 0xFF000000);
		Canvas canvas = new Canvas(image, icon);
		backdrop(canvas);
		Source source = new Source(spec, level, cooldown);
		List<HudPainter.Piece> pieces = new ArrayList<>();
		for (DynamicHudElement element : spec.hud()) pieces.add(new HudPainter.Piece(SAMPLE_OWNER, element));
		List<HudPainter.AbilitySlot> slots = new ArrayList<>();
		boolean first = true;
		for (DynamicAbility ability : spec.abilities()) {
			boolean affordable = true;
			for (var cost : ability.costs().entrySet()) {
				double value = source.meterValue(cost.getKey());
				if (!Double.isNaN(value) && value + 1.0E-9 < cost.getValue()) affordable = false;
			}
			slots.add(new HudPainter.AbilitySlot(SAMPLE_OWNER, ability, ability.key() > 0 ? KEYS[ability.key()] : "",
					first && ability.cooldownTicks() > 0 ? cooldown : 0, affordable));
			first = false;
		}
		slots.sort(java.util.Comparator.comparingInt(slot -> slot.ability().key() == 0 ? 99 : slot.ability().key()));
		HudPainter.paint(canvas, source, GUI_WIDTH, GUI_HEIGHT, pieces, slots);
		image.label(caption, 6, GUI_HEIGHT * SCALE - PreviewImage.labelHeight() - 4);
		return image;
	}

	/** A plain sky-and-ground scene with the vanilla HUD's hotbar, health, food, xp bar, and crosshair. */
	private static void backdrop(Canvas canvas) {
		for (int y = 0; y < GUI_HEIGHT; y++) {
			int color = y < GUI_HEIGHT * 0.55 ? lerp(0xFF6E9CE8, 0xFFB7D1F5, y / (GUI_HEIGHT * 0.55))
					: lerp(0xFF5E8C3A, 0xFF3F6127, (y - GUI_HEIGHT * 0.55) / (GUI_HEIGHT * 0.45));
			canvas.fill(0, y, GUI_WIDTH, y + 1, color);
		}
		int cx = GUI_WIDTH / 2;
		int h = GUI_HEIGHT;
		canvas.fill(cx - 91, h - 22, cx + 91, h, 0xC0303030);
		for (int slot = 0; slot < 9; slot++) {
			canvas.fill(cx - 90 + slot * 20, h - 21, cx - 90 + slot * 20 + 20, h - 1, 0xFF8B8B8B);
			canvas.fill(cx - 89 + slot * 20, h - 20, cx - 89 + slot * 20 + 18, h - 2, 0xFF555555);
		}
		canvas.fill(cx - 91 - 29, h - 23, cx - 91 - 7, h - 1, 0xFF8B8B8B);
		canvas.fill(cx - 91 - 28, h - 22, cx - 91 - 8, h - 2, 0xFF555555);
		canvas.fill(cx - 91, h - 29, cx + 91, h - 24, 0xFF1E1E1E);
		canvas.fill(cx - 91, h - 29, cx + 30, h - 24, 0xFF7EFC20);
		for (int heart = 0; heart < 10; heart++) {
			canvas.fill(cx - 91 + heart * 8, h - 39, cx - 91 + heart * 8 + 7, h - 32, 0xFFD02020);
			canvas.fill(cx + 91 - heart * 8 - 7, h - 39, cx + 91 - heart * 8, h - 32, 0xFFB5732C);
		}
		canvas.fill(cx - 4, h / 2, cx + 5, h / 2 + 1, 0xFFFFFFFF);
		canvas.fill(cx, h / 2 - 4, cx + 1, h / 2 + 5, 0xFFFFFFFF);
	}

	private static int lerp(int a, int b, double t) {
		int red = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
		int green = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
		int blue = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
		return 0xFF000000 | red << 16 | green << 8 | blue;
	}

	/** GUI-pixel drawing on a {@link PreviewImage} at {@link #SCALE}, with alpha blending and an approximate game font. */
	static final class Canvas implements HudPainter.Canvas {
		private final PreviewImage image;
		private final DynamicTextureSpec icon;

		Canvas(PreviewImage image, DynamicTextureSpec icon) {
			this.image = image;
			this.icon = icon;
		}

		@Override
		public void fill(int x0, int y0, int x1, int y1, int argb) {
			fillPixels(x0 * SCALE, y0 * SCALE, x1 * SCALE, y1 * SCALE, argb);
		}

		private void fillPixels(int x0, int y0, int x1, int y1, int argb) {
			int alpha = argb >>> 24;
			if (alpha == 0) return;
			for (int y = Math.max(0, y0); y < Math.min(image.height(), y1); y++) {
				for (int x = Math.max(0, x0); x < Math.min(image.width(), x1); x++) {
					image.set(x, y, alpha == 255 ? argb : PreviewImage.blend(image.get(x, y), argb, alpha));
				}
			}
		}

		@Override
		public void text(String text, int x, int y, int argb) {
			drawText(text, x * SCALE + 2, y * SCALE + 2, 0xFF3F3F3F);
			drawText(text, x * SCALE, y * SCALE, argb);
		}

		/** Glyphs of 3x5 cells of 3 pixels: about the game font's size (6 GUI pixels per character, 8 tall). */
		private void drawText(String text, int x, int y, int argb) {
			int cursor = x;
			for (char character : text.toCharArray()) {
				String glyph = PreviewImage.glyph(character);
				for (int row = 0; row < 5; row++) for (int column = 0; column < 3; column++) {
					if (glyph.charAt(row * 3 + column) == '1') {
						fillPixels(cursor + column * 3, y + 1 + row * 3, cursor + column * 3 + 3, y + 1 + row * 3 + 3, argb);
					}
				}
				cursor += 6 * SCALE;
			}
		}

		@Override
		public int textWidth(String text) {
			return text.isEmpty() ? 0 : text.length() * 6 - 1;
		}

		@Override
		public void texture(DynamicTextureSpec texture, int x, int y, int width, int height, float u0, float v0, float u1,
				float v1) {
			int[] argb = texture.argb();
			int pixelsWide = width * SCALE;
			int pixelsHigh = height * SCALE;
			for (int py = 0; py < pixelsHigh; py++) {
				float v = v0 + (py + 0.5F) / pixelsHigh * (v1 - v0);
				int ty = Math.min(texture.height() - 1, Math.max(0, (int) (v * texture.height())));
				for (int px = 0; px < pixelsWide; px++) {
					float u = u0 + (px + 0.5F) / pixelsWide * (u1 - u0);
					int tx = Math.min(texture.width() - 1, Math.max(0, (int) (u * texture.width())));
					int color = argb[ty * texture.width() + tx];
					int ix = x * SCALE + px;
					int iy = y * SCALE + py;
					fillPixels(ix, iy, ix + 1, iy + 1, color);
				}
			}
		}

		@Override
		public void contentIcon(String owner, int x, int y) {
			if (icon != null && SAMPLE_OWNER.equals(owner)) {
				texture(icon, x, y, 16, 16, 0, 0, 1, 1);
				return;
			}
			DynamicContentDefinition other = DynamicContentCatalog.find(owner);
			if (other != null && other.texture() != null && com.yeyito.littlechemistry.content.DynamicIconSizes.isIconSize(
					other.texture().width(), other.texture().height())) {
				texture(other.texture(), x, y, 16, 16, 0, 0, 1, 1);
			} else {
				fill(x + 2, y + 2, x + 14, y + 14, 0xFFB040B0);
			}
		}
	}

	/** Sample values: meters at {@code level} of their range, the first ability recharging, sample radar contacts. */
	static final class Source implements HudPainter.Source {
		private final DynamicAbilitySpec spec;
		private final double level;
		private final double cooldown;

		Source(DynamicAbilitySpec spec, double level, double cooldown) {
			this.spec = spec;
			this.level = level;
			this.cooldown = cooldown;
		}

		double meterValue(String reference) {
			DynamicMeter meter = meter(reference);
			return meter == null ? Double.NaN : meter.min() + (meter.max() - meter.min()) * level;
		}

		private DynamicMeter meter(String reference) {
			if (reference.indexOf(':') < 0) return spec.findMeter(reference);
			DynamicContentDefinition other = DynamicContentCatalog.find(DynamicAbilitySpec.owner(reference));
			return other == null || other.abilities() == null ? null
					: other.abilities().findMeter(DynamicAbilitySpec.local(reference));
		}

		private int cooldownTicks(String reference) {
			DynamicAbility ability = reference.indexOf(':') < 0 ? spec.findAbility(reference) : null;
			return ability == null ? 100 : Math.max(1, ability.cooldownTicks());
		}

		@Override
		public double number(HudBinding binding, String owner) {
			return switch (binding.source()) {
				case METER -> meterValue(binding.argument());
				case METER_MAX -> {
					DynamicMeter meter = meter(binding.argument());
					yield meter == null ? Double.NaN : meter.max();
				}
				case METER_MIN -> {
					DynamicMeter meter = meter(binding.argument());
					yield meter == null ? Double.NaN : meter.min();
				}
				case COOLDOWN -> cooldownTicks(binding.argument()) * cooldown / 20.0;
				case TIMER -> 12.5 * level;
				case VALUE, HELD -> level;
				case TEXT -> Double.NaN;
				case ITEM -> switch (binding.argument()) {
					case "durability" -> level;
					case "count" -> 16;
					case "damage" -> 40;
					default -> 250;
				};
				case PLAYER -> switch (binding.argument()) {
					case "health", "max_health" -> 20;
					case "food" -> 18;
					case "air" -> 300;
					case "y" -> 64;
					case "light" -> 12;
					case "time" -> 6000;
					case "level" -> 7;
					default -> level;
				};
			};
		}

		@Override
		public double fraction(HudBinding binding, String owner, DynamicHudElement element) {
			return switch (binding.source()) {
				case METER, TIMER, VALUE, HELD -> level;
				case COOLDOWN -> cooldown;
				default -> level;
			};
		}

		@Override
		public boolean atRest(HudBinding binding, String owner) {
			return false;
		}

		@Override
		public String text(String key) {
			return "text";
		}

		@Override
		public double bearing(String target, String owner, double range) {
			return target.equals("north") ? 0 : 50;
		}

		@Override
		public double heading() {
			return 20;
		}

		@Override
		public List<double[]> radar(List<String> filters, double range) {
			List<double[]> dots = new ArrayList<>();
			dots.add(new double[] {range * 0.3, -range * 0.5, 0xFFFF5555});
			dots.add(new double[] {-range * 0.45, range * 0.2, 0xFF55FF55});
			dots.add(new double[] {range * 0.55, range * 0.5, 0xFFFFFFFF});
			dots.add(new double[] {-range * 0.1, -range * 0.75, 0xFFFFFF55});
			return dots;
		}

		@Override
		public int topRightInset() {
			return 0;
		}
	}
}
