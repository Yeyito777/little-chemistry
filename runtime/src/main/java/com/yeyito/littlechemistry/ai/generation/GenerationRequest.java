package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentType;

import java.util.List;

/** Immutable request metadata written into each isolated world-source job. */
record GenerationRequest(
		DynamicContentType fixedType,
		DynamicArmorSlot fixedArmorSlot,
		String fixedDisplayName,
		int fixedOutputCount,
		JsonObject recipeContext,
		String workstationPolicy,
		JsonObject recipeDataSchema,
		String host,
		String brief
) {
	/** Longest free-text brief a host may attach to a request. */
	static final int MAX_BRIEF_LENGTH = 4000;
	private static final Gson PRETTY_GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String SELECTION_DIRECTION = """
			Choose from the result's primary player interaction: item for hand/inventory use, block for an ordinary placed object,
			workstation for a functional machine or crafting/processing bench, armor only when equipping for protection is primary,
			and entity for an independently placed world object, creature, vehicle, or mount. Storage is a capability of an item or
			block when opening an inventory is primary. Do not substitute a cosmetic or unrelated passive effect for the natural
			interaction. Record capability `ordinary` for ordinary items/blocks, `storage` for native containers,
			`projectile_weapon` for bows/crossbows, `fluid` for a bucket of a placeable liquid, `enchantment` for the tome of a new enchantment, and the matching `workstation`, `armor`, or `entity` capability otherwise. Select
			first, then call the `contract` tool, which returns that focused implementation contract. Follow it, and the
			optional contracts it names, before authoring source. Any result may also change the game itself
			through a live feature (reference/contracts/live.md) when its concept naturally reaches beyond its own callbacks.
			""";
	private static final String TEXTURE_DIRECTION = """
			Design original artwork for this result; any ingredient artwork is reference for materials, colours, and forms,
			not a template to trace or recolour. Search `reference/vanilla/TEXTURES.txt` and call `read_texture` to look at
			any other installed texture.
			""";

	GenerationRequest {
		if (fixedType == null && fixedDisplayName != null || fixedType != null && fixedDisplayName == null) {
			throw new IllegalArgumentException("Fixed content type and name must be supplied together");
		}
		if (fixedType != DynamicContentType.ARMOR && fixedArmorSlot != null) {
			throw new IllegalArgumentException("Only fixed armor requests may select an armor slot");
		}
		if (fixedType == null && recipeContext == null) {
			throw new IllegalArgumentException("Flexible generation requires recipe context");
		}
		if ((workstationPolicy == null) != (recipeDataSchema == null)) {
			throw new IllegalArgumentException("Workstation policy and recipeData schema must be supplied together");
		}
		if (fixedOutputCount < 1 || fixedOutputCount > 64) {
			throw new IllegalArgumentException("Output count must be between 1 and 64");
		}
		recipeContext = recipeContext == null ? null : recipeContext.deepCopy();
		recipeDataSchema = recipeDataSchema == null ? null : recipeDataSchema.deepCopy();
		host = host == null ? com.yeyito.littlechemistry.runtime.Engine.NAMESPACE : host;
		brief = brief == null ? "" : brief.strip();
		if (brief.length() > MAX_BRIEF_LENGTH) {
			throw new IllegalArgumentException("The request brief is longer than " + MAX_BRIEF_LENGTH + " characters");
		}
	}

	GenerationRequest(DynamicContentType fixedType, DynamicArmorSlot fixedArmorSlot, String fixedDisplayName,
			int fixedOutputCount, JsonObject recipeContext, String workstationPolicy, JsonObject recipeDataSchema) {
		this(fixedType, fixedArmorSlot, fixedDisplayName, fixedOutputCount, recipeContext, workstationPolicy,
				recipeDataSchema, null, null);
	}

	/** This request made for {@code host} with a free-text {@code brief} (what to make, in the host's words). */
	GenerationRequest forHost(String host, String brief) {
		return new GenerationRequest(fixedType, fixedArmorSlot, fixedDisplayName, fixedOutputCount, recipeContext,
				workstationPolicy, recipeDataSchema, host, brief);
	}

	com.yeyito.littlechemistry.host.RuntimeHost runtimeHost() {
		return com.yeyito.littlechemistry.host.LcRuntime.hostOrFallback(host);
	}

	static GenerationRequest fixed(DynamicContentType type, DynamicArmorSlot slot, String name, int count,
			JsonObject recipeContext) {
		return new GenerationRequest(type, slot, name, count, recipeContext, null, null);
	}

	static GenerationRequest recipe(JsonObject context, String workstationPolicy, JsonObject recipeDataSchema) {
		return new GenerationRequest(null, null, null, 1, context, workstationPolicy, recipeDataSchema);
	}

	boolean flexible() {
		return fixedType == null;
	}

	/* Keep this query request-specific. Shared API details belong in reference/API.md, and only workstation queries may
	 * advertise rejection as a valid terminal result. */
	String userPrompt() {
		return userPrompt("");
	}

	String userPrompt(String visualReferenceSection) {
		StringBuilder prompt = new StringBuilder();
		if (flexible()) {
			JsonObject displayedRecipe = recipeContext.deepCopy();
			JsonObject craftRequest = displayedRecipe.remove(CraftRequestSection.FIELD) instanceof JsonObject section
					? section : null;
			JsonObject workstation = workstationPolicy == null ? null : workstationIdentity(displayedRecipe);
			prompt.append("Please generate and code the most natural piece of Minecraft content for the following recipe. ")
					.append("Infer whether the result should be an item, block, armor piece, entity, or workstation from the ")
					.append("ingredients, their arrangement, and the crafting process, or an existing item when the recipe plainly ")
					.append("makes one that already exists.\n\nRecipe:\n")
						.append(PRETTY_GSON.toJson(displayedRecipe))
						.append("\n\n");
			if (craftRequest != null) prompt.append(CraftRequestSection.render(craftRequest));
			if (workstationPolicy != null) {
				prompt.append("This recipe is being created in the following special workstation:\n")
						.append("Name: ").append(workstationName(workstation)).append('\n')
						.append("Description: ").append(workstationDescription(workstation)).append("\n\n")
						.append("The workstation's output policy is:\n")
						.append(workstationPolicy)
						.append("\n\nThe required recipe-data schema is:\n")
						.append(PRETTY_GSON.toJson(recipeDataSchema))
						.append("\n\nBefore creating source, choose one terminal result and write it to "
								+ "`.littlechemistry/result.json`. For an accepted result, use exactly:\n")
						.append("`{\"kind\":\"item|block|workstation|helmet|chestplate|leggings|boots|entity|existing\","
								+ "\"capability\":\"ordinary|storage|projectile_weapon|fluid|enchantment|workstation|armor|entity\","
								+ "\"displayName\":\"...\",\"outputCount\":<natural integer>,\"recipeData\":{...}"
								+ "[,\"alternates\":[...]]}`\n")
						.append("`recipeData` is required and must match the closed schema above. You may instead reject "
								+ "this workstation recipe only if the workstation is too weak for the craft. For a rejection, "
								+ "write exactly:\n")
						.append("`{\"kind\":\"rejection\",\"category\":\"workstation_too_weak\","
								+ "\"description\":\"...\"}`\n")
						.append("The description must be one or two short, complete sentences that specifically explain "
								+ "the rejection. Do not create source for a rejection; call `verify` immediately after writing "
								+ "the rejection result.\n\n")
						.append("Use the workstation output policy to characterize an accepted result. `workstationContext` and "
								+ "behavior `aiContext` are descriptive prompt material and are excluded from cache identity. The engine-supplied "
								+ "`visualReferenceDigest` binds automatic ingredient artwork to cache identity. Every other contextual "
								+ "value that can change output identity, count, recipeData, visuals, properties, or behavior must already "
								+ "be represented in the deterministic canonical `cacheDiscriminator`. Never make a result depend on "
								+ "descriptive context absent from that discriminator.\n\n");
			} else {
				boolean ordinaryCrafting = displayedRecipe.has("recipeType")
						&& "crafting".equals(displayedRecipe.get("recipeType").getAsString());
				prompt.append("Before creating source, choose the result and write exactly this shape to "
						+ "`.littlechemistry/result.json`:\n")
						.append("`{\"kind\":\"item|block|workstation|helmet|chestplate|leggings|boots|entity|existing\","
								+ "\"capability\":\"ordinary|storage|projectile_weapon|fluid|enchantment|workstation|armor|entity\","
								+ "\"displayName\":\"...\",\"outputCount\":<natural integer>"
								+ (ordinaryCrafting ? ",\"ingredientUses\":{\"<slot>\":\"consume|keep|damage\"}"
										+ "[,\"alternates\":[...]]" : "")
								+ "}`\n")
						.append("Do not include `recipeData` for ordinary crafting or smelting.\n\n");
				if (ordinaryCrafting) {
					prompt.append("For `ingredientUses`, include only occupied slots whose role intentionally differs from the "
							+ "shown `defaultIngredientUse`; use `{}` when the defaults fit. Use `damage` only when the ingredient "
							+ "serves as a reusable utility implement in this craft, such as wire cutters, shears, a file, hammer, wrench, "
							+ "or similar tool. Ingredients serving as material or as the object being transformed are consumed whole; "
							+ "use `keep` only for a genuine unchanged catalyst, mold, or template.\n\n");
				}
			}
			prompt.append("For an accepted result, choose the natural output count from 1 to 64 based on the recipe and "
					+ "result. Armor output count is always 1, and every count must fit both the destination and the "
					+ "generated stack. `displayName` is the player-facing title: write capitalized words separated by spaces, "
					+ "never a lowercase underscore identifier; `contract` derives the `<id>` and writes the source skeleton. "
					+ "The process and every ingredient must materially influence identity, pixels, native properties, and "
					+ "behavior; upgrading an invented ingredient (full source in `existing/`) must change the mechanic the "
					+ "new ingredient implies, not carry its systems over unchanged.\n\n")
					.append(SELECTION_DIRECTION).append('\n');
		} else {
			String kind = switch (fixedType) {
				case ITEM -> "item";
				case BLOCK -> "block";
				case ARMOR -> fixedArmorSlot == null ? "armor piece"
						: fixedArmorSlot.serializedName() + " armor piece";
				case ENTITY -> "entity";
			};
			prompt.append("Please generate and code a Minecraft ")
					.append(kind)
					.append(" named \"")
					.append(fixedDisplayName)
					.append("\" for ").append(runtimeHost().displayName()).append(".\n\n");
			if (!brief.isEmpty()) prompt.append("What it should be:\n").append(brief).append("\n\n");
			String note = runtimeHost().generation().requestNote();
			if (!note.isEmpty()) prompt.append(note).append("\n\n");
			if (recipeContext != null) {
				JsonObject displayed = recipeContext.deepCopy();
				JsonObject craftRequest = displayed.remove(CraftRequestSection.FIELD) instanceof JsonObject section
						? section : null;
				if (!displayed.isEmpty()) {
					prompt.append("Base it on this recipe:\n")
								.append(PRETTY_GSON.toJson(displayed))
								.append("\n\n");
				}
				if (craftRequest != null) prompt.append(CraftRequestSection.render(craftRequest));
			}
			String identifier = DynamicContentManager.normalizeIdentifier(
						DynamicContentManager.normalizeDisplayName(fixedDisplayName));
			String category = GenerationWorkspace.category(fixedType);
			String factoryClass = GenerationWorkspace.className(identifier);
			prompt.append("Keep this exact generated-source identity: factory file `")
						.append(category).append('/').append(identifier).append('/').append(factoryClass)
						.append(".java`, package `").append(category).append('.')
						.append(GenerationWorkspace.javaPackageSegment(identifier)).append("`, public factory class `")
						.append(factoryClass).append("`, and sibling behavior file `")
						.append(category).append('/').append(identifier).append("/GeneratedBehaviorImpl.java`. ")
						.append("The requested output count is ").append(fixedOutputCount).append(".\n\n");
			if (fixedType == DynamicContentType.ITEM) {
				prompt.append("Before coding, classify the item's native capability by writing ")
						.append("`{\"kind\":\"item\",\"capability\":\"")
						.append(String.join("|", HostCapabilities.capabilities(runtimeHost(), "item")))
						.append("\"}` to ")
						.append("`.littlechemistry/result.json`. Then call the `contract` tool and follow the focused ")
						.append("contract it returns before authoring source.\n\n");
			} else if (fixedType == DynamicContentType.BLOCK) {
				List<String> blockCapabilities = HostCapabilities.capabilities(runtimeHost(), "block");
				boolean workstation = runtimeHost().allowsResult("workstation:workstation");
				if (!blockCapabilities.isEmpty() && workstation) {
					prompt.append("Before coding, classify the requested block by writing one of ")
							.append("`{\"kind\":\"block\",\"capability\":\"").append(String.join("|", blockCapabilities))
							.append("\"}` or ")
							.append("`{\"kind\":\"workstation\",\"capability\":\"workstation\"}` to ")
							.append("`.littlechemistry/result.json`. Use workstation for a functional machine or crafting/processing ")
							.append("bench. Then call the `contract` tool and follow the focused contract it returns before authoring source.\n\n");
				} else {
					prompt.append("Before coding, classify the requested block by writing ")
							.append(blockCapabilities.isEmpty() ? "`{\"kind\":\"workstation\",\"capability\":\"workstation\"}`"
									: "`{\"kind\":\"block\",\"capability\":\"" + String.join("|", blockCapabilities) + "\"}`")
							.append(" to `.littlechemistry/result.json`. Then call the `contract` tool and follow the focused ")
							.append("contract it returns before authoring source.\n\n");
				}
				} else {
					GenerationContracts.Contract contract = GenerationContracts.fixedContract(this);
					prompt.append("The already selected focused implementation contract follows:\n\n")
							.append(HostText.render(contract.content(), runtimeHost()::allowsContract)).append("\n\n")
							.append(GenerationContracts.OPTIONAL_PARTICLES_DIRECTION).append('\n');
				}
		}
		prompt.append(TEXTURE_DIRECTION);
		if (visualReferenceSection != null && !visualReferenceSection.isBlank()) {
			prompt.append(visualReferenceSection);
		}
		if (workstationPolicy != null) {
			prompt.append("If accepting the recipe, implement the complete gameplay properties and behavior that naturally follow "
					+ "from the concept and recipe. For either an accepted result or a rejection, call `verify` and repair any "
					+ "diagnostics before finishing.");
		} else {
			prompt.append("Implement the complete gameplay properties and behavior that naturally follow from the concept and recipe. ")
					.append("Build and verify the finished content, repairing any diagnostics before finishing.");
		}
		return prompt.toString().stripTrailing();
	}

	/** Extracts identity for the prose policy prefix and avoids repeating it in the rendered recipe JSON. */
	private static JsonObject workstationIdentity(JsonObject displayedRecipe) {
		if (!(displayedRecipe.get("workstation") instanceof JsonObject workstation)) {
			return null;
		}
		JsonObject identity = new JsonObject();
		if (workstation.has("displayName")) {
			identity.add("displayName", workstation.remove("displayName"));
		}
		if (workstation.has("description")) {
			identity.add("description", workstation.remove("description"));
		}
		return identity;
	}

	private static String workstationName(JsonObject identity) {
		return identity != null && identity.has("displayName")
				? identity.get("displayName").getAsString() : "Unnamed Workstation";
	}

	private static String workstationDescription(JsonObject identity) {
		return identity != null && identity.has("description")
				? identity.get("description").getAsString() : "No workstation description was supplied.";
	}

	@Override public JsonObject recipeContext() {
		return recipeContext == null ? null : recipeContext.deepCopy();
	}

	@Override public JsonObject recipeDataSchema() {
		return recipeDataSchema == null ? null : recipeDataSchema.deepCopy();
	}
}
