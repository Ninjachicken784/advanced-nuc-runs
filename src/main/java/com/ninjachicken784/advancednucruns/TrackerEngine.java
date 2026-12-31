package com.ninjachicken784.advancednucruns;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Connects the chat to the tracker and the RNG meter: when the loot bundle shows up, the run is
 * counted, the meter gains its XP, every item in the bundle is added to the tracker, and the
 * meter resets if the drop you selected was in it. Contains no Minecraft code, and the current
 * time is passed in, so it can be tested on its own.
 */
public final class TrackerEngine implements LootParser.Listener {
	private final ProfitTracker tracker;
	private final ProfitTracker sessionTracker;
	private final RngMeter meter;
	private final LastDrops lastDrops;
	private final LootParser parser;
	private final Runnable onChange;
	private final Consumer<String> notifier;
	private final List<String> droppedThisBundle = new ArrayList<>();
	private final List<String> noticesThisBundle = new ArrayList<>();
	private volatile DropListener dropListener;
	private long now;

	/** Told about every drop as its line is read, for example to show an animation for a big one. */
	public interface DropListener {
		/** The item is null for a drop that is not in the built-in list. */
		void dropped(String name, NucleusItems.Item item, long count);
	}

	public void setDropListener(DropListener listener) {
		this.dropListener = listener;
	}

	/**
	 * @param tracker        the all-time tracker
	 * @param sessionTracker the tracker that is reset by hand; it counts the same runs and drops
	 * @param lastDrops      remembers when the rare drops last dropped
	 * @param onChange       called whenever the numbers changed and should be saved
	 * @param notifier       receives chat lines such as "Last Alloy: 552 runs ago"
	 */
	public TrackerEngine(ProfitTracker tracker, ProfitTracker sessionTracker, RngMeter meter, LastDrops lastDrops,
						 Runnable onChange, Consumer<String> notifier) {
		this.tracker = tracker;
		this.sessionTracker = sessionTracker;
		this.meter = meter;
		this.lastDrops = lastDrops;
		this.onChange = onChange;
		this.notifier = notifier;
		this.parser = new LootParser(this);
	}

	/** Feeds one chat message from the game. */
	public void onMessage(String message, long nowMillis) {
		now = nowMillis;
		balDrops(message);
		parser.onMessage(message, nowMillis);
	}

	/** Counts Bal Pets and Bal Shards as drops. They are not Nucleus runs, so the run count stays as it is. */
	private void balDrops(String message) {
		if (message == null) {
			return;
		}
		boolean changed = false;
		for (String line : message.split("\\R")) {
			BalDrops.Drop drop = BalDrops.parse(line);
			if (drop != null) {
				tracker.addCustomDrop(drop.name(), drop.count());
				sessionTracker.addCustomDrop(drop.name(), drop.count());
				changed = true;
			}
		}
		if (changed) {
			onChange.run();
		}
	}

	/** Call regularly so a bundle ends even if nothing follows it. */
	public void tick(long nowMillis) {
		now = nowMillis;
		parser.tick(nowMillis);
	}

	@Override
	public void runFinished() {
		tracker.runFinished(now);
		sessionTracker.runFinished(now);
		lastDrops.runFinished();
		meter.onRun(tracker.pity());
		droppedThisBundle.clear();
		noticesThisBundle.clear();
		onChange.run();
	}

	@Override
	public void drop(String name, NucleusItems.Item item, long count) {
		if (item != null) {
			tracker.addDrop(item, count);
			sessionTracker.addDrop(item, count);
			String shortName = LastDrops.shortName(item.key());
			if (shortName != null) {
				noticesThisBundle.add(LastDrops.message(shortName, lastDrops.dropped(item.key())));
			}
		} else {
			tracker.addCustomDrop(name, count);
			sessionTracker.addCustomDrop(name, count);
		}
		droppedThisBundle.add(name);
		DropListener listener = dropListener;
		if (listener != null) {
			try {
				listener.dropped(name, item, count);
			} catch (RuntimeException e) {
				// Whatever the listener does, the drop has been counted already and stays counted.
			}
		}
	}

	@Override
	public void bundleEnded() {
		for (String name : droppedThisBundle) {
			meter.onDrop(name);
		}
		droppedThisBundle.clear();
		if (notifier != null) {
			for (String notice : noticesThisBundle) {
				notifier.accept(notice);
			}
		}
		noticesThisBundle.clear();
		onChange.run();
	}
}
