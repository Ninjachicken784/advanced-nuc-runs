package com.ninjachicken784.advancednucruns.client;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

import com.ninjachicken784.advancednucruns.EtherwarpRoute;

/**
 * Looks along every warp of the Etherwarp route for blocks in the way (gemstones, which are glass,
 * or anything else solid), because the warp cannot go through them. Only blocks that are loaded can
 * be checked. The result is redone every second while a route is set, so it updates as you walk.
 */
final class EtherwarpCheck {
	/** A block that is in the way of a warp. warp counts from 1. */
	record Blocked(int warp, BlockPos pos, String name) { }

	private static final double EYE_HEIGHT = 1.62;
	private static final double STEP = 0.25;

	private static volatile List<Blocked> blocked = List.of();
	private static volatile int unchecked;
	private static int ticks;

	private EtherwarpCheck() { }

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (++ticks >= 20) {
				ticks = 0;
				scan();
			}
		});
	}

	static List<Blocked> blocked() {
		return blocked;
	}

	static int unchecked() {
		return unchecked;
	}

	/** What one warp runs into, and whether part of it could not be checked because it is not loaded. */
	record Segment(List<Blocked> blocked, boolean missing) { }

	/** True for blocks that cannot be mined away for good: glass (gemstones) and the blocks on the avoid list. */
	private static boolean unminable(BlockState state) {
		var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return id.getPath().contains("glass") || AdvancedNucRunsClient.SETTINGS.avoids(id.toString());
	}

	private static void add(List<Blocked> found, ClientLevel level, BlockPos pos, int warp, boolean[] missing) {
		if (!level.hasChunkAt(pos)) {
			missing[0] = true;
			return;
		}
		BlockState state = level.getBlockState(pos);
		if (unminable(state)) {
			Blocked blocked = new Blocked(warp, pos.immutable(), state.getBlock().getName().getString());
			if (found.stream().noneMatch(b -> b.pos().equals(blocked.pos()))) {
				found.add(blocked);
			}
		}
	}

	/**
	 * Looks at one warp, from the stand position (feet) to the landing X and Z. A warp needs a clear
	 * line from the eyes to the landing block, two free blocks above the landing block (where you
	 * stand after the warp) and two free blocks above where you stand. Stone and other blocks you
	 * can mine out do not count, only glass and the avoided blocks.
	 */
	static Segment inspect(ClientLevel level, int fromX, int feetY, int fromZ, int toX, int toZ, int warp,
						   boolean checkStartRoom) {
		int groundY = feetY - 1;
		Vec3 eye = new Vec3(fromX + 0.5, feetY + EYE_HEIGHT, fromZ + 0.5);
		Vec3 target = new Vec3(toX + 0.5, groundY + 1.0, toZ + 0.5);
		BlockPos start = new BlockPos(fromX, groundY, fromZ);
		BlockPos landing = new BlockPos(toX, groundY, toZ);
		double length = eye.distanceTo(target);
		Set<BlockPos> seen = new HashSet<>();
		List<Blocked> found = new ArrayList<>();
		boolean[] missing = {false};
		for (double t = 0; t <= length; t += STEP) {
			BlockPos pos = BlockPos.containing(eye.lerp(target, t / length));
			if (pos.equals(start) || pos.equals(landing) || !seen.add(pos)) {
				continue;
			}
			add(found, level, pos, warp, missing);
		}
		for (int up = 1; up <= 2; up++) {
			add(found, level, landing.above(up), warp, missing);
			if (checkStartRoom) {
				add(found, level, start.above(up), warp, missing);
			}
		}
		return new Segment(found, missing[0]);
	}

	/** Checks every warp of the current route. */
	static void scan() {
		ClientLevel level = Minecraft.getInstance().level;
		List<EtherwarpRoute.Point> points = AdvancedNucRunsClient.ETHERWARP.plan().points();
		if (level == null || points.size() < 2) {
			blocked = List.of();
			unchecked = 0;
			return;
		}
		List<Blocked> found = new ArrayList<>();
		int notLoaded = 0;
		for (int i = 0; i + 1 < points.size(); i++) {
			EtherwarpRoute.Point from = points.get(i);
			EtherwarpRoute.Point to = points.get(i + 1);
			Segment segment = inspect(level, from.x(), from.y(), from.z(), to.x(), to.z(), i + 1, i > 0);
			found.addAll(segment.blocked());
			if (segment.missing()) {
				notLoaded++;
			}
		}
		blocked = List.copyOf(found);
		unchecked = notLoaded;
	}
}
