package com.ninjachicken784.advancednucruns.client;

import net.minecraft.client.Minecraft;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.ARGB;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

import com.ninjachicken784.advancednucruns.Waypoint;

/**
 * Draws every waypoint as a red box with a label. Both are marked "always on top", so they
 * show through blocks and terrain.
 */
final class WaypointRenderer {
	private static final int RED = ARGB.color(255, 255, 0, 0);
	private static final int RED_FILL = ARGB.color(70, 255, 0, 0);
	private static final int ORANGE = ARGB.color(255, 255, 140, 0);
	private static final GizmoStyle BLOCKED_STYLE = GizmoStyle.strokeAndFill(ORANGE, 3.0f, ARGB.color(90, 255, 140, 0));
	private static final float OUTLINE_WIDTH = 3.0f;
	private static final GizmoStyle BOX_STYLE = GizmoStyle.strokeAndFill(RED, OUTLINE_WIDTH, RED_FILL);

	private WaypointRenderer() { }

	static void register() {
		LevelRenderEvents.BEFORE_GIZMOS.register(WaypointRenderer::render);
	}

	private static void render(LevelRenderContext context) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || !HudVisibility.modOn()) {
			return;
		}

		ChestFinderClient.render();

		Vec3 eye = client.player.getEyePosition();

		var plan = AdvancedNucRunsClient.ETHERWARP.plan();
		var points = plan.points();
		for (int i = 0; i < points.size(); i++) {
			var point = points.get(i);
			// The red block is the one you stand on, one below the feet.
			int by = point.y() - 1;
			Gizmos.cuboid(new AABB(point.x(), by, point.z(), point.x() + 1.0, by + 1.0, point.z() + 1.0), BOX_STYLE)
				.setAlwaysOnTop();
			Vec3 center = new Vec3(point.x() + 0.5, by + 0.5, point.z() + 0.5);
			String name = i == 0 ? "Start" : i == points.size() - 1 ? "End" : "Warp " + i;
			Gizmos.billboardText(name + " (" + Math.round(eye.distanceTo(center)) + "m)",
				new Vec3(point.x() + 0.5, by + 1.6, point.z() + 0.5), TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
		}

		for (EtherwarpCheck.Blocked b : EtherwarpCheck.blocked()) {
			var pos = b.pos();
			Gizmos.cuboid(new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1.0, pos.getY() + 1.0, pos.getZ() + 1.0),
				BLOCKED_STYLE).setAlwaysOnTop();
			Gizmos.billboardText("Gemstone in the way: " + b.name(), new Vec3(pos.getX() + 0.5, pos.getY() + 1.6, pos.getZ() + 0.5),
				TextGizmo.Style.whiteAndCentered()).setAlwaysOnTop();
		}

		for (Waypoint w : AdvancedNucRunsClient.WAYPOINTS.list()) {
			Gizmos.cuboid(new AABB(w.x(), w.y(), w.z(), w.x() + 1.0, w.y() + 1.0, w.z() + 1.0), BOX_STYLE)
				.setAlwaysOnTop();

			Vec3 center = new Vec3(w.x() + 0.5, w.y() + 0.5, w.z() + 0.5);
			long distance = Math.round(eye.distanceTo(center));
			String text = w.label() + " (" + distance + "m)";

			Gizmos.billboardText(text, new Vec3(w.x() + 0.5, w.y() + 1.6, w.z() + 0.5), TextGizmo.Style.whiteAndCentered())
				.setAlwaysOnTop();
		}
	}
}
