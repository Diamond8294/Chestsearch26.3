package com.chestsearch;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;

public class ChestSearchClient implements ClientModInitializer {
	private static BlockPos clicked;     // container just right-clicked
	private static int clickedTicks;     // how long we still wait for its screen
	private static AbstractContainerMenu openMenu;   // menu being recorded
	private static BlockPos openPos;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(
				Identifier.fromNamespaceAndPath("chestsearch", "main"));
		KeyMapping openKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.chestsearch.open", InputConstants.KEY_K, category));

		KeyMapping showAllKey = KeyMappingHelper.registerKeyMapping(
				new KeyMapping("key.chestsearch.showall", InputConstants.KEY_H, category));

		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide()) {
				boolean placing = player.isSecondaryUseActive() && !player.getItemInHand(hand).isEmpty();
				if (!placing && isStorage(level.getBlockState(hit.getBlockPos()).getBlock())) {
					clicked = hit.getBlockPos().immutable();
					clickedTicks = 40;
				} else {
					clicked = null;
				}
			}
			return InteractionResult.PASS;
		});

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.level == null || client.player == null) return;
			ChestStore.ensureLoaded(client);
			record(client);
			Highlighter.tick(client);
			if (showAllKey.isDown() && client.gui.screen() == null) {
				ChestStore.prune(client);
				Highlighter.showAll(client);
			}
			while (openKey.consumeClick()) {
				if (client.gui.screen() == null) {
					ChestStore.prune(client);
					client.gui.setScreen(new SearchScreen());
				}
			}
		});

		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> {
			ChestStore.unload();
			Highlighter.clear();
			clicked = null;
			openMenu = null;
		});
	}

	static boolean isStorage(Block block) {
		return block instanceof ChestBlock || block instanceof BarrelBlock
				|| block instanceof ShulkerBoxBlock;
	}

	private static void record(Minecraft client) {
		if (clickedTicks > 0 && --clickedTicks == 0) clicked = null;

		if (client.gui.screen() instanceof AbstractContainerScreen<?> screen
				&& (screen.getMenu() instanceof ChestMenu || screen.getMenu() instanceof ShulkerBoxMenu)) {
			AbstractContainerMenu menu = screen.getMenu();
			if (menu != openMenu && clicked != null) {
				openMenu = menu;
				openPos = clicked;
				clicked = null;
			}
			if (menu == openMenu) ChestStore.update(client, openPos, menu);
		} else if (openMenu != null) {
			openMenu = null;
			ChestStore.save();
		}
	}
}
