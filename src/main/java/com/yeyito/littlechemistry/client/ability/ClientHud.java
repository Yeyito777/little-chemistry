package com.yeyito.littlechemistry.client.ability;

import com.mojang.blaze3d.platform.NativeImage;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.ability.AbilityClientState;
import com.yeyito.littlechemistry.ability.AbilityIndex;
import com.yeyito.littlechemistry.ability.AbilityPlayerState;
import com.yeyito.littlechemistry.ability.AbilityPresence;
import com.yeyito.littlechemistry.ability.DynamicAbilitySpec;
import com.yeyito.littlechemistry.ability.DynamicHudElement;
import com.yeyito.littlechemistry.ability.DynamicMeter;
import com.yeyito.littlechemistry.ability.HudBinding;
import com.yeyito.littlechemistry.ability.HudPainter;
import com.yeyito.littlechemistry.client.hud.HudLayouts;
import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicHeldState;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Draws ability HUD pieces into the game's GUI and answers their bindings from the local player's synced state. */
final class ClientHud {
	private static final int RADAR_REFRESH_TICKS = 4;
	private static final int MAX_DOTS = 64;
	private static final Map<DynamicTextureSpec, Identifier> TEXTURES = new IdentityHashMap<>();
	private static final Map<String, ItemStack> ICONS = new HashMap<>();
	private static final Map<String, List<double[]>> RADAR = new HashMap<>();
	private static AbilityIndex texturesFor;
	private static int textureSerial;
	private static int ticks;

	private ClientHud() {
	}

	static void tick(Minecraft client, AbilityIndex index) {
		if (texturesFor != index) {
			clear(client);
			texturesFor = index;
		}
		if (++ticks % RADAR_REFRESH_TICKS == 0) RADAR.clear();
	}

	static void clear(Minecraft client) {
		for (Identifier id : TEXTURES.values()) {
			try {
				client.getTextureManager().release(id);
			} catch (Throwable error) {
				LittleChemistry.LOGGER.warn("Could not release HUD texture {}", id, error);
			}
		}
		TEXTURES.clear();
		ICONS.clear();
		RADAR.clear();
		texturesFor = null;
	}

	static void draw(Minecraft client, GuiGraphicsExtractor graphics, DeltaTracker delta, List<HudPainter.Piece> pieces,
			List<HudPainter.AbilitySlot> slots) {
		float partial = delta.getGameTimeDeltaPartialTick(true);
		Source source = new Source(client, client.player, partial);
		// The player's layout (HudLayouts); null when they never changed it on this server.
		HudPainter.Arranger arranger = HudLayouts.arranger();
		boolean editing = arranger != null && arranger.editing();
		List<HudPainter.Piece> shown = new ArrayList<>(pieces.size());
		for (HudPainter.Piece piece : pieces) {
			try {
				// While editing, resting pieces show too so they can be placed.
				if (!HudPainter.resting(piece, source) || editing) shown.add(piece);
			} catch (RuntimeException invalid) {
				// A piece whose binding names deleted content simply stays hidden.
			}
		}
		HudPainter.paint(new Canvas(client, graphics), source, graphics.guiWidth(), graphics.guiHeight(), shown, slots,
				arranger);
	}

	/** An ability's 16x16 icon (its own, or its content's) for screens. */
	static void abilityIcon(Minecraft client, GuiGraphicsExtractor graphics, String owner,
			com.yeyito.littlechemistry.ability.DynamicAbility ability, int x, int y) {
		Canvas canvas = new Canvas(client, graphics);
		if (ability != null && ability.icon() != null) canvas.texture(ability.icon(), x, y, 16, 16, 0, 0, 1, 1);
		else canvas.contentIcon(owner, x, y);
	}

	private record Canvas(Minecraft client, GuiGraphicsExtractor graphics) implements HudPainter.Canvas {
		@Override
		public void fill(int x0, int y0, int x1, int y1, int argb) {
			if (x1 > x0 && y1 > y0 && (argb >>> 24) != 0) graphics.fill(x0, y0, x1, y1, argb);
		}

		@Override
		public void text(String text, int x, int y, int argb) {
			graphics.text(client.font, text, x, y, argb, true);
		}

		@Override
		public int textWidth(String text) {
			return client.font.width(text);
		}

		@Override
		public void texture(DynamicTextureSpec texture, int x, int y, int width, int height, float u0, float v0, float u1,
				float v1) {
			if (width <= 0 || height <= 0) return;
			Identifier id = TEXTURES.get(texture);
			if (id == null) {
				id = register(client, texture);
				if (id == null) return;
			}
			graphics.blit(id, x, y, x + width, y + height, u0, u1, v0, v1);
		}

		@Override
		public void pushTransform(int x, int y, float scale) {
			graphics.pose().pushMatrix();
			graphics.pose().translate(x, y);
			graphics.pose().scale(scale, scale);
		}

		@Override
		public void popTransform() {
			graphics.pose().popMatrix();
		}

		@Override
		public void contentIcon(String owner, int x, int y) {
			ItemStack stack = ICONS.computeIfAbsent(owner, name -> {
				DynamicContentDefinition definition = AbilityIndex.current().owner(name);
				return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
			});
			if (!stack.isEmpty()) graphics.item(stack, x, y);
		}
	}

	private static Identifier register(Minecraft client, DynamicTextureSpec texture) {
		try {
			int[] argb = texture.argb();
			NativeImage image = new NativeImage(texture.width(), texture.height(), false);
			for (int y = 0; y < texture.height(); y++) {
				for (int x = 0; x < texture.width(); x++) image.setPixel(x, y, argb[y * texture.width() + x]);
			}
			Identifier id = LittleChemistry.id("hud/" + (textureSerial++));
			client.getTextureManager().register(id, new DynamicTexture(() -> "Little Chemistry HUD", image));
			TEXTURES.put(texture, id);
			return id;
		} catch (RuntimeException error) {
			LittleChemistry.LOGGER.warn("Could not upload a HUD texture", error);
			TEXTURES.put(texture, LittleChemistry.id("hud/missing"));
			return null;
		}
	}

	/** Bindings answered from the local player and their synced state, smoothed within the frame. */
	private record Source(Minecraft client, LocalPlayer player, float partial) implements HudPainter.Source {
		private AbilityPlayerState state() {
			return AbilityClientState.state();
		}

		private long now() {
			return AbilityClientState.now();
		}

		@Override
		public double number(HudBinding binding, String owner) {
			String key = DynamicAbilitySpec.qualify(owner, binding.argument());
			AbilityIndex index = AbilityIndex.current();
			return switch (binding.source()) {
				case METER -> {
					AbilityIndex.MeterEntry entry = index.meter(key);
					yield entry == null ? Double.NaN : smoothMeter(key, entry.meter());
				}
				case METER_MAX -> {
					AbilityIndex.MeterEntry entry = index.meter(key);
					yield entry == null ? Double.NaN : entry.meter().max();
				}
				case METER_MIN -> {
					AbilityIndex.MeterEntry entry = index.meter(key);
					yield entry == null ? Double.NaN : entry.meter().min();
				}
				case COOLDOWN -> Math.max(0, (state().cooldownRemaining(key, now()) - partial) / 20.0);
				case TIMER -> Math.max(0, (state().timerRemaining(key, now()) - partial) / 20.0);
				case VALUE -> state().value(key);
				case TEXT -> Double.NaN;
				case HELD -> DynamicHeldState.get(AbilityPresence.sourceStack(player, owner), binding.argument());
				case ITEM -> item(binding.argument(), AbilityPresence.sourceStack(player, owner));
				case PLAYER -> player(binding.argument());
			};
		}

		private double smoothMeter(String key, DynamicMeter meter) {
			double value = state().meter(key, meter);
			if (meter.regenPerSecond() == 0 || state().pauseRemaining(key, now()) > 0) return value;
			return meter.clamp(value + meter.regenPerSecond() * partial / 20.0);
		}

		private double item(String field, ItemStack stack) {
			if (stack.isEmpty()) return Double.NaN;
			return switch (field) {
				case "durability" -> stack.isDamageableItem()
						? 1.0 - (double) stack.getDamageValue() / Math.max(1, stack.getMaxDamage()) : 1.0;
				case "damage" -> stack.getDamageValue();
				case "max_damage" -> stack.getMaxDamage();
				case "count" -> stack.getCount();
				default -> Double.NaN;
			};
		}

		private double player(String field) {
			return switch (field) {
				case "health" -> player.getHealth();
				case "max_health" -> player.getMaxHealth();
				case "food" -> player.getFoodData().getFoodLevel();
				case "saturation" -> player.getFoodData().getSaturationLevel();
				case "air" -> Math.max(0, player.getAirSupply());
				case "armor" -> player.getArmorValue();
				case "level" -> player.experienceLevel;
				case "xp" -> player.experienceProgress;
				case "x" -> player.getX();
				case "y" -> player.getY();
				case "z" -> player.getZ();
				case "speed" -> {
					Vec3 motion = player.getDeltaMovement();
					yield Math.sqrt(motion.x * motion.x + motion.z * motion.z) * 20.0;
				}
				case "light" -> player.level().getMaxLocalRawBrightness(player.blockPosition());
				case "time" -> player.level().getOverworldClockTime() % 24000L;
				default -> Double.NaN;
			};
		}

		@Override
		public double fraction(HudBinding binding, String owner, DynamicHudElement element) {
			String key = DynamicAbilitySpec.qualify(owner, binding.argument());
			switch (binding.source()) {
				case METER -> {
					AbilityIndex.MeterEntry entry = AbilityIndex.current().meter(key);
					if (entry == null) return Double.NaN;
					DynamicMeter meter = entry.meter();
					return (smoothMeter(key, meter) - meter.min()) / (meter.max() - meter.min());
				}
				case COOLDOWN -> {
					int total = state().cooldownTotal(key);
					return total <= 0 ? 0 : Math.max(0, state().cooldownRemaining(key, now()) - partial) / total;
				}
				case TIMER -> {
					int total = state().timerTotal(key);
					return total <= 0 ? 0 : Math.max(0, state().timerRemaining(key, now()) - partial) / total;
				}
				default -> {
					double value = number(binding, owner);
					double[] range = range(binding, owner);
					double min = Double.isNaN(element.min()) ? range[0] : element.min();
					double max = Double.isNaN(element.max()) ? range[1] : element.max();
					return max > min ? (value - min) / (max - min) : Double.NaN;
				}
			}
		}

		private double[] range(HudBinding binding, String owner) {
			return switch (binding.source()) {
				case METER_MAX, METER_MIN -> {
					AbilityIndex.MeterEntry entry = AbilityIndex.current().meter(
							DynamicAbilitySpec.qualify(owner, binding.argument()));
					yield entry == null ? new double[] {0, 1} : new double[] {entry.meter().min(), entry.meter().max()};
				}
				case ITEM -> switch (binding.argument()) {
					case "count" -> new double[] {0, Math.max(1, AbilityPresence.sourceStack(player, owner).getMaxStackSize())};
					case "damage" -> new double[] {0, Math.max(1, AbilityPresence.sourceStack(player, owner).getMaxDamage())};
					default -> new double[] {0, 1};
				};
				case PLAYER -> switch (binding.argument()) {
					case "health" -> new double[] {0, player.getMaxHealth()};
					case "food", "saturation", "armor" -> new double[] {0, 20};
					case "air" -> new double[] {0, player.getMaxAirSupply()};
					case "level" -> new double[] {0, 30};
					case "light" -> new double[] {0, 15};
					case "time" -> new double[] {0, 24000};
					case "speed" -> new double[] {0, 10};
					case "y" -> new double[] {player.level().getMinY(), player.level().getMaxY()};
					default -> new double[] {0, 1};
				};
				default -> new double[] {0, 1};
			};
		}

		@Override
		public boolean atRest(HudBinding binding, String owner) {
			String key = DynamicAbilitySpec.qualify(owner, binding.argument());
			return switch (binding.source()) {
				case METER -> {
					AbilityIndex.MeterEntry entry = AbilityIndex.current().meter(key);
					if (entry == null) yield true;
					DynamicMeter meter = entry.meter();
					double value = state().meter(key, meter);
					double rest = Double.isNaN(meter.rest()) ? meter.initial() : meter.rest();
					yield Math.abs(value - rest) < 1.0E-6;
				}
				case COOLDOWN -> state().cooldownRemaining(key, now()) <= 0;
				case TIMER -> state().timerRemaining(key, now()) <= 0;
				case VALUE -> state().value(key) == 0;
				case TEXT -> state().text(key).isEmpty();
				default -> false;
			};
		}

		@Override
		public String text(String key) {
			return state().text(key);
		}

		@Override
		public double bearing(String target, String owner, double range) {
			Vec3 from = player.getPosition(partial);
			Vec3 to;
			if (target.equals("north")) return 0;
			if (target.equals("spawn")) {
				GlobalPos spawn = player.level().getRespawnData().globalPos();
				if (!spawn.dimension().equals(player.level().dimension())) return Double.NaN;
				to = Vec3.atCenterOf(spawn.pos());
			} else if (target.equals("death")) {
				GlobalPos death = player.getLastDeathLocation().orElse(null);
				if (death == null || !death.dimension().equals(player.level().dimension())) return Double.NaN;
				to = Vec3.atCenterOf(death.pos());
			} else if (target.startsWith("point:")) {
				String prefix = DynamicAbilitySpec.qualify(owner, target.substring(6));
				AbilityPlayerState state = state();
				if (!state.hasValue(prefix + "_x") || !state.hasValue(prefix + "_z")) return Double.NaN;
				to = new Vec3(state.value(prefix + "_x"), from.y, state.value(prefix + "_z"));
			} else if (target.startsWith("nearest:")) {
				double best = Double.MAX_VALUE;
				double[] nearest = null;
				for (double[] dot : radar(DynamicHudElement.radarFilters(target.substring(8)), range > 0 ? range : 32)) {
					double distance = dot[0] * dot[0] + dot[1] * dot[1];
					if (distance < best) {
						best = distance;
						nearest = dot;
					}
				}
				if (nearest == null) return Double.NaN;
				to = from.add(nearest[0], 0, nearest[1]);
			} else {
				return Double.NaN;
			}
			double dx = to.x - from.x;
			double dz = to.z - from.z;
			if (dx * dx + dz * dz < 0.25) return Double.NaN;
			return (Math.toDegrees(Math.atan2(dx, -dz)) + 360) % 360;
		}

		@Override
		public double heading() {
			return ((player.getYRot(partial) + 180) % 360 + 360) % 360;
		}

		@Override
		public List<double[]> radar(List<String> filters, double range) {
			String key = String.join(",", filters) + "@" + range;
			List<double[]> cached = RADAR.get(key);
			if (cached != null) return cached;
			List<double[]> dots = new ArrayList<>();
			Vec3 from = player.position();
			double range2 = range * range;
			for (Entity entity : player.level().getEntities(player, player.getBoundingBox().inflate(range, 16, range))) {
				int color = match(entity, filters);
				if (color == 0) continue;
				double dx = entity.getX() - from.x;
				double dz = entity.getZ() - from.z;
				if (dx * dx + dz * dz > range2) continue;
				dots.add(new double[] {dx, dz, color});
				if (dots.size() >= MAX_DOTS) break;
			}
			RADAR.put(key, dots);
			return dots;
		}

		private static int match(Entity entity, List<String> filters) {
			boolean living = entity instanceof LivingEntity;
			for (String filter : filters) {
				switch (filter) {
					case "hostile" -> {
						if (entity instanceof Enemy) return 0xFFFF5555;
					}
					case "passive" -> {
						if (entity instanceof Mob && !(entity instanceof Enemy)) return 0xFF55FF55;
					}
					case "player" -> {
						if (entity instanceof Player) return 0xFFFFFFFF;
					}
					case "item" -> {
						if (entity instanceof ItemEntity) return 0xFFFFFF55;
					}
					case "any" -> {
						if (entity instanceof Enemy) return 0xFFFF5555;
						if (entity instanceof Player) return 0xFFFFFFFF;
						if (entity instanceof ItemEntity) return 0xFFFFFF55;
						if (living) return 0xFF55FF55;
					}
					default -> {
						if (filter.startsWith(LittleChemistry.MOD_ID + ":") && entity instanceof DynamicCarrierEntity carrier
								&& carrier.contentId() != null
								&& carrier.contentId().getPath().equals(filter.substring(LittleChemistry.MOD_ID.length() + 1))) {
							return 0xFFFFAA00;
						}
						if (BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals(filter)) return 0xFFFFAA00;
					}
				}
			}
			return 0;
		}

		@Override
		public int topRightInset() {
			boolean beneficial = false;
			boolean harmful = false;
			for (MobEffectInstance effect : player.getActiveEffects()) {
				if (!effect.showIcon()) continue;
				if (effect.getEffect().value().isBeneficial()) beneficial = true;
				else harmful = true;
			}
			return (beneficial ? 26 : 0) + (harmful ? 26 : 0);
		}
	}
}
