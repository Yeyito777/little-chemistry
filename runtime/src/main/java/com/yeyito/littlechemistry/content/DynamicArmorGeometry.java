package com.yeyito.littlechemistry.content;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Optional authored equipment silhouette; null keeps Minecraft's normal humanoid armor wrapping. Format 1 is flat
 * {@code parts} on the 64x32 equipped sheet. Format 2 is a {@link DynamicRig} whose top-level bones hang from humanoid
 * anchors, may nest and animate, and samples either its own {@code skin} or, when that is null, the 64x32 sheet.
 */
public record DynamicArmorGeometry(List<DynamicArmorGeometryPart> parts, DynamicRig rig, DynamicBlockTexture skin) {
	public static final int MAX_PARTS = 32;

	public DynamicArmorGeometry {
		parts = List.copyOf(parts == null ? List.of() : parts);
		if (rig != null) {
			if (!parts.isEmpty()) throw new IllegalArgumentException("Armor geometry uses either parts or a rig, not both");
		} else {
			if (skin != null) throw new IllegalArgumentException("Only rig armor geometry may carry its own skin");
			if (parts.isEmpty() || parts.size() > MAX_PARTS) {
				throw new IllegalArgumentException("Authored armor geometry requires 1-32 cuboid parts");
			}
			Set<String> ids = new HashSet<>();
			for (DynamicArmorGeometryPart part : parts) {
				if (!ids.add(part.id())) throw new IllegalArgumentException("Duplicate armor geometry part ID: " + part.id());
			}
		}
	}

	public DynamicArmorGeometry(List<DynamicArmorGeometryPart> parts) {
		this(parts, null, null);
	}

	/** Format 2: rig bones on anchors; {@code skin} may be null to sample the 64x32 equipped sheet. */
	public static DynamicArmorGeometry rig(DynamicRig rig, DynamicBlockTexture skin) {
		if (rig == null) throw new IllegalArgumentException("Rig armor geometry requires a rig");
		return new DynamicArmorGeometry(List.of(), rig, skin);
	}

	public int textureWidth() {
		return skin == null ? DynamicArmorDisplayTextureSpec.WIDTH : skin.texture().width();
	}

	public int textureHeight() {
		return skin == null ? DynamicArmorDisplayTextureSpec.HEIGHT : skin.texture().height();
	}

	public void validateFor(DynamicArmorSlot slot) {
		if (rig != null) {
			rig.validateForArmor(slot, textureWidth(), textureHeight());
			return;
		}
		for (DynamicArmorGeometryPart part : parts) {
			if (!part.anchor().isAvailableTo(slot)) {
				throw new IllegalArgumentException("Armor geometry part '" + part.id() + "' uses anchor "
						+ part.anchor().serializedName() + " outside the " + slot.serializedName() + " equipment slot");
			}
		}
	}
}
