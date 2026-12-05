package com.yeyito.littlechemistry.content;

import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Entity capabilities the model was missing: generated drops and fuels, richer rig inputs, more states. */
final class DynamicEntityAuditTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void entitiesMayDropGeneratedContentIncludingThemselves() {
		DynamicEntityDrop self = new DynamicEntityDrop(Identifier.parse("little_chemistry:tempo_capstan"), 1, 1, 1.0);
		assertTrue(self.generated());
		DynamicEntityDrop bone = new DynamicEntityDrop(Identifier.parse("minecraft:bone"), 0, 2, 0.5);
		assertFalse(bone.generated());
	}

	@Test
	void vehiclesMayBurnGeneratedFuel() {
		DynamicVehicleSpec spec = DynamicVehicleSpec.ground(12, 6, 90).withFuel(400, 2,
				Map.of("little_chemistry:bottled_water_gas", 120.0, "minecraft:coal", 40.0));
		assertTrue(DynamicVehicleFuel.generated(Identifier.parse("little_chemistry:bottled_water_gas")));
		assertFalse(DynamicVehicleFuel.generated(Identifier.parse("minecraft:coal")));
		assertEquals(120.0, spec.fuel().items().get(Identifier.parse("little_chemistry:bottled_water_gas")));
	}

	@Test
	void entityRigsReadAggressionAndTimeOfDayAndSixteenStates() {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("body", null).pivot(0, 12, 0).texOffs(0, 0).addBox(-4, -4, -4, 8, 8, 8);
		rig.bone("arms", "body").pivot(0, 0, 0).texOffs(0, 16).addBox(-1, -1, -1, 2, 2, 2);
		rig.rotate("arms", "aggressive * -90", null, null)
				.scale("body", "day_time > 0.25 && day_time < 0.75 ? 1.1 : 1", null, null);
		for (int index = 0; index < DynamicRig.MAX_STATES; index++) rig.state("s" + index);
		rig.build().validateForEntity(64, 64);

		DynamicRigBuilder tooMany = new DynamicRigBuilder();
		tooMany.bone("body", null).texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1);
		for (int index = 0; index <= DynamicRig.MAX_STATES; index++) tooMany.state("s" + index);
		assertThrows(IllegalArgumentException.class, tooMany::build);
		assertEquals(16, DynamicRig.MAX_STATES);
	}
}
