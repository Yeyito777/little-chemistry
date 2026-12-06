package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.ai.generation.GenerationJob;
import com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A journaled recipe job reads back as the same job: same signature, same locked places. */
final class RecipeJobCodecTest {
	private static DynamicOps<JsonElement> ops;

	@TempDir
	Path directory;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.OAK_PLANKS, Items.STICK, Items.IRON_INGOT, Items.RAW_IRON, Items.COBBLESTONE)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
		ops = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)
				.createSerializationContext(JsonOps.INSTANCE);
	}

	/** Through the journal's own JSON text, as a restart reads it. */
	private static com.google.gson.JsonObject reread(com.google.gson.JsonObject encoded) {
		return JsonParser.parseString(encoded.toString()).getAsJsonObject();
	}

	@Test
	void signaturesSurviveTheJournal() {
		RecipeSignature crafting = new RecipeSignature(2, 2, List.of(new ItemStack(Items.OAK_PLANKS),
				ItemStack.EMPTY, new ItemStack(Items.STICK), new ItemStack(Items.IRON_INGOT)));
		assertEquals(crafting, RecipeJobCodec.crafting(ops, reread(RecipeJobCodec.crafting(ops, crafting))));

		SmeltingRecipeSignature smelting = new SmeltingRecipeSignature(new ItemStack(Items.RAW_IRON));
		assertEquals(smelting, RecipeJobCodec.smelting(ops, reread(RecipeJobCodec.smelting(ops, smelting))));

		WorkstationRecipeSignature workstation = new WorkstationRecipeSignature("stone_press", "press", "fine",
				List.of(new WorkstationRecipeSignature.Ingredient("input", new ItemStack(Items.COBBLESTONE), 3,
								WorkstationRecipeRequest.IngredientUse.CONSUME),
						new WorkstationRecipeSignature.Ingredient("tool", new ItemStack(Items.IRON_INGOT), 1,
								WorkstationRecipeRequest.IngredientUse.KEEP)));
		assertEquals(workstation, RecipeJobCodec.workstation(ops, reread(RecipeJobCodec.workstation(ops, workstation))));

		StationSignature station = new StationSignature(VanillaStation.STONECUTTER,
				List.of(new ItemStack(Items.COBBLESTONE)));
		assertEquals(station, RecipeJobCodec.station(ops, reread(RecipeJobCodec.station(ops, station))));
	}

	@Test
	void lockedPlacesSurviveTheJournal() {
		var place = reread(RecipeJobCodec.place(Level.NETHER, 123456789L));
		assertEquals(Level.NETHER, RecipeJobCodec.dimension(place));
		assertEquals(123456789L, RecipeJobCodec.pos(place));
		UUID table = UUID.randomUUID();
		assertEquals(table.toString(), reread(RecipeJobCodec.portable(table)).get("portable").getAsString());
	}

	@Test
	void aJobWhoseResultArrivedButWasNeverCompletedIsCaughtByTheSecondSweep() throws Exception {
		AtomicInteger sweeps = new AtomicInteger();
		CompletableFuture<String> running = new CompletableFuture<>();
		assertFalse(RecipeJobSweep.stale(running, null, sweeps::incrementAndGet, () -> sweeps.set(0)));

		CompletableFuture<String> done = CompletableFuture.completedFuture("result");
		assertFalse(RecipeJobSweep.stale(done, null, sweeps::incrementAndGet, () -> sweeps.set(0)));
		assertTrue(RecipeJobSweep.stale(done, null, sweeps::incrementAndGet, () -> sweeps.set(0)));

		// A suspended job (server stopping) is never completed by the sweep.
		GenerationJob journal = GenerationJob.create(directory, "crafting", null, null, List.of());
		journal.suspend();
		sweeps.set(5);
		assertFalse(RecipeJobSweep.stale(done, journal, sweeps::incrementAndGet, () -> sweeps.set(0)));
		assertEquals(0, sweeps.get());

		CompletableFuture<RecipeGenerationAgentResult> failed = CompletableFuture.failedFuture(
				new IllegalStateException("boom"));
		assertInstanceOf(IllegalStateException.class, RecipeJobSweep.failureOf(failed));
		assertNull(RecipeJobSweep.failureOf(done));
	}

	private record RecipeGenerationAgentResult() {
	}
}
