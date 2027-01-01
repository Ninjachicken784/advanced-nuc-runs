package com.ninjachicken784.advancednucruns.client;

import java.util.List;
import java.util.Locale;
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

/**
 * The Metal Detector chest finder of the Tools Tracker. It reads the "TREASURE: 7.3m" distance the
 * detector shows, asks {@link ChestFinder} where the chest is (after every reading, so it is fast),
 * and draws a box, a label and a line to it. It also picks the block to Etherwarp to next (a purple
 * block and a line, see {@link EtherwarpHop}). Opening a chest starts the Tools Tracker timer and
 * clears the finder for the next chest.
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
	private static final GizmoStyle HOP_STYLE = GizmoStyle.strokeAndFill(PURPLE, 3.0f, PURPLE_FILL);
	/** Etherwarp is done sneaking, and Hypixel measures the line from the sneaking eye height. */
	private static final double WARP_EYE_HEIGHT = 1.54;
	private static final int HOP_TICKS = 5;

	/** The next Etherwarp, worked out for this chest spot. */
	private record HopView(ChestFinder.Spot spot, EtherwarpHop.Hop hop) { }

	private static volatile ChestFinder.Result result = ChestFinder.Result.NONE;
	private static volatile HopView hop;
	private static boolean hopFailed;
	private static int hopTicks;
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
			if (++hopTicks >= HOP_TICKS) {
				hopTicks = 0;
				updateHop(client);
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
		hop = null;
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

	/** Works out the next Etherwarp a few times a second, so the drawing only has to read the answer. */
	private static void updateHop(Minecraft client) {
		if (hopFailed || client.player == null || client.level == null || !HudVisibility.toolsOn()
			|| !HudVisibility.inCrystalHollows() || !FINDER.hasCenter() || !HudVisibility.modOn()
			|| !AdvancedNucRunsClient.SETTINGS.etherwarpHopEnabled()) {
			hop = null;
			return;
		}
		ChestFinder.Spot target = pickTarget(client.player.getEyePosition(), result);
		if (target == null) {
			hop = null;
			return;
		}
		try {
			Vec3 to = centerOf(target);
			EtherwarpHop.Hop next = EtherwarpHop.find(new LevelBlocks(client.level), client.player.getX(),
				client.player.getY() + WARP_EYE_HEIGHT, client.player.getZ(), to.x, to.y, to.z);
			hop = next == null ? null : new HopView(target, next);
		} catch (RuntimeException | LinkageError e) {
			hop = null;
			hopFailed = true;
			AdvancedNucRuns.LOGGER.warn("The Etherwarp hop failed and is switched off until the game restarts", e);
		}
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

		// Nothing is ruled out yet (or no known spot fits): mark every place a chest can be.
		if (spots.isEmpty()) {
			for (ChestFinder.Spot spot : FINDER.allSpots()) {
				Gizmos.cuboid(boxOf(spot), POSSIBLE_STYLE).setAlwaysOnTop();
			}
			return;
		}

		// Only the spots that still fit the readings are drawn. The one to walk to is the guess when
		// the finder is sure, otherwise the nearest one, since walking there gives the next reading fastest.
		Vec3 eye = client.player.getEyePosition();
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
			Gizmos.billboardText(label + " (" + Math.round(eye.distanceTo(centerOf(spot))) + "m)",
				new Vec3(spot.x() + 0.5, spot.y() + 1.6, spot.z() + 0.5),
				TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
		}

		Vec3 from = new Vec3(eye.x, eye.y - 0.6, eye.z);
		HopView next = hop;
		if (next != null && next.spot().equals(target)) {
			// The route: a purple line to the block to Etherwarp to, then a thinner gold line on to the chest.
			EtherwarpHop.Hop h = next.hop();
			Gizmos.cuboid(new AABB(h.x(), h.y(), h.z(), h.x() + 1.0, h.y() + 1.0, h.z() + 1.0), HOP_STYLE).setAlwaysOnTop();
			Gizmos.line(from, new Vec3(h.aimX(), h.aimY(), h.aimZ()), PURPLE, 3.0f).setAlwaysOnTop();
			Gizmos.billboardText("Etherwarp here (" + Math.round(h.distance()) + "m)",
				new Vec3(h.x() + 0.5, h.y() + 1.6, h.z() + 0.5), TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
			Gizmos.line(new Vec3(h.x() + 0.5, h.y() + 1.5, h.z() + 0.5), centerOf(target), GOLD, 1.5f).setAlwaysOnTop();
		} else {
			Gizmos.line(from, centerOf(target), GOLD, 2.0f).setAlwaysOnTop();
		}
	}
}
