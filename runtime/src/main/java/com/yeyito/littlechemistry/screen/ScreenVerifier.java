package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.ability.DynamicAbilitySpec;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicWorkstationUi;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** {@code verify} checks for a generated content's screens, world displays, book, and workstation widgets. */
public final class ScreenVerifier {
	private ScreenVerifier() {
	}

	public static void validate(GeneratedContentSpec generated, String behaviorSource, DynamicContentType type,
			String ownName) throws IOException {
		DynamicScreenSpec spec = generated.screens();
		boolean callback = DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.SCREEN);
		DynamicWorkstationUi workstationUi = generated.workstation() == null ? null : generated.workstation().ui();
		List<DynamicWidget> workstationWidgets = workstationUi == null ? List.of() : workstationUi.widgets();
		if (spec == null && workstationWidgets.isEmpty()) {
			if (callback) {
				ValidationProblems.report("GeneratedBehaviorImpl implements ScreenBehavior but the factory declares no "
						+ "screens; attach a DynamicScreenSpec with GeneratedContentBuilder.screens(...)");
			}
			return;
		}
		Map<String, DynamicTextureSpec> textures = spec == null ? Map.of() : spec.textures();
		List<DynamicWidget> all = new ArrayList<>(workstationWidgets);
		if (spec != null) for (DynamicScreen screen : spec.screens()) all.addAll(screen.widgets());
		boolean needsCallback = false;
		for (DynamicWidget widget : all) {
			// A held button with a binding works without code (the binding reads 1 while held).
			if ((widget.kind() == DynamicWidget.Kind.BUTTON && !(widget.hold() && widget.binding() != null))
					|| widget.kind() == DynamicWidget.Kind.LIST) {
				needsCallback = true;
			}
			checkLook(widget, textures);
			checkBindings(widget.bindings(), "Widget " + label(widget), generated, ownName, type);
		}
		for (DynamicWidget widget : workstationWidgets) {
			for (String texture : widget.textureIds()) {
				if (!textures.containsKey(texture)) {
					ValidationProblems.report("Workstation widget " + label(widget) + " names texture '" + texture
							+ "'; declare it with GeneratedContentBuilder.screens(DynamicScreenSpec.create().texture(\""
							+ texture + "\", ...))");
				}
			}
		}
		if (needsCallback && !callback) {
			ValidationProblems.report("Buttons and list rows do nothing on their own: implement "
					+ "com.yeyito.littlechemistry.behavior.ScreenBehavior (screenAction) to handle them");
		}
		if (spec == null) return;
		DynamicScreen useScreen = spec.useScreen();
		if (useScreen != null) checkOpenOnUse(useScreen, generated, behaviorSource, type);
		if (spec.book() != null && (generated.storage() != null || generated.fluid() != null
				|| (generated.components() != null && generated.components().sets(DynamicContentObjects.USE))
				|| DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.USE_AIR))) {
			ValidationProblems.report("Using a book item opens it; drop storage, fluids, hold-to-use, and UseAirBehavior");
		}
		for (DynamicScreen screen : spec.screens()) {
			if (!screen.hasSlots()) continue;
			int slots = generated.storage() != null && type == DynamicContentType.BLOCK ? generated.storage().slots()
					: generated.workstation() != null ? generated.workstation().slots().size() : 0;
			if (slots == 0) {
				ValidationProblems.report("Screen '" + screen.id() + "' has slot widgets, but only blocks with storage "
						+ "(DynamicStorageSpec) or workstation slots have an inventory to show");
			}
			for (DynamicWidget widget : screen.widgets()) {
				if (widget.kind() == DynamicWidget.Kind.SLOT && slots > 0 && widget.slot() >= slots) {
					ValidationProblems.report("Screen '" + screen.id() + "' slot widget shows slot " + widget.slot()
							+ ", but the inventory has " + slots + " slots (0-" + (slots - 1) + ")");
				}
			}
			if (!screen.showsPlayerInventory()) {
				ValidationProblems.report("Screen '" + screen.id() + "' has slot widgets; add withPlayerInventory(x, y) "
						+ "so players can move items in and out");
			}
		}
		if (!spec.displays().isEmpty()) {
			boolean placeable = type == DynamicContentType.BLOCK || type == DynamicContentType.ENTITY
					|| (generated.item() != null && generated.item().placement() != null);
			if (!placeable) {
				ValidationProblems.report("World displays show on placed blocks and entities; this result is neither "
						+ "(use a block, an entity, or an item with a placement)");
			}
			for (DynamicDisplay display : spec.displays()) {
				checkBindings(display.bindings(), "Display", generated, ownName, type);
				for (String binding : display.bindings()) {
					ScreenBinding parsed = ScreenBinding.parse(binding);
					if (parsed.source() == ScreenBinding.Source.CHANNEL) {
						ValidationProblems.report("Display binding " + binding + ": displays cannot read workstation "
								+ "channels (they sync only to open screens); mirror the value into state with "
								+ "context.state().setInt(...) and bind state:<key>");
					}
				}
			}
		}
		for (Map.Entry<String, DynamicTextureSpec> entry : textures.entrySet()) {
			entry.getValue().renderPng();
			int visible = 0;
			for (int argb : entry.getValue().argb()) if ((argb >>> 24) != 0) visible++;
			if (visible == 0) ValidationProblems.report("Screen texture '" + entry.getKey() + "' is fully transparent");
		}
	}

	private static void checkOpenOnUse(DynamicScreen screen, GeneratedContentSpec generated, String behaviorSource,
			DynamicContentType type) {
		String where = "Screen '" + screen.id() + "' opens on use";
		if (generated.workstation() != null) {
			ValidationProblems.report(where + ", but using a workstation opens its own screen; add widgets to it with "
					+ "DynamicWorkstationUi.withWidgets(...) instead");
		}
		if (type == DynamicContentType.ITEM && generated.item() != null) {
			if (generated.storage() != null || generated.fluid() != null || generated.item().food() != null
					|| generated.item().heldType().isNativeProjectileWeapon()
					|| (generated.components() != null && generated.components().sets(DynamicContentObjects.USE))) {
				ValidationProblems.report(where + ", but using this item already opens storage, empties a fluid, eats, "
						+ "draws a bow, or holds to use; open the screen from behavior with Screens.openOnItem instead");
			}
			if (DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.USE_AIR)) {
				ValidationProblems.report(where + "; right-click then opens it, so do not also implement UseAirBehavior "
						+ "(or open it yourself with Screens.openOnItem and drop withOpenOnUse)");
			}
			if (generated.abilities() != null && generated.abilities().abilities().stream()
					.anyMatch(com.yeyito.littlechemistry.ability.DynamicAbility::onUse)) {
				ValidationProblems.report(where + ", but an ability also uses withUse(); keep one");
			}
		}
	}

	private static void checkBindings(List<String> bindings, String where, GeneratedContentSpec generated, String ownName,
			DynamicContentType type) {
		for (String binding : bindings) {
			ScreenBinding parsed = ScreenBinding.parse(binding);
			switch (parsed.source()) {
				case CHANNEL -> {
					var ui = generated.workstation() == null ? null : generated.workstation().ui();
					if (ui == null || ui.stateChannel(parsed.argument()) == null) {
						ValidationProblems.report(where + " binds " + binding + ", but " + (ui == null
								? "only workstations have state channels; use state:<key>"
								: "the workstation declares no such state channel"));
					}
				}
				case METER, METER_MAX, METER_MIN -> {
					String reference = parsed.argument();
					String owner = reference.indexOf(':') > 0 ? reference.substring(0, reference.indexOf(':')) : ownName;
					String local = reference.indexOf(':') > 0 ? reference.substring(reference.indexOf(':') + 1) : reference;
					DynamicAbilitySpec abilities = owner.equals(ownName) ? generated.abilities() : null;
					if (abilities == null) {
						DynamicContentDefinition other = DynamicContentCatalog.find(owner);
						abilities = other == null ? null : other.abilities();
					}
					if (abilities == null || abilities.findMeter(local) == null) {
						ValidationProblems.report(where + " binds " + binding + ", but no such meter exists (declare it "
								+ "with GeneratedContentBuilder.abilities(...) or name another content's meter)");
					}
				}
				case HOST -> {
					if ((parsed.argument().equals("health") || parsed.argument().equals("max_health"))
							&& type != DynamicContentType.ENTITY) {
						ValidationProblems.report(where + " binds " + binding + ", which only entities have");
					}
					if (parsed.argument().equals("redstone") && type == DynamicContentType.ENTITY) {
						ValidationProblems.report(where + " binds " + binding + ", which only blocks have");
					}
				}
				default -> {
				}
			}
		}
	}

	/** Look settings that would silently do nothing or draw badly. */
	static void checkLook(DynamicWidget widget, Map<String, DynamicTextureSpec> textures) {
		if (widget.slice() > 0) {
			List<String> ids = widget.textureIds();
			if (ids.isEmpty()) {
				ValidationProblems.report("Widget " + label(widget) + " has a nine-slice border but no texture to slice");
			}
			for (String id : ids) {
				DynamicTextureSpec texture = textures.get(id);
				if (texture != null && (widget.slice() * 2 >= texture.width() || widget.slice() * 2 >= texture.height())) {
					ValidationProblems.report("Widget " + label(widget) + " nine-slice border " + widget.slice()
							+ " leaves no middle in its " + texture.width() + "x" + texture.height() + " texture '" + id
							+ "'; use a border under half the texture size");
				}
			}
		}
		if (widget.gauge() == DynamicWidget.Gauge.SEGMENTS) {
			boolean across = widget.direction() == DynamicWidget.Direction.LEFT_TO_RIGHT
					|| widget.direction() == DynamicWidget.Direction.RIGHT_TO_LEFT;
			int length = across ? widget.effectiveWidth() : widget.effectiveHeight();
			int count = widget.segments() >= 2 ? widget.segments() : 10;
			if (length / count < 3) {
				ValidationProblems.report("Widget " + label(widget) + " has " + count + " segments in " + length
						+ " pixels; each needs at least 3 (fewer segments or a longer gauge)");
			}
		}
		if ((widget.gauge() == DynamicWidget.Gauge.RING || widget.gauge() == DynamicWidget.Gauge.ARC
				|| widget.gauge() == DynamicWidget.Gauge.DIAL)
				&& Math.min(widget.effectiveWidth(), widget.effectiveHeight()) < 12) {
			ValidationProblems.report("Widget " + label(widget) + " " + widget.gauge().name().toLowerCase(java.util.Locale.ROOT)
					+ " gauge is too small to read; make it at least 12x12 (24+ looks right)");
		}
	}

	private static String label(DynamicWidget widget) {
		return widget.id() != null ? "'" + widget.id() + "'" : widget.kind().serializedName() + " at " + widget.x() + ","
				+ widget.y();
	}
}
