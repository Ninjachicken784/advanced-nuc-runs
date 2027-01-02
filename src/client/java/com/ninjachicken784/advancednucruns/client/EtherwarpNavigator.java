package com.ninjachicken784.advancednucruns.client;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.ninjachicken784.advancednucruns.AdvancedNucRuns;
import com.ninjachicken784.advancednucruns.EtherwarpHop;
import com.ninjachicken784.advancednucruns.EtherwarpRoute;

/**
 * One Etherwarp route to one target point (the R-point legs of {@code /anc R1-R2}): planned on a background
 * thread from a fixed start, kept up to date a few times a second, and drawn as purple blocks and lines.
 */
final class EtherwarpNavigator {
	private static final int PURPLE = ARGB.color(255, 170, 0, 255);
	private static final int PURPLE_DIM = ARGB.color(200, 140, 70, 200);
	private static final GizmoStyle HOP_STYLE = GizmoStyle.strokeAndFill(PURPLE, 3.0f, ARGB.color(110, 170, 0, 255));
	private static final GizmoStyle LATER_HOP_STYLE = GizmoStyle.strokeAndFill(PURPLE_DIM, 2.0f, ARGB.color(50, 170, 0, 255));
	private static final long PLAN_MILLIS = 2500L;
	private static final long REPLAN_GAP_MILLIS = 700L;
	/** A route that stops short or has no way is tried again after this long (more of the world may have loaded). */
	private static final long RETRY_MILLIS = 8000L;
	private static final ExecutorService PLANNER = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "anc-etherwarp-leg");
		thread.setDaemon(true);
		return thread;
	});

	private record View(Object key, List<EtherwarpRoute.Step> steps, boolean complete, double sx, double sy, double sz,
						long plannedAt) { }

	private volatile View route;
	private volatile View planned;
	private volatile String note = "";
	private volatile boolean planning;
	private volatile boolean failed;
	private long lastPlanMillis;

	String note() {
		return note;
	}

	void clear() {
		route = null;
		planned = null;
		note = "";
	}

	/**
	 * Keeps the route to {@code target} (feet position to end at) up to date. It is planned from {@code start}
	 * (feet position), so it can be previewed from somewhere you are not standing.
	 */
	void update(Minecraft client, Object key, Vec3 target, Vec3 start) {
		if (failed || client.player == null || client.level == null) {
			return;
		}
		long now = AdvancedNucRunsClient.nowMillis();
		View fresh = planned;
		if (fresh != null) {
			planned = null;
			route = fresh;
		}
		View view = route;
		if (view != null && !view.key().equals(key)) {
			view = null;
			route = null;
			note = "";
		}
		if (view != null) {
			view = advance(view, client.player.getX(), client.player.getY(), client.player.getZ());
			route = view;
		}
		boolean stale = view != null && (view.steps().isEmpty() || !view.complete()) && now - view.plannedAt() > RETRY_MILLIS;
		if ((view == null || stale) && !planning && now - lastPlanMillis >= REPLAN_GAP_MILLIS) {
			startPlan(client, key, target, start, now);
		}
	}

	/** Drops the hops up to the last one you are standing on. An empty route means you are at the end. */
	private static View advance(View view, double px, double py, double pz) {
		List<EtherwarpRoute.Step> steps = view.steps();
		for (int i = steps.size() - 1; i >= 0; i--) {
			EtherwarpRoute.Step step = steps.get(i);
			if (Math.abs(px - step.standX()) <= 1.6 && Math.abs(pz - step.standZ()) <= 1.6 && Math.abs(py - step.standY()) <= 1.6) {
				if (i + 1 >= steps.size()) {
					return new View(view.key(), List.of(), true, step.standX(), step.standY(), step.standZ(), Long.MAX_VALUE / 2);
				}
				return new View(view.key(), List.copyOf(steps.subList(i + 1, steps.size())), view.complete(),
					step.standX(), step.standY(), step.standZ(), view.plannedAt());
			}
		}
		return view;
	}

	private void startPlan(Minecraft client, Object key, Vec3 target, Vec3 start, long now) {
		planning = true;
		lastPlanMillis = now;
		if (route == null) {
			note = "planning the Etherwarp route";
		}
		ClientLevel level = client.level;
		PLANNER.execute(() -> {
			try {
				EtherwarpRoute.Plan plan = EtherwarpRoute.plan(new LevelBlocks(level), start.x, start.y + EtherwarpRoute.EYE_HEIGHT,
					start.z, target.x, target.y, target.z, PLAN_MILLIS);
				if (Minecraft.getInstance().level == level) {
					planned = new View(key, plan.steps(), plan.complete(), start.x, start.y, start.z,
						AdvancedNucRunsClient.nowMillis());
					note = plan.steps().isEmpty() ? "no Etherwarp route found"
						: plan.complete() ? "" : "route stops short (chunks not loaded)";
				}
			} catch (RuntimeException | LinkageError e) {
				failed = true;
				planned = null;
				note = "";
				AdvancedNucRuns.LOGGER.warn("The Etherwarp leg route failed and is switched off until the game restarts", e);
			} finally {
				planning = false;
			}
		});
	}

	/** Draws the route for this key, starting at {@code from}. */
	void draw(Vec3 from, Object key, Vec3 target) {
		View view = route;
		if (view == null || !view.key().equals(key)) {
			return;
		}
		Vec3 previous = from;
		int number = 0;
		for (EtherwarpRoute.Step step : view.steps()) {
			number++;
			EtherwarpHop.Hop h = step.hop();
			boolean first = number == 1;
			Gizmos.cuboid(new AABB(h.x(), h.y(), h.z(), h.x() + 1.0, h.y() + 1.0, h.z() + 1.0),
				first ? HOP_STYLE : LATER_HOP_STYLE).setAlwaysOnTop();
			Gizmos.line(previous, new Vec3(h.aimX(), h.aimY(), h.aimZ()), first ? PURPLE : PURPLE_DIM, first ? 3.0f : 2.0f)
				.setAlwaysOnTop();
			String label = "Warp " + number + " (" + Math.round(h.distance()) + "m)";
			if (number == view.steps().size() && !view.complete()) {
				label += " - route ends here";
			}
			Gizmos.billboardText(label, new Vec3(h.x() + 0.5, h.y() + 1.6, h.z() + 0.5),
				TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
			previous = new Vec3(h.x() + 0.5, h.y() + 1.9, h.z() + 0.5);
		}
		if (view.complete() && !view.steps().isEmpty()) {
			Gizmos.line(previous, target, ARGB.color(255, 255, 200, 0), 1.5f).setAlwaysOnTop();
		}
	}

	private static final class LevelBlocks implements EtherwarpHop.World {
		private final ClientLevel level;
		private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		private int chunkX = Integer.MIN_VALUE;
		private int chunkZ = Integer.MIN_VALUE;
		private boolean loaded;

		LevelBlocks(ClientLevel level) {
			this.level = level;
		}

		@Override
		public boolean solid(int x, int y, int z) {
			pos.set(x, y, z);
			if ((x >> 4) != chunkX || (z >> 4) != chunkZ) {
				chunkX = x >> 4;
				chunkZ = z >> 4;
				loaded = level.hasChunkAt(pos);
			}
			if (!loaded) {
				return true;
			}
			BlockState state = level.getBlockState(pos);
			return !state.getCollisionShape(level, pos).isEmpty();
		}
	}
}
