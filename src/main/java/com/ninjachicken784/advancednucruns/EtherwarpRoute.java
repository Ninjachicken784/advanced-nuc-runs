package com.ninjachicken784.advancednucruns;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Plans the whole way to a spot (the Tools chest) as a chain of Etherwarps. One hop is a block that can be
 * seen from where you stand, see {@link EtherwarpHop}. A route is searched the way a path is: from where
 * you stand, every block that can be seen is a place to go next, from there again, and so on, trying the
 * ones closest to the chest first and backing out of dead ends. So it does not land you in a pocket with no
 * way on, as picking only the closest block does. Contains no Minecraft code, so it can be tested on its own.
 */
public final class EtherwarpRoute {
	/** How high your eyes are above your feet while sneaking, which is how you Etherwarp. */
	public static final double EYE_HEIGHT = 1.54;
	/** The route is done when it lands this close to the chest (centre of the block you stand on to the chest). */
	public static final double GOAL_DISTANCE = 4.0;

	private static final int MAX_EXPANSIONS = 1500;
	/** What one more hop costs, in blocks, when judging routes: a hop that is not worth this much is not taken lightly. */
	private static final double HOP_COST = 20.0;
	/** Blocks that are this close (in this grid) count as the same place, so the search does not go in circles. */
	private static final int CELL = 3;
	/** A hop shorter than this is not worth it. */
	private static final double MIN_HOP = 3.0;
	private static final int SLID_NEAR = 5;

	/** One hop of the route and the place the eyes are when aiming it. */
	public record Step(EtherwarpHop.Hop hop, double eyeX, double eyeY, double eyeZ) {
		/** Where you stand after this hop (feet). */
		public double standX() {
			return hop.x() + 0.5;
		}

		public double standY() {
			return hop.y() + 1.0;
		}

		public double standZ() {
			return hop.z() + 0.5;
		}
	}

	/** The hops, in order. complete is false if no way to the chest was found: the hops then go as far as could be found. */
	public record Plan(List<Step> steps, boolean complete) { }

	private static final class Node {
		final EtherwarpHop.Cand cand;
		final Node parent;
		final int hops;
		final double f;
		final double eyeX;
		final double eyeY;
		final double eyeZ;

		Node(EtherwarpHop.Cand cand, Node parent, double eyeX, double eyeY, double eyeZ) {
			this.cand = cand;
			this.parent = parent;
			this.hops = parent == null ? 1 : parent.hops + 1;
			this.f = hops * HOP_COST + cand.score();
			this.eyeX = eyeX;
			this.eyeY = eyeY;
			this.eyeZ = eyeZ;
		}
	}

	private final EtherwarpHop.World world;
	private final double tx;
	private final double ty;
	private final double tz;
	private final PriorityQueue<Node> open = new PriorityQueue<>(Comparator.comparingDouble(n -> n.f));
	private final Set<List<Integer>> seen = new HashSet<>();
	private Node best;
	private Node goal;

	private EtherwarpRoute(EtherwarpHop.World world, double tx, double ty, double tz) {
		this.world = world;
		this.tx = tx;
		this.ty = ty;
		this.tz = tz;
	}

	/**
	 * The route from the eyes at (ex, ey, ez) to the chest block whose middle is (tx, ty, tz). It gives up after
	 * maxMillis, or when it has tried enough places, and then returns the best way it found (complete is false).
	 * Closer than {@link EtherwarpHop#WALK_DISTANCE} there is nothing to plan: you walk.
	 */
	public static Plan plan(EtherwarpHop.World world, double ex, double ey, double ez, double tx, double ty, double tz,
							long maxMillis) {
		double distance = Math.sqrt((tx - ex) * (tx - ex) + (ty - ey) * (ty - ey) + (tz - ez) * (tz - ez));
		if (distance <= EtherwarpHop.WALK_DISTANCE) {
			return new Plan(List.of(), true);
		}
		EtherwarpRoute search = new EtherwarpRoute(world, tx, ty, tz);
		long deadline = System.nanoTime() + maxMillis * 1_000_000L;
		search.expand(null, ex, ey, ez);
		int expansions = 0;
		while (search.goal == null && !search.open.isEmpty() && expansions < MAX_EXPANSIONS && System.nanoTime() < deadline) {
			Node node = search.open.poll();
			expansions++;
			search.expand(node, node.cand.x() + 0.5, node.cand.y() + 1.0 + EYE_HEIGHT, node.cand.z() + 0.5);
		}
		Node end = search.goal != null ? search.goal : search.best;
		if (end == null) {
			return new Plan(List.of(), false);
		}
		List<Step> steps = new ArrayList<>();
		for (Node node = end; node != null; node = node.parent) {
			EtherwarpHop.Search at = new EtherwarpHop.Search(world, node.eyeX, node.eyeY, node.eyeZ, tx, ty, tz);
			EtherwarpHop.Cand cand = node.cand;
			if (node == search.goal) {
				// The last hop gets as close to the chest as it can.
				EtherwarpHop.Cand closer = at.slide(cand);
				if (closer.score() < cand.score()) {
					cand = closer;
				}
			}
			steps.add(new Step(EtherwarpHop.hopOf(at, cand, node.eyeX, node.eyeY, node.eyeZ), node.eyeX, node.eyeY, node.eyeZ));
		}
		Collections.reverse(steps);
		return new Plan(List.copyOf(steps), search.goal != null);
	}

	/** Finds the places that can be hopped to from these eyes and adds the new ones to the search. */
	private void expand(Node parent, double eyeX, double eyeY, double eyeZ) {
		EtherwarpHop.Search at = new EtherwarpHop.Search(world, eyeX, eyeY, eyeZ, tx, ty, tz);
		for (EtherwarpHop.Cand cand : successors(at, eyeX, eyeY, eyeZ)) {
			if (!seen.add(List.of(Math.floorDiv(cand.x(), CELL), Math.floorDiv(cand.y(), CELL), Math.floorDiv(cand.z(), CELL)))) {
				continue;
			}
			Node node = new Node(cand, parent, eyeX, eyeY, eyeZ);
			if (best == null || cand.score() < best.cand.score()) {
				best = node;
			}
			if (cand.score() <= GOAL_DISTANCE) {
				goal = node;
				return;
			}
			open.add(node);
		}
	}

	/**
	 * The blocks worth hopping to from here: the ones toward the chest (slid along the ground as close to it as
	 * they get), and every other place that can be seen, one for each 8 block cube (the one in it closest to the
	 * chest), so a way round a wall or out of a pocket is there to be found.
	 */
	private List<EtherwarpHop.Cand> successors(EtherwarpHop.Search at, double eyeX, double eyeY, double eyeZ) {
		double dx = tx - eyeX;
		double dy = ty - eyeY;
		double dz = tz - eyeZ;
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		List<EtherwarpHop.Cand> all = new ArrayList<>();
		if (length > 1e-6) {
			for (EtherwarpHop.Cand start : at.look(new double[] {dx / length, dy / length, dz / length})) {
				all.add(at.slide(start));
			}
		}

		List<EtherwarpHop.Cand> seenFromHere = new ArrayList<>();
		for (EtherwarpHop.Cand cand : at.columns()) {
			double ax = cand.x() + 0.5 - eyeX;
			double ay = cand.y() + 1.0 - eyeY;
			double az = cand.z() + 0.5 - eyeZ;
			if (ax * ax + ay * ay + az * az >= MIN_HOP * MIN_HOP) {
				seenFromHere.add(cand);
			}
		}
		seenFromHere.sort(Comparator.comparingDouble(EtherwarpHop.Cand::score));
		for (int i = 0; i < seenFromHere.size(); i++) {
			all.add(i < SLID_NEAR ? at.slide(seenFromHere.get(i)) : seenFromHere.get(i));
		}
		all.sort(Comparator.comparingDouble(EtherwarpHop.Cand::score));
		return all;
	}

}
