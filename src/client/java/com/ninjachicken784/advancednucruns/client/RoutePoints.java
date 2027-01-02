package com.ninjachicken784.advancednucruns.client;

import java.util.Map;
import java.util.TreeMap;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

/**
 * Route points set with {@code /anc R1}, {@code /anc R2}, ... (the block you stand on), and the Etherwarp
 * route between two of them with {@code /anc R1-R2}.
 */
final class RoutePoints {
	private static final GizmoStyle POINT_STYLE = GizmoStyle.stroke(ARGB.color(220, 120, 220, 255), 2.0f);
	private static final int TICKS = 5;
	private static final Map<Integer, BlockPos> POINTS = new TreeMap<>();
	private static final EtherwarpNavigator NAV = new EtherwarpNavigator();

	private record Leg(int from, int to, BlockPos start, BlockPos end) { }

	private static Leg leg;
	private static int ticks;

	private RoutePoints() { }

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (++ticks >= TICKS) {
				ticks = 0;
				update(client);
			}
		});
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			POINTS.clear();
			leg = null;
			NAV.clear();
		});
	}

	static String set(int number) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return "No player.";
		}
		BlockPos pos = client.player.getOnPos().immutable();
		POINTS.put(number, pos);
		if (leg != null && (leg.from() == number || leg.to() == number)) {
			leg = null;
			NAV.clear();
		}
		return "R" + number + " set at " + pos.getX() + " " + pos.getY() + " " + pos.getZ() + " (the block you stand on).";
	}

	static String show(int from, int to) {
		BlockPos a = POINTS.get(from);
		BlockPos b = POINTS.get(to);
		if (a == null) {
			return "R" + from + " is not set. Stand there and type /anc R" + from + ".";
		}
		if (b == null) {
			return "R" + to + " is not set. Stand there and type /anc R" + to + ".";
		}
		leg = new Leg(from, to, a, b);
		NAV.clear();
		return "Showing the Etherwarp route R" + from + " to R" + to + ".";
	}

	static String off() {
		leg = null;
		NAV.clear();
		return "Route hidden. Your points are kept.";
	}

	static String clearAll() {
		POINTS.clear();
		off();
		return "All route points cleared.";
	}

	private static Vec3 above(BlockPos pos) {
		return new Vec3(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
	}

	private static void update(Minecraft client) {
		Leg current = leg;
		if (current == null || client.player == null || client.level == null || !HudVisibility.modOn()) {
			return;
		}
		NAV.update(client, current, above(current.end()), above(current.start()));
	}

	static void render() {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || !HudVisibility.modOn()) {
			return;
		}
		for (Map.Entry<Integer, BlockPos> e : POINTS.entrySet()) {
			BlockPos p = e.getValue();
			Gizmos.cuboid(new AABB(p.getX(), p.getY(), p.getZ(), p.getX() + 1.0, p.getY() + 1.0, p.getZ() + 1.0), POINT_STYLE)
				.setAlwaysOnTop();
			Gizmos.billboardText("R" + e.getKey(), new Vec3(p.getX() + 0.5, p.getY() + 1.6, p.getZ() + 0.5),
				TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
		}
		Leg current = leg;
		if (current != null) {
			Vec3 start = above(current.start());
			NAV.draw(new Vec3(start.x, start.y + 0.9, start.z), current, above(current.end()));
			String note = NAV.note();
			if (!note.isEmpty()) {
				Vec3 end = above(current.end());
				Gizmos.billboardText("R" + current.to() + " - " + note, new Vec3(end.x, end.y + 1.2, end.z),
					TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
			}
		}
	}
}
