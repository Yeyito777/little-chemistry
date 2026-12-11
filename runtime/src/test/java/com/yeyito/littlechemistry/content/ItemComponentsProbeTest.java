package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.transport.DynamicFluidTank;
import com.yeyito.littlechemistry.transport.DynamicPortMode;
import com.yeyito.littlechemistry.transport.DynamicPortSide;
import com.yeyito.littlechemistry.transport.DynamicTransportMedium;
import com.yeyito.littlechemistry.transport.DynamicTransportPort;
import com.yeyito.littlechemistry.transport.DynamicTransportSpec;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The stack probe of verify's item component check is made from the whole spec, not a subset of it. */
class ItemComponentsProbeTest {
	private static final String TICK_BEHAVIOR = "public final class GeneratedBehaviorImpl implements "
			+ "com.yeyito.littlechemistry.behavior.TransportTickBehavior {\n"
			+ "    public GeneratedBehaviorImpl() {}\n"
			+ "    @Override public void transportTick(com.yeyito.littlechemistry.behavior.DynamicTransportContext context) {}\n"
			+ "}";

	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void transportTickBlockWithComponentsKeepsItsTransportInTheProbe() throws Exception {
		DynamicTextureSpec texture = new DynamicTextureSpec(List.of("00000000", "808080FF"),
				Collections.nCopies(16, "1111111111111111"));
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace("metal", null));
		DynamicBlockModel model = new DynamicBlockModel(List.of(new DynamicBlockTexture("metal",
				DynamicTextureAsset.sha256(texture.renderPng()), texture)),
				"metal", faces, List.of(new DynamicBlockModelElement(1, 0, 1, 15, 12, 15, true, faces)));
		DynamicBlockProperties block = new DynamicBlockProperties(DynamicMaterial.METAL, 2.0F, DynamicTool.PICKAXE, false,
				DynamicBlockShape.CUSTOM, true, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT, null);
		DynamicTransportSpec trough = DynamicTransportSpec.machine(null, DynamicFluidTank.of(4000).accepting("water"),
				DynamicTransportPort.of(DynamicTransportMedium.FLUID, DynamicPortSide.UP, DynamicPortMode.IN));
		// A quenching trough: a tank ticked by TransportTickBehavior, plus a native item component. The probe used to
		// drop the transport, so verify failed with "TransportTickBehavior needs a DynamicTransportSpec with a buffer".
		GeneratedContentSpec spec = new GeneratedContentSpec(texture, block, null, null, null, TICK_BEHAVIOR, model,
				DynamicRarity.COMMON, "A trough.", List.of(), null, null, null, DynamicItemVisuals.NONE, null, null, null,
				DynamicItemComponents.NONE, null, List.of(), null, null, null, null, null, null, trough, null, null, null,
				null, null, null, null);
		DynamicContentDefinition probe = DynamicItemComponentsCheck.probeDefinition(DynamicContentType.BLOCK, spec);
		assertEquals(trough, probe.transport());
	}
}
