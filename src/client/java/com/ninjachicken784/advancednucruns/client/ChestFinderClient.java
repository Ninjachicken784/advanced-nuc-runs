package com.ninjachicken784.advancednucruns.client;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;

import com.ninjachicken784.advancednucruns.ChestFinder;
import com.ninjachicken784.advancednucruns.AdvancedNucRuns;
import com.ninjachicken784.advancednucruns.DivanTracker;
import com.ninjachicken784.advancednucruns.EtherwarpHop;
import com.ninjachicken784.advancednucruns.EtherwarpRoute;

/**
 * The Metal Detector chest finder of the Tools Tracker. It reads the "TREASURE: 7.3m" distance the
 * detector shows, asks {@link ChestFinder} where the chest is (after every reading, so it is fast),
 * and draws a box, a label and a line to it. It also plans the whole way there as a chain of Etherwarps
 * (purple blocks and lines, see {@link EtherwarpRoute}) on a background thread. Opening a chest starts the
 * Tools Tracker timer and clears the finder for the next chest.
 */
final class ChestFinderClient {
	private static final ChestFinder FINDER = new ChestFinder();
	private static final Pattern TREASURE = Pattern.compile("TREASURE:\\s*([0-9]+(?:\\.[0-9]+)?)\\s*m");
	private static final int CENTER_CHECK_TICKS = 20;
	private static final int GOLD = ARGB.color(255, 255, 200, 0);
	private static final int GOLD_FILL = ARGB.color(80, 255, 200, 0);
	private static final int YELLOW = ARGB.color(255, 255, 255, 85);
	private static final GizmoStyle BEST_STYLE = GizmoStyle.strokeAndFill(GOLD, 3.0f, GOLD_FILL);
	private static final GizmoStyle MAYBE_STYLE = GizmoStyle.stroke(YELLOW, 2.0f);
	/** Every spot a chest could be at, before any reading has ruled some out. Thin and faint. */
	private static final GizmoStyle POSSIBLE_STYLE = GizmoStyle.stroke(ARGB.color(170, 200, 200, 200), 1.0f);
	/** Past this many spots left, only the one to walk to gets a label, so the screen stays readable. */
	private static final int MAX_LABELS = 8;
	private static final int PURPLE = ARGB.color(255, 170, 0, 255);
	private static final int PURPLE_FILL = ARGB.color(110, 170, 0, 255);
	private static final int PURPLE_DIM = ARGB.color(200, 140, 70, 200);
	private static final GizmoStyle HOP_STYLE = GizmoStyle.strokeAndFill(PURPLE, 3.0f, PURPLE_FILL);
	/** The hops after the next one: thinner and fainter. */
	private static final GizmoStyle LATER_HOP_STYLE = GizmoStyle.strokeAndFill(PURPLE_DIM, 2.0f, ARGB.color(50, 170, 0, 255));
	private static final int ROUTE_TICKS = 5;
	/** The most time the planner may take, and the least time between two plans. */
	private static final long PLAN_MILLIS = 2500L;
	private static final long REPLAN_GAP_MILLIS = 700L;
	/** A route with no way found is tried again after this long (more of the world may have loaded). */
	private static final long RETRY_MILLIS = 8000L;
	/** Farther than this from where the route starts (and not at one of its blocks), and it is planned again. */
	private static final double OFF_ROUTE = 2.5;
	private static final ExecutorService PLANNER = Executors.newSingleThreadExecutor(task -> {
		Thread thread = new Thread(task, "anc-etherwarp-route");
		thread.setDaemon(true);
		return thread;
	});

	/** The Etherwarp route to one chest spot, planned from where the feet were (originX, originY, originZ). */
	private record RouteView(ChestFinder.Spot spot, List<EtherwarpRoute.Step> steps, boolean complete, double originX,
							 double originY, double originZ, long plannedAt) { }

	private static volatile ChestFinder.Result result = ChestFinder.Result.NONE;
	/** What the tick and the drawing use. Only the tick changes it. */
	private static volatile RouteView route;
	/** What the planner thread has finished, for the tick to pick up. */
	private static volatile RouteView planned;
	/** Something short to show next to the chest label when there is no route: planning, or none found. */
	private static volatile String routeNote = "";
	private static volatile boolean planning;
	private static boolean routeFailed;
	private static long lastPlanMillis;
	private static int routeTicks;
	private static boolean keeperHintShown;
	private static int ticks;
	private static int inventoryTicks;
	private static long lastOpenMillis;

	private ChestFinderClient() { }

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (++ticks >= CENTER_CHECK_TICKS) {
				ticks = 0;
				if (HudVisibility.toolsOn() && !FINDER.hasCenter()) {
					findCenter(client);
				}
			}
			if (++routeTicks >= ROUTE_TICKS) {
				routeTicks = 0;
				updateRoute(client);
			}
			if (++inventoryTicks >= 10) {
				inventoryTicks = 0;
				if (HudVisibility.toolsOn()) {
					checkInventory(client);
				}
			}
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> reset(true));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() && HudVisibility.toolsOn() && HudVisibility.inCrystalHollows()
				&& level.getBlockState(hit.getBlockPos()).is(Blocks.CHEST)) {
				chestOpened(hit.getBlockPos());
			}
			return InteractionResult.PASS;
		});
	}

	/** A set is counted the moment all four Scavenged tools are in the inventory. */
	private static void checkInventory(Minecraft client) {
		if (client.player == null) {
			return;
		}
		DivanTracker.Tool[] tools = DivanTracker.Tool.values();
		boolean[] has = new boolean[tools.length];
		var inventory = client.player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			var stack = inventory.getItem(slot);
			if (stack.isEmpty()) {
				continue;
			}
			String name = stack.getHoverName().getString();
			for (int i = 0; i < tools.length; i++) {
				if (name.contains(tools[i].itemName())) {
					has[i] = true;
				}
			}
		}
		if (AdvancedNucRunsClient.DIVAN.inventory(has, AdvancedNucRunsClient.nowMillis())) {
			TrackerStore.save();
			AdvancedNucRunsClient.chatNotice("Set complete! " + AdvancedNucRunsClient.DIVAN.sets() + " sets");
		}
	}

	private static void reset(boolean everything) {
		if (everything) {
			FINDER.resetAll();
			keeperHintShown = false;
		} else {
			FINDER.clearReadings();
		}
		result = ChestFinder.Result.NONE;
		route = null;
		planned = null;
		routeNote = "";
	}

	private static void chestOpened(BlockPos pos) {
		long now = AdvancedNucRunsClient.nowMillis();
		if (now - lastOpenMillis < 1500L) {
			return;
		}
		lastOpenMillis = now;
		AdvancedNucRunsClient.DIVAN.chestOpened(now);
		TrackerStore.save();
		reset(false);
	}

	/** The center of the Mines is a fixed offset from the Keeper of Diamond, Lapis, Emerald or Gold. */
	private static void findCenter(Minecraft client) {
		if (client.level == null) {
			return;
		}
		for (Entity entity : client.level.entitiesForRendering()) {
			Component name = entity.getCustomName();
			if (name == null) {
				continue;
			}
			String text = name.getString().replaceAll("§.", "");
			int at = text.indexOf("Keeper of ");
			if (at < 0) {
				continue;
			}
			int[] offset = switch (text.substring(at + "Keeper of ".length()).strip().toLowerCase(Locale.ROOT)) {
				case "diamond" -> new int[] {33, 0, 3};
				case "lapis" -> new int[] {-33, 0, -3};
				case "emerald" -> new int[] {-3, 0, 33};
				case "gold" -> new int[] {3, 0, -33};
				default -> null;
			};
			if (offset != null) {
				FINDER.setCenter((int) Math.floor(entity.getX()) + offset[0], (int) Math.floor(entity.getY()) + offset[1],
					(int) Math.floor(entity.getZ()) + offset[2]);
				AdvancedNucRunsClient.chatNotice("Chest finder ready.");
				return;
			}
		}
	}

	/** Reads a line of chat or of the action bar. Returns true if it was a detector distance. */
	static boolean onMessage(String message) {
		if (!HudVisibility.toolsOn() || !HudVisibility.inCrystalHollows()) {
			return false;
		}
		Matcher matcher = TREASURE.matcher(message.replaceAll("§.", ""));
		if (!matcher.find()) {
			return false;
		}
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return true;
		}
		if (!FINDER.hasCenter()) {
			findCenter(client);
		}
		if (!FINDER.hasCenter()) {
			if (!keeperHintShown) {
				keeperHintShown = true;
				AdvancedNucRunsClient.chatNotice("Chest finder: walk up to a Keeper in the Mines of Divan once, then it points at chests.");
			}
			return true;
		}
		double distance = Double.parseDouble(matcher.group(1));
		double eyeShift = client.player.getEyeHeight() - 1.62d;
		FINDER.addReading(client.player.getX(), client.player.getY() + eyeShift, client.player.getZ(), distance);
		result = FINDER.solve();
		return true;
	}

	/**
	 * The spot to go to: the finder's guess when it is sure, otherwise the nearest one that still fits the
	 * readings, since walking there gives the next reading fastest. Null if no reading has ruled anything out.
	 */
	private static ChestFinder.Spot pickTarget(Vec3 eye, ChestFinder.Result current) {
		List<ChestFinder.Spot> spots = current.spots();
		if (spots.isEmpty()) {
			return null;
		}
		ChestFinder.Spot target = current.best();
		if (!current.certain()) {
			double nearest = Double.MAX_VALUE;
			for (ChestFinder.Spot spot : spots) {
				double distance = eye.distanceTo(centerOf(spot));
				if (distance < nearest) {
					nearest = distance;
					target = spot;
				}
			}
		}
		return target;
	}

	/** The spot the route goes to: the one to walk to, or before any reading the nearest spot a chest can be at. */
	private static ChestFinder.Spot routeTarget(Vec3 eye, ChestFinder.Result current) {
		ChestFinder.Spot target = pickTarget(eye, current);
		if (target != null) {
			return target;
		}
		double nearest = Double.MAX_VALUE;
		for (ChestFinder.Spot spot : FINDER.allSpots()) {
			double distance = eye.distanceTo(centerOf(spot));
			if (distance < nearest) {
				nearest = distance;
				target = spot;
			}
		}
		return target;
	}

	/**
	 * Keeps the Etherwarp route up to date a few times a second: takes the finished plan, drops the hops you
	 * have already warped to, and asks the planner for a new route when there is none, the chest spot changed
	 * or you are somewhere else than the route starts.
	 */
	private static void updateRoute(Minecraft client) {
		if (routeFailed || client.player == null || client.level == null || !HudVisibility.modOn()
			|| !HudVisibility.toolsOn() || !HudVisibility.inCrystalHollows() || !FINDER.hasCenter()
			|| !AdvancedNucRunsClient.SETTINGS.etherwarpHopEnabled()) {
			route = null;
			planned = null;
			routeNote = "";
			return;
		}
		Vec3 eye = client.player.getEyePosition();
		ChestFinder.Spot target = routeTarget(eye, result);
		if (target == null || eye.distanceTo(centerOf(target)) <= EtherwarpHop.WALK_DISTANCE) {
			route = null;
			planned = null;
			routeNote = "";
			return;
		}
		double px = client.player.getX();
		double py = client.player.getY();
		double pz = client.player.getZ();
		long now = AdvancedNucRunsClient.nowMillis();

		RouteView fresh = planned;
		if (fresh != null) {
			planned = null;
			route = fresh;
		}
		RouteView view = route;
		if (view != null && !view.spot().equals(target)) {
			view = null;
		}
		if (view != null) {
			view = advance(view, px, py, pz);
		}
		route = view;

		boolean near = view != null && Math.abs(px - view.originX()) <= OFF_ROUTE && Math.abs(py - view.originY()) <= OFF_ROUTE
			&& Math.abs(pz - view.originZ()) <= OFF_ROUTE;
		boolean stale = view != null && view.steps().isEmpty() && now - view.plannedAt() > RETRY_MILLIS;
		if ((view == null || !near || stale) && !planning && now - lastPlanMillis >= REPLAN_GAP_MILLIS) {
			startPlan(client, target, px, py, pz, now);
		}
	}

	/** Drops the hops up to the last one you are standing on, so what is left is what still has to be done. */
	private static RouteView advance(RouteView view, double px, double py, double pz) {
		List<EtherwarpRoute.Step> steps = view.steps();
		for (int i = steps.size() - 1; i >= 0; i--) {
			EtherwarpRoute.Step step = steps.get(i);
			if (Math.abs(px - step.standX()) <= 1.6 && Math.abs(pz - step.standZ()) <= 1.6 && Math.abs(py - step.standY()) <= 1.6) {
				if (i + 1 >= steps.size()) {
					return null; // at the end of the route
				}
				List<EtherwarpRoute.Step> rest = List.copyOf(steps.subList(i + 1, steps.size()));
				EtherwarpRoute.Step next = rest.get(0);
				return new RouteView(view.spot(), rest, view.complete(), next.eyeX(),
					next.eyeY() - EtherwarpRoute.EYE_HEIGHT, next.eyeZ(), view.plannedAt());
			}
		}
		return view;
	}

	/** Plans on another thread, since looking at thousands of blocks takes a moment. */
	private static void startPlan(Minecraft client, ChestFinder.Spot target, double px, double py, double pz, long now) {
		planning = true;
		lastPlanMillis = now;
		if (route == null) {
			routeNote = "planning the Etherwarp route";
		}
		ClientLevel level = client.level;
		Vec3 to = centerOf(target);
		PLANNER.execute(() -> {
			try {
				EtherwarpRoute.Plan plan = EtherwarpRoute.plan(new LevelBlocks(level), px, py + EtherwarpRoute.EYE_HEIGHT, pz,
					to.x, to.y, to.z, PLAN_MILLIS);
				if (Minecraft.getInstance().level == level) {
					planned = new RouteView(target, plan.steps(), plan.complete(), px, py, pz, AdvancedNucRunsClient.nowMillis());
					routeNote = plan.steps().isEmpty() ? "no Etherwarp route found"
						: plan.complete() ? "" : "Etherwarp route stops short";
				}
			} catch (RuntimeException | LinkageError e) {
				routeFailed = true;
				planned = null;
				routeNote = "";
				AdvancedNucRuns.LOGGER.warn("The Etherwarp route failed and is switched off until the game restarts", e);
			} finally {
				planning = false;
			}
		});
	}

	private static String noteSuffix() {
		String note = routeNote;
		return note.isEmpty() ? "" : " - " + note;
	}

	/** Draws the route to this spot: purple blocks and lines, then a gold line on to the chest. False if there is none. */
	private static boolean drawRoute(Vec3 from, ChestFinder.Spot target) {
		RouteView view = route;
		if (view == null || !view.spot().equals(target) || view.steps().isEmpty()) {
			return false;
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
		if (view.complete()) {
			Gizmos.line(previous, centerOf(target), GOLD, 1.5f).setAlwaysOnTop();
		}
		return true;
	}

	/** The blocks of the world the way the Etherwarp search needs them: solid, or not. */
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
				return true; // not loaded: counts as solid, so nothing is landed on there
			}
			BlockState state = level.getBlockState(pos);
			return !state.getCollisionShape(level, pos).isEmpty();
		}
	}

	private static AABB boxOf(ChestFinder.Spot spot) {
		return new AABB(spot.x(), spot.y(), spot.z(), spot.x() + 1.0, spot.y() + 1.0, spot.z() + 1.0);
	}

	private static Vec3 centerOf(ChestFinder.Spot spot) {
		return new Vec3(spot.x() + 0.5, spot.y() + 0.5, spot.z() + 0.5);
	}

	static void render() {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || !HudVisibility.toolsOn() || !HudVisibility.inCrystalHollows()
			|| !FINDER.hasCenter()) {
			return;
		}
		ChestFinder.Result current = result;
		List<ChestFinder.Spot> spots = current.spots();

		Vec3 eye = client.player.getEyePosition();
		Vec3 from = new Vec3(eye.x, eye.y - 0.6, eye.z);

		// Nothing is ruled out yet (or no known spot fits): mark every place a chest can be, and show the way
		// to the nearest one, since walking there gives the first reading fastest.
		if (spots.isEmpty()) {
			for (ChestFinder.Spot spot : FINDER.allSpots()) {
				Gizmos.cuboid(boxOf(spot), POSSIBLE_STYLE).setAlwaysOnTop();
			}
			ChestFinder.Spot nearest = routeTarget(eye, current);
			if (nearest != null) {
				drawRoute(from, nearest);
				if (!routeNote.isEmpty()) {
					Gizmos.billboardText("Nearest spot (" + Math.round(eye.distanceTo(centerOf(nearest))) + "m)" + noteSuffix(),
						new Vec3(nearest.x() + 0.5, nearest.y() + 1.6, nearest.z() + 0.5),
						TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
				}
			}
			return;
		}

		// Only the spots that still fit the readings are drawn. The one to walk to is the guess when
		// the finder is sure, otherwise the nearest one, since walking there gives the next reading fastest.
		ChestFinder.Spot target = pickTarget(eye, current);

		boolean labelAll = spots.size() <= MAX_LABELS;
		for (ChestFinder.Spot spot : spots) {
			boolean isTarget = spot == target;
			Gizmos.cuboid(boxOf(spot), isTarget ? BEST_STYLE : MAYBE_STYLE).setAlwaysOnTop();
			if (!isTarget && !labelAll) {
				continue;
			}
			String label = isTarget
				? (current.certain() ? "Treasure chest" : "Chest? " + spots.size() + " spots left")
				: "maybe";
			Gizmos.billboardText(label + " (" + Math.round(eye.distanceTo(centerOf(spot))) + "m)" + (isTarget ? noteSuffix() : ""),
				new Vec3(spot.x() + 0.5, spot.y() + 1.6, spot.z() + 0.5),
				TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
		}

		if (!drawRoute(from, target)) {
			Gizmos.line(from, centerOf(target), GOLD, 2.0f).setAlwaysOnTop();
		}
	}
}
