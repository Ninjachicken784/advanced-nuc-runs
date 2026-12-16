package com.ninjachicken784.advancednucruns;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the text after "/anc" into an action. Case does not matter, so "/anc Jungle Temple",
 * "/anc jt" and "/anc JT" all work. Contains no Minecraft code so it can be tested on its own.
 */
public final class CommandParser {
	public static final String USAGE =
		"Usage: /anc JT | /anc Jungle Temple | /anc WP | /anc Waypoints"
			+ " | /anc Clear all | /anc Clear waypoint <number>"
			+ " | /anc Timer start | /anc Timer reset | /anc GUI | /anc Tracker"
			+ " | /anc Etherwarp Start | /anc Etherwarp End | /anc Goal | /anc Run <time> | /anc Stats reset";

	private static final String TIMER_USAGE = "Usage: /anc Timer start | /anc Timer reset | /anc Timer move";
	private static final String RUN_USAGE =
		"Usage: /anc Run <time>, for example /anc Run 2 min or /anc Run 1 min 30 sec";
	private static final String GOAL_USAGE =
		"Usage: /anc Goal <goal> <your runs>, for example /anc Goal 10000 3300 | /anc Goal <another goal>"
			+ " | /anc Goal clear | /anc Goal clear <goal>";
	private static final String ETHER_USAGE =
		"Usage: /anc Etherwarp Start [y] | /anc Etherwarp End [x y z] | /anc Etherwarp Clear";
	private static final String STATS_USAGE = "Usage: /anc Stats reset";

	/** A longest test run, so a typo cannot overflow the time maths. */
	private static final double MAX_RUN_SECONDS = 24 * 60 * 60;

	/** One part of a time such as "2 min" or "30 sec". Longer unit names come first. */
	private static final Pattern TIME_PART = Pattern.compile(
		"\\s*(\\d+(?:\\.\\d+)?)\\s*(minutes|minute|mins|min|m|seconds|second|secs|sec|s)(?![a-z])");

	/** Full command texts offered for tab completion. */
	public static final List<String> SUGGESTIONS = List.of(
		"Menu",
		"Jungle Temple",
		"JT",
		"Waypoints",
		"WP",
		"Clear all",
		"Clear waypoint 1",
		"Etherwarp Start",
		"Etherwarp End",
		"Etherwarp Clear",
		"Etherwarp Avoid",
		"Timer start",
		"Timer reset",
		"Timer move",
		"GUI",
		"Tracker",
		"Session reset",
		"Goal",
		"Goal clear",
		"Run 2 min",
		"Stats reset"
	);

	public sealed interface Action {
		record JungleTemple() implements Action { }

		record AddWaypoint() implements Action { }

		record ClearAll() implements Action { }

		record ClearOne(int id) implements Action { }

		record TimerStart() implements Action { }

		record TimerReset() implements Action { }

		record TimerMove() implements Action { }

		/** Opens the screen where the GUIs are moved and hidden. */
		record Gui() implements Action { }

		/** Opens the Crystal Nucleus profit tracker screen. */
		record Tracker() implements Action { }

		/** Opens the /anc menu. */
		record Menu() implements Action { }

		/** Saves the session tracker to the history and starts it again from zero. */
		record SessionReset() implements Action { }

		/** A simulated finished run of this length, for testing. */
		record RunTest(long nanos) implements Action { }

		/** Sets the Etherwarp start: where you stand, or only its height if y is given and a start exists. */
		record EtherStart(Integer y) implements Action { }

		/** Sets the Etherwarp end: where you stand, or the typed coordinates (all three, or none). */
		record EtherEnd(Integer x, Integer y, Integer z) implements Action { }

		record EtherClear() implements Action { }

		/** Adds the block you are looking at to the blocks the Etherwarp route goes around. */
		record EtherAvoid() implements Action { }

		/** Shows the goals in chat. */
		record GoalShow() implements Action { }

		/** Adds a goal. The runs are optional: without them the runs typed in before are used. */
		record GoalSet(long goal, long runs) implements Action { }

		/** Removes one goal, or all goals if the goal is 0. */
		record GoalClear(long goal) implements Action { }

		/** Clears the PB and this session's average. */
		record StatsReset() implements Action { }

		record Invalid(String message) implements Action { }
	}

	private CommandParser() { }

	public static Action parse(String input) {
		String trimmed = input == null ? "" : input.trim();
		if (trimmed.isEmpty()) {
			return new Action.Menu();
		}

		String lower = trimmed.toLowerCase(Locale.ROOT);
		String[] t = lower.split("\\s+");

		if (t.length == 1 && t[0].equals("jt")) {
			return new Action.JungleTemple();
		}
		if (t.length == 2 && t[0].equals("jungle") && t[1].equals("temple")) {
			return new Action.JungleTemple();
		}
		if (t.length == 1 && isWaypointWord(t[0])) {
			return new Action.AddWaypoint();
		}
		if (t.length == 1 && t[0].equals("gui")) {
			return new Action.Gui();
		}
		if (t.length == 1 && t[0].equals("tracker")) {
			return new Action.Tracker();
		}
		if (t.length == 1 && t[0].equals("menu")) {
			return new Action.Menu();
		}
		if (t.length == 1 && t[0].equals("help")) {
			return new Action.Invalid(USAGE);
		}
		if (t.length == 2 && t[0].equals("session") && t[1].equals("reset")) {
			return new Action.SessionReset();
		}
		if (t[0].equals("clear")) {
			return parseClear(t);
		}
		if (t[0].equals("timer")) {
			return parseTimer(t);
		}
		if (t[0].equals("run")) {
			return parseRun(lower.substring("run".length()));
		}
		if (t[0].equals("stats")) {
			return parseStats(t);
		}
		if (t[0].equals("etherwarp") || t[0].equals("ether")) {
			return parseEther(t);
		}
		if (t[0].equals("goal")) {
			return parseGoal(t);
		}
		return new Action.Invalid(USAGE);
	}

	private static Action parseEther(String[] t) {
		if (t.length == 2 && t[1].equals("avoid")) {
			return new Action.EtherAvoid();
		}
		if (t.length >= 2 && t[1].equals("clear") && t.length == 2) {
			return new Action.EtherClear();
		}
		if (t.length >= 2 && t[1].equals("start") && t.length <= 3) {
			Integer y = t.length == 3 ? integer(t[2]) : null;
			return t.length == 3 && y == null ? new Action.Invalid(ETHER_USAGE) : new Action.EtherStart(y);
		}
		if (t.length >= 2 && t[1].equals("end")) {
			if (t.length == 2) {
				return new Action.EtherEnd(null, null, null);
			}
			Integer x = t.length == 5 ? integer(t[2]) : null;
			Integer y = t.length == 5 ? integer(t[3]) : null;
			Integer z = t.length == 5 ? integer(t[4]) : null;
			return x == null || y == null || z == null ? new Action.Invalid(ETHER_USAGE) : new Action.EtherEnd(x, y, z);
		}
		return new Action.Invalid(ETHER_USAGE);
	}

	/** A whole number that may be negative, or null. A trailing comma is ignored. */
	private static Integer integer(String text) {
		try {
			return Integer.valueOf(text.replace(",", ""));
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static Action parseGoal(String[] t) {
		if (t.length == 1) {
			return new Action.GoalShow();
		}
		if (t[1].equals("clear")) {
			if (t.length == 2) {
				return new Action.GoalClear(0L);
			}
			long goal = goalNumber(t[2]);
			return t.length == 3 && goal > 0L ? new Action.GoalClear(goal) : new Action.Invalid(GOAL_USAGE);
		}
		long goal = goalNumber(t[1]);
		if (goal <= 0L || t.length > 3) {
			return new Action.Invalid(GOAL_USAGE);
		}
		if (t.length == 2) {
			return new Action.GoalSet(goal, -1L);
		}
		long runs = goalNumber(t[2]);
		return runs >= 0L ? new Action.GoalSet(goal, runs) : new Action.Invalid(GOAL_USAGE);
	}

	/** Like {@link #number}, and "10k" means 10000. */
	private static long goalNumber(String text) {
		if (text.endsWith("k")) {
			long value = number(text.substring(0, text.length() - 1));
			return value < 0L ? -1L : value * 1000L;
		}
		return number(text);
	}

	/** A whole number such as 91, #91 or 8,800. Returns -1 if it is not one. */
	private static long number(String text) {
		String digits = text.replace("#", "").replace(",", "").replace("_", "");
		if (!digits.matches("\\d{1,9}")) {
			return -1L;
		}
		return Long.parseLong(digits);
	}

	private static Action parseTimer(String[] t) {
		if (t.length == 2) {
			switch (t[1]) {
				case "start":
					return new Action.TimerStart();
				case "reset":
					return new Action.TimerReset();
				case "move":
					return new Action.TimerMove();
				default:
					break;
			}
		}
		return new Action.Invalid(TIMER_USAGE);
	}

	private static Action parseStats(String[] t) {
		if (t.length == 2 && t[1].equals("reset")) {
			return new Action.StatsReset();
		}
		return new Action.Invalid(STATS_USAGE);
	}

	/**
	 * Reads a time such as "2 min", "90 sec", "1.5 min" or "1 min 30 sec". The text is the part
	 * after the word "run", already in lower case.
	 */
	private static Action parseRun(String rest) {
		if (rest.isBlank()) {
			return new Action.Invalid(RUN_USAGE);
		}

		Matcher matcher = TIME_PART.matcher(rest);
		int position = 0;
		double seconds = 0;
		while (position < rest.length()) {
			matcher.region(position, rest.length());
			if (!matcher.lookingAt()) {
				return new Action.Invalid(RUN_USAGE);
			}
			double value = Double.parseDouble(matcher.group(1));
			seconds += matcher.group(2).startsWith("m") ? value * 60 : value;
			position = matcher.end();
		}

		if (seconds > MAX_RUN_SECONDS) {
			return new Action.Invalid("A test run can be at most 24 hours.");
		}
		long nanos = Math.round(seconds * 1_000_000_000d);
		if (nanos <= 0L) {
			return new Action.Invalid("The run time must be more than 0.");
		}
		return new Action.RunTest(nanos);
	}

	private static Action parseClear(String[] t) {
		// /anc clear all
		if (t.length == 2 && t[1].equals("all")) {
			return new Action.ClearAll();
		}
		// /anc clear 2
		if (t.length == 2) {
			return clearById(t[1]);
		}
		// /anc clear waypoint 2
		if (t.length == 3 && isWaypointWord(t[1])) {
			return clearById(t[2]);
		}
		return new Action.Invalid("Usage: /anc Clear all | /anc Clear waypoint <number>");
	}

	private static Action clearById(String text) {
		try {
			int id = Integer.parseInt(text);
			if (id >= 1) {
				return new Action.ClearOne(id);
			}
		} catch (NumberFormatException ignored) {
			// falls through to the error below
		}
		return new Action.Invalid("Waypoint number must be a whole number of 1 or more.");
	}

	/** "waypoints", "waypoint" and "wp" all mean the same thing. */
	private static boolean isWaypointWord(String word) {
		return word.equals("waypoints") || word.equals("waypoint") || word.equals("wp");
	}
}
