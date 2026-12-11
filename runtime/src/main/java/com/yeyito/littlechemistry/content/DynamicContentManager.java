package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.behavior.DynamicBehavior;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.ai.generation.GenerationWorkspace;
import com.yeyito.littlechemistry.network.DynamicAssetPayload;
import com.yeyito.littlechemistry.network.DynamicContentResyncPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

public final class DynamicContentManager {
	private static final Logger LOGGER = LoggerFactory.getLogger(DynamicContentManager.class);
	private static final SecureRandom RANDOM = new SecureRandom();
	private static final ExecutorService ASSET_IO = Executors.newVirtualThreadPerTaskExecutor();
	private static final Pattern CATALOG_BACKUP_NAME = Pattern.compile(
			"dynamic-content\\.format-(\\d+)\\.backup\\.json");
	private static volatile DynamicContentManager active;

	private final MinecraftServer server;
	private final Path dataFile;
	private final UUID serverId;
	private long revision;
	private final List<DynamicContentDefinition> definitions;
	private final Map<String, Path> assets = new HashMap<>();
	private final DynamicContentJournal journal;
	private final DynamicContentCatalogWriter writer;
	private final DynamicContentSync sync;

	private DynamicContentManager(MinecraftServer server, Path dataFile, DynamicContentJournal journal, UUID serverId,
			long revision, List<DynamicContentDefinition> definitions) throws IOException {
		this.server = server;
		this.dataFile = dataFile;
		this.journal = journal;
		this.serverId = serverId;
		this.revision = revision;
		this.definitions = new ArrayList<>(definitions);
		for (DynamicContentDefinition definition : definitions) {
			try {
				ensureAsset(definition);
			} catch (IOException error) {
				throw new IllegalStateException("Could not rebuild texture for " + definition.name(), error);
			}
		}
		this.writer = new DynamicContentCatalogWriter(dataFile,
				(savedRevision, savedDefinitions) -> DynamicContentJson.encode(serverId, savedRevision, savedDefinitions),
				journal::deleteThrough);
		this.sync = new DynamicContentSync(server, serverId, revision, definitions);
	}

	public static void start(MinecraftServer server) {
		Path dataFile = RuntimeStorage.worldRoot(server)
				.resolve("dynamic-content.json");
		DynamicContentJournal journal = new DynamicContentJournal(dataFile.resolveSibling("dynamic-content.journal"));
		try {
			long startNanos = System.nanoTime();
			long decodedNanos = startNanos;
			DynamicContentManager manager;
			Map<String, Set<String>> recoveryDefinitionDigests;
			// The file already says exactly what would be written: same format, no journal commits on top of it.
			boolean unchangedOnDisk = false;
			String rewriteReason = "new catalog";
			if (Files.isRegularFile(dataFile)) {
				DynamicContentJson.Decoded decoded = loadCompatibleCatalog(dataFile);
				decodedNanos = System.nanoTime();
				if (decoded.format() < DynamicContentJson.CURRENT_FORMAT) {
					backupLegacyCatalog(dataFile, decoded.format());
				}
				Replayed replayed = replayJournal(journal, decoded.serverId(), decoded.revision(), decoded.definitions());
				manager = new DynamicContentManager(server, dataFile, journal, decoded.serverId(), replayed.revision(),
						replayed.definitions());
				recoveryDefinitionDigests = decoded.recoveryDefinitionDigests();
				unchangedOnDisk = decoded.format() == DynamicContentJson.CURRENT_FORMAT
						&& replayed.revision() == decoded.revision() && recoveryDefinitionDigests.isEmpty();
				rewriteReason = decoded.format() != DynamicContentJson.CURRENT_FORMAT
						? "format " + decoded.format() + " upgraded"
						: replayed.revision() != decoded.revision()
								? "journal revisions " + decoded.revision() + ".." + replayed.revision() + " folded in"
								: recoveryDefinitionDigests.size() + " definitions re-encode differently, e.g. "
										+ recoveryDefinitionDigests.keySet().stream().sorted().limit(3).toList();
				// (A restored migration backup is always an older format, so it is never "unchanged".)
			} else {
				if (!journal.entries().isEmpty()) {
					Path setAside = journal.quarantine(journal.entries());
					LOGGER.error("Found a dynamic content journal without its catalog; set it aside at {}", setAside);
				}
				manager = new DynamicContentManager(server, dataFile, journal, UUID.randomUUID(), 0, List.of());
				recoveryDefinitionDigests = Map.of();
			}
			try {
				// Recover committed authored source before rewriting a catalog whose old canonical digest may be needed to
				// recognize that source. A crash after recovery is safe; the old catalog can simply be decoded again.
				GenerationWorkspace.initialize(manager.generationWorkspaceRoot(), manager.definitions,
						recoveryDefinitionDigests);
			} catch (IOException sourceFailure) {
				if (!recoveryDefinitionDigests.isEmpty()) {
					throw new IOException("Could not recover generated source before catalog migration", sourceFailure);
				}
				Engine.LOGGER.warn("Could not initialize this world's generation source workspace", sourceFailure);
			}
			long assetsNanos = System.nanoTime();
			if (unchangedOnDisk) {
				// Rewriting an identical 20+ MB catalog cost seconds of every start on the server thread.
				manager.writer.alreadyOnDisk(manager.revision);
				journal.deleteThrough(manager.revision);
			} else {
				manager.saveNow(); // Also upgrades legacy slot-based catalogs to the virtual format, and retires the journal.
			}
			journal.tidy();
			LOGGER.info("Catalog load: decode {} ms, assets and source {} ms, save {} ({} ms)",
					(decodedNanos - startNanos) / 1_000_000, (assetsNanos - decodedNanos) / 1_000_000,
					unchangedOnDisk ? "skipped, unchanged" : "written: " + rewriteReason,
					(System.nanoTime() - assetsNanos) / 1_000_000);
			active = manager;
			DynamicContentCatalog.replace(manager.definitions);
			DynamicBehaviorRegistry.replace(manager.definitions);
			Engine.LOGGER.info("Loaded {} dynamic Little Chemistry entries", manager.definitions.size());
		} catch (Exception error) {
			throw new IllegalStateException("Could not load Little Chemistry dynamic content", error);
		}
	}

	/**
	 * Reads the current catalog, falling back to the newest compatible migration backup when another development build
	 * already rewrote the world to an unsupported schema. The unsupported catalog is archived before the normal save
	 * restores this version's format, so no rollback silently destroys the only copy of that data.
	 */
	static DynamicContentJson.Decoded loadCompatibleCatalog(Path dataFile) throws IOException {
		byte[] bytes = Files.readAllBytes(dataFile);
		final int storedFormat;
		try {
			storedFormat = DynamicContentJson.storedFormat(bytes);
		} catch (RuntimeException invalid) {
			throw new IOException("Could not read the dynamic content catalog format", invalid);
		}
		if (DynamicContentJson.isSupportedFormat(storedFormat)) {
			return DynamicContentJson.decode(bytes);
		}

		CatalogBackup backup = newestCompatibleBackup(dataFile);
		if (backup == null) {
			throw new IOException("Dynamic content format " + storedFormat + " is unsupported by this build (current format "
					+ DynamicContentJson.CURRENT_FORMAT + ") and no compatible migration backup exists");
		}
		DynamicContentJson.Decoded restored;
		try {
			restored = DynamicContentJson.decode(Files.readAllBytes(backup.path()));
		} catch (RuntimeException invalid) {
			throw new IOException("Could not read compatible dynamic content backup " + backup.path(), invalid);
		}
		if (restored.format() != backup.format()) {
			throw new IOException("Dynamic content backup format does not match its filename: " + backup.path());
		}

		Path newerArchive = archiveNewerCatalog(dataFile, bytes, storedFormat);
		LOGGER.warn(
				"Dynamic content format {} is unsupported by this build (current format {}); restoring compatible backup {} and preserving the unsupported catalog at {}",
				storedFormat, DynamicContentJson.CURRENT_FORMAT, backup.path(), newerArchive);
		return restored;
	}

	private static Path archiveNewerCatalog(Path dataFile, byte[] bytes, int storedFormat) throws IOException {
		String baseName = "dynamic-content.format-" + storedFormat + ".pre-v3.5-revert";
		Path archive = dataFile.resolveSibling(baseName + ".json");
		if (Files.isRegularFile(archive) && Arrays.equals(bytes, Files.readAllBytes(archive))) return archive;
		if (Files.exists(archive)) {
			do {
				archive = dataFile.resolveSibling(baseName + "-" + UUID.randomUUID() + ".json");
			} while (Files.exists(archive));
		}

		Path temporary = archive.resolveSibling(archive.getFileName() + ".tmp-" + UUID.randomUUID());
		Files.write(temporary, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, StandardOpenOption.DSYNC);
		try {
			try {
				Files.move(temporary, archive, StandardCopyOption.ATOMIC_MOVE);
			} catch (AtomicMoveNotSupportedException ignored) {
				Files.move(temporary, archive);
			}
		} finally {
			Files.deleteIfExists(temporary);
		}
		return archive;
	}

	private static CatalogBackup newestCompatibleBackup(Path dataFile) throws IOException {
		Path directory = dataFile.getParent();
		if (directory == null || !Files.isDirectory(directory)) return null;
		CatalogBackup newest = null;
		try (var paths = Files.list(directory)) {
			for (Path candidate : paths.filter(Files::isRegularFile).toList()) {
				var matcher = CATALOG_BACKUP_NAME.matcher(candidate.getFileName().toString());
				if (!matcher.matches()) continue;
				int format;
				try {
					format = Integer.parseInt(matcher.group(1));
				} catch (NumberFormatException ignored) {
					continue;
				}
				if (!DynamicContentJson.isSupportedFormat(format)) continue;
				if (newest == null || format > newest.format()) newest = new CatalogBackup(candidate, format);
			}
		}
		return newest;
	}

	/**
	 * Applies journaled commits newer than the catalog file in order. An entry that does not follow (or cannot be read)
	 * ends the replay: it and every later entry are set aside rather than applied out of order.
	 */
	static Replayed replayJournal(DynamicContentJournal journal, UUID serverId, long revision,
			List<DynamicContentDefinition> definitions) throws IOException {
		List<DynamicContentJournal.Entry> entries = journal.entries();
		int applied = 0;
		for (int index = 0; index < entries.size(); index++) {
			DynamicContentJournal.Entry entry = entries.get(index);
			if (entry.revision() <= revision) continue; // Already in the catalog; pruned after the startup save.
			try {
				DynamicContentJson.Delta delta = DynamicContentJson.decodeDelta(entry.read());
				if (!delta.serverId().equals(serverId) || delta.baseRevision() != revision
						|| delta.revision() != entry.revision()) {
					throw new IOException("Journal entry " + entry.revision() + " does not follow catalog revision " + revision);
				}
				definitions = delta.applyTo(definitions);
				revision = delta.revision();
				applied++;
			} catch (IOException | RuntimeException invalid) {
				Path setAside = journal.quarantine(entries.subList(index, entries.size()));
				LOGGER.error("Could not replay dynamic content journal entry {}; it and later entries were set aside at {}",
						entry.revision(), setAside, invalid);
				break;
			}
		}
		if (applied > 0) {
			LOGGER.info("Recovered {} dynamic content commits from the journal (now revision {})",
					applied, revision);
		}
		return new Replayed(revision, definitions);
	}

	record Replayed(long revision, List<DynamicContentDefinition> definitions) {
	}

	public static void stop(MinecraftServer server) {
		DynamicContentManager manager = active;
		if (manager != null && manager.server == server) {
			GenerationWorkspace.discardPendingForWorld(manager.generationWorkspaceRoot());
			active = null;
			manager.sync.close();
			manager.writer.close();
			if (manager.writer.durableRevision() >= manager.revision) manager.journal.tidy();
			DynamicContentCatalog.clear();
			DynamicBehaviorRegistry.clear();
		}
	}

	public static DynamicContentManager active() {
		return active;
	}

	public boolean belongsTo(MinecraftServer candidate) {
		return server == candidate;
	}

	/** Persistent real source tree used by the generalist coding agent for this world. */
	public Path generationWorkspaceRoot() {
		return dataFile.getParent().resolve("generation-workspace");
	}

	public DynamicContentDefinition createGenerated(DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			String requestedName, GeneratedContentSpec generated) throws IOException {
		return createGenerated(type, requestedArmorSlot, requestedName, generated, Engine.NAMESPACE);
	}

	/** Commits verified generated content owned by runtime host {@code host} (its namespace). */
	public DynamicContentDefinition createGenerated(DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			String requestedName, GeneratedContentSpec generated, String host) throws IOException {
		try {
			return createGeneratedChecked(type, requestedArmorSlot, requestedName, generated, host);
		} catch (IOException | RuntimeException failure) {
			GenerationWorkspace.discardPending(generated);
			throw failure;
		}
	}

	private DynamicContentDefinition createGeneratedChecked(DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			String requestedName, GeneratedContentSpec generated, String host) throws IOException {
		String displayName = normalizeDisplayName(requestedName);
		String name = normalizeIdentifier(displayName);
		if (definitions.stream().anyMatch(definition -> definition.name().equals(name))) {
			throw new IllegalArgumentException("Dynamic content named '" + name + "' already exists.");
		}
		// The same path generation verify runs (GeneratedDefinitions.check), so a verified spec commits.
		GeneratedDefinitions.validateRequest(type, requestedArmorSlot, generated, name, definitions);
		GeneratedDefinitions.Assets assets = GeneratedDefinitions.assets(generated);
		// Verification already compiled this exact source on the generation worker. Reusing that artifact avoids a
		// multi-second ECJ/classpath scan on the Minecraft server thread when an AI job completes.
		DynamicBehaviorCompiler.Compiled compiledBehavior = GenerationWorkspace.preparedBehavior(generated);
		if (compiledBehavior == null) {
			compiledBehavior = DynamicBehaviorRegistry.compile(generated.behaviorSource());
		}
		DynamicBehavior behavior = compiledBehavior.instantiate();
		String behaviorSource = compiledBehavior.source();
		long textureSeed = RANDOM.nextLong();
		// Built once without reserving carriers first: a definition that cannot be built must not use up released slots.
		GeneratedDefinitions.build(type, displayName, generated, behaviorSource, textureSeed, assets,
				GeneratedDefinitions.dryRun(definitions));
		DynamicContentDefinition definition = GeneratedDefinitions.build(type, displayName, generated, behaviorSource,
				textureSeed, assets, commitSlots()).withHost(host);
		Map<String, byte[]> textureAssets = assets.textures();
		byte[] armorDisplayTextureBytes = assets.armorDisplayTextureBytes();
		GenerationWorkspace.bindPending(generated, definition);
		DynamicContentDefinition committed = commit(
				definition, textureAssets, armorDisplayTextureBytes, compiledBehavior, behavior);
		try {
			GenerationWorkspace.commitPending(generated, committed);
		} catch (IOException sourceFailure) {
			Engine.LOGGER.warn("Could not publish verified world source for {}", committed.name(), sourceFailure);
		}
		return committed;
	}

	/**
	 * What committing this verified spec under {@code displayName} would fail on right now, or null; changes nothing.
	 * Server thread: it checks against the live catalog exactly as {@link #createGenerated} will.
	 */
	public String commitProblem(DynamicContentType type, DynamicArmorSlot requestedArmorSlot, String displayName,
			GeneratedContentSpec generated) {
		try {
			GeneratedDefinitions.check(type, GeneratedDefinitions.armorSlot(requestedArmorSlot, generated), displayName,
					generated, definitions);
			return null;
		} catch (IOException | RuntimeException problem) {
			Throwable root = problem;
			while (root.getCause() != null) root = root.getCause();
			String message = root.getMessage();
			return message == null || message.isBlank() ? root.getClass().getSimpleName() : message;
		}
	}

	private Path fluidSlotsFile() {
		return dataFile.resolveSibling("fluid-slots.txt");
	}

	/** Binds a committed definition's carriers, consuming released slots oldest-first. */
	private GeneratedDefinitions.Slots commitSlots() {
		return new GeneratedDefinitions.Slots() {
			@Override
			public DynamicBlockProperties block(String name, DynamicBlockProperties block) throws IOException {
				return com.yeyito.littlechemistry.plain.PlainSlots.assign(name, block, definitions,
						dataFile.resolveSibling(com.yeyito.littlechemistry.plain.PlainSlots.FILE));
			}

			@Override
			public DynamicFluidSpec fluid(DynamicFluidSpec fluid) throws IOException {
				return assignFluidSlot(fluid);
			}

			@Override
			public DynamicAlchemy alchemy(DynamicAlchemy alchemy) throws IOException {
				return assignAlchemySlots(alchemy);
			}

			@Override
			public DynamicEnchantmentSpec enchantment(DynamicEnchantmentSpec enchantment) throws IOException {
				return com.yeyito.littlechemistry.enchantment.DynamicEnchantmentSlots.assign(definitions,
						dataFile.resolveSibling(com.yeyito.littlechemistry.enchantment.DynamicEnchantmentSlots.FILE),
						enchantment);
			}

			@Override
			public com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen(
					com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec worldgen, DynamicContentType type,
					DynamicBlockProperties block, boolean workstationOrStorage) throws IOException {
				return com.yeyito.littlechemistry.worldgen.NaturalSlots.assign(worldgen, type, block, workstationOrStorage,
						definitions, dataFile.resolveSibling("natural-slots.txt"));
			}

			@Override
			public com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension(
					com.yeyito.littlechemistry.dimension.DynamicDimensionSpec dimension) throws IOException {
				return com.yeyito.littlechemistry.dimension.RealmSlots.assign(dimension, definitions,
						dataFile.resolveSibling(com.yeyito.littlechemistry.dimension.RealmSlots.FILE));
			}

			@Override
			public com.yeyito.littlechemistry.art.DynamicArtSpec art(com.yeyito.littlechemistry.art.DynamicArtSpec art)
					throws IOException {
				return com.yeyito.littlechemistry.art.DynamicArtSlots.assign(definitions, dataFile.getParent(), art);
			}
		};
	}

	/** Binds a new fluid to a free carrier, never-used carriers first. */
	private DynamicFluidSpec assignFluidSlot(DynamicFluidSpec fluid) throws IOException {
		if (fluid == null) return null;
		List<Integer> released = DynamicFluidSlots.readReleased(fluidSlotsFile());
		int slot = DynamicFluidSlots.choose(definitions, released);
		if (slot < 0) {
			throw new IllegalArgumentException(GeneratedDefinitions.fluidsFull());
		}
		if (released.remove(Integer.valueOf(slot))) DynamicFluidSlots.writeReleased(fluidSlotsFile(), released);
		return fluid.withSlot(slot);
	}

	/** Binds new effects and potions to free carriers, never-used carriers first. */
	private DynamicAlchemy assignAlchemySlots(DynamicAlchemy alchemy) throws IOException {
		if (alchemy == null || alchemy.isEmpty()) return null;
		List<Integer> effectSlots = takeAlchemySlots(DynamicAlchemySlots.Pool.EFFECT, alchemy.effects().size());
		List<Integer> potionSlots = takeAlchemySlots(DynamicAlchemySlots.Pool.POTION, alchemy.potions().size());
		return alchemy.withSlots(effectSlots, potionSlots);
	}

	private List<Integer> takeAlchemySlots(DynamicAlchemySlots.Pool pool, int count) throws IOException {
		if (count == 0) return List.of();
		Path file = dataFile.resolveSibling(pool.file());
		List<Integer> released = DynamicAlchemySlots.readReleased(file, pool);
		List<Integer> slots = DynamicAlchemySlots.choose(definitions, pool, released, count);
		if (slots == null) {
			throw new IllegalArgumentException(GeneratedDefinitions.alchemyFull(pool, count));
		}
		if (released.removeAll(slots)) DynamicAlchemySlots.writeReleased(file, released);
		return slots;
	}

	/** Free effect or potion carriers left in this world. */
	public int freeAlchemySlots(DynamicAlchemySlots.Pool pool) {
		return DynamicAlchemySlots.free(definitions, pool);
	}

	/** Free fluid carriers left in this world. */
	public int freeFluidSlots() {
		return DynamicFluidSpec.SLOTS - DynamicFluidSlots.used(definitions).size();
	}

	public DynamicContentDefinition createGenerated(DynamicContentType type, String requestedName,
			GeneratedContentSpec generated) throws IOException {
		return createGenerated(type, generated.armor() == null ? null : generated.armor().slot(), requestedName, generated);
	}

	private DynamicContentDefinition commit(DynamicContentDefinition definition, Map<String, byte[]> textureAssets,
			byte[] armorDisplayTextureBytes,
			DynamicBehaviorCompiler.Compiled compiledBehavior, DynamicBehavior behavior) throws IOException {
		long started = System.nanoTime();
		List<DynamicContentDefinition> updatedDefinitions = new ArrayList<>(definitions);
		updatedDefinitions.add(definition);
		DynamicContentSync.Delta delta = sync.prepare(revision + 1, List.of(definition), List.of());
		for (var asset : textureAssets.entrySet()) storeAsset(asset.getKey(), asset.getValue());
		if (armorDisplayTextureBytes != null) {
			storeAsset(definition.armorDisplayTextureHash(), armorDisplayTextureBytes);
		}
		persist(delta, updatedDefinitions);
		DynamicContentCatalog.replace(definitions);
		DynamicBehaviorRegistry.install(definition.name(), compiledBehavior, behavior);
		sync.published(delta, definitions);
		logCommit("Added " + definition.name(), started);
		try {
			GenerationWorkspace.exportDefinition(generationWorkspaceRoot(), definition);
		} catch (IOException sourceFailure) {
			Engine.LOGGER.warn("Could not update world generation source for {}", definition.name(), sourceFailure);
		}
		return definition;
	}

	/**
	 * Publishes a repaired behavior for existing content in place: same identity, stacks, blocks, and entities; the new
	 * behavior (and any live feature) replaces the old one on the server and every client without a reload.
	 */
	public synchronized DynamicContentDefinition replaceBehavior(String name, DynamicBehaviorCompiler.Compiled compiled)
			throws IOException {
		int index = -1;
		for (int candidate = 0; candidate < definitions.size(); candidate++) {
			if (definitions.get(candidate).name().equals(name)) index = candidate;
		}
		if (index < 0) throw new IOException("No generated content named " + name);
		DynamicContentDefinition updated = definitions.get(index).withBehaviorSource(compiled.source());
		DynamicBehavior behavior = compiled.instantiate();
		long started = System.nanoTime();
		List<DynamicContentDefinition> updatedDefinitions = new ArrayList<>(definitions);
		updatedDefinitions.set(index, updated);
		DynamicContentSync.Delta delta = sync.prepare(revision + 1, List.of(updated), List.of());
		persist(delta, updatedDefinitions);
		DynamicContentCatalog.replace(definitions);
		DynamicBehaviorRegistry.install(name, compiled, behavior);
		sync.published(delta, definitions);
		logCommit("Replaced the behavior of " + name, started);
		try {
			GenerationWorkspace.exportDefinition(generationWorkspaceRoot(), updated);
		} catch (IOException sourceFailure) {
			Engine.LOGGER.warn("Could not update world generation source for {}", name, sourceFailure);
		}
		return updated;
	}

	/**
	 * Publishes a workstation's new recipe family ({@code recipesFrom}) in place, like {@link #replaceBehavior}: same
	 * identity and placed blocks; the catalog, journal, clients, and world source export all update.
	 */
	public synchronized DynamicContentDefinition replaceWorkstationFamily(String name,
			List<DynamicWorkstationParent> recipesFrom) throws IOException {
		int index = -1;
		for (int candidate = 0; candidate < definitions.size(); candidate++) {
			if (definitions.get(candidate).name().equals(name)) index = candidate;
		}
		if (index < 0) throw new IOException("No generated content named " + name);
		DynamicContentDefinition current = definitions.get(index);
		if (current.workstation() == null) throw new IllegalArgumentException(name + " is not a workstation");
		DynamicWorkstationSpec spec = current.workstation().withRecipesFrom(recipesFrom);
		com.yeyito.littlechemistry.crafting.WorkstationFamilies.validate(name, spec, DynamicContentCatalog::find);
		DynamicContentDefinition updated = DynamicWorkstationFamilyEdits.withWorkstation(current, spec);
		long started = System.nanoTime();
		List<DynamicContentDefinition> updatedDefinitions = new ArrayList<>(definitions);
		updatedDefinitions.set(index, updated);
		DynamicContentSync.Delta delta = sync.prepare(revision + 1, List.of(updated), List.of());
		persist(delta, updatedDefinitions);
		DynamicContentCatalog.replace(definitions);
		sync.published(delta, definitions);
		logCommit("Relinked the recipe family of " + name, started);
		try {
			GenerationWorkspace.exportDefinition(generationWorkspaceRoot(), updated);
		} catch (IOException sourceFailure) {
			Engine.LOGGER.warn("Could not update world generation source for {}", name, sourceFailure);
		}
		return updated;
	}

	/**
	 * Runs {@link DynamicBlockModelRepair} over every catalog block model (flickering coplanar faces, stretched uvs) and,
	 * when {@code apply}, publishes the repaired definitions in place in one delta: same identity and placed blocks,
	 * new geometry on the server and every client without a reload. Returns the report per changed definition.
	 */
	public synchronized java.util.Map<String, DynamicBlockModelRepair.Report> repairBlockModels(boolean apply)
			throws IOException {
		java.util.Map<String, DynamicBlockModelRepair.Report> reports = new java.util.LinkedHashMap<>();
		List<DynamicContentDefinition> updatedDefinitions = new ArrayList<>(definitions);
		List<DynamicContentDefinition> changed = new ArrayList<>();
		for (int index = 0; index < definitions.size(); index++) {
			var result = DynamicBlockModelRepair.repair(definitions.get(index));
			if (!result.report().changed()) continue;
			reports.put(definitions.get(index).name(), result.report());
			updatedDefinitions.set(index, result.value());
			changed.add(result.value());
		}
		if (!apply || changed.isEmpty()) return reports;
		long started = System.nanoTime();
		DynamicContentSync.Delta delta = sync.prepare(revision + 1, changed, List.of());
		persist(delta, updatedDefinitions);
		DynamicContentCatalog.replace(definitions);
		sync.published(delta, definitions);
		logCommit("Repaired the block models of " + changed.size() + " definitions", started);
		for (DynamicContentDefinition updated : changed) {
			try {
				GenerationWorkspace.exportDefinition(generationWorkspaceRoot(), updated);
			} catch (IOException sourceFailure) {
				Engine.LOGGER.warn("Could not update world generation source for {}", updated.name(), sourceFailure);
			}
		}
		return reports;
	}

	public boolean containsName(String requestedName) {
		String name = normalizeIdentifier(normalizeDisplayName(requestedName));
		return definitions.stream().anyMatch(definition -> definition.name().equals(name));
	}

	public MinecraftServer server() {
		return server;
	}

	public List<DynamicContentDefinition> definitions() {
		return List.copyOf(definitions);
	}

	/** Content by {@code little_chemistry:<name>} or by its host's own {@code <host>:<name>}. */
	public DynamicContentDefinition findDefinition(Identifier id) {
		if (id == null) return null;
		String namespace = id.getNamespace();
		return definitions.stream()
				.filter(definition -> definition.name().equals(id.getPath()))
				.filter(definition -> Engine.NAMESPACE.equals(namespace) || definition.host().equals(namespace))
				.findFirst()
				.orElse(null);
	}

	public int delete(List<String> requestedNames) throws IOException {
		Set<String> names = new HashSet<>(requestedNames);
		if (names.isEmpty() || names.stream().anyMatch(name -> !name.matches("[a-z0-9_]{1,64}"))) {
			throw new IllegalArgumentException("Invalid dynamic content deletion selection");
		}
		List<DynamicContentDefinition> updatedDefinitions = definitions.stream()
				.filter(definition -> !names.contains(definition.name()))
				.toList();
		// Workstations that shared recipes from deleted ones stop naming them.
		DynamicWorkstationFamilyEdits.Changed unlinked = DynamicWorkstationFamilyEdits.dropLinksTo(updatedDefinitions, names);
		if (unlinked != null) updatedDefinitions = unlinked.catalog();
		int deleted = definitions.size() - updatedDefinitions.size();
		if (deleted == 0) {
			throw new IllegalArgumentException("None of the selected content still exists");
		}
		List<String> dropDependents = updatedDefinitions.stream()
				.filter(definition -> definition.block() != null
						&& definition.block().drops().referencedDynamicNames().stream().anyMatch(names::contains))
				.map(DynamicContentDefinition::displayName)
				.sorted()
				.toList();
		if (!dropDependents.isEmpty()) {
			throw new IllegalArgumentException("Also delete blocks whose drops depend on this content: "
					+ String.join(", ", dropDependents));
		}

		long started = System.nanoTime();
		Set<String> removed = new HashSet<>();
		List<Integer> freedFluidSlots = new ArrayList<>();
		boolean freedAlchemy = false;
		List<Integer> freedEnchantmentSlots = new ArrayList<>();
		boolean freedArt = false;
		for (DynamicContentDefinition definition : definitions) {
			if (names.contains(definition.name())) {
				removed.add(definition.name());
				if (definition.fluid() != null) freedFluidSlots.add(definition.fluid().slot());
				if (definition.alchemy() != null) {
					freedAlchemy = true;
					for (DynamicAlchemySlots.Pool pool : DynamicAlchemySlots.Pool.values()) {
						Path file = dataFile.resolveSibling(pool.file());
						try {
							DynamicAlchemySlots.writeReleased(file, DynamicAlchemySlots.release(
									DynamicAlchemySlots.readReleased(file, pool), DynamicAlchemySlots.slots(definition, pool)));
						} catch (IOException error) {
							Engine.LOGGER.warn("Could not record freed {} carriers", pool, error);
						}
					}
				}
				if (definition.enchantment() != null) freedEnchantmentSlots.add(definition.enchantment().slot());
				if (definition.art() != null) {
					freedArt = true;
					com.yeyito.littlechemistry.art.DynamicArtSlots.release(dataFile.getParent(), definition);
				}
			}
		}
		if (!freedFluidSlots.isEmpty()) {
			try {
				DynamicFluidSlots.writeReleased(fluidSlotsFile(), DynamicFluidSlots.release(
						DynamicFluidSlots.readReleased(fluidSlotsFile()), freedFluidSlots));
			} catch (IOException error) {
				Engine.LOGGER.warn("Could not record freed fluid carriers", error);
			}
		}
		com.yeyito.littlechemistry.worldgen.NaturalSlots.release(dataFile.resolveSibling("natural-slots.txt"), definitions, removed);
		com.yeyito.littlechemistry.plain.PlainSlots.release(
				dataFile.resolveSibling(com.yeyito.littlechemistry.plain.PlainSlots.FILE), definitions, removed);
		com.yeyito.littlechemistry.dimension.RealmSlots.release(
				dataFile.resolveSibling(com.yeyito.littlechemistry.dimension.RealmSlots.FILE), definitions, removed);
		DynamicContentSync.Delta delta = sync.prepare(revision + 1,
				unlinked == null ? List.of() : unlinked.changed(), removed);
		persist(delta, updatedDefinitions);
		DynamicContentCatalog.replace(definitions);
		DynamicBehaviorRegistry.remove(names);
		com.yeyito.littlechemistry.host.RuntimeEvents.CONTENT_DELETED.invoker().deleted(server, names);
		purgeLoadedReferences(names);
		if (!freedFluidSlots.isEmpty()) com.yeyito.littlechemistry.fluid.DynamicFluids.removeLoaded(server, freedFluidSlots);
		if (freedAlchemy) com.yeyito.littlechemistry.effect.DynamicEffects.purgeUnbound(server);
		if (freedArt) com.yeyito.littlechemistry.art.DynamicArt.purgeUnbound(server);
		if (!freedEnchantmentSlots.isEmpty()) {
			com.yeyito.littlechemistry.enchantment.DynamicEnchantmentSlots.released(
					dataFile.resolveSibling(com.yeyito.littlechemistry.enchantment.DynamicEnchantmentSlots.FILE),
					freedEnchantmentSlots);
			com.yeyito.littlechemistry.enchantment.DynamicEnchantments.stripLoaded(server, freedEnchantmentSlots);
		}
		removeUnusedAssets();
		sync.published(delta, definitions);
		logCommit("Deleted " + removed, started);
		GenerationWorkspace.removeDefinitions(generationWorkspaceRoot(), names);
		if (unlinked != null) {
			for (DynamicContentDefinition relinked : unlinked.changed()) {
				try {
					GenerationWorkspace.exportDefinition(generationWorkspaceRoot(), relinked);
				} catch (IOException sourceFailure) {
					Engine.LOGGER.warn("Could not update world generation source for {}", relinked.name(),
							sourceFailure);
				}
			}
		}
		return deleted;
	}

	private void purgeLoadedReferences(Set<String> names) {
		DynamicBlockEntity.purgeLoadedInventoryReferences(server, names);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			for (var slot : player.containerMenu.slots) {
				if (matchesDeleted(slot.getItem(), names)) slot.set(ItemStack.EMPTY);
			}
			if (matchesDeleted(player.containerMenu.getCarried(), names)) {
				player.containerMenu.setCarried(ItemStack.EMPTY);
			}
			player.containerMenu.broadcastChanges();
		}
		for (var level : server.getAllLevels()) {
			for (var entity : level.getAllEntities()) {
				if (entity instanceof DynamicCarrierEntity dynamicEntity
						&& names.contains(dynamicEntity.contentName())) {
					dynamicEntity.discard();
					continue;
				}
				if (entity instanceof ItemEntity itemEntity && matchesDeleted(itemEntity.getItem(), names)) {
					itemEntity.discard();
				}
				if (entity instanceof LivingEntity livingEntity) {
					for (EquipmentSlot slot : EquipmentSlot.VALUES) {
						if (matchesDeleted(livingEntity.getItemBySlot(slot), names)) {
							livingEntity.setItemSlot(slot, ItemStack.EMPTY);
						}
					}
				}
			}
		}
		DynamicBlockEntity.removeLoaded(server, names);
	}

	private static boolean matchesDeleted(ItemStack stack, Set<String> names) {
		var contentId = stack.get(DynamicContentObjects.CONTENT_ID);
		return contentId != null && Engine.NAMESPACE.equals(contentId.getNamespace()) && names.contains(contentId.getPath());
	}

	private void removeUnusedAssets() {
		Set<String> retained = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			retained.addAll(definition.renderTextureHashes());
			retained.addAll(definition.customParticleTextureHashes());
			if (definition.armorDisplayTextureHash() != null) retained.add(definition.armorDisplayTextureHash());
			if (definition.armorDisplayTexture() != null) {
				for (var state : definition.armorDisplayTexture().states()) retained.add(state.hash());
			}
		}
		var iterator = assets.entrySet().iterator();
		while (iterator.hasNext()) {
			var entry = iterator.next();
			if (retained.contains(entry.getKey())) continue;
			iterator.remove();
			try {
				Files.deleteIfExists(entry.getValue());
			} catch (IOException error) {
				Engine.LOGGER.warn("Could not delete unused Little Chemistry asset {}", entry.getKey(), error);
			}
		}
	}

	/** A joining player receives the whole catalog; later commits reach it as deltas. */
	public void playerJoined(ServerPlayer player) {
		sync.join(player);
	}

	public void playerLeft(UUID player) {
		sync.leave(player);
	}

	public void resync(ServerPlayer player, DynamicContentResyncPayload request) {
		sync.resync(player, request);
	}

	public void sendAssets(ServerPlayer player, List<String> hashes) {
		Map<String, Path> requested = new HashMap<>();
		for (String hash : hashes) {
			Path asset = assets.get(hash);
			if (asset != null) {
				requested.put(hash, asset);
			}
		}
		UUID playerId = player.getUUID();
		CompletableFuture.supplyAsync(() -> {
			List<DynamicAssetPayload> payloads = new ArrayList<>(requested.size());
			for (var entry : requested.entrySet()) {
				try {
					byte[] bytes = Files.readAllBytes(entry.getValue());
					if (entry.getKey().equals(DynamicTextureAsset.sha256(bytes))) {
						payloads.add(new DynamicAssetPayload(entry.getKey(), bytes));
					}
				} catch (IOException error) {
					Engine.LOGGER.error("Could not read Little Chemistry asset {}", entry.getKey(), error);
				}
			}
			return payloads;
		}, ASSET_IO).thenAccept(payloads -> server.execute(() -> {
			ServerPlayer recipient = server.getPlayerList().getPlayer(playerId);
			if (recipient == null || !ServerPlayNetworking.canSend(recipient, DynamicAssetPayload.TYPE)) {
				return;
			}
			for (DynamicAssetPayload payload : payloads) {
				ServerPlayNetworking.send(recipient, payload);
			}
		}));
	}

	private void storeAsset(String hash, byte[] bytes) throws IOException {
		Path directory = dataFile.getParent().resolve("assets");
		Files.createDirectories(directory);
		Path destination = directory.resolve(hash + ".png");
		if (!Files.isRegularFile(destination)
				|| !hash.equals(DynamicTextureAsset.sha256(Files.readAllBytes(destination)))) {
			Path temporary = destination.resolveSibling(destination.getFileName() + ".tmp");
			Files.write(temporary, bytes);
			Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
		}
		assets.put(hash, destination);
	}

	private void ensureAsset(DynamicContentDefinition definition) throws IOException {
		byte[] textureBytes = definition.texture() == null
				? DynamicTextureAsset.generate(definition.textureSeed())
				: definition.texture().renderPng();
		ensureAsset(definition.textureHash(), textureBytes, definition.name() + " primary texture");
		if (definition.blockModel() != null) {
			for (DynamicBlockTexture texture : definition.blockModel().textures()) {
				if (texture.hash().equals(definition.textureHash())) continue;
				ensureAsset(texture.hash(), texture.texture().renderPng(),
						definition.name() + " block model texture " + texture.id());
			}
		}
		if (definition.entityModel() != null) {
			for (DynamicBlockTexture texture : definition.entityModel().textures()) {
				if (texture.hash().equals(definition.textureHash())) continue;
				ensureAsset(texture.hash(), texture.texture().renderPng(),
						definition.name() + " entity model texture " + texture.id());
			}
		}
		if (definition.armorGeometry() != null && definition.armorGeometry().skin() != null) {
			DynamicBlockTexture skin = definition.armorGeometry().skin();
			if (!skin.hash().equals(definition.textureHash())) {
				ensureAsset(skin.hash(), skin.texture().renderPng(), definition.name() + " armor rig skin");
			}
		}
		if (definition.itemVisuals().heldModel() != null) {
			DynamicBlockTexture skin = definition.itemVisuals().heldModel().skin();
			if (!skin.hash().equals(definition.textureHash())) {
				ensureAsset(skin.hash(), skin.texture().renderPng(), definition.name() + " held model skin");
			}
		}
		if (definition.playerForm() != null) {
			for (DynamicBlockTexture texture : definition.playerForm().textures()) {
				if (texture.hash().equals(definition.textureHash())) continue;
				ensureAsset(texture.hash(), texture.texture().renderPng(),
						definition.name() + " player form texture " + texture.id());
			}
		}
		for (DynamicItemTexture state : definition.itemVisuals().states()) {
			ensureAsset(state.hash(), state.texture().renderPng(),
					definition.name() + " item visual state " + state.id());
		}
		if (definition.armorDisplayTexture() != null) {
			ensureAsset(definition.armorDisplayTextureHash(), definition.armorDisplayTexture().renderPng(),
					definition.name() + " armor display texture");
			for (var state : definition.armorDisplayTexture().states()) {
				ensureAsset(state.hash(), state.sheet().renderPng(), definition.name() + " armor sheet state " + state.name());
			}
		}
		for (DynamicParticleDefinition particle : definition.customParticles()) {
			for (DynamicParticleFrame frame : particle.frames()) {
				ensureAsset(frame.textureHash(), frame.texture().renderPng(),
						definition.name() + " custom particle " + particle.id());
			}
		}
	}

	private void ensureAsset(String hash, byte[] generated, String description) throws IOException {
		Path destination = dataFile.getParent().resolve("assets").resolve(hash + ".png");
		if (Files.isRegularFile(destination)) {
			byte[] bytes = Files.readAllBytes(destination);
			if (hash.equals(DynamicTextureAsset.sha256(bytes))) {
				assets.put(hash, destination);
				return;
			}
		}
		if (!hash.equals(DynamicTextureAsset.sha256(generated))) {
			throw new IOException("Texture hash mismatch for " + description);
		}
		storeAsset(hash, generated);
	}

	/**
	 * Makes a validated change durable and current: journaled first (small and synced, so a crash cannot lose it), then
	 * the in-memory catalog, then the whole-file rewrite on the writer thread.
	 */
	private void persist(DynamicContentSync.Delta delta, List<DynamicContentDefinition> updatedDefinitions)
			throws IOException {
		journal.append(delta.payload().revision(), delta.json());
		definitions.clear();
		definitions.addAll(updatedDefinitions);
		revision = delta.payload().revision();
		writer.submit(revision, definitions);
	}

	/** Writes the catalog synchronously; only at load, before anything else can commit. */
	private void saveNow() throws IOException {
		writer.submit(revision, definitions);
		try {
			if (!writer.flush(60_000)) throw new IOException("Could not write the dynamic content catalog");
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted while writing the dynamic content catalog", interrupted);
		}
	}

	private void logCommit(String change, long startedNanos) {
		LOGGER.debug("{} as revision {} in {} ms on the server thread", change, revision,
				(System.nanoTime() - startedNanos) / 1_000_000);
	}

	public static String normalizeDisplayName(String raw) {
		return DynamicDisplayName.normalize(raw);
	}

	public static String normalizeIdentifier(String displayName) {
		String normalized = displayName.toLowerCase(Locale.ROOT)
				.replaceAll("[^a-z0-9]+", "_")
				.replaceAll("^_+|_+$", "");
		if (normalized.isBlank()) {
			throw new IllegalArgumentException("Name must contain at least one ASCII letter or number.");
		}
		return normalized.length() <= 64 ? normalized : normalized.substring(0, 64).replaceAll("_+$", "");
	}

	private static void backupLegacyCatalog(Path dataFile, int format) throws IOException {
		Path backup = dataFile.resolveSibling("dynamic-content.format-" + format + ".backup.json");
		if (!Files.exists(backup)) {
			Files.copy(dataFile, backup);
			Engine.LOGGER.info("Backed up legacy Little Chemistry catalog to {} before format migration", backup);
		}
	}

	private record CatalogBackup(Path path, int format) {
	}

}
