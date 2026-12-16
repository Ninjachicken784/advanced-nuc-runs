package com.ninjachicken784.advancednucruns.client;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import com.ninjachicken784.advancednucruns.EtherwarpReroute;
import com.ninjachicken784.advancednucruns.EtherwarpRoute;

/**
 * Plans the Etherwarp route and, when a gemstone is in the way of a warp, goes around it. If that is
 * not possible with the warps the height allows, it finds how many more warps are needed.
 */
final class EtherwarpPlanner {
	/** What came out. If problem is set, a window with that text opens, offering to change the Start Y. */
	record Result(String message, String problem, int suggestedStartY, boolean ok) { }

	private static final int MAX_EXTRA_WARPS = 4;

	private EtherwarpPlanner() { }

	static Result refresh() {
		EtherwarpRoute route = AdvancedNucRunsClient.ETHERWARP;
		EtherwarpRoute.Plan plan = route.recompute();
		if (route.start() == null || route.end() == null) {
			return new Result("", null, 0, false);
		}
		if (!plan.ok()) {
			return new Result("Etherwarp route does not fit, a window opened.", plan.error(), plan.suggestedStartY(), false);
		}
		ClientLevel level = Minecraft.getInstance().level;
		int warps = plan.points().size() - 1;
		EtherwarpCheck.scan();
		if (level == null || EtherwarpCheck.blocked().isEmpty()) {
			return new Result(done(warps, "", false), null, 0, true);
		}

		EtherwarpReroute.Check free = (fx, fy, fz, tx, tz) -> {
			EtherwarpCheck.Segment segment = EtherwarpCheck.inspect(level, fx, fy, fz, tx, tz, 0, fy != AdvancedNucRunsClient.ETHERWARP.start().y());
			return segment.blocked().isEmpty();
		};
		EtherwarpRoute.Point start = route.start();
		EtherwarpRoute.Point end = route.end();
		List<EtherwarpRoute.Point> around = EtherwarpReroute.find(start, end, warps, free);
		if (around != null) {
			route.setPoints(around);
			EtherwarpCheck.scan();
			return new Result(done(warps, "Something was in the way, the route goes around it. ", true), null, 0, true);
		}
		for (int extra = 1; extra <= MAX_EXTRA_WARPS; extra++) {
			int total = warps + extra;
			EtherwarpRoute.Point higherEnd = new EtherwarpRoute.Point(end.x(), start.y() + EtherwarpRoute.RISE * total, end.z());
			if (EtherwarpReroute.find(start, higherEnd, total, free) != null) {
				int startY = end.y() - EtherwarpRoute.RISE * total;
				return new Result("Something is in the way and there is no way around it, a window opened.",
					"Something is in the way, and the route cannot go around it with " + warps + " warps. With " + extra
						+ " more " + (extra == 1 ? "warp" : "warps") + " it can. That means the Start Y has to be " + startY + ".",
					startY, false);
			}
		}
		return new Result("Something is in the way and there is no way around it, even with " + MAX_EXTRA_WARPS
			+ " more warps. Move the Start or End.", null, 0, false);
	}

	/** Adds the block the player looks at to the avoid list and plans the route again. Returns what to tell the player. */
	static String avoidLookedAtBlock() {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null) {
			return "Not in a world.";
		}
		net.minecraft.world.phys.HitResult hit = client.player.pick(30.0, 1.0f, false);
		if (!(hit instanceof net.minecraft.world.phys.BlockHitResult blockHit)
			|| hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
			return "Look at a block first (within 30 blocks), then try again.";
		}
		var block = client.level.getBlockState(blockHit.getBlockPos()).getBlock();
		String id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString();
		String name = block.getName().getString();
		boolean added = AdvancedNucRunsClient.SETTINGS.addAvoid(id);
		GuiConfig.save();
		String text = (added ? "Etherwarp avoids " : "Already avoiding ") + name + " (" + id + ").";
		if (AdvancedNucRunsClient.ETHERWARP.start() != null && AdvancedNucRunsClient.ETHERWARP.end() != null) {
			text += " " + refresh().message();
		}
		return text;
	}

	private static String done(int warps, String prefix, boolean rerouted) {
		String text = prefix + "Etherwarp route: " + warps + " warps. The red boxes are where you stand.";
		if (EtherwarpCheck.unchecked() > 0) {
			text += " " + EtherwarpCheck.unchecked() + " warps are too far away to check yet.";
		} else if (!rerouted) {
			text += " No gemstones in the way.";
		}
		return text;
	}
}
