package com.ninjachicken784.advancednucruns;

import java.util.ArrayList;
import java.util.List;

/**
 * Plans a staircase of etherwarps from a start to an end point. One warp goes {@link #STEP} blocks
 * along the ground, then a pillar is built that is {@link #RISE} blocks higher than the ground you landed on (3 blocks tall with the landing block), and the top of the pillar is
 * where the next warp starts. The route goes straight when start and end share an X or a Z, and
 * otherwise makes one 90 degree turn (the longer way first). Points are the player's feet
 * position (the block you stand on is one lower). Contains no Minecraft code, so it can be tested on its own.
 */
public final class EtherwarpRoute {
	public static final int STEP = 61;
	public static final int RISE = 2;

	/** One stop of the route, where the player stands. */
	public record Point(int x, int y, int z) { }

	/** The planned route, or why there is none. */
	public record Plan(List<Point> points, String error, int suggestedStartY) {
		public boolean ok() {
			return error == null;
		}
	}

	private Point start;
	private Point end;
	private Plan plan = new Plan(List.of(), null, 0);

	public synchronized void setStart(int x, int y, int z) {
		start = new Point(x, y, z);
	}

	/** Changes only the height of the start, keeping its X and Z. Returns false if there is no start yet. */
	public synchronized boolean setStartY(int y) {
		if (start == null) {
			return false;
		}
		start = new Point(start.x(), y, start.z());
		return true;
	}

	public synchronized void setEnd(int x, int y, int z) {
		end = new Point(x, y, z);
	}

	public synchronized Point start() {
		return start;
	}

	public synchronized Point end() {
		return end;
	}

	public synchronized void clear() {
		start = null;
		end = null;
		plan = new Plan(List.of(), null, 0);
	}

	/** The route that was last planned. The list is empty if it failed or nothing was set. */
	public synchronized Plan plan() {
		return plan;
	}

	/** Replaces the planned stops, for a route that goes around something. Cleared by the next {@link #recompute}. */
	public synchronized void setPoints(List<Point> points) {
		plan = new Plan(List.copyOf(points), null, start == null ? 0 : start.y());
	}

	/** Plans the route from the start and end that were set. */
	public synchronized Plan recompute() {
		plan = start == null || end == null ? new Plan(List.of(), null, 0) : plan(start, end);
		return plan;
	}

	public static Plan plan(Point from, Point to) {
		int dx = to.x() - from.x();
		int dz = to.z() - from.z();
		boolean xFirst = Math.abs(dx) >= Math.abs(dz);
		int firstLength = xFirst ? Math.abs(dx) : Math.abs(dz);
		int secondLength = xFirst ? Math.abs(dz) : Math.abs(dx);
		int minSteps = steps(firstLength) + steps(secondLength);
		if (minSteps == 0) {
			return new Plan(List.of(), "Start and End are the same spot.", from.y());
		}
		int rise = to.y() - from.y();
		if (rise % RISE != 0 || rise / RISE < minSteps) {
			int suggested = to.y() - minSteps * RISE;
			return new Plan(List.of(), "The way from Start to End needs at least " + minSteps + (minSteps == 1 ? " warp" : " warps")
				+ " (" + STEP + " blocks at most each, then " + RISE + " up), so End should be " + minSteps * RISE
				+ " higher than Start (or more, in steps of " + RISE + "). It is " + rise + " higher.", suggested);
		}

		// More warps than the distance needs: the warps are made shorter so the height fits.
		int steps = rise / RISE;
		int firstSteps;
		int secondSteps;
		if (steps == minSteps) {
			firstSteps = steps(firstLength);
			secondSteps = steps(secondLength);
		} else if (secondLength == 0) {
			firstSteps = steps;
			secondSteps = 0;
		} else {
			double share = (double) firstLength / (firstLength + secondLength);
			firstSteps = (int) Math.round(steps * share);
			firstSteps = Math.max(steps(firstLength), Math.min(firstSteps, steps - steps(secondLength)));
			secondSteps = steps - firstSteps;
		}

		List<Point> points = new ArrayList<>();
		int x = from.x();
		int y = from.y();
		int z = from.z();
		points.add(new Point(x, y, z));
		int firstSign = Integer.signum(xFirst ? dx : dz);
		int secondSign = Integer.signum(xFirst ? dz : dx);
		for (int leg = 0; leg < 2; leg++) {
			int length = leg == 0 ? firstLength : secondLength;
			int count = leg == 0 ? firstSteps : secondSteps;
			int sign = leg == 0 ? firstSign : secondSign;
			boolean alongX = (leg == 0) == xFirst;
			boolean spread = steps != minSteps;
			int left = length;
			for (int i = 0; i < count; i++) {
				int move;
				if (spread) {
					move = left / (count - i) + (left % (count - i) == 0 ? 0 : 1);
				} else {
					move = Math.min(STEP, left);
				}
				left -= move;
				if (alongX) {
					x += sign * move;
				} else {
					z += sign * move;
				}
				y += RISE;
				points.add(new Point(x, y, z));
			}
		}
		return new Plan(List.copyOf(points), null, from.y());
	}

	private static int steps(int length) {
		return (length + STEP - 1) / STEP;
	}
}
