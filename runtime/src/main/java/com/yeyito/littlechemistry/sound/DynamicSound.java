package com.yeyito.littlechemistry.sound;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicTexturePngSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One named, AI-authored sound owned by a content definition: a synthesis {@link SoundRecipe} plus how it is heard
 * (subtitle, volume category, audible range) and the optional engine {@link DynamicSoundRole roles} it fills. Only
 * this small description is stored and synchronized; each client renders the recipe to PCM itself.
 *
 * @param when for {@code block.loop} a generated block state ({@code "running"} truthy, or {@code "mode=fast"}); for
 *             {@code entity.loop}/{@code vehicle.engine} a rig state name that must be non-zero; for {@code item.held}
 *             {@code "using"}. Null plays always.
 */
public record DynamicSound(String id, String subtitle, String category, float range, List<DynamicSoundRole> roles,
		String when, SoundRecipe recipe) {
	public static final int MAX_SOUNDS = 12;
	public static final int MAX_SUBTITLE_CHARS = 60;
	public static final double MAX_LIBRARY_SECONDS = 360.0;
	public static final Set<String> CATEGORIES = Set.of("block", "hostile", "neutral", "player", "ambient", "weather",
			"record", "music", "voice");
	private static final Set<String> METADATA = Set.of("id", "subtitle", "category", "range", "roles", "when",
			"comment");

	public DynamicSound {
		if (id == null || !id.matches("[a-z][a-z0-9_]{0,31}")) {
			throw new IllegalArgumentException("Sound id \"" + id + "\" is invalid; use [a-z][a-z0-9_]{0,31}");
		}
		if (subtitle == null || subtitle.isBlank()) {
			throw new IllegalArgumentException("Sound " + id + " needs a subtitle (what a deaf player reads, e.g. "
					+ "\"Steam engine chugs\")");
		}
		subtitle = subtitle.strip().replace('%', ' ');
		if (subtitle.length() > MAX_SUBTITLE_CHARS || subtitle.chars().anyMatch(Character::isISOControl)) {
			throw new IllegalArgumentException("Sound " + id + " subtitle must be one line of at most "
					+ MAX_SUBTITLE_CHARS + " characters");
		}
		if (category == null) category = "block";
		category = category.toLowerCase(Locale.ROOT);
		if (category.equals("blocks")) category = "block";
		if (category.equals("records")) category = "record";
		if (category.equals("players")) category = "player";
		if (!CATEGORIES.contains(category)) {
			throw new IllegalArgumentException("Sound " + id + " category \"" + category + "\" is unknown; use one of "
					+ String.join(", ", new java.util.TreeSet<>(CATEGORIES)));
		}
		if (!Float.isFinite(range) || range < 1 || range > 128) {
			throw new IllegalArgumentException("Sound " + id + " range must be 1-128 blocks");
		}
		roles = List.copyOf(roles == null ? List.of() : roles);
		if (new HashSet<>(roles).size() != roles.size()) {
			throw new IllegalArgumentException("Sound " + id + " lists a role twice");
		}
		if (recipe == null) throw new IllegalArgumentException("Sound " + id + " needs a recipe");
		for (DynamicSoundRole role : roles) {
			if (role.requiresLoop() && !recipe.loop()) {
				throw new IllegalArgumentException("Sound " + id + " fills role " + role.serializedName()
						+ ", which plays continuously, so its recipe needs \"loop\": true");
			}
		}
		if (when != null) {
			when = when.strip();
			if (when.isEmpty()) {
				when = null;
			} else {
				boolean conditional = roles.contains(DynamicSoundRole.BLOCK_LOOP)
						|| roles.contains(DynamicSoundRole.ENTITY_LOOP) || roles.contains(DynamicSoundRole.VEHICLE_ENGINE)
						|| roles.contains(DynamicSoundRole.ITEM_HELD);
				if (!conditional) {
					throw new IllegalArgumentException("Sound " + id + ": 'when' only applies to the block.loop, "
							+ "entity.loop, vehicle.engine, and item.held roles");
				}
				if (!when.matches("[a-z][a-z0-9_]{0,31}(=[^=\\s]{1,64})?")) {
					throw new IllegalArgumentException("Sound " + id + ": 'when' must be a state key such as \"running\" "
							+ "or key=value such as \"mode=fast\"");
				}
				if (roles.contains(DynamicSoundRole.ITEM_HELD) && !when.equals("using")) {
					throw new IllegalArgumentException("Sound " + id + ": for item.held, 'when' may only be \"using\"");
				}
			}
		}
		double limit = maxSeconds(category, roles);
		if (recipe.duration() > limit) {
			throw new IllegalArgumentException(String.format(Locale.ROOT, "Sound %s lasts %.1f s; the limit is %.0f s "
					+ "(%s)", id, recipe.duration(), limit, limit > SoundRecipe.MAX_SOUND_SECONDS
					? "music: category music or record, or the jukebox role"
					: "180 s only for music: category music/record or the jukebox role"));
		}
	}

	static double maxSeconds(String category, List<DynamicSoundRole> roles) {
		boolean music = category.equals("music") || category.equals("record") || roles.contains(DynamicSoundRole.JUKEBOX);
		return music ? SoundRecipe.MAX_MUSIC_SECONDS : SoundRecipe.MAX_SOUND_SECONDS;
	}

	/** The cache key of the rendered PCM: the recipe's hash (metadata changes never re-render). */
	public String hash() {
		return recipe.hash();
	}

	public boolean has(DynamicSoundRole role) {
		return roles.contains(role);
	}

	/** Loads a sound file the model wrote, e.g. {@code sounds/<id>/hum.json}, while verify or preview runs. */
	public static DynamicSound fromJson(String workspacePath) throws IOException {
		String text = DynamicTexturePngSource.readText(workspacePath, ".json", SoundRecipe.MAX_RECIPE_CHARS);
		try {
			return parse(text);
		} catch (IllegalArgumentException invalid) {
			throw new IllegalArgumentException(workspacePath + ": " + invalid.getMessage(), invalid);
		}
	}

	public static DynamicSound parse(String json) {
		JsonElement element;
		try {
			element = JsonParser.parseString(json);
		} catch (RuntimeException malformed) {
			throw new IllegalArgumentException("Sound file is not valid JSON: " + malformed.getMessage());
		}
		if (!element.isJsonObject()) throw new IllegalArgumentException("A sound file must be a JSON object");
		return decode(element.getAsJsonObject());
	}

	public static DynamicSound decode(JsonObject object) {
		String id = object.has("id") ? string(object, "id") : null;
		if (id == null) throw new IllegalArgumentException("Sound field 'id' is required");
		String subtitle = object.has("subtitle") ? string(object, "subtitle") : null;
		String category = object.has("category") ? string(object, "category") : null;
		float range = 16;
		List<DynamicSoundRole> roles = new ArrayList<>();
		if (object.has("roles")) {
			JsonElement element = object.get("roles");
			if (!element.isJsonArray()) throw new IllegalArgumentException("Sound field 'roles' must be an array");
			for (JsonElement role : element.getAsJsonArray()) {
				if (!role.isJsonPrimitive()) throw new IllegalArgumentException("Sound roles must be strings");
				roles.add(DynamicSoundRole.parse(role.getAsString()));
			}
		}
		if (roles.contains(DynamicSoundRole.JUKEBOX)) range = 64;
		if (object.has("range")) {
			JsonElement element = object.get("range");
			if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isNumber()) {
				throw new IllegalArgumentException("Sound field 'range' must be a number of blocks");
			}
			range = element.getAsFloat();
		}
		if (category == null && roles.contains(DynamicSoundRole.JUKEBOX)) category = "record";
		String when = object.has("when") ? string(object, "when") : null;
		SoundRecipe recipe;
		try {
			recipe = SoundRecipe.parse(object, METADATA);
		} catch (IllegalArgumentException invalid) {
			throw new IllegalArgumentException("Sound " + id + ": " + invalid.getMessage(), invalid);
		}
		return new DynamicSound(id, subtitle, category, range, roles, when, recipe);
	}

	private static String string(JsonObject object, String key) {
		JsonElement element = object.get(key);
		if (!element.isJsonPrimitive() || !element.getAsJsonPrimitive().isString()) {
			throw new IllegalArgumentException("Sound field '" + key + "' must be a string");
		}
		return element.getAsString();
	}

	/** Metadata plus the canonical recipe fields, in the same shape {@link #decode} reads. */
	public JsonObject encode() {
		JsonObject encoded = recipe.canonical();
		JsonObject out = new JsonObject();
		out.addProperty("id", id);
		out.addProperty("subtitle", subtitle);
		out.addProperty("category", category);
		out.addProperty("range", range);
		if (!roles.isEmpty()) {
			JsonArray array = new JsonArray();
			for (DynamicSoundRole role : roles) array.add(role.serializedName());
			out.add("roles", array);
		}
		if (when != null) out.addProperty("when", when);
		for (var entry : encoded.entrySet()) out.add(entry.getKey(), entry.getValue());
		return out;
	}

	/**
	 * Validates a definition's sound library: size, unique ids, total length, and that each role fits the content
	 * (vehicle roles need a vehicle, fluid roles a fluid bucket) and is filled at most once.
	 */
	public static List<DynamicSound> validateLibrary(List<DynamicSound> sounds, DynamicContentType type,
			boolean vehicle, boolean fluid) {
		List<DynamicSound> library = List.copyOf(sounds == null ? List.of() : sounds);
		if (library.size() > MAX_SOUNDS) {
			throw new IllegalArgumentException("Content may define at most " + MAX_SOUNDS + " sounds (has "
					+ library.size() + ")");
		}
		Set<String> ids = new HashSet<>();
		EnumSet<DynamicSoundRole> filled = EnumSet.noneOf(DynamicSoundRole.class);
		double seconds = 0;
		for (DynamicSound sound : library) {
			if (!ids.add(sound.id())) throw new IllegalArgumentException("Two sounds share the id " + sound.id());
			seconds += sound.recipe().duration();
			for (DynamicSoundRole role : sound.roles()) {
				if (!role.appliesTo(type)) {
					throw new IllegalArgumentException("Sound " + sound.id() + ": role " + role.serializedName()
							+ " is for " + role.kinds() + " content, not " + type.serializedName());
				}
				if (role == DynamicSoundRole.VEHICLE_ENGINE && !vehicle) {
					throw new IllegalArgumentException("Sound " + sound.id() + ": vehicle.engine needs a vehicle entity");
				}
				if ((role == DynamicSoundRole.ENTITY_LOOP || role == DynamicSoundRole.ENTITY_STEP
						|| role == DynamicSoundRole.ENTITY_AMBIENT) && vehicle) {
					throw new IllegalArgumentException("Sound " + sound.id() + ": a vehicle uses vehicle.engine, "
							+ "entity.hurt, and entity.death, not " + role.serializedName());
				}
				boolean fluidRole = role == DynamicSoundRole.FLUID_FILL || role == DynamicSoundRole.FLUID_EMPTY
						|| role == DynamicSoundRole.FLUID_AMBIENT;
				if (fluidRole && !fluid) {
					throw new IllegalArgumentException("Sound " + sound.id() + ": " + role.serializedName()
							+ " needs a fluid bucket item");
				}
				if (!filled.add(role)) {
					throw new IllegalArgumentException("Two sounds fill the role " + role.serializedName());
				}
			}
		}
		if (seconds > MAX_LIBRARY_SECONDS) {
			throw new IllegalArgumentException(String.format(Locale.ROOT,
					"The sounds last %.0f s together; the limit is %.0f s", seconds, MAX_LIBRARY_SECONDS));
		}
		return library;
	}

	public static DynamicSound find(List<DynamicSound> sounds, String id) {
		for (DynamicSound sound : sounds) if (sound.id().equals(id)) return sound;
		return null;
	}

	public static DynamicSound withRole(List<DynamicSound> sounds, DynamicSoundRole role) {
		for (DynamicSound sound : sounds) if (sound.roles().contains(role)) return sound;
		return null;
	}
}
