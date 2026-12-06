package com.yeyito.littlechemistry.client.ability;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.ability.AbilityClientState;
import com.yeyito.littlechemistry.ability.AbilityIndex;
import com.yeyito.littlechemistry.ability.AbilityPresence;
import com.yeyito.littlechemistry.ability.AbilityServer;
import com.yeyito.littlechemistry.ability.binds.AbilityBind;
import com.yeyito.littlechemistry.ability.binds.AbilityBindResolver;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Every bindable ability in the world's catalog, grouped by invention: its key (click, then press any key or mouse
 * button, optionally with Shift/Ctrl/Alt; Escape clears it), a reset to the default, and a stripe where it clashes
 * with another ability or a vanilla/Little Chemistry key (red when the player has both abilities right now, so one press
 * picks between them). Abilities the player has right now are drawn bright and their inventions listed first.
 */
public final class AbilityKeysScreen extends OptionsSubScreen {
	public static final Component TITLE = Component.translatable("screen.little_chemistry.ability_keys");
	private static final Component SHOW_ALL = Component.translatable("screen.little_chemistry.ability_keys.all");
	private static final Component SHOW_AVAILABLE = Component.translatable("screen.little_chemistry.ability_keys.available");
	private static boolean availableOnly;
	private AbilityList list;
	private Button resetAll;
	private Button filter;
	/** The ability whose key is being captured. */
	private AbilityIndex.AbilityEntry selected;
	/** A modifier key pressed alone while capturing: bound by itself when released with nothing else. */
	private InputConstants.Key pendingModifier;
	private int pendingModifiers;
	private int seenRevision = -1;
	private AbilityIndex seenIndex;

	public AbilityKeysScreen(Screen lastScreen) {
		super(lastScreen, Minecraft.getInstance().options, TITLE);
	}

	public static void open() {
		Minecraft client = Minecraft.getInstance();
		client.gui.setScreen(new AbilityKeysScreen(client.gui.screen()));
	}

	@Override
	protected void addContents() {
		list = layout.addToContents(new AbilityList(minecraft, this));
	}

	@Override
	protected void addOptions() {
	}

	@Override
	protected void addFooter() {
		filter = Button.builder(availableOnly ? SHOW_AVAILABLE : SHOW_ALL, button -> {
			availableOnly = !availableOnly;
			button.setMessage(availableOnly ? SHOW_AVAILABLE : SHOW_ALL);
			list.rebuild();
		}).width(100).build();
		resetAll = Button.builder(Component.translatable("controls.resetAll"), button -> {
			AbilityBinds.resetAll();
			list.refresh();
		}).width(100).build();
		LinearLayout buttons = layout.addToFooter(LinearLayout.horizontal().spacing(8));
		buttons.addChild(filter);
		buttons.addChild(resetAll);
		buttons.addChild(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).width(100).build());
	}

	@Override
	protected void repositionElements() {
		layout.arrangeElements();
		if (list != null) list.updateSize(width, layout);
	}

	@Override
	public void tick() {
		super.tick();
		// The catalog or a binding changed (a new invention, another screen): rebuild without losing the scroll.
		if (seenIndex != AbilityIndex.current()) {
			seenIndex = AbilityIndex.current();
			seenRevision = AbilityBinds.revision();
			list.rebuild();
		} else if (seenRevision != AbilityBinds.revision()) {
			seenRevision = AbilityBinds.revision();
			list.refresh();
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (selected != null) {
			finish(new AbilityBind(InputConstants.Type.MOUSE.getOrCreate(event.button()).getName(), modifiers(event.modifiers())));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (selected == null) return super.keyPressed(event);
		InputConstants.Key key = InputConstants.getKey(event);
		if (event.isEscape()) {
			finish(AbilityBind.UNBOUND);
		} else if (isModifier(key)) {
			pendingModifier = key;
			pendingModifiers = modifiers(event.modifiers()) & ~modifierOf(key);
			list.refresh();
		} else {
			finish(new AbilityBind(key.getName(), modifiers(event.modifiers())));
		}
		return true;
	}

	@Override
	public boolean keyReleased(KeyEvent event) {
		if (selected != null && pendingModifier != null && InputConstants.getKey(event).equals(pendingModifier)) {
			finish(new AbilityBind(pendingModifier.getName(), pendingModifiers));
			return true;
		}
		return super.keyReleased(event);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		super.extractRenderState(graphics, mouseX, mouseY, a);
		resetAll.active = list.anyChanged();
	}

	private void select(AbilityIndex.AbilityEntry entry) {
		selected = entry;
		pendingModifier = null;
		pendingModifiers = 0;
		list.refresh();
	}

	private void finish(AbilityBind bind) {
		AbilityIndex.AbilityEntry entry = selected;
		selected = null;
		pendingModifier = null;
		pendingModifiers = 0;
		if (entry != null) AbilityBinds.set(entry, bind);
		seenRevision = AbilityBinds.revision();
		list.refresh();
	}

	private static boolean isModifier(InputConstants.Key key) {
		return modifierOf(key) != 0;
	}

	private static int modifierOf(InputConstants.Key key) {
		if (key.getType() != InputConstants.Type.KEYBOARD) return 0;
		return switch (key.getValue()) {
			case InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT -> AbilityBind.SHIFT;
			case InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL -> AbilityBind.CTRL;
			case InputConstants.KEY_LALT, InputConstants.KEY_RALT -> AbilityBind.ALT;
			default -> 0;
		};
	}

	/** Minecraft's modifier bits to {@link AbilityBind}'s. */
	private static int modifiers(int bits) {
		int result = 0;
		if ((bits & InputConstants.MOD_SHIFT) != 0) result |= AbilityBind.SHIFT;
		if ((bits & InputConstants.MOD_CONTROL) != 0) result |= AbilityBind.CTRL;
		if ((bits & InputConstants.MOD_ALT) != 0) result |= AbilityBind.ALT;
		return result;
	}

	static final class AbilityList extends ContainerObjectSelectionList<AbilityList.Row> {
		private final AbilityKeysScreen screen;
		private final List<AbilityRow> rows = new ArrayList<>();
		private Set<String> available = Set.of();

		AbilityList(Minecraft minecraft, AbilityKeysScreen screen) {
			super(minecraft, screen.width, screen.layout.getContentHeight(), screen.layout.getHeaderHeight(), 24);
			this.screen = screen;
			rebuild();
		}

		void rebuild() {
			double scroll = scrollAmount();
			clearEntries();
			rows.clear();
			available = availableNow();
			AbilityIndex index = AbilityIndex.current();
			Map<DynamicContentDefinition, List<AbilityIndex.AbilityEntry>> byOwner = new LinkedHashMap<>();
			for (AbilityIndex.AbilityEntry entry : index.abilities()) {
				if (!AbilityBinds.bindable(entry.ability())) continue;
				if (availableOnly && !available.contains(entry.key())) continue;
				byOwner.computeIfAbsent(entry.owner(), unused -> new ArrayList<>()).add(entry);
			}
			// Inventions the player has an ability of right now come first.
			List<Map.Entry<DynamicContentDefinition, List<AbilityIndex.AbilityEntry>>> groups = new ArrayList<>(byOwner.entrySet());
			groups.sort(java.util.Comparator.comparingInt(group -> hasAvailable(group.getValue()) ? 0 : 1));
			for (var group : groups) {
				addEntry(new HeaderRow(group.getKey()), 20);
				for (AbilityIndex.AbilityEntry entry : group.getValue()) {
					AbilityRow row = new AbilityRow(entry);
					rows.add(row);
					addEntry(row);
				}
			}
			refresh();
			setScrollAmount(scroll);
		}

		void refresh() {
			available = availableNow();
			Map<String, AbilityBind> binds = AbilityBinds.effectiveAll(AbilityIndex.current());
			Map<String, List<String>> clashes = AbilityBindResolver.clashes(binds);
			for (AbilityRow row : rows) row.refresh(binds.get(row.entry.key()), clashes.getOrDefault(row.entry.key(), List.of()));
		}

		private boolean hasAvailable(List<AbilityIndex.AbilityEntry> entries) {
			for (AbilityIndex.AbilityEntry entry : entries) {
				if (available.contains(entry.key())) return true;
			}
			return false;
		}

		boolean anyChanged() {
			for (AbilityRow row : rows) {
				if (!AbilityBinds.isDefault(row.entry)) return true;
			}
			return false;
		}

		private Set<String> availableNow() {
			Minecraft client = Minecraft.getInstance();
			if (client.player == null) return Set.of();
			AbilityPresence presence = AbilityPresence.of(client.player);
			Set<String> keys = new HashSet<>();
			for (AbilityIndex.AbilityEntry entry : AbilityIndex.current().abilities()) {
				if (AbilityServer.active(entry, presence, AbilityClientState.state(), AbilityClientState.now())) {
					keys.add(entry.key());
				}
			}
			return keys;
		}

		@Override
		public int getRowWidth() {
			return Math.min(400, width - 24);
		}

		abstract static class Row extends ContainerObjectSelectionList.Entry<Row> {
		}

		final class HeaderRow extends Row {
			private final DynamicContentDefinition owner;
			private final Component name;

			HeaderRow(DynamicContentDefinition owner) {
				this.owner = owner;
				this.name = Component.literal(owner.displayName()).withStyle(ChatFormatting.BOLD);
			}

			@Override
			public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
				int y = getContentBottom() - 17;
				ClientHud.abilityIcon(minecraft, graphics, owner.name(), null, getContentX(), y);
				graphics.text(minecraft.font, name, getContentX() + 20, y + 4, 0xFFFFFFFF);
			}

			@Override
			public List<? extends GuiEventListener> children() {
				return List.of();
			}

			@Override
			public List<? extends NarratableEntry> narratables() {
				return List.of();
			}
		}

		final class AbilityRow extends Row {
			private static final int MAX_TOOLTIP_NAMES = 5;
			private final AbilityIndex.AbilityEntry entry;
			private final Component name;
			private final Button change;
			private final Button reset;
			private AbilityBind bind = AbilityBind.UNBOUND;
			private boolean clash;
			/** It clashes with another ability the player has right now: one press picks between them. */
			private boolean liveClash;

			AbilityRow(AbilityIndex.AbilityEntry entry) {
				this.entry = entry;
				this.name = Component.literal(entry.ability().name());
				change = Button.builder(Component.empty(), button -> screen.select(entry)).bounds(0, 0, 90, 20).build();
				reset = Button.builder(Component.translatable("controls.reset"), button -> {
					AbilityBinds.reset(entry);
					AbilityList.this.refresh();
				}).bounds(0, 0, 50, 20).build();
			}

			void refresh(AbilityBind bind, List<String> clashingAbilities) {
				this.bind = bind == null ? AbilityBind.UNBOUND : bind;
				reset.active = !AbilityBinds.isDefault(entry);
				// Abilities the player has right now first (red), then key mappings, then the rest; at most a few names.
				List<Component> live = new ArrayList<>();
				List<Component> other = new ArrayList<>();
				AbilityIndex index = AbilityIndex.current();
				for (String key : clashingAbilities) {
					AbilityIndex.AbilityEntry otherEntry = index.ability(key);
					if (otherEntry == null) continue;
					Component label = Component.literal(otherEntry.ability().name() + " (" + otherEntry.owner().displayName() + ")");
					if (available.contains(entry.key()) && available.contains(key)) live.add(label.copy().withStyle(ChatFormatting.RED));
					else other.add(label);
				}
				liveClash = !live.isEmpty();
				List<Component> clashes = new ArrayList<>(live);
				clashes.addAll(AbilityBinds.mappingClashes(this.bind));
				clashes.addAll(other);
				clash = !clashes.isEmpty();
				MutableComponent tooltip = Component.empty();
				int shown = Math.min(clashes.size(), MAX_TOOLTIP_NAMES);
				for (int i = 0; i < shown; i++) {
					if (i > 0) tooltip.append(", ");
					tooltip.append(clashes.get(i));
				}
				if (clashes.size() > shown) tooltip.append(" +" + (clashes.size() - shown));
				change.setTooltip(clash ? Tooltip.create(Component.translatable("controls.keybinds.duplicateKeybinds", tooltip)) : null);
				updateMessage();
			}

			private void updateMessage() {
				Component message = AbilityBinds.label(bind);
				if (clash) {
					message = Component.literal("[ ").append(message.copy().withStyle(ChatFormatting.WHITE)).append(" ]")
							.withStyle(liveClash ? ChatFormatting.RED : ChatFormatting.YELLOW);
				}
				if (screen.selected == entry) {
					Component capture = screen.pendingModifier != null
							? Component.literal(new AbilityBind(screen.pendingModifier.getName(), screen.pendingModifiers)
							.modifierPrefix(false)).append(screen.pendingModifier.getDisplayName())
							: Component.literal("...");
					message = Component.literal("> ").append(capture.copy().withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE))
							.append(" <").withStyle(ChatFormatting.YELLOW);
				}
				change.setMessage(message);
			}

			@Override
			public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float a) {
				updateMessage();
				int buttonY = getContentYMiddle() - 10;
				int resetX = scrollBarX() - reset.getWidth() - 10;
				reset.setPosition(resetX, buttonY);
				reset.extractRenderState(graphics, mouseX, mouseY, a);
				int changeX = resetX - 5 - change.getWidth();
				change.setPosition(changeX, buttonY);
				change.extractRenderState(graphics, mouseX, mouseY, a);
				boolean has = available.contains(entry.key());
				int x = getContentX() + 8;
				ClientHud.abilityIcon(minecraft, graphics, entry.owner().name(), entry.ability(), x, getContentYMiddle() - 8);
				int textX = x + 20;
				int textWidth = changeX - 10 - textX;
				String description = entry.ability().description();
				int nameY = description.isEmpty() ? getContentYMiddle() - 4 : getContentY() + 1;
				graphics.text(minecraft.font, minecraft.font.plainSubstrByWidth(name.getString(), textWidth), textX, nameY,
						has ? 0xFFFFFFFF : 0xFF8C8C8C);
				if (!description.isEmpty()) {
					String shown = minecraft.font.width(description) > textWidth
							? minecraft.font.plainSubstrByWidth(description, textWidth - minecraft.font.width("...")) + "..."
							: description;
					graphics.text(minecraft.font, shown, textX, nameY + 11, has ? 0xFFA8A8A8 : 0xFF6A6A6A);
					if (hovered && mouseX >= textX && mouseX < changeX - 6 && !shown.equals(description)) {
						graphics.setTooltipForNextFrame(minecraft.font, Component.literal(description), mouseX, mouseY);
					}
				}
				if (clash) {
					int stripe = change.getX() - 6;
					graphics.fill(stripe, getContentY() - 1, stripe + 3, getContentBottom(), liveClash ? 0xFFFF4040 : 0xFFFFFF00);
				}
			}

			@Override
			public List<? extends GuiEventListener> children() {
				return ImmutableList.of(change, reset);
			}

			@Override
			public List<? extends NarratableEntry> narratables() {
				return ImmutableList.of(change, reset);
			}
		}
	}
}
