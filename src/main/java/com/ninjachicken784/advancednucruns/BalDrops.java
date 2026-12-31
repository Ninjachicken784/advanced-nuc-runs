package com.ninjachicken784.advancednucruns;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the two Bal drops out of a chat line: "RARE DROP! A Bal Pet dropped!" and
 * "You caught x2 Bal Shards!" (any amount, "x2", "x3", ... or "a Bal Shard" for one). The line has to
 * start with those words, so a player's chat line, which starts with a name or rank, cannot fake a
 * drop. Contains no Minecraft code, so it can be tested on its own.
 */
public final class BalDrops {
	public static final String PET_NAME = "Bal Pet";
	public static final String SHARD_NAME = "Bal Shard";

	/** One drop: the name it is tracked under and how many. */
	public record Drop(String name, long count) { }

	private static final Pattern PET = Pattern.compile(
		"^(?:RARE DROP!\\s*)?An?\\s+Bal Pet\\s+dropped!?$", Pattern.CASE_INSENSITIVE);
	private static final Pattern SHARD = Pattern.compile(
		"^You caught\\s+(?:x\\s*([\\d,]+)|an?)\\s+Bal Shards?!?$", Pattern.CASE_INSENSITIVE);

	private BalDrops() { }

	/** The Bal drop this one chat line says, or null if it is not one. */
	public static Drop parse(String line) {
		if (line == null) {
			return null;
		}
		String text = line.replaceAll("§.", "").strip();
		if (PET.matcher(text).matches()) {
			return new Drop(PET_NAME, 1L);
		}
		Matcher shard = SHARD.matcher(text);
		if (shard.matches()) {
			long count = 1L;
			if (shard.group(1) != null) {
				try {
					count = Long.parseLong(shard.group(1).replace(",", ""));
				} catch (NumberFormatException e) {
					return null;
				}
			}
			return count > 0L ? new Drop(SHARD_NAME, count) : null;
		}
		return null;
	}
}
