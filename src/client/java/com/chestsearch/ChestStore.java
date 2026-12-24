package com.chestsearch;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ChestStore {
	public record Chest(String dimension, BlockPos pos, BlockPos other, String type, List<ItemStack> items) {}

	private static final Map<String, Chest> CHESTS = new LinkedHashMap<>();
	private static Path file;
	private static DynamicOps<JsonElement> ops;

	static void ensureLoaded(Minecraft client) {
		if (file != null) return;
		String world;
		if (client.getSingleplayerServer() != null) {
			world = client.getSingleplayerServer().getWorldPath(LevelResource.ROOT)
					.toAbsolutePath().normalize().getFileName().toString();
		} else if (client.getCurrentServer() != null) {
			world = "server_" + client.getCurrentServer().ip;
		} else {
			world = "unknown";
		}
		file = FabricLoader.getInstance().getConfigDir().resolve("chestsearch")
				.resolve(world.replaceAll("[^a-zA-Z0-9._-]", "_") + ".json");
		ops = client.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
		CHESTS.clear();
		if (!Files.exists(file)) return;
		try {
			for (JsonElement element : JsonParser.parseString(Files.readString(file)).getAsJsonArray()) {
				JsonObject o = element.getAsJsonObject();
				List<ItemStack> items = new ArrayList<>();
				for (JsonElement item : o.getAsJsonArray("items")) {
					ItemStack.CODEC.parse(ops, item).result().ifPresent(items::add);
				}
				Chest chest = new Chest(o.get("dimension").getAsString(),
						BlockPos.of(o.get("pos").getAsLong()),
						o.has("other") ? BlockPos.of(o.get("other").getAsLong()) : null,
						o.has("type") ? o.get("type").getAsString() : "",
						items);
				CHESTS.put(key(chest.dimension(), chest.pos()), chest);
			}
		} catch (IOException | RuntimeException e) {
			System.err.println("[chestsearch] Could not load " + file + ": " + e);
		}
	}

	static void update(Minecraft client, BlockPos clicked, AbstractContainerMenu menu) {
		BlockState state = client.level.getBlockState(clicked);
		if (!ChestSearchClient.isStorage(state.getBlock())) return;

		// Both halves of a double chest share one entry
		BlockPos pos = clicked;
		BlockPos other = null;
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
			other = clicked.relative(ChestBlock.getConnectedDirection(state));
			if (other.asLong() < pos.asLong()) {
				pos = other;
				other = clicked;
			}
		}

		List<ItemStack> items = new ArrayList<>();
		for (int i = 0; i < (menu instanceof ChestMenu chestMenu ? chestMenu.getRowCount() * 9 : 27); i++) {
			ItemStack stack = menu.getSlot(i).getItem();
			if (!stack.isEmpty()) items.add(stack.copy());
		}

		String dimension = client.level.dimension().identifier().toString();
		if (other != null) CHESTS.remove(key(dimension, other));
		CHESTS.put(key(dimension, pos), new Chest(dimension, pos, other, state.getBlock().getName().getString(), items));
	}

	/** Forget containers that are loaded nearby but no longer there. */
	static void prune(Minecraft client) {
		String dimension = client.level.dimension().identifier().toString();
		boolean changed = CHESTS.values().removeIf(c -> c.dimension().equals(dimension)
				&& client.level.isLoaded(c.pos())
				&& !ChestSearchClient.isStorage(client.level.getBlockState(c.pos()).getBlock()));
		if (changed) save();
	}

	static void save() {
		if (file == null) return;
		JsonArray array = new JsonArray();
		for (Chest chest : CHESTS.values()) {
			JsonObject o = new JsonObject();
			o.addProperty("dimension", chest.dimension());
			o.addProperty("pos", chest.pos().asLong());
			if (chest.other() != null) o.addProperty("other", chest.other().asLong());
			o.addProperty("type", chest.type());
			JsonArray items = new JsonArray();
			for (ItemStack stack : chest.items()) {
				ItemStack.CODEC.encodeStart(ops, stack).result().ifPresent(items::add);
			}
			o.add("items", items);
			array.add(o);
		}
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, array.toString());
		} catch (IOException e) {
			System.err.println("[chestsearch] Could not save " + file + ": " + e);
		}
	}

	static void unload() {
		save();
		CHESTS.clear();
		file = null;
	}

	/** The stacks in a chest, plus everything inside any shulker boxes among them. */
	static List<ItemStack> withContents(List<ItemStack> stacks) {
		List<ItemStack> result = new ArrayList<>();
		for (ItemStack stack : stacks) {
			result.add(stack);
			ItemContainerContents inside = stack.get(DataComponents.CONTAINER);
			if (inside != null) {
				inside.itemCopies().filter(s -> !s.isEmpty()).forEach(result::add);
			}
		}
		return result;
	}

	/** For example "Double Chest" or "Barrel". */
	static String typeName(Minecraft client, Chest chest) {
		String type = chest.type();
		// Entries saved by older versions have no type, so look at the block if it is loaded
		if (type.isEmpty()) {
			boolean visible = chest.dimension().equals(client.level.dimension().identifier().toString())
					&& client.level.isLoaded(chest.pos());
			type = visible ? client.level.getBlockState(chest.pos()).getBlock().getName().getString() : "Storage";
		}
		return chest.other() != null ? "Double " + type : type;
	}

	static Iterable<Chest> all() {
		return CHESTS.values();
	}

	private static String key(String dimension, BlockPos pos) {
		return dimension + "|" + pos.asLong();
	}
}
