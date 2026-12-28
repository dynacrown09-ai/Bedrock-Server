package com.dynacrown.pocketphone.preview;

import java.util.Arrays;

/**
 * The pretend world of the preview: endless blocky terrain, drawn in 3D from where the pretend
 * player stands. The page draws the same world behind the phone (see the script in page.html,
 * which repeats this file line by line); here it is drawn small, for the phone's camera.
 *
 * <p>Everything is a pure function of position, direction, dimension and clock, so the camera
 * films exactly what is on the screen without any picture travelling between the two.
 */
final class World {
	static final int OVERWORLD = 0;
	static final int NETHER = 1;
	static final int END = 2;

	private static final int N = 512;
	private static final int MASK = N - 1;
	private static final int WATER = 66;
	private static final int LAVA = 42;

	private final int[] tagX = new int[N * N];
	private final int[] tagZ = new int[N * N];
	private final int[] groundH = new int[N * N];
	private final int[] groundTop = new int[N * N];
	private final int[] groundSide = new int[N * N];
	private final int[] tallH = new int[N * N];
	private int cached = -1;
	private int[] rows = new int[0];

	static int dimOf(String id) {
		if (id.equals("minecraft:the_nether")) return NETHER;
		if (id.equals("minecraft:the_end")) return END;
		return OVERWORLD;
	}

	// ---------------------------------------------------------------- the land

	static int hash(int x, int z, int s) {
		int n = x * 374761393 + z * 668265263 + s * 1274126177;
		n = (n ^ (n >>> 13)) * 1103515245;
		n ^= n >>> 16;
		return n & 0xFFFF;
	}

	static double noise(double x, double z, int s) {
		int x0 = (int) Math.floor(x), z0 = (int) Math.floor(z);
		double fx = x - x0, fz = z - z0;
		double u = fx * fx * (3 - 2 * fx), v = fz * fz * (3 - 2 * fz);
		double a = hash(x0, z0, s), b = hash(x0 + 1, z0, s), c = hash(x0, z0 + 1, s), d = hash(x0 + 1, z0 + 1, s);
		return (a + (b - a) * u + (c + (d - c) * u - (a + (b - a) * u)) * v) / 65535.0;
	}

	/** Height of the land before it is cut into blocks. */
	static double smooth(double x, double z, int dim) {
		if (dim == NETHER) return 36 + 16 * noise(x / 34, z / 34, 31) + 7 * noise(x / 12, z / 12, 32);
		if (dim == END) return 56 + 7 * noise(x / 26, z / 26, 42) + 3 * noise(x / 9, z / 9, 44);
		return 58 + 22 * noise(x / 56, z / 56, 1) + 7 * noise(x / 19, z / 19, 2) + 2 * noise(x / 7, z / 7, 3);
	}

	/** Where the eyes of the player are: a little above the land, without the steps of the blocks. */
	static double eye(double x, double z, int dim) {
		double s = smooth(x, z, dim);
		if (dim == NETHER) return Math.max(s, LAVA) + 2.5;
		if (dim == END) return s + 2.5;
		return Math.max(s, WATER) + 2.5;
	}

	private int cell(int ix, int iz, int dim) {
		int i = (ix & MASK) << 9 | (iz & MASK);
		if (cached != dim) {
			Arrays.fill(tagX, Integer.MIN_VALUE);
			cached = dim;
		}
		if (tagX[i] == ix && tagZ[i] == iz) return i;
		tagX[i] = ix;
		tagZ[i] = iz;
		int g = (int) Math.floor(smooth(ix + 0.5, iz + 0.5, dim));
		int v = hash(ix, iz, 20) & 3;
		int top, side, tall = 0;
		if (dim == NETHER) {
			if (g < LAVA) {
				g = LAVA;
				top = v < 2 ? 0xE8641A : 0xF28C22;
				side = top;
			} else {
				top = v == 0 ? 0x6B2A2A : v == 1 ? 0x74302E : v == 2 ? 0x622626 : 0x7A3432;
				side = 0x541F1F;
				if (hash(ix, iz, 33) < 500) top = 0xF0CC5A;
			}
			tall = tallAt(ix, iz, dim, 34, 160, LAVA + 1, 99, 9, 7);
		} else if (dim == END) {
			top = v == 0 ? 0xD8D89A : v == 1 ? 0xCFCF90 : v == 2 ? 0xE0E0A4 : 0xC8C888;
			side = 0xA9A970;
			tall = tallAt(ix, iz, dim, 43, 70, 1, 99, 14, 15);
		} else {
			if (g < WATER) {
				g = WATER;
				top = v < 2 ? 0x3B6FD6 : 0x4179DE;
				side = top;
			} else if (g <= WATER + 1) {
				top = v < 2 ? 0xDCCB8E : 0xD3C183;
				side = 0xBFAE77;
			} else if (g >= 85) {
				top = v < 2 ? 0xF2F6FA : 0xE6ECF2;
				side = 0x8A8D91;
			} else if (g >= 81) {
				top = v < 2 ? 0x8F9296 : 0x85888C;
				side = 0x74777B;
			} else {
				top = v == 0 ? 0x5DA943 : v == 1 ? 0x57A03F : v == 2 ? 0x63B048 : 0x539A3C;
				side = 0x4C8C38;
			}
			tall = tallAt(ix, iz, dim, 11, 330, WATER + 2, 80, 5, 1);
		}
		groundH[i] = g;
		groundTop[i] = top;
		groundSide[i] = side;
		tallH[i] = tall > g ? tall : 0;
		return i;
	}

	/** Trees and pillars: three blocks wide, standing on a root block picked by chance. 0 when there is none here. */
	private static int tallAt(int ix, int iz, int dim, int seed, int chance, int lowest, int highest, int height, int extra) {
		int best = 0;
		for (int dz = -1; dz <= 1; dz++) {
			for (int dx = -1; dx <= 1; dx++) {
				int rx = ix + dx, rz = iz + dz;
				if (hash(rx, rz, seed) >= chance) continue;
				int rg = (int) Math.floor(smooth(rx + 0.5, rz + 0.5, dim));
				if (rg < lowest || rg > highest) continue;
				int t = rg + height + (hash(rx, rz, seed + 1) & extra) - (dx != 0 && dz != 0 ? 1 : 0);
				if (t > best) best = t;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- colours

	private static int mix(int a, int b, double t) {
		int r = (int) ((a >> 16 & 255) + ((b >> 16 & 255) - (a >> 16 & 255)) * t);
		int g = (int) ((a >> 8 & 255) + ((b >> 8 & 255) - (a >> 8 & 255)) * t);
		int bl = (int) ((a & 255) + ((b & 255) - (a & 255)) * t);
		return r << 16 | g << 8 | bl;
	}

	private static int lit(int c, double r, double g, double b) {
		int rr = (int) Math.min(255, (c >> 16 & 255) * r);
		int gg = (int) Math.min(255, (c >> 8 & 255) * g);
		int bb = (int) Math.min(255, (c & 255) * b);
		return rr << 16 | gg << 8 | bb;
	}

	private static double clamp(double v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	// ---------------------------------------------------------------- the picture

	/**
	 * Draws what the player sees into {@code out} ({@code w*h} pixels, 0xRRGGBB).
	 *
	 * @param yawDeg Minecraft yaw: 0 looks south (+z), 90 west (-x)
	 * @param clock  the dimension's clock in ticks
	 */
	void render(int[] out, int w, int h, double camX, double camZ, double yawDeg, int dim, long clock, boolean rain) {
		double f = h * 0.95, horizon = h * 0.46;
		double yaw = yawDeg * Math.PI / 180;
		double fwdX = -Math.sin(yaw), fwdZ = Math.cos(yaw);
		double rightX = -Math.cos(yaw), rightZ = -Math.sin(yaw);
		double eye = eye(camX, camZ, dim);
		int day = (int) (clock % 24000);
		double angle = day * Math.PI / 12000;
		double sunUp = Math.sin(angle);
		double dayness = dim == OVERWORLD ? clamp((sunUp + 0.15) / 0.3) : 1;
		double glow = dim == OVERWORLD && !rain ? clamp(1 - Math.abs(sunUp) / 0.3) : 0;
		double light = dim == OVERWORLD ? (0.3 + 0.7 * dayness) * (rain ? 0.78 : 1) : dim == END ? 0.85 : 1;
		double lr = light, lg = light, lb = Math.min(1.15, light * (1 + 0.4 * (1 - dayness)));

		// Sky colours: top of the picture, and at the horizon (which is also the colour of the haze).
		int skyTop, skyLow;
		double far;
		if (dim == NETHER) {
			skyTop = 0x2A0707;
			skyLow = 0x4A0F0C;
			far = 80;
		} else if (dim == END) {
			skyTop = 0x07040F;
			skyLow = 0x160C24;
			far = 150;
		} else if (rain) {
			skyTop = mix(0x10141C, 0x566170, dayness);
			skyLow = mix(0x1C222C, 0x8892A0, dayness);
			far = 90;
		} else {
			skyTop = mix(0x05081A, 0x4F93EE, dayness);
			skyLow = mix(mix(0x141A36, 0xB5D6FF, dayness), 0xF0935A, glow * 0.8);
			far = 150;
		}
		if (rows.length != h) rows = new int[h];
		for (int y = 0; y < h; y++) {
			double t = y >= horizon ? 1 : Math.floor(y / horizon * 12) / 12;
			rows[y] = mix(skyTop, skyLow, t);
		}

		// Sun and moon, as squares.
		double sunX = -1e9, sunY = 0, moonX = -1e9, moonY = 0;
		double half = Math.max(1, f * 0.06);
		if (dim == OVERWORLD && !rain) {
			double sx = Math.cos(angle), sy = Math.sin(angle);
			double zc = sx * fwdX, xc = sx * rightX;
			if (zc > 0.1) {
				sunX = w / 2.0 + f * xc / zc;
				sunY = horizon - f * sy / zc;
			} else if (zc < -0.1) {
				moonX = w / 2.0 + f * xc / zc;
				moonY = horizon - f * sy / zc;
			}
		}
		int cloudColor = lit(0xFFFFFF, lr, lg, lb);
		double drift = clock * 0.03;
		int cx0 = (int) Math.floor(camX), cz0 = (int) Math.floor(camZ);

		for (int px = 0; px < w; px++) {
			double xc = (px + 0.5 - w / 2.0) / f;
			double dirX = fwdX + rightX * xc, dirZ = fwdZ + rightZ * xc;

			// Walk through the blocks under this column of the picture, nearest first.
			int ix = cx0, iz = cz0;
			int stepX = dirX > 0 ? 1 : -1, stepZ = dirZ > 0 ? 1 : -1;
			double deltaX = Math.abs(dirX) < 1e-9 ? 1e18 : Math.abs(1 / dirX);
			double deltaZ = Math.abs(dirZ) < 1e-9 ? 1e18 : Math.abs(1 / dirZ);
			double maxX = Math.abs(dirX) < 1e-9 ? 1e18 : ((dirX > 0 ? ix + 1 : ix) - camX) / dirX;
			double maxZ = Math.abs(dirZ) < 1e-9 ? 1e18 : ((dirZ > 0 ? iz + 1 : iz) - camZ) / dirZ;
			double tIn = 0.02;
			int ybuf = h;
			int prevH = -1;
			boolean viaX = false;
			while (tIn < far && ybuf > 0) {
				int i = cell(ix, iz, dim);
				int ground = groundH[i];
				int top = groundTop[i], side = groundSide[i];
				int hgt = ground;
				// Trees right next to the player are left out, so the view is never inside one.
				if (tallH[i] != 0 && (Math.abs(ix - cx0) > 2 || Math.abs(iz - cz0) > 2)) {
					hgt = tallH[i];
					if (dim == NETHER) {
						top = 0x4A4A56;
						side = 0x3A3A44;
					} else if (dim == END) {
						top = 0xE070D8;
						side = 0x2A1A40;
					} else {
						top = (hash(ix, iz, 20) & 1) == 0 ? 0x2F7D2B : 0x358630;
						side = 0x2A7026;
					}
				}
				double tOut = maxX < maxZ ? maxX : maxZ;
				double q = tIn / far;
				double fog = Math.floor(q * q * 12) / 12;
				if (prevH >= 0 && hgt > prevH) {
					int y = (int) Math.floor(horizon + (eye - hgt) * f / tIn + 0.5);
					if (y < 0) y = 0;
					if (y < ybuf) {
						double m = viaX ? 0.82 : 0.64;
						int c = mix(lit(side, lr * m, lg * m, lb * m), skyLow, fog);
						for (int yy = y; yy < ybuf; yy++) out[yy * w + px] = c;
						ybuf = y;
					}
				}
				if (hgt < eye && ybuf > 0) {
					int y = (int) Math.floor(horizon + (eye - hgt) * f / tOut + 0.5);
					if (y < 0) y = 0;
					if (y < ybuf) {
						int c = mix(lit(top, lr, lg, lb), skyLow, fog);
						for (int yy = y; yy < ybuf; yy++) out[yy * w + px] = c;
						ybuf = y;
					}
				}
				prevH = hgt;
				tIn = tOut;
				if (maxX < maxZ) {
					ix += stepX;
					maxX += deltaX;
					viaX = true;
				} else {
					iz += stepZ;
					maxZ += deltaZ;
					viaX = false;
				}
			}

			// The sky above the land.
			int azimuth = (int) Math.floor((yawDeg + Math.atan(xc) * 180 / Math.PI) * 2.2);
			for (int y = 0; y < ybuf; y++) {
				int c = rows[y];
				double up = (horizon - (y + 0.5)) / f;
				if (dim == OVERWORLD && !rain) {
					if (dayness < 0.6 && up > 0 && hash(azimuth, (int) Math.floor(up * 130), 51) < 420) {
						c = mix(c, 0xFFFFFF, (1 - dayness) * 0.85);
					}
					if (Math.abs(px + 0.5 - sunX) <= half && Math.abs(y + 0.5 - sunY) <= half) c = mix(0xFFF3B8, 0xFFB45A, glow * 0.6);
					if (Math.abs(px + 0.5 - moonX) <= half * 0.8 && Math.abs(y + 0.5 - moonY) <= half * 0.8) c = 0xDCE4F4;
					if (up > 0.004) {
						double t = (118 - eye) / up;
						if (t < 700) {
							int cx = (int) Math.floor((camX + dirX * t + drift) / 12), cz = (int) Math.floor((camZ + dirZ * t) / 12);
							if (hash(cx >> 1, cz >> 1, 61) < 30000 && hash(cx, cz, 62) < 46000) {
								c = mix(c, cloudColor, Math.ceil((1 - t / 700) * 8) / 8 * 0.9);
							}
						}
					}
				} else if (dim == NETHER) {
					if (up > 0.004) {
						double t = (86 - eye) / up;
						if (t < 220) {
							int cx = (int) Math.floor((camX + dirX * t) / 2), cz = (int) Math.floor((camZ + dirZ * t) / 2);
							int v = hash(cx, cz, 35) & 3;
							c = mix(v == 0 ? 0x5E2424 : v == 1 ? 0x521E1E : v == 2 ? 0x682A2A : 0x4A1A1A, skyLow, Math.floor(t / 220 * 10) / 10);
						}
					}
				} else if (dim == END) {
					if (hash(azimuth, (int) Math.floor(up * 130), 71) < 520) c = 0x6E55A0;
				}
				out[y * w + px] = c;
			}
		}

		if (rain && dim == OVERWORLD) {
			int n = w * h / 160;
			int streak = Math.max(2, h / 22);
			for (int k = 0; k < n; k++) {
				int x = hash(k, 0, 81) % w;
				int y0 = (int) ((hash(k, 1, 81) + clock * (long) Math.max(1, h / 12)) % (h + streak)) - streak;
				for (int y = Math.max(0, y0); y < Math.min(h, y0 + streak); y++) {
					out[y * w + x] = mix(out[y * w + x], 0xA8C4F0, 0.45);
				}
			}
		}
	}
}
