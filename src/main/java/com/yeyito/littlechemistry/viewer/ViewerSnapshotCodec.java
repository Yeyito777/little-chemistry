package com.yeyito.littlechemistry.viewer;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * Compact binary form of a {@link ViewerSnapshot}: every distinct stack is written once into a palette
 * and slots refer to it by index, then the whole body is deflated.
 */
public final class ViewerSnapshotCodec {
	public static final int FORMAT = 2;
	public static final int MAX_DECODED_BYTES = Integer.MAX_VALUE - 8;
	private static final int MAX_LIST = 1 << 20;

	private ViewerSnapshotCodec() {
	}

	public static byte[] encode(ViewerSnapshot snapshot, RegistryAccess registries) {
		ByteBuf raw = Unpooled.buffer();
		try {
			RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, registries);
			Palette palette = new Palette();
			for (ViewerSnapshot.Category category : snapshot.categories()) {
				palette.index(category.icon());
				category.catalysts().forEach(palette::index);
			}
			for (ViewerSnapshot.Recipe recipe : snapshot.recipes()) {
				for (ViewerSnapshot.Slot slot : recipe.inputs()) slot.stacks().forEach(palette::index);
				for (ViewerSnapshot.Slot slot : recipe.outputs()) slot.stacks().forEach(palette::index);
			}

			buffer.writeVarInt(FORMAT);
			buffer.writeVarLong(snapshot.revision());
			buffer.writeVarInt(palette.stacks.size());
			for (ItemStack stack : palette.stacks) ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, stack);

			buffer.writeVarInt(snapshot.categories().size());
			for (ViewerSnapshot.Category category : snapshot.categories()) {
				buffer.writeUtf(category.id());
				buffer.writeUtf(category.title());
				buffer.writeVarInt(category.layout().ordinal());
				buffer.writeVarInt(palette.index(category.icon()));
				buffer.writeVarInt(category.catalysts().size());
				for (ItemStack catalyst : category.catalysts()) buffer.writeVarInt(palette.index(catalyst));
				buffer.writeUtf(category.workstation());
			}

			Map<String, Integer> categoryIndexes = new HashMap<>();
			for (int index = 0; index < snapshot.categories().size(); index++) {
				categoryIndexes.put(snapshot.categories().get(index).id(), index);
			}
			buffer.writeVarInt(snapshot.recipes().size());
			for (ViewerSnapshot.Recipe recipe : snapshot.recipes()) {
				Integer category = categoryIndexes.get(recipe.category());
				if (category == null) throw new IllegalArgumentException("Recipe uses an unknown category: " + recipe.category());
				buffer.writeUtf(recipe.id());
				buffer.writeVarInt(category);
				buffer.writeVarInt(recipe.width());
				buffer.writeVarInt(recipe.height());
				writeSlots(buffer, palette, recipe.inputs());
				writeSlots(buffer, palette, recipe.outputs());
				buffer.writeVarInt(recipe.duration());
				buffer.writeFloat(recipe.experience());
				buffer.writeUtf(recipe.process());
			}
			byte[] body = new byte[raw.readableBytes()];
			raw.readBytes(body);
			return deflate(body);
		} finally {
			raw.release();
		}
	}

	public static ViewerSnapshot decode(byte[] encoded, RegistryAccess registries) throws IOException {
		byte[] body = inflate(encoded);
		ByteBuf raw = Unpooled.wrappedBuffer(body);
		try {
			RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(raw, registries);
			int format = buffer.readVarInt();
			if (format != FORMAT) throw new IOException("Unsupported recipe viewer format " + format);
			long revision = buffer.readVarLong();
			int paletteSize = boundedSize(buffer);
			List<ItemStack> palette = new ArrayList<>(paletteSize);
			for (int index = 0; index < paletteSize; index++) palette.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer));

			int categoryCount = boundedSize(buffer);
			List<ViewerSnapshot.Category> categories = new ArrayList<>(categoryCount);
			ViewerSnapshot.Layout[] layouts = ViewerSnapshot.Layout.values();
			for (int index = 0; index < categoryCount; index++) {
				String id = buffer.readUtf();
				String title = buffer.readUtf();
				int layout = buffer.readVarInt();
				if (layout < 0 || layout >= layouts.length) throw new IOException("Unknown recipe viewer layout " + layout);
				ItemStack icon = stack(palette, buffer.readVarInt());
				int catalystCount = boundedSize(buffer);
				List<ItemStack> catalysts = new ArrayList<>(catalystCount);
				for (int catalyst = 0; catalyst < catalystCount; catalyst++) {
					catalysts.add(stack(palette, buffer.readVarInt()));
				}
				categories.add(new ViewerSnapshot.Category(id, title, layouts[layout], icon, catalysts, buffer.readUtf()));
			}

			int recipeCount = boundedSize(buffer);
			List<ViewerSnapshot.Recipe> recipes = new ArrayList<>(recipeCount);
			for (int index = 0; index < recipeCount; index++) {
				String id = buffer.readUtf();
				int category = buffer.readVarInt();
				if (category < 0 || category >= categories.size()) throw new IOException("Recipe category out of range");
				int width = buffer.readVarInt();
				int height = buffer.readVarInt();
				List<ViewerSnapshot.Slot> inputs = readSlots(buffer, palette);
				List<ViewerSnapshot.Slot> outputs = readSlots(buffer, palette);
				int duration = buffer.readVarInt();
				float experience = buffer.readFloat();
				String process = buffer.readUtf();
				recipes.add(new ViewerSnapshot.Recipe(id, categories.get(category).id(), width, height, inputs, outputs,
						duration, experience, process));
			}
			if (buffer.isReadable()) throw new IOException("Trailing recipe viewer data");
			return new ViewerSnapshot(revision, categories, recipes);
		} catch (RuntimeException malformed) {
			throw new IOException("Malformed recipe viewer snapshot", malformed);
		} finally {
			raw.release();
		}
	}

	private static void writeSlots(RegistryFriendlyByteBuf buffer, Palette palette, List<ViewerSnapshot.Slot> slots) {
		buffer.writeVarInt(slots.size());
		for (ViewerSnapshot.Slot slot : slots) {
			buffer.writeUtf(slot.slotId());
			buffer.writeVarInt(slot.count());
			buffer.writeVarInt(slot.use().ordinal());
			buffer.writeVarInt(slot.stacks().size());
			for (ItemStack stack : slot.stacks()) buffer.writeVarInt(palette.index(stack));
		}
	}

	private static List<ViewerSnapshot.Slot> readSlots(RegistryFriendlyByteBuf buffer, List<ItemStack> palette)
			throws IOException {
		int count = boundedSize(buffer);
		List<ViewerSnapshot.Slot> slots = new ArrayList<>(count);
		ViewerSnapshot.Use[] uses = ViewerSnapshot.Use.values();
		for (int index = 0; index < count; index++) {
			String slotId = buffer.readUtf();
			int amount = buffer.readVarInt();
			int use = buffer.readVarInt();
			if (use < 0 || use >= uses.length) throw new IOException("Unknown ingredient use " + use);
			int stackCount = boundedSize(buffer);
			List<ItemStack> stacks = new ArrayList<>(stackCount);
			for (int stack = 0; stack < stackCount; stack++) {
				ItemStack decoded = stack(palette, buffer.readVarInt());
				if (!decoded.isEmpty()) stacks.add(decoded.copyWithCount(Math.max(1, Math.min(amount, 99))));
			}
			slots.add(stacks.isEmpty() && slotId.isEmpty() ? ViewerSnapshot.Slot.EMPTY
					: new ViewerSnapshot.Slot(slotId, stacks, amount, uses[use]));
		}
		return slots;
	}

	private static ItemStack stack(List<ItemStack> palette, int index) throws IOException {
		if (index < 0 || index >= palette.size()) throw new IOException("Stack palette index out of range");
		return palette.get(index);
	}

	private static int boundedSize(RegistryFriendlyByteBuf buffer) throws IOException {
		int size = buffer.readVarInt();
		if (size < 0 || size > MAX_LIST) throw new IOException("Recipe viewer list is too large");
		return size;
	}

	private static byte[] deflate(byte[] body) {
		Deflater deflater = new Deflater(Deflater.BEST_SPEED);
		try {
			deflater.setInput(body);
			deflater.finish();
			ByteArrayOutputStream output = new ByteArrayOutputStream(Math.max(64, body.length / 4));
			byte[] chunk = new byte[64 * 1024];
			while (!deflater.finished()) {
				int written = deflater.deflate(chunk);
				output.write(chunk, 0, written);
			}
			return output.toByteArray();
		} finally {
			deflater.end();
		}
	}

	private static byte[] inflate(byte[] encoded) throws IOException {
		Inflater inflater = new Inflater();
		try {
			inflater.setInput(encoded);
			ByteArrayOutputStream output = new ByteArrayOutputStream(Math.max(64, encoded.length * 4));
			byte[] chunk = new byte[64 * 1024];
			while (!inflater.finished()) {
				int read = inflater.inflate(chunk);
				if (read == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
					throw new IOException("Truncated recipe viewer snapshot");
				}
				output.write(chunk, 0, read);
				if (output.size() > MAX_DECODED_BYTES) throw new IOException("Recipe viewer snapshot is too large");
			}
			return output.toByteArray();
		} catch (DataFormatException error) {
			throw new IOException("Corrupt recipe viewer snapshot", error);
		} finally {
			inflater.end();
		}
	}

	/** Deduplicates stacks by item and components; counts live on the slot. */
	private static final class Palette {
		private final List<ItemStack> stacks = new ArrayList<>();
		private final Map<Key, Integer> indexes = new HashMap<>();

		int index(ItemStack stack) {
			ItemStack normalized = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
			return indexes.computeIfAbsent(new Key(normalized), key -> {
				stacks.add(normalized);
				return stacks.size() - 1;
			});
		}
	}

	private record Key(ItemStack stack) {
		@Override
		public boolean equals(Object other) {
			return other instanceof Key key && (stack.isEmpty() ? key.stack.isEmpty()
					: ItemStack.isSameItemSameComponents(stack, key.stack));
		}

		@Override
		public int hashCode() {
			return stack.isEmpty() ? 0 : ItemStack.hashItemAndComponents(stack);
		}
	}
}
