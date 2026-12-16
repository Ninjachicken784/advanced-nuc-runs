package com.ninjachicken784.advancednucruns;

import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * The on/off switches of the mod, set from the /anc menu: the whole mod, the tracker, the GUI
 * boxes, and whether they show everywhere or only in the Crystal Hollows. Contains no Minecraft
 * code, so it can be tested on its own.
 */
public final class ModSettings {
	/** Where the tracker and the GUI boxes are shown. */
	public enum Visibility {
		ALWAYS,
		CRYSTAL_HOLLOWS
	}

	private volatile boolean modEnabled = true;
	private volatile boolean trackerEnabled = true;
	private volatile boolean guiEnabled = true;
	private volatile boolean toolsEnabled = false;
	private volatile Visibility visibility = Visibility.ALWAYS;
	private final Set<String> avoidBlocks = new TreeSet<>();

	/** False turns everything off except the /anc command itself. */
	public boolean modEnabled() {
		return modEnabled;
	}

	public void setModEnabled(boolean on) {
		modEnabled = on;
	}

	/** The tracker counts drops and runs, and its panels and the RNG meter are shown. */
	public boolean trackerEnabled() {
		return trackerEnabled;
	}

	public void setTrackerEnabled(boolean on) {
		trackerEnabled = on;
	}

	/** The Timer, Run Time, PB and Average boxes are shown. */
	public boolean guiEnabled() {
		return guiEnabled;
	}

	public void setGuiEnabled(boolean on) {
		guiEnabled = on;
	}

	/** The Tools Tracker: counts Scavenged tools, shows its box and the Metal Detector chest finder. Off by default. */
	public boolean toolsEnabled() {
		return toolsEnabled;
	}

	public void setToolsEnabled(boolean on) {
		toolsEnabled = on;
	}

	/** Block ids (such as "minecraft:iron_ore") the Etherwarp route goes around, as well as glass. */
	public synchronized List<String> avoidBlocks() {
		return List.copyOf(avoidBlocks);
	}

	public synchronized boolean avoids(String blockId) {
		return avoidBlocks.contains(blockId);
	}

	public synchronized boolean addAvoid(String blockId) {
		return avoidBlocks.add(blockId);
	}

	public synchronized void clearAvoid() {
		avoidBlocks.clear();
	}

	public Visibility visibility() {
		return visibility;
	}

	public void setVisibility(Visibility value) {
		visibility = value;
	}

	public void save(Properties out) {
		out.setProperty("settings.mod", Boolean.toString(modEnabled));
		out.setProperty("settings.tracker", Boolean.toString(trackerEnabled));
		out.setProperty("settings.gui", Boolean.toString(guiEnabled));
		out.setProperty("settings.tools", Boolean.toString(toolsEnabled));
		out.setProperty("settings.visibility", visibility.name());
		out.setProperty("settings.avoid", String.join(",", avoidBlocks()));
	}

	public void load(Properties in) {
		modEnabled = Boolean.parseBoolean(in.getProperty("settings.mod", "true").trim());
		trackerEnabled = Boolean.parseBoolean(in.getProperty("settings.tracker", "true").trim());
		guiEnabled = Boolean.parseBoolean(in.getProperty("settings.gui", "true").trim());
		toolsEnabled = Boolean.parseBoolean(in.getProperty("settings.tools", "false").trim());
		synchronized (this) {
			avoidBlocks.clear();
			for (String id : in.getProperty("settings.avoid", "").split(",")) {
				if (!id.isBlank()) {
					avoidBlocks.add(id.trim());
				}
			}
		}
		try {
			visibility = Visibility.valueOf(in.getProperty("settings.visibility", "ALWAYS").trim());
		} catch (IllegalArgumentException e) {
			visibility = Visibility.ALWAYS;
		}
	}
}
