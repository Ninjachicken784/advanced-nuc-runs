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

	/** Looks along the warp from the stand position (feet) to the landing X and Z. */
	static Segment inspect(ClientLevel level, int fromX, int feetY, int fromZ, int toX, int toZ, int warp) {
		int groundY = feetY - 1;
		Vec3 eye = new Vec3(fromX + 0.5, feetY + EYE_HEIGHT, fromZ + 0.5);
		Vec3 target = new Vec3(toX + 0.5, groundY + 1.0, toZ + 0.5);
		BlockPos start = new BlockPos(fromX, groundY, fromZ);
		BlockPos landing = new BlockPos(toX, groundY, toZ);
		double length = eye.distanceTo(target);
		Set<BlockPos> seen = new HashSet<>();
		List<Blocked> found = new ArrayList<>();
		boolean missing = false;
		for (double t = 0; t <= length; t += STEP) {
			Vec3 at = eye.lerp(target, t / length);
			BlockPos pos = BlockPos.containing(at);
			if (pos.equals(start) || pos.equals(landing) || !seen.add(pos)) {
				continue;
			}
			if (!level.hasChunkAt(pos)) {
				missing = true;
				continue;
			}
			BlockState state = level.getBlockState(pos);
			// Stone and the like can be mined out, so only gemstones (glass and glass panes) count.
			if (BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("glass")) {
				found.add(new Blocked(warp, pos.immutable(), state.getBlock().getName().getString()));
			}
		}
		return new Segment(found, missing);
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
			Segment segment = inspect(level, from.x(), from.y(), from.z(), to.x(), to.z(), i + 1);
			found.addAll(segment.blocked());
			if (segment.missing()) {
				notLoaded++;
			}
		}
		blocked = List.copyOf(found);
		unchecked = notLoaded;
	}
}
