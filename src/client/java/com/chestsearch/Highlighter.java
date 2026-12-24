package com.chestsearch;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;

import java.util.ArrayList;
import java.util.List;

public final class Highlighter {
	private static final int DURATION_TICKS = 20 * 30; // 30 seconds
	private static final int COLOR = 0xFF33FF66;       // ARGB green
	private static final List<BlockPos> TARGETS = new ArrayList<>();
	private static String dimension;
	private static int ticksLeft;

	static void show(String dim, List<BlockPos> positions) {
		TARGETS.clear();
		TARGETS.addAll(positions);
		dimension = dim;
		ticksLeft = DURATION_TICKS;
	}

	static void tick(Minecraft client) {
		if (ticksLeft <= 0) return;
		ticksLeft--;
		if (!client.level.dimension().identifier().toString().equals(dimension)) return;
		for (BlockPos pos : TARGETS) {
			// Drawn through walls
			Gizmos.cuboid(pos, GizmoStyle.stroke(COLOR, 4.0f)).setAlwaysOnTop();
		}
	}

	/** Called every tick while the key is held. */
	static void showAll(Minecraft client) {
		String here = client.level.dimension().identifier().toString();
		for (ChestStore.Chest chest : ChestStore.all()) {
			if (!chest.dimension().equals(here)) continue;
			Gizmos.cuboid(chest.pos(), GizmoStyle.stroke(COLOR, 4.0f)).setAlwaysOnTop();
			if (chest.other() != null) {
				Gizmos.cuboid(chest.other(), GizmoStyle.stroke(COLOR, 4.0f)).setAlwaysOnTop();
			}
		}
	}

	static void clear() {
		TARGETS.clear();
		ticksLeft = 0;
	}
}
