package com.ninjachicken784.advancednucruns;

/**
 * Hand-drawn cube icons for drops whose real icon is not at hand (for example for the drop
 * animation, when the item is not in the inventory): Divan's Alloy, Quick Claw and Jade Dye. A cube
 * is drawn in the 16 by 16 of an item icon, from three faces, each of which says what colour it has
 * at a point (u, v) from 0 to 1. Contains no Minecraft code, so it can be drawn to a picture and
 * looked at on its own.
 */
public final class CubeIcons {
	/** What colour (as 0xRRGGBB) a face has at this point. */
	public interface Face {
		int color(float u, float v);
	}

	/** The three faces seen from above and the front: the top, the lit front-left and the shaded right. */
	public record Look(Face top, Face left, Face right) { }

	private static final int BLACK = 0x151515;

	private static final Look ALLOY = new Look(
		(u, v) -> gradient(v, 0xFFEC66, 0xFFD43A, 0xFFC42A),
		(u, v) -> gradient(v, 0xFFD42E, 0xFFA61A, 0xF26C10, 0xC93A0C),
		(u, v) -> gradient(v, 0xEDA81E, 0xD66A10, 0xB03A0C, 0x8A2108));

	/** White with black claw marks and a pink paw pad. */
	private static final Look QUICK_CLAW = new Look(
		// Top: three black bars across white.
		(u, v) -> {
			float f = (v * 3f) % 1f;
			return f > 0.3f && f < 0.75f ? BLACK : 0xF4F4F4;
		},
		// Front: a pink pad, with black dashes along the top edge.
		(u, v) -> {
			float pu = (u - 0.5f) / 0.32f;
			float pv = (v - 0.62f) / 0.28f;
			if (pu * pu + pv * pv < 1f) {
				return 0xE48CB0;
			}
			float f = (u * 3f) % 1f;
			if (v < 0.24f && f > 0.25f && f < 0.75f) {
				return BLACK;
			}
			return 0xF0F0F0;
		},
		// Side: shaded grey with three diagonal claw slashes.
		(u, v) -> {
			float d = (u + v * 0.7f) * 3.2f % 1f;
			if (v > 0.12f && v < 0.88f && d > 0.35f && d < 0.62f) {
				return BLACK;
			}
			return gradient(v, 0xD8D8D8, 0xBDBDBD);
		});

	/** A green container with a black lid and a gold ring. */
	private static final Look JADE_DYE = new Look(
		// Top: black with a gold ring.
		(u, v) -> {
			float du = u - 0.5f;
			float dv = v - 0.5f;
			float r = (float) Math.sqrt(du * du + dv * dv);
			return r > 0.2f && r < 0.4f ? 0xE8B213 : 0x121212;
		},
		(u, v) -> gradient(v, 0x2BC08A, 0x1B9A6C, 0x127A56),
		(u, v) -> gradient(v, 0x168A60, 0x0E6A48, 0x0A5236));

	private CubeIcons() { }

	/** The hand-drawn look of this drop (by its key in {@link NucleusItems}), or null if there is none. */
	public static Look of(String key) {
		if (key == null) {
			return null;
		}
		return switch (key) {
			case "DIVANS_ALLOY" -> ALLOY;
			case "QUICK_CLAW" -> QUICK_CLAW;
			case "JADE_DYE" -> JADE_DYE;
			default -> null;
		};
	}

	/**
	 * The icon as 16 by 16 pixels, row by row, as 0xAARRGGBB. Pixels outside the cube are 0 (clear).
	 */
	public static int[] render(Look look) {
		int[] pixels = new int[16 * 16];
		for (int py = 0; py < 16; py++) {
			for (int px = 0; px < 16; px++) {
				float cx = px + 0.5f;
				float cy = py + 0.5f;
				if (cx < 1f || cx > 15f) {
					continue;
				}
				// u is how far the column is from the nearest side edge, 0 to 7.
				float side = cx < 8f ? cx - 1f : 15f - cx;
				float upperTop = 4.5f - side * 0.5f;
				float faceTop = 4.5f + side * 0.5f;
				float faceBottom = faceTop + 7f;
				int rgb;
				if (cy >= upperTop && cy < faceTop) {
					// The top is a diamond: u runs from its left-back edge to its right-front edge,
					// v from its back-right edge to its front-left edge.
					float a = (cx - 8f) / 7f;
					float b = (cy - 4.5f) / 3.5f;
					rgb = look.top().color(clamp((a + b + 1f) / 2f), clamp((b - a + 1f) / 2f));
				} else if (cy >= faceTop && cy < faceBottom) {
					float v = (cy - faceTop) / 7f;
					rgb = cx < 8f ? look.left().color(clamp((cx - 1f) / 7f), v)
						: look.right().color(clamp((cx - 8f) / 7f), v);
				} else {
					continue;
				}
				pixels[py * 16 + px] = 0xFF000000 | (rgb & 0xFFFFFF);
			}
		}
		return pixels;
	}

	private static float clamp(float value) {
		return Math.max(0f, Math.min(1f, value));
	}

	/** Blends evenly through the colours, from the first at 0 to the last at 1. */
	static int gradient(float t, int... stops) {
		float position = clamp(t) * (stops.length - 1);
		int index = Math.min((int) position, stops.length - 2);
		return mix(stops[index], stops[index + 1], position - index);
	}

	private static int mix(int from, int to, float t) {
		int r = Math.round(((from >> 16) & 0xFF) * (1f - t) + ((to >> 16) & 0xFF) * t);
		int g = Math.round(((from >> 8) & 0xFF) * (1f - t) + ((to >> 8) & 0xFF) * t);
		int b = Math.round((from & 0xFF) * (1f - t) + (to & 0xFF) * t);
		return (r << 16) | (g << 8) | b;
	}
}
