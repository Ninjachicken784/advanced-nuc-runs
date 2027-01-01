package com.ninjachicken784.advancednucruns;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/**
 * Picks the block to Etherwarp to next on the way to a spot (the Tools chest). An Etherwarp takes you
 * to the block you look at, so the block has to be the first solid block on a line from your eyes, no
 * further away than the range, with two free blocks above it to stand in. Of all the blocks that fit,
 * the one that lands you closest to the spot wins. Asking again after every warp gives the next hop.
 * <p>
 * It first looks in every direction around the way to the spot to find blocks that can be seen, then
 * from the best few it slides along the ground toward the spot, one visible block at a time, until
 * nothing visible is closer. Contains no Minecraft code (the world is a small interface), so it can be
 * tested on its own.
 */
public final class EtherwarpHop {
	/** How far one Etherwarp reaches. */
	public static final double RANGE = 61.0;
	/** Kept off the very edge of the range, since some angles reach a little less than the full range. */
	public static final double MARGIN = 1.5;
	/** Closer than this to the spot you just walk, no hop is shown. */
	public static final double WALK_DISTANCE = 6.0;
	/** A hop is only shown if it brings you at least this much closer. */
	public static final double MIN_PROGRESS = 3.0;

	/** Lines are tried inside a cone this wide (degrees) around the direction to the spot. */
	private static final double CONE_DEGREES = 70.0;
	private static final double CONE_STEP = 5.0;
	/** How many of the best blocks from the first look are slid along toward the spot. */
	private static final int STARTS = 3;
	/** Each slide moves up to this many blocks sideways and up or down, and at most this many times. */
	private static final int REACH = 2;
	private static final int MAX_SLIDES = 90;
	/** Looking down columns of blocks: how far up and down from the eyes, how many floors to keep per column. */
	private static final int COLUMN_UP = 20;
	private static final int COLUMN_DOWN = 30;
	private static final int COLUMN_LEVELS = 3;
	private static final double NEAR_COLUMNS = 16.0;
	/** Aim just under the top of a block, so the line enters it through the top and not the block before it. */
	private static final double TOP_INSET = 0.001;
	/** The aim point is this far past where the line enters the block, so it is inside it and not on its edge. */
	private static final double INSIDE = 0.01;

	/** What is in the world. Blocks that are not loaded should count as solid, so no hop lands there. */
	public interface World {
		boolean solid(int x, int y, int z);
	}

	/**
	 * The block to warp to. x, y, z is that block (you stand on top of it, at y + 1). The aim is the
	 * point to look at, on the block. toSpot is how far from the spot you would stand afterwards, distance
	 * is how far the aim is from the eyes.
	 */
	public record Hop(int x, int y, int z, double aimX, double aimY, double aimZ, double toSpot, double distance) { }

	/** A block that can be warped to, and the point on it that a line from the eyes reaches. */
	record Cand(int x, int y, int z, double score, double hitX, double hitY, double hitZ) { }

	private EtherwarpHop() { }

	/**
	 * The next hop from the eyes at (ex, ey, ez) toward the spot at (tx, ty, tz) (the middle of the chest
	 * block), or null if you are close enough to walk or no block gets you meaningfully closer.
	 */
	public static Hop find(World world, double ex, double ey, double ez, double tx, double ty, double tz) {
		double distance = Math.sqrt((tx - ex) * (tx - ex) + (ty - ey) * (ty - ey) + (tz - ez) * (tz - ez));
		if (distance <= WALK_DISTANCE) {
			return null;
		}
		Search search = new Search(world, ex, ey, ez, tx, ty, tz);
		List<Cand> starts = search.look(new double[] {(tx - ex) / distance, (ty - ey) / distance, (tz - ez) / distance});
		Cand best = null;
		for (Cand start : starts) {
			Cand end = search.slide(start);
			if (best == null || end.score() < best.score()) {
				best = end;
			}
		}
		if (best == null || best.score() > distance - MIN_PROGRESS) {
			return null;
		}
		return hopOf(search, best, ex, ey, ez);
	}

	/** The hop for a block that was found from this search: aims at the top of the block when that is seen first. */
	static Hop hopOf(Search search, Cand cand, double ex, double ey, double ez) {
		Cand aim = search.candidate(cand.x(), cand.y(), cand.z());
		double ax = aim != null ? aim.hitX() : cand.hitX();
		double ay = aim != null ? aim.hitY() : cand.hitY();
		double az = aim != null ? aim.hitZ() : cand.hitZ();
		double length = Math.sqrt((ax - ex) * (ax - ex) + (ay - ey) * (ay - ey) + (az - ez) * (az - ez));
		return new Hop(cand.x(), cand.y(), cand.z(), ax, ay, az, cand.score(), length);
	}

	/** The search for one eye position and spot. */
	static final class Search {
		private final World world;
		private final double ex;
		private final double ey;
		private final double ez;
		private final double tx;
		private final double ty;
		private final double tz;
		private final int spotX;
		private final int spotY;
		private final int spotZ;

		Search(World world, double ex, double ey, double ez, double tx, double ty, double tz) {
			this.world = world;
			this.ex = ex;
			this.ey = ey;
			this.ez = ez;
			this.tx = tx;
			this.ty = ty;
			this.tz = tz;
			this.spotX = (int) Math.floor(tx);
			this.spotY = (int) Math.floor(ty);
			this.spotZ = (int) Math.floor(tz);
		}

		private boolean landable(int x, int y, int z) {
			if (x == spotX && y == spotY && z == spotZ) {
				return false; // not onto the chest itself
			}
			return world.solid(x, y, z) && !world.solid(x, y + 1, z) && !world.solid(x, y + 2, z);
		}

		private double scoreOf(int x, int y, int z) {
			double dx = x + 0.5 - tx;
			double dy = y + 1.0 - ty;
			double dz = z + 0.5 - tz;
			return Math.sqrt(dx * dx + dy * dy + dz * dz);
		}

		/** The block, if a line from the eyes to the top of it reaches it first and within range. Null if not. */
		Cand candidate(int x, int y, int z) {
			if (!landable(x, y, z)) {
				return null;
			}
			double ax = x + 0.5;
			double ay = y + 1.0 - TOP_INSET;
			double az = z + 0.5;
			double length = Math.sqrt((ax - ex) * (ax - ex) + (ay - ey) * (ay - ey) + (az - ez) * (az - ez));
			if (length > RANGE - MARGIN || length < 1e-6) {
				return null;
			}
			double dx = (ax - ex) / length;
			double dy = (ay - ey) / length;
			double dz = (az - ez) / length;
			int[] hit = new int[3];
			double t = cast(world, ex, ey, ez, dx, dy, dz, RANGE - MARGIN, hit);
			if (t < 0 || hit[0] != x || hit[1] != y || hit[2] != z) {
				return null;
			}
			return new Cand(x, y, z, scoreOf(x, y, z), ex + dx * (t + INSIDE), ey + dy * (t + INSIDE), ez + dz * (t + INSIDE));
		}

		/** Looks in rings around a direction and returns the best few blocks that can be seen, best first. */
		List<Cand> look(double[] center) {
			return look(center, CONE_DEGREES, CONE_STEP, STARTS);
		}

		/**
		 * Looks in rings around a direction, up to maxDegrees away from it (180 is all around), and returns
		 * the best blocks that can be seen, best first, at most limit of them.
		 */
		List<Cand> look(double[] center, double maxDegrees, double stepDegrees, int limit) {
			double[] reference = Math.abs(center[1]) < 0.9 ? new double[] {0, 1, 0} : new double[] {1, 0, 0};
			double[] u = normalize(cross(center, reference));
			double[] v = cross(center, u);
			double stepRadians = Math.toRadians(stepDegrees);
			List<Cand> found = new ArrayList<>();
			for (double degrees = 0; degrees <= maxDegrees + 1e-9; degrees += stepDegrees) {
				double angle = Math.toRadians(degrees);
				double sin = Math.sin(angle);
				double cos = Math.cos(angle);
				int count = degrees == 0 ? 1 : Math.max(1, (int) Math.round(2 * Math.PI * sin / stepRadians));
				for (int i = 0; i < count; i++) {
					double around = 2 * Math.PI * i / count;
					double dx = center[0] * cos + (u[0] * Math.cos(around) + v[0] * Math.sin(around)) * sin;
					double dy = center[1] * cos + (u[1] * Math.cos(around) + v[1] * Math.sin(around)) * sin;
					double dz = center[2] * cos + (u[2] * Math.cos(around) + v[2] * Math.sin(around)) * sin;
					int[] hit = new int[3];
					double t = cast(world, ex, ey, ez, dx, dy, dz, RANGE - MARGIN, hit);
					if (t < 0 || !landable(hit[0], hit[1], hit[2])) {
						continue;
					}
					boolean known = false;
					for (Cand other : found) {
						if (other.x() == hit[0] && other.y() == hit[1] && other.z() == hit[2]) {
							known = true;
							break;
						}
					}
					if (!known) {
						found.add(new Cand(hit[0], hit[1], hit[2], scoreOf(hit[0], hit[1], hit[2]),
							ex + dx * (t + INSIDE), ey + dy * (t + INSIDE), ez + dz * (t + INSIDE)));
					}
				}
			}
			found.sort(Comparator.comparingDouble(Cand::score));
			return found.size() > limit ? new ArrayList<>(found.subList(0, limit)) : found;
		}

		/**
		 * Every block that can be seen and warped to around here, found by looking down each column of blocks:
		 * every 2nd column close by and every 4th farther out, and at most a few places per column (it finds
		 * floors at every distance, which lines in the air cannot). Used to plan a whole route.
		 */
		List<Cand> columns() {
			List<Cand> found = new ArrayList<>();
			int reach = (int) Math.floor(RANGE - MARGIN);
			int cx = (int) Math.floor(ex);
			int cy = (int) Math.floor(ey);
			int cz = (int) Math.floor(ez);
			for (int x = cx - reach; x <= cx + reach; x++) {
				for (int z = cz - reach; z <= cz + reach; z++) {
					double hx = x + 0.5 - ex;
					double hz = z + 0.5 - ez;
					double flat = hx * hx + hz * hz;
					if (flat > (double) reach * reach) {
						continue;
					}
					int every = flat <= NEAR_COLUMNS * NEAR_COLUMNS ? 2 : 4;
					if (Math.floorMod(x, every) != 0 || Math.floorMod(z, every) != 0) {
						continue;
					}
					int top = cy + COLUMN_UP;
					boolean above1 = world.solid(x, top + 1, z);
					boolean above2 = world.solid(x, top + 2, z);
					int levels = 0;
					for (int y = top; y >= cy - COLUMN_DOWN && levels < COLUMN_LEVELS; y--) {
						boolean here = world.solid(x, y, z);
						if (here && !above1 && !above2) {
							Cand cand = candidate(x, y, z);
							if (cand != null) {
								found.add(cand);
								levels++;
							}
						}
						above2 = above1;
						above1 = here;
					}
				}
			}
			return found;
		}

		/** Moves to the visible block around this one that is closest to the spot, again and again, until none is closer. */
		Cand slide(Cand start) {
			Cand current = start;
			for (int step = 0; step < MAX_SLIDES; step++) {
				List<int[]> options = new ArrayList<>();
				List<Double> scores = new ArrayList<>();
				for (int dx = -REACH; dx <= REACH; dx++) {
					for (int dy = -REACH; dy <= REACH; dy++) {
						for (int dz = -REACH; dz <= REACH; dz++) {
							if (dx == 0 && dy == 0 && dz == 0) {
								continue;
							}
							int x = current.x() + dx;
							int y = current.y() + dy;
							int z = current.z() + dz;
							double score = scoreOf(x, y, z);
							if (score < current.score() - 1e-6) {
								options.add(new int[] {x, y, z});
								scores.add(score);
							}
						}
					}
				}
				Integer[] order = new Integer[options.size()];
				for (int i = 0; i < order.length; i++) {
					order[i] = i;
				}
				Arrays.sort(order, Comparator.comparingDouble(scores::get));
				Cand next = null;
				for (int i : order) {
					int[] block = options.get(i);
					next = candidate(block[0], block[1], block[2]);
					if (next != null) {
						break;
					}
				}
				if (next == null) {
					break;
				}
				current = next;
			}
			return current;
		}
	}

	/**
	 * The first solid block along a line from the eyes (dir must be length 1): its position goes into hit and
	 * the distance to it is returned. Returns -1 if there is none within max.
	 */
	private static double cast(World world, double ox, double oy, double oz, double dx, double dy, double dz,
							   double max, int[] hit) {
		int x = (int) Math.floor(ox);
		int y = (int) Math.floor(oy);
		int z = (int) Math.floor(oz);
		int stepX = dx > 0 ? 1 : -1;
		int stepY = dy > 0 ? 1 : -1;
		int stepZ = dz > 0 ? 1 : -1;
		double deltaX = dx == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dx);
		double deltaY = dy == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dy);
		double deltaZ = dz == 0 ? Double.POSITIVE_INFINITY : Math.abs(1.0 / dz);
		double nextX = dx == 0 ? Double.POSITIVE_INFINITY : (dx > 0 ? x + 1 - ox : ox - x) * deltaX;
		double nextY = dy == 0 ? Double.POSITIVE_INFINITY : (dy > 0 ? y + 1 - oy : oy - y) * deltaY;
		double nextZ = dz == 0 ? Double.POSITIVE_INFINITY : (dz > 0 ? z + 1 - oz : oz - z) * deltaZ;
		while (true) {
			double t;
			if (nextX < nextY && nextX < nextZ) {
				t = nextX;
				x += stepX;
				nextX += deltaX;
			} else if (nextY < nextZ) {
				t = nextY;
				y += stepY;
				nextY += deltaY;
			} else {
				t = nextZ;
				z += stepZ;
				nextZ += deltaZ;
			}
			if (t > max) {
				return -1;
			}
			if (world.solid(x, y, z)) {
				hit[0] = x;
				hit[1] = y;
				hit[2] = z;
				return t;
			}
		}
	}

	private static double[] cross(double[] a, double[] b) {
		return new double[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static double[] normalize(double[] a) {
		double length = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
		return new double[] {a[0] / length, a[1] / length, a[2] / length};
	}
}
