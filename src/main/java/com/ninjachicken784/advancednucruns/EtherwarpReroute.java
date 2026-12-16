package com.ninjachicken784.advancednucruns;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Finds an Etherwarp route that goes around things in the way (gemstones). It has the same number
 * of warps as the plain route, since that is what the height allows, and each warp is at most
 * {@link EtherwarpRoute#STEP} blocks. It tries the straight way first and then bends and shortens
 * the warps, preferring the smallest change. Contains no Minecraft code, so it can be tested on its own.
 */
public final class EtherwarpReroute {
	/** Tells whether one warp is free: from the stand position (feet) to the landing X and Z. */
	public interface Check {
		boolean free(int fromX, int fromY, int fromZ, int toX, int toZ);
	}

	private static final int MAX_NODES = 40_000;
	private static final double[] ANGLES = {0, 8, -8, 16, -16, 24, -24, 32, -32, 40, -40, 48, -48, 60, -60, 75, -75, 90, -90};

	private final int endX;
	private final int endZ;
	private final int warps;
	private final Check check;
	private final int startY;
	private final Map<List<Integer>, Boolean> freeCache = new HashMap<>();
	private final Set<List<Integer>> failed = new HashSet<>();
	private final List<EtherwarpRoute.Point> path = new ArrayList<>();
	private int nodes;

	private EtherwarpReroute(EtherwarpRoute.Point start, EtherwarpRoute.Point end, int warps, Check check) {
		this.endX = end.x();
		this.endZ = end.z();
		this.warps = warps;
		this.check = check;
		this.startY = start.y();
	}

	/**
	 * A route of exactly this many warps from start to end where every warp is free, or null if none
	 * was found. The height of the stops goes up by {@link EtherwarpRoute#RISE} each warp.
	 */
	public static List<EtherwarpRoute.Point> find(EtherwarpRoute.Point start, EtherwarpRoute.Point end, int warps, Check check) {
		EtherwarpReroute search = new EtherwarpReroute(start, end, warps, check);
		search.path.add(start);
		return search.walk(0, start.x(), start.z()) ? List.copyOf(search.path) : null;
	}

	private boolean isFree(int i, int x, int z, int toX, int toZ) {
		List<Integer> key = List.of(i, x, z, toX, toZ);
		return freeCache.computeIfAbsent(key, k -> check.free(x, startY + EtherwarpRoute.RISE * i, z, toX, toZ));
	}

	private boolean walk(int i, int x, int z) {
		int left = warps - i;
		double remaining = Math.hypot(endX - x, endZ - z);
		if (left == 0) {
			return x == endX && z == endZ;
		}
		if (remaining > EtherwarpRoute.STEP * left + 0.5 || nodes++ > MAX_NODES || failed.contains(List.of(i, x, z))) {
			return false;
		}
		if (left == 1) {
			if (remaining <= EtherwarpRoute.STEP + 0.5 && remaining > 0 && isFree(i, x, z, endX, endZ)) {
				path.add(new EtherwarpRoute.Point(endX, startY + EtherwarpRoute.RISE * (i + 1), endZ));
				return true;
			}
			failed.add(List.of(i, x, z));
			return false;
		}
		if (remaining == 0) {
			failed.add(List.of(i, x, z));
			return false;
		}

		double dx = (endX - x) / remaining;
		double dz = (endZ - z) / remaining;
		List<int[]> moves = new ArrayList<>();
		Set<List<Integer>> seen = new HashSet<>();
		List<Integer> lengths = new ArrayList<>();
		for (int length = EtherwarpRoute.STEP; length >= 16; length -= 3) {
			lengths.add(length);
		}
		int even = (int) Math.ceil(remaining / left);
		if (even >= 1 && even <= EtherwarpRoute.STEP && !lengths.contains(even)) {
			lengths.add(even);
		}
		for (double angle : ANGLES) {
			double radians = Math.toRadians(angle);
			double rx = dx * Math.cos(radians) - dz * Math.sin(radians);
			double rz = dx * Math.sin(radians) + dz * Math.cos(radians);
			for (int length : lengths) {
				int qx = (int) Math.round(x + rx * length);
				int qz = (int) Math.round(z + rz * length);
				if ((qx == x && qz == z) || Math.hypot(qx - x, qz - z) > EtherwarpRoute.STEP + 0.5
					|| Math.hypot(endX - qx, endZ - qz) > EtherwarpRoute.STEP * (left - 1) + 0.5
					|| !seen.add(List.of(qx, qz))) {
					continue;
				}
				moves.add(new int[] {qx, qz, (int) Math.abs(angle), length});
			}
		}
		// The smallest bend first, then the longest warp.
		moves.sort(Comparator.<int[]>comparingInt(m -> m[2]).thenComparingInt(m -> -m[3]));

		for (int[] move : moves) {
			if (!isFree(i, x, z, move[0], move[1])) {
				continue;
			}
			path.add(new EtherwarpRoute.Point(move[0], startY + EtherwarpRoute.RISE * (i + 1), move[1]));
			if (walk(i + 1, move[0], move[1])) {
				return true;
			}
			path.remove(path.size() - 1);
		}
		failed.add(List.of(i, x, z));
		return false;
	}
}
