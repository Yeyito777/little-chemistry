package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.HostSpec;
import com.yeyito.littlechemistry.host.RuntimeTestHosts;
import com.yeyito.littlechemistry.npc.DynamicNpcSpecTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Quests of content whose host does not offer QUESTS are ignored; the rest of its progression still applies. */
class QuestCapabilityGateTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@AfterEach
	void forgetHosts() {
		RuntimeTestHosts.reset();
		ProgressionIndex.rebind(List.of());
	}

	static DynamicContentDefinition withProgression(DynamicContentDefinition base, DynamicProgressionSpec progression) {
		return new DynamicContentDefinition(base.type(), base.name(), base.displayName(), base.description(),
				base.rarityTier(), base.textureSeed(), base.textureHash(), base.texture(), base.armorDisplayTextureHash(),
				base.armorDisplayTexture(), base.block(), base.item(), base.armor(), base.behaviorSource(),
				base.blockModel(), base.customParticles(), base.workstation(), base.entity(), base.entityModel(),
				base.itemVisuals(), base.storage(), base.armorGeometry(), base.fluid(), base.components(), base.alchemy(),
				base.sounds(), base.playerForm(), base.abilities(), base.enchantment(), base.worldgen(), base.renderFx(),
				base.connections(), base.transport(), base.fx(), base.weather(), base.screens(), progression,
				base.dimension(), base.art(), base.npc(), base.host());
	}

	@Test
	void questsAreIndexedOnlyWhenOffered() {
		DynamicProgressionSpec spec = DynamicProgressionSpec.create()
				.advancement(DynamicAdvancement.of("first_cut", "First Cut", "Meet the smith")
						.when(DynamicObjective.obtain("minecraft:emerald", 1)))
				.advancement(DynamicAdvancement.of("master", "Master Cutter", "Finish the work").withParent("first_cut"))
				.quest(DynamicQuest.of("apprentice", "The Apprentice", "Bring four amethyst shards.")
						.objective(DynamicObjective.obtain("minecraft:amethyst_shard", 4)))
				.quest(DynamicQuest.of("journeyman", "Journeyman", "See a village.").requires("apprentice")
						.objective(DynamicObjective.visitStructure("minecraft:village_plains")).withAdvancement("master"));
		DynamicContentDefinition gems = withProgression(DynamicNpcSpecTest.entity(null), spec);
		ProgressionIndex.rebind(List.of(gems));
		assertEquals(2, ProgressionIndex.current().quests().size());
		assertEquals(2, ProgressionIndex.current().advancements().size());
		assertTrue(ProgressionDescriptions.summary(gems.progression(), gems.name()).stream()
				.anyMatch(line -> line.startsWith("quest ")));

		EnumSet<Capability> noQuests = EnumSet.allOf(Capability.class);
		noQuests.remove(Capability.QUESTS);
		RuntimeTestHosts.register(HostSpec.builder("little_chemistry").capabilities(noQuests).build());
		ProgressionIndex.rebind(List.of(gems.withHost("little_chemistry")));
		assertEquals(0, ProgressionIndex.current().quests().size());
		assertEquals(2, ProgressionIndex.current().advancements().size(), "advancements still apply");
		assertTrue(ProgressionDescriptions.summary(gems.progression(), gems.name()).stream()
				.noneMatch(line -> line.startsWith("quest ")));
		assertTrue(ProgressionDescriptions.summary(gems.progression(), gems.name()).stream()
				.anyMatch(line -> line.startsWith("advancement ")));
	}
}
