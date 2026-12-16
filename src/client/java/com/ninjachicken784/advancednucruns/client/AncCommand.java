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
			BlockPos pos = source.getPlayer().blockPosition();
			Waypoint w = AdvancedNucRunsClient.WAYPOINTS.addManual(pos.getX(), pos.getY(), pos.getZ());
			source.sendFeedback(Component.literal("Waypoint set: " + describe(w)));
		} else if (action instanceof CommandParser.Action.ClearAll) {
			AdvancedNucRunsClient.ETHERWARP.clear();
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
		} else if (action instanceof CommandParser.Action.EtherClear) {
			AdvancedNucRunsClient.ETHERWARP.clear();
			source.sendFeedback(Component.literal("Etherwarp route cleared."));
		} else if (action instanceof CommandParser.Action.EtherStart start) {
			BlockPos pos = source.getPlayer().blockPosition();
			if (start.y() != null && AdvancedNucRunsClient.ETHERWARP.start() != null) {
				AdvancedNucRunsClient.ETHERWARP.setStartY(start.y());
			} else {
				AdvancedNucRunsClient.ETHERWARP.setStart(pos.getX(), start.y() != null ? start.y() : pos.getY(), pos.getZ());
			}
			etherReport(source);
		} else if (action instanceof CommandParser.Action.EtherEnd end) {
			BlockPos pos = source.getPlayer().blockPosition();
			if (end.x() != null) {
				if (AdvancedNucRunsClient.ETHERWARP.start() == null) {
					// Only the end was given: the start is where you stand now.
					AdvancedNucRunsClient.ETHERWARP.setStart(pos.getX(), pos.getY(), pos.getZ());
				}
				AdvancedNucRunsClient.ETHERWARP.setEnd(end.x(), end.y(), end.z());
			} else if (AdvancedNucRunsClient.ETHERWARP.start() == null) {
				source.sendError(Component.literal("Stand at the start and type /anc Etherwarp End <x> <y> <z>, "
					+ "or set the start first with /anc Etherwarp Start."));
				return Command.SINGLE_SUCCESS;
			} else {
				AdvancedNucRunsClient.ETHERWARP.setEnd(pos.getX(), pos.getY(), pos.getZ());
			}
			etherReport(source);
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
		} else if (action instanceof CommandParser.Action.StatsReset) {
			AdvancedNucRunsClient.RUN_STATS.reset();
			GuiConfig.save();
			source.sendFeedback(Component.literal("PB and session average cleared."));
		} else if (action instanceof CommandParser.Action.Invalid invalid) {
			source.sendError(Component.literal(invalid.message()));
		}

		return Command.SINGLE_SUCCESS;
	}

	private static String rate(double value) {
		return Double.isNaN(value) ? "--" : String.format(Locale.ROOT, "%.1f", value);
	}

	/** Plans the Etherwarp route and says in chat what came out, or what is wrong with it. */
	private static void etherReport(FabricClientCommandSource source) {
		var route = AdvancedNucRunsClient.ETHERWARP;
		var plan = route.recompute();
		if (route.start() != null && route.end() == null) {
			var start = route.start();
			source.sendFeedback(Component.literal("Etherwarp start set at " + start.x() + " " + start.y() + " " + start.z()
				+ ". Now set the end: /anc Etherwarp End (where you stand) or /anc Etherwarp End <x> <y> <z>."));
		} else if (!plan.ok()) {
			source.sendError(Component.literal("Etherwarp route does not fit, a window opened."));
			String error = plan.error();
			int suggested = plan.suggestedStartY();
			RunHud.requestScreen(() -> new EtherwarpDialog(error, suggested));
		} else if (route.end() != null) {
			source.sendFeedback(Component.literal("Etherwarp route: " + (plan.points().size() - 1) + " warps. The red boxes are where you stand."));
			etherCheck(source);
		}
	}

	/** Says in chat which warps have a block in the way. */
	private static void etherCheck(FabricClientCommandSource source) {
		EtherwarpCheck.scan();
		var blocked = EtherwarpCheck.blocked();
		for (EtherwarpCheck.Blocked b : blocked) {
			source.sendError(Component.literal("Warp " + b.warp() + " has a gemstone in the way: " + b.name() + " at "
				+ b.pos().getX() + " " + b.pos().getY() + " " + b.pos().getZ() + " (orange box)."));
		}
		if (EtherwarpCheck.unchecked() > 0) {
			source.sendFeedback(Component.literal(EtherwarpCheck.unchecked()
				+ " warps are too far away to check yet, the check updates when you get closer."));
		} else if (blocked.isEmpty()) {
			source.sendFeedback(Component.literal("No gemstones in the way of the warps."));
		}
	}

	private static String describe(Waypoint w) {
		return w.label() + " (" + w.x() + " " + w.y() + " " + w.z() + ")";
	}
}
