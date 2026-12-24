package com.chestsearch;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public class SearchScreen extends Screen {
	private static final int COLUMNS = 9;
	private static final int ROWS = 6;
	private static final int CELL = 22;

	private static final class Entry {
		final ItemStack stack;
		int total;

		Entry(ItemStack stack) {
			this.stack = stack;
		}
	}

	private final List<Entry> entries = new ArrayList<>();
	private final List<Entry> shown = new ArrayList<>();
	private EditBox search;
	private int left;
	private int top;
	private int scroll;

	public SearchScreen() {
		super(Component.literal("Chest Search"));
	}

	@Override
	protected void init() {
		left = (width - COLUMNS * CELL) / 2;
		top = (height - ROWS * CELL) / 2 + 10;

		String old = search == null ? "" : search.getValue();
		search = new EditBox(font, left, top - 24, COLUMNS * CELL, 18, Component.literal("Search"));
		search.setValue(old);
		search.setResponder(text -> {
			scroll = 0;
			filter();
		});
		addRenderableWidget(search);
		setInitialFocus(search);

		collect();
		filter();
	}

	/** Add up every item across all recorded chests. */
	private void collect() {
		entries.clear();
		for (ChestStore.Chest chest : ChestStore.all()) {
			for (ItemStack stack : ChestStore.withContents(chest.items())) {
				Entry match = null;
				for (Entry entry : entries) {
					if (ItemStack.isSameItemSameComponents(entry.stack, stack)) {
						match = entry;
						break;
					}
				}
				if (match == null) {
					match = new Entry(stack.copyWithCount(1));
					entries.add(match);
				}
				match.total += stack.getCount();
			}
		}
		entries.sort(Comparator.<Entry>comparingInt(e -> e.total).reversed());
	}

	private void filter() {
		String query = search.getValue().toLowerCase(Locale.ROOT).trim();
		shown.clear();
		for (Entry entry : entries) {
			if (entry.stack.getHoverName().getString().toLowerCase(Locale.ROOT).contains(query)) {
				shown.add(entry);
			}
		}
	}

	private Entry entryAt(double x, double y) {
		if (x < left || y < top || x >= left + COLUMNS * CELL || y >= top + ROWS * CELL) return null;
		int index = (scroll + (int) (y - top) / CELL) * COLUMNS + (int) (x - left) / CELL;
		return index < shown.size() ? shown.get(index) : null;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);
		graphics.centeredText(font, title, width / 2, top - 38, 0xFFFFFFFF);

		for (int slot = 0; slot < COLUMNS * ROWS; slot++) {
			int x = left + slot % COLUMNS * CELL;
			int y = top + slot / COLUMNS * CELL;
			graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, 0x80555555);

			int index = scroll * COLUMNS + slot;
			if (index < shown.size()) {
				Entry entry = shown.get(index);
				graphics.item(entry.stack, x + 3, y + 3);
				graphics.itemDecorations(font, entry.stack, x + 3, y + 3, shortCount(entry.total));
			}
		}

		if (entries.isEmpty()) {
			graphics.centeredText(font, Component.literal("Open some chests first!"),
					width / 2, top + ROWS * CELL + 6, 0xFFAAAAAA);
		}

		Entry hovered = entryAt(mouseX, mouseY);
		if (hovered != null) {
			graphics.setComponentTooltipForNextFrame(font, List.of(
					hovered.stack.getHoverName(),
					Component.literal("Total: " + hovered.total),
					Component.literal("Click to locate")), mouseX, mouseY);
		}
	}

	private static String shortCount(int count) {
		if (count < 1000) return Integer.toString(count);
		if (count < 10000) return String.format(Locale.ROOT, "%.1fk", count / 1000.0);
		return count / 1000 + "k";
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		Entry entry = entryAt(event.x(), event.y());
		if (entry == null) return super.mouseClicked(event, doubleClick);
		locate(entry);
		return true;
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		int maxScroll = Math.max(0, (shown.size() + COLUMNS - 1) / COLUMNS - ROWS);
		scroll = Math.clamp(scroll - (int) Math.signum(scrollY), 0, maxScroll);
		return true;
	}

	/** Print every chest holding the item and highlight the ones in this dimension. */
	private void locate(Entry entry) {
		String here = minecraft.level.dimension().identifier().toString();
		List<BlockPos> highlight = new ArrayList<>();
		minecraft.player.sendSystemMessage(Component.literal("§a" + entry.stack.getHoverName().getString() + ":"));

		for (ChestStore.Chest chest : ChestStore.all()) {
			int direct = 0;
			for (ItemStack stack : chest.items()) {
				if (ItemStack.isSameItemSameComponents(entry.stack, stack)) direct += stack.getCount();
			}
			int count = 0;
			for (ItemStack stack : ChestStore.withContents(chest.items())) {
				if (ItemStack.isSameItemSameComponents(entry.stack, stack)) count += stack.getCount();
			}
			if (count == 0) continue;

			BlockPos p = chest.pos();
			String where = p.getX() + " " + p.getY() + " " + p.getZ();
			if (chest.dimension().equals(here)) {
				highlight.add(p);
				if (chest.other() != null) highlight.add(chest.other());
			} else {
				where += " (" + chest.dimension().replace("minecraft:", "") + ")";
			}
			minecraft.player.sendSystemMessage(Component.literal("  " + count + "x at " + where
					+ (count > direct ? " [" + (count - direct) + " in shulkers]" : "")));
		}

		Highlighter.show(here, highlight);
		minecraft.gui.setScreen(null);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
