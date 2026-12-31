package com.ninjachicken784.advancednucruns.client;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import com.ninjachicken784.advancednucruns.AdvancedNucRuns;
import com.ninjachicken784.advancednucruns.Format;
import com.ninjachicken784.advancednucruns.NucleusItems;
import com.ninjachicken784.advancednucruns.PriceBook;

/**
 * The big drop animation: for Divan's Alloy and any drop worth 50m coins or more, the item spins
 * in from nothing, bursts in an explosion (flash, sparks and shock rings), then hangs on screen with
 * "RARE DROP!", its name and what it is worth, and shrinks away. Drops that arrive while one is
 * playing wait in a short queue. Everything is drawn from the clock, so it needs no ticks.
 *
 * <p>It is isolated on purpose: if anything in here ever throws, the animation switches itself off for
 * the rest of the session and the game and the tracker carry on as before.
 */
final class DropAnimation {
	private static final Identifier ID = Identifier.fromNamespaceAndPath(AdvancedNucRuns.MOD_ID, "drop_animation");

	/** Any drop worth at least this much per item plays the animation. Divan's Alloy always does. */
	static final double BIG_DROP_COINS = 50_000_000d;

	private static final int MAX_QUEUE = 4;

	/** The timeline, in seconds: fly in, explode, hang, fade out. */
	private static final float IMPACT = 1.0f;
	private static final float HOLD_END = 3.4f;
	private static final float TOTAL = 4.2f;

	private static final int[] SPARK_COLORS = {0xFFFFD700, 0xFFFF8800, 0xFFFFFF66, 0xFFFFFFFF, 0xFFFF4400};
	private static final int GOLD = 0xFFAA00;
	private static final int WHITE = 0xFFFFFF;

	/** One drop waiting for or playing the animation. */
	private static final class Show {
		final String name;
		final long count;
		final String worth;
		final int color;
		final long seed;
		ItemStack stack;
		long start = -1L;
		boolean boomed;

		Show(String name, long count, String worth, int color, ItemStack stack) {
			this.name = name;
			this.count = count;
			this.worth = worth;
			this.color = color;
			this.stack = stack;
			this.seed = System.nanoTime() ^ name.hashCode();
		}
	}

	private static final Deque<Show> QUEUE = new ArrayDeque<>();
	private static volatile boolean failed;

	private DropAnimation() { }

	static void register() {
		HudElementRegistry.addLast(ID, DropAnimation::render);
	}

	// ---- starting it

	/** Called for every drop in a loot bundle. Plays the animation if the drop is big enough. */
	static void onDrop(String name, NucleusItems.Item item, long count) {
		if (failed || !HudVisibility.modOn() || !AdvancedNucRunsClient.SETTINGS.dropAnimationEnabled()) {
			return;
		}
		PriceBook prices = AdvancedNucRunsClient.PRICES;
		PriceBook.Mode mode = AdvancedNucRunsClient.TRACKER.priceMode();
		double price = item != null ? prices.price(item, mode) : prices.priceByName(name, mode);
		boolean alloy = item != null && "DIVANS_ALLOY".equals(item.key());
		if (!alloy && !(price >= BIG_DROP_COINS)) {
			return;
		}
		enqueue(name, item, count, price);
	}

	/** Plays the animation for this item whatever it is worth, for /anc Drop and the test button in the menu. */
	static void playTest(NucleusItems.Item item) {
		if (failed || item == null) {
			return;
		}
		double price = AdvancedNucRunsClient.PRICES.price(item, AdvancedNucRunsClient.TRACKER.priceMode());
		enqueue(item.name(), item, 1L, price);
	}

	private static void enqueue(String name, NucleusItems.Item item, long count, double price) {
		String worth = Double.isNaN(price) ? "" : "Worth " + Format.coins(price * count);
		int color = TrackerHud.styleColor(item == null ? NucleusItems.Style.BLUE : item.style());
		// Divan's Alloy is drawn by hand until the real item is found, so it has no stand-in item.
		boolean alloy = item != null && "DIVANS_ALLOY".equals(item.key());
		ItemStack stack = alloy ? null : new ItemStack(standIn(item == null ? "" : item.key()));
		synchronized (QUEUE) {
			if (QUEUE.size() < MAX_QUEUE) {
				QUEUE.addLast(new Show(name, count, worth, color, stack));
			}
		}
	}

	/** A vanilla look-alike until the real item is found in the inventory at the moment of impact. */
	private static Item standIn(String key) {
		return switch (key) {
			case "DIVANS_ALLOY" -> Items.NETHERITE_INGOT;
			case "JADERALD" -> Items.EMERALD;
			case "JADE_DYE" -> Items.SLIME_BALL;
			case "QUICK_CLAW" -> Items.PHANTOM_MEMBRANE;
			default -> Items.NETHER_STAR;
		};
	}

	/** The real item, copied from the inventory, so the animation shows the item's own icon. Null if it is not there. */
	private static ItemStack findInInventory(String name) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return null;
		}
		String wanted = NucleusItems.normalize(name);
		var inventory = client.player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!stack.isEmpty() && NucleusItems.normalize(stack.getHoverName().getString()).contains(wanted)) {
				ItemStack copy = stack.copy();
				copy.setCount(1);
				return copy;
			}
		}
		return null;
	}

	// ---- drawing

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		if (failed) {
			return;
		}
		try {
			draw(graphics);
		} catch (RuntimeException | LinkageError e) {
			failed = true;
			synchronized (QUEUE) {
				QUEUE.clear();
			}
			AdvancedNucRuns.LOGGER.warn("The drop animation failed and is switched off for this session", e);
		}
	}

	private static void draw(GuiGraphicsExtractor graphics) {
		Show show;
		synchronized (QUEUE) {
			show = QUEUE.peekFirst();
		}
		if (show == null) {
			return;
		}
		long now = System.nanoTime();
		if (show.start < 0L) {
			show.start = now;
		}
		float t = (now - show.start) / 1_000_000_000f;
		if (t >= TOTAL) {
			synchronized (QUEUE) {
				QUEUE.pollFirst();
			}
			return;
		}

		Minecraft client = Minecraft.getInstance();
		Font font = client.font;
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		float cx = width / 2f;
		float cy = height * 0.38f;
		// Everything is sized from the screen height, so it looks the same at any GUI scale.
		float unit = Math.max(1f, height / 270f);
		float itemScale = height * 0.28f / 16f;

		float q = Math.max(0f, t - IMPACT);
		float fadeOut = t > HOLD_END ? (t - HOLD_END) / (TOTAL - HOLD_END) : 0f;

		// The moment of impact: the real icon replaces the stand-in, and the explosion sounds.
		if (!show.boomed && t >= IMPACT) {
			show.boomed = true;
			ItemStack real = findInInventory(show.name);
			if (real != null) {
				show.stack = real;
			}
			client.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.GENERIC_EXPLODE, 1.0f));
		}

		// A light dim behind everything so the colours stand out.
		float dim = t < IMPACT ? 0.18f * (t / IMPACT) : 0.18f * (1f - fadeOut);
		fillAll(graphics, width, height, 0x000000, dim);

		if (t >= IMPACT) {
			drawShockRings(graphics, cx, cy, q, unit);
			drawSparks(graphics, show.seed, cx, cy, q, unit);
		}

		// The item: spins in growing from nothing with a few fast turns that slow down, lands facing
		// the screen with a punch, then turns slowly and bobs.
		float scale;
		float spin;
		float bob = 0f;
		if (t < IMPACT) {
			float p = t / IMPACT;
			float eased = 1f - (1f - p) * (1f - p) * (1f - p);
			spin = (float) (Math.PI * 2 * 6 * eased);
			scale = itemScale * easeOutBack(p);
		} else {
			spin = (float) (Math.PI * 2 * 6) + q * 1.6f;
			scale = itemScale * (1f + 0.35f * (float) Math.exp(-q * 8f));
			bob = (float) Math.sin(q * 3f) * 3f * unit;
		}
		if (fadeOut > 0f) {
			scale *= 1f - fadeOut * fadeOut;
		}
		if (scale > 0.01f) {
			// Turning is faked by squeezing the icon sideways, so it is never fully flat.
			float squeeze = Math.max(0.05f, Math.abs((float) Math.cos(spin)));
			graphics.pose().pushMatrix();
			graphics.pose().translate(cx, cy + bob);
			graphics.pose().scale(scale * squeeze, scale);
			if (show.stack != null) {
				graphics.item(show.stack, -8, -8);
			} else {
				drawAlloyCube(graphics);
			}
			graphics.pose().popMatrix();
		}

		// The white flash of the explosion, over the item.
		if (t >= IMPACT && q < 0.4f) {
			fillAll(graphics, width, height, WHITE, 0.55f * (1f - q / 0.4f));
		}

		// The text, fading in after the impact and out at the end.
		if (t >= IMPACT) {
			float alpha = Math.min(1f, q / 0.3f) * (1f - fadeOut);
			float itemHalf = itemScale * 8f;
			text(graphics, font, "RARE DROP!", cx, cy - itemHalf - 30f * unit, 2.4f * unit, GOLD, alpha);
			String line = show.count > 1 ? show.name + " x" + Format.count(show.count) : show.name;
			text(graphics, font, line, cx, cy + itemHalf + 12f * unit, 2.0f * unit, show.color & 0xFFFFFF, alpha);
			if (!show.worth.isEmpty()) {
				text(graphics, font, show.worth, cx, cy + itemHalf + 12f * unit + 22f * unit, 1.2f * unit, GOLD, alpha);
			}
		}
	}

	/**
	 * A hand-drawn Divan's Alloy: the gold-to-orange cube. It is drawn pixel by pixel in the 16 by 16 of
	 * an item icon (centered on 0), so it scales and turns like one. Used until the real item is found.
	 */
	private static void drawAlloyCube(GuiGraphicsExtractor graphics) {
		for (int py = 0; py < 16; py++) {
			for (int px = 0; px < 16; px++) {
				float cx = px + 0.5f;
				float cy = py + 0.5f;
				if (cx < 1f || cx > 15f) {
					continue;
				}
				// u is how far the column is from the nearest side edge, 0 to 7.
				float u = cx < 8f ? cx - 1f : 15f - cx;
				float upperTop = 4.5f - u * 0.5f;
				float faceTop = 4.5f + u * 0.5f;
				float faceBottom = faceTop + 7f;
				int color;
				if (cy >= upperTop && cy < faceTop) {
					// The top face: bright yellow, a little paler at the back.
					color = gradient((cy - upperTop) / (faceTop - upperTop), 0xFFEC66, 0xFFD43A, 0xFFC42A);
				} else if (cy >= faceTop && cy < faceBottom) {
					float g = (cy - faceTop) / 7f;
					color = cx < 8f
						// The lit front: yellow, amber, orange, then red-orange at the bottom.
						? gradient(g, 0xFFD42E, 0xFFA61A, 0xF26C10, 0xC93A0C)
						// The shaded side: the same fire, darker.
						: gradient(g, 0xEDA81E, 0xD66A10, 0xB03A0C, 0x8A2108);
				} else {
					continue;
				}
				graphics.fill(px - 8, py - 8, px - 7, py - 7, color);
			}
		}
	}

	/** Blends evenly through the colours, from the first at 0 to the last at 1. */
	private static int gradient(float t, int... stops) {
		float position = Math.max(0f, Math.min(1f, t)) * (stops.length - 1);
		int index = Math.min((int) position, stops.length - 2);
		return mix(stops[index], stops[index + 1], position - index);
	}

	private static int mix(int from, int to, float t) {
		int r = Math.round(((from >> 16) & 0xFF) * (1f - t) + ((to >> 16) & 0xFF) * t);
		int g = Math.round(((from >> 8) & 0xFF) * (1f - t) + ((to >> 8) & 0xFF) * t);
		int b = Math.round((from & 0xFF) * (1f - t) + (to & 0xFF) * t);
		return 0xFF000000 | (r << 16) | (g << 8) | b;
	}

	private static float easeOutBack(float p) {
		float c1 = 1.70158f;
		float c3 = c1 + 1f;
		float m = p - 1f;
		return 1f + c3 * m * m * m + c1 * m * m;
	}

	/** Two rings that race outwards from the item. */
	private static void drawShockRings(GuiGraphicsExtractor graphics, float cx, float cy, float q, float unit) {
		for (int ring = 0; ring < 2; ring++) {
			float local = q - ring * 0.12f;
			float life = 0.6f;
			if (local <= 0f || local >= life) {
				continue;
			}
			float p = local / life;
			float eased = 1f - (1f - p) * (1f - p);
			float radius = (ring == 0 ? 190f : 130f) * unit * eased;
			int size = Math.max(2, Math.round(3f * unit * (1f - p)));
			int color = argb(1f - p, ring == 0 ? 0xFFEE88 : 0xFF9922);
			for (int i = 0; i < 90; i++) {
				double angle = Math.PI * 2 * i / 90;
				int x = Math.round(cx + (float) Math.cos(angle) * radius);
				int y = Math.round(cy + (float) Math.sin(angle) * radius);
				graphics.fill(x, y, x + size, y + size, color);
			}
		}
	}

	/** Sparks thrown out from the middle, slowing down and falling as they fade. */
	private static void drawSparks(GuiGraphicsExtractor graphics, long seed, float cx, float cy, float q, float unit) {
		int count = 80;
		for (int i = 0; i < count; i++) {
			Random random = new Random(seed + i * 7919L);
			float life = 0.7f + random.nextFloat() * 0.9f;
			if (q >= life) {
				continue;
			}
			double angle = random.nextDouble() * Math.PI * 2;
			float speed = 100f + random.nextFloat() * 280f;
			int size = Math.max(1, Math.round((1 + random.nextInt(3)) * unit));
			int base = SPARK_COLORS[random.nextInt(SPARK_COLORS.length)];
			float travel = speed * (q - 0.35f * q * q);
			int x = Math.round(cx + (float) Math.cos(angle) * travel * unit);
			int y = Math.round(cy + (float) Math.sin(angle) * travel * unit + 70f * q * q * unit);
			graphics.fill(x, y, x + size, y + size, argb(1f - q / life, base & 0xFFFFFF));
		}
	}

	private static void fillAll(GuiGraphicsExtractor graphics, int width, int height, int rgb, float alpha) {
		int color = argb(alpha, rgb);
		if ((color >>> 24) >= 4) {
			graphics.fill(0, 0, width, height, color);
		}
	}

	private static int argb(float alpha, int rgb) {
		int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
		return (a << 24) | (rgb & 0xFFFFFF);
	}

	/** Centered text with a black outline, at any size. Nothing is drawn when it is nearly invisible. */
	private static void text(GuiGraphicsExtractor graphics, Font font, String text, float x, float y, float scale,
							 int rgb, float alpha) {
		int a = Math.max(0, Math.min(255, (int) (alpha * 255f)));
		if (a < 8) {
			return;
		}
		int left = -font.width(text) / 2;
		int outline = a << 24;
		int color = (a << 24) | (rgb & 0xFFFFFF);
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, y);
		graphics.pose().scale(scale);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				if (dx != 0 || dy != 0) {
					graphics.text(font, text, left + dx, dy, outline);
				}
			}
		}
		graphics.text(font, text, left, 0, color);
		graphics.pose().popMatrix();
	}
}
