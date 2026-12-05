package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.*;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Rarity;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

final class TransportFixtures {
	static final String HASH = "a".repeat(64);

	private TransportFixtures() {
	}

	static Map<Direction, DynamicBlockModelFace> faces() {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("metal", null));
		return faces;
	}

	static DynamicTextureSpec texture() {
		return new DynamicTextureSpec(List.of("00000000", "808080FF"), Collections.nCopies(16, "1111111111111111"));
	}

	static DynamicBlockModelElement box(float x0, float y0, float z0, float x1, float y1, float z1) {
		return new DynamicBlockModelElement(x0, y0, z0, x1, y1, z1, true, faces());
	}

	static DynamicBlockModel model(DynamicBlockModelElement... elements) {
		return new DynamicBlockModel(List.of(new DynamicBlockTexture("metal", HASH, texture())), "metal", faces(),
				List.of(elements));
	}

	static DynamicBlockProperties block(DynamicBlockShape shape, boolean directional) {
		return new DynamicBlockProperties(DynamicMaterial.METAL, 2.0F, DynamicTool.PICKAXE, false, shape, directional,
				Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT, null);
	}

	static DynamicBlockConnections pipeConnections() {
		return DynamicBlockConnections.to().sides(DynamicConnectionSides.ALL).arm(box(6, 6, 0, 10, 10, 6));
	}

	static DynamicContentDefinition definition(String name, DynamicBlockModel model, DynamicBlockProperties block,
			DynamicBlockConnections connections, DynamicTransportSpec transport, String behavior) {
		return new DynamicContentDefinition(DynamicContentType.BLOCK, name, "Test " + name, "A test block.",
				DynamicRarity.COMMON, 1L, HASH, texture(), null, null, block, null, null,
				behavior == null ? DynamicBehaviorSource.completeLegacySource(null) : behavior, model, List.of(), null,
				null, null, DynamicItemVisuals.NONE, null, null, null,
				com.yeyito.littlechemistry.content.DynamicItemComponents.NONE, null, java.util.List.of(), null, null, null, null,
				null, connections, transport);
	}
}
