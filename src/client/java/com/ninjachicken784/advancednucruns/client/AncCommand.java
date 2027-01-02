package com.ninjachicken784.advancednucruns.client;

import java.util.List;
import java.util.Locale;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;

import com.ninjachicken784.advancednucruns.CommandParser;
import com.ninjachicken784.advancednucruns.Format;
import com.ninjachicken784.advancednucruns.NucleusItems;
import com.ninjachicken784.advancednucruns.Waypoint;

final class AncCommand {
	private static final String ARGS = "args";

	private AncCommand() { }

	/**
	 * Builds the command under the given root name. Everything after the root is read as one
	 * piece of text and parsed by {@link CommandParser}, which ignores upper and lower case.
	 */
	static LiteralArgumentBuilder<FabricClientCommandSource> build(String name) {
		return ClientCommands.literal(name)
			.executes(context -> run(context, ""))
			.then(ClientCommands.argument(ARGS, StringArgumentType.greedyString())
				.suggests((context, builder) -> {
					String typed = builder.getRemainingLowerCase();
					for (String suggestion : CommandParser.SUGGESTIONS) {
						if (suggestion.toLowerCase(Locale.ROOT).startsWith(typed)) {
							builder.suggest(suggestion);
						}
					}
					return builder.buildFuture();
				})
				.executes(context -> run(context, StringArgumentType.getString(context, ARGS))));
	}

	private static int run(CommandContext<FabricClientCommandSource> context, String input) {
		FabricClientCommandSource source = context.getSource();
		CommandParser.Action action = CommandParser.parse(input);

		if (action instanceof CommandParser.Action.JungleTemple) {
			BlockPos pos = source.getPlayer().blockPosition();
			List<Waypoint> added = AdvancedNucRunsClient.WAYPOINTS.setJungleTemple(pos.getX(), pos.getY(), pos.getZ());
			source.sendFeedback(Component.literal("Jungle Temple waypoints set:"));
			for (Waypoint w : added) {
				source.sendFeedback(Component.literal(describe(w)));
			}
		} else if (action instanceof CommandParser.Action.AddWaypoint) {
			// The block you are standing on, not the one your legs are in.
			BlockPos pos = source.getPlayer().getOnPos();
			Waypoint w = AdvancedNucRunsClient.WAYPOINTS.addManual(pos.getX(), pos.getY(), pos.getZ());
			source.sendFeedback(Component.literal("Waypoint set: " + describe(w)));
		} else if (action instanceof CommandParser.Action.ClearAll) {
			int count = AdvancedNucRunsClient.WAYPOINTS.clearAll();
			source.sendFeedback(Component.literal("Cleared " + count + (count == 1 ? " waypoint." : " waypoints.")));
		} else if (action instanceof CommandParser.Action.ClearOne clearOne) {
			if (AdvancedNucRunsClient.WAYPOINTS.clear(clearOne.id())) {
				source.sendFeedback(Component.literal("Cleared waypoint " + clearOne.id() + "."));
			} else {
				source.sendError(Component.literal("There is no waypoint " + clearOne.id() + "."));
			}
		} else if (action instanceof CommandParser.Action.TimerStart) {
			AdvancedNucRunsClient.RUN_TIMER.start(System.nanoTime());
			source.sendFeedback(Component.literal("Run timer started."));
		} else if (action instanceof CommandParser.Action.TimerReset) {
			AdvancedNucRunsClient.RUN_TIMER.reset();
			source.sendFeedback(Component.literal("Run timer reset."));
		} else if (action instanceof CommandParser.Action.TimerMove || action instanceof CommandParser.Action.Gui) {
			RunHud.requestEditScreen();
		} else if (action instanceof CommandParser.Action.Tracker) {
			RunHud.requestTrackerScreen();
		} else if (action instanceof CommandParser.Action.Menu) {
			RunHud.requestMenuScreen();
		} else if (action instanceof CommandParser.Action.SessionReset) {
			SessionActions.reset();
		} else if (action instanceof CommandParser.Action.GoalShow) {
			source.sendFeedback(Component.literal(GoalHud.status()));
		} else if (action instanceof CommandParser.Action.GoalSet set) {
			long index = AdvancedNucRunsClient.LAST_DROPS.runIndex();
			if (set.runs() >= 0L) {
				AdvancedNucRunsClient.GOALS.set(set.goal(), set.runs(), index);
			} else if (!AdvancedNucRunsClient.GOALS.add(set.goal())) {
				source.sendError(Component.literal("Type your runs too the first time, for example /anc Goal "
					+ set.goal() + " 3300"));
				return Command.SINGLE_SUCCESS;
			}
			TrackerStore.save();
			source.sendFeedback(Component.literal("Goal set. " + GoalHud.status()));
		} else if (action instanceof CommandParser.Action.GoalClear clear) {
			if (clear.goal() == 0L) {
				AdvancedNucRunsClient.GOALS.clear();
			} else if (!AdvancedNucRunsClient.GOALS.remove(clear.goal())) {
				source.sendError(Component.literal("There is no such goal."));
				return Command.SINGLE_SUCCESS;
			}
			TrackerStore.save();
			source.sendFeedback(Component.literal("Goal removed."));
		} else if (action instanceof CommandParser.Action.RunTest runTest) {
			// A simulated run. It goes through the same steps as a real one, but leaves the live timer alone.
			RunResults.finished(runTest.nanos(), true);
		} else if (action instanceof CommandParser.Action.DropTest dropTest) {
			NucleusItems.Item item = dropTest.name().isEmpty()
				? NucleusItems.byKey("DIVANS_ALLOY") : NucleusItems.find(dropTest.name());
			if (item == null) {
				source.sendError(Component.literal("I do not know that item. Try /anc Drop Divan's Alloy, "
					+ "/anc Drop Jade Dye, /anc Drop Quick Claw or /anc Drop Jaderald."));
			} else {
				DropAnimation.playTest(item);
			}
		} else if (action instanceof CommandParser.Action.StatsReset) {
			AdvancedNucRunsClient.RUN_STATS.reset();
			GuiConfig.save();
			source.sendFeedback(Component.literal("PB and session average cleared."));
		} else if (action instanceof CommandParser.Action.SetPoint point) {
			source.sendFeedback(Component.literal(RoutePoints.set(point.number())));
		} else if (action instanceof CommandParser.Action.ShowLeg showLeg) {
			String message = RoutePoints.show(showLeg.from(), showLeg.to());
			if (message.startsWith("Showing")) {
				source.sendFeedback(Component.literal(message));
			} else {
				source.sendError(Component.literal(message));
			}
		} else if (action instanceof CommandParser.Action.LegOff) {
			source.sendFeedback(Component.literal(RoutePoints.off()));
		} else if (action instanceof CommandParser.Action.PointsClear) {
			source.sendFeedback(Component.literal(RoutePoints.clearAll()));
		} else if (action instanceof CommandParser.Action.Invalid invalid) {
			source.sendError(Component.literal(invalid.message()));
		}

		return Command.SINGLE_SUCCESS;
	}

	private static String rate(double value) {
		return Double.isNaN(value) ? "--" : String.format(Locale.ROOT, "%.1f", value);
	}

	private static String describe(Waypoint w) {
		return w.label() + " (" + w.x() + " " + w.y() + " " + w.z() + ")";
	}
}
