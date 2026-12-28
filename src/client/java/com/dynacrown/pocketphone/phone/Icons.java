package com.dynacrown.pocketphone.phone;

import java.util.HashMap;
import java.util.Map;

/**
 * Pixel-art icons, drawn with rectangles so no texture files are needed.
 *
 * <p>'#' takes the tint colour, 'k' is dark, 'y' yellow, 'o' orange, '.' is transparent.
 */
public final class Icons {
	private static final Map<String, int[]> RUNS = new HashMap<>();
	private static final Map<String, String[]> ART = new HashMap<>();

	static {
		ART.put("chat", new String[] {"..##########..", ".############.", "##############", "##############", "###..#..#..###", "###..#..#..###", "##############", "##############", ".############.", "..##########..", "....###.......", "....##........", "....#.........", ".............."});
		ART.put("gps", new String[] {"....######....", "...########...", "..####..####..", "..###....###..", "..###....###..", "..####..####..", "...########...", "...########...", "....######....", "....######....", ".....####.....", ".....####.....", "......##......", "......##......"});
		ART.put("notes", new String[] {"..#########...", "..##########..", "..##########..", "..#kkkkkkk##..", "..##########..", "..#kkkkkkk##..", "..##########..", "..#kkkkk####..", "..##########..", "..#kkkkkkk##..", "..##########..", "..##########..", "..............", ".............."});
		ART.put("calc", new String[] {"..##########..", "..#kkkkkkkk#..", "..#kkkkkkkk#..", "..##########..", "..#kk#kk#kk#..", "..#kk#kk#kk#..", "..##########..", "..#kk#kk#kk#..", "..#kk#kk#kk#..", "..##########..", "..#kk#kk#oo#..", "..#kk#kk#oo#..", "..##########..", ".............."});
		ART.put("clock", new String[] {"....######....", "..##########..", ".#####kk#####.", ".#####kk#####.", "######kk######", "######kk######", "######kkkkk###", "######kkkkk###", "##############", "##############", ".############.", ".############.", "..##########..", "....######...."});
		ART.put("weather", new String[] {"..............", "........yy....", "....y...yy..y.", ".....y.yyyyy..", ".......yyyyyy.", "....###yyyyyy.", "...#####yyyyy.", "..#######yy...", ".##########...", "############..", "############..", "############..", ".##########...", ".............."});
		ART.put("camera", new String[] {"..............", "....####......", ".############.", "##############", "####kkkkkk####", "###kk####kk###", "###k######k###", "###k######k###", "###kk####kk###", "####kkkkkk####", "##############", ".############.", "..............", ".............."});
		ART.put("photos", new String[] {"..............", "##############", "#............#", "#.yy.........#", "#.yy.....#...#", "#.......###..#", "#...#..#####.#", "#..###.#######", "#.############", "##############", "##############", "##############", "..............", ".............."});
		ART.put("settings", new String[] {".....####.....", ".....####.....", "..##.####.##..", ".############.", ".############.", "..####..####..", "#####....#####", "#####....#####", "..####..####..", ".############.", ".############.", "..##.####.##..", ".....####.....", ".....####....."});
		ART.put("back", new String[] {"...#", "..#.", ".#..", "#...", ".#..", "..#.", "...#"});
		ART.put("plus", new String[] {"...#...", "...#...", "...#...", "#######", "...#...", "...#...", "...#..."});
		ART.put("send", new String[] {"...#...", "..###..", ".#####.", "#.###.#", "..###..", "..###..", "..###.."});
		ART.put("trash", new String[] {"..###..", "#######", ".#####.", ".#.#.#.", ".#.#.#.", ".#.#.#.", ".#####."});
		ART.put("check", new String[] {"......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."});
		ART.put("lock", new String[] {"..###..", ".#...#.", ".#...#.", "#######", "###.###", "###.###", "#######"});
		ART.put("pin", new String[] {".###.", "#####", "##.##", "#####", ".###.", ".###.", "..#.."});
		ART.put("share", new String[] {"...#...", "..###..", ".#.#.#.", "...#...", "#..#..#", "#.....#", "#######"});
		ART.put("flip", new String[] {".#####.", "#.....#", "#...#.#", "..#####", "#...#..", "#.....#", ".#####."});
		ART.put("sun", new String[] {"....#....", ".#..#..#.", "..#...#..", "...###...", "##.###.##", "...###...", "..#...#..", ".#..#..#.", "....#...."});
		ART.put("moon", new String[] {"..####...", ".###.....", "###......", "###......", "###......", "###.....#", ".###...##", "..######.", "...####.."});
		ART.put("cloud", new String[] {"....###....", "...#####...", ".#########.", "###########", "###########", ".#########."});
		ART.put("bolt", new String[] {"...##", "..##.", ".##..", "#####", "..##.", ".##..", "##..."});
		ART.put("heart", new String[] {".##.##.", "#######", "#######", ".#####.", "..###..", "...#..."});
		ART.put("person", new String[] {"..###..", ".#####.", ".#####.", "..###..", ".#####.", "#######", "#######"});
		ART.put("edit", new String[] {".....##", "....###", "...###.", "..###..", ".###...", "##.....", "#......"});
		ART.put("contacts", new String[] {"..............", "....######....", "...########...", "...########...", "...########...", "...########...", "....######....", "..............", "..##########..", ".############.", "##############", "##############", "##############", ".............."});
		ART.put("arrow", new String[] {"....#....", "...###...", "..#####..", ".#######.", "#########", "...###...", "...###...", "...###...", "...###..."});
		ART.put("rain", new String[] {"#..#..#", "#..#..#", ".......", ".#..#..", ".#..#.."});
		ART.put("star", new String[] {"..#..", ".###.", "#####", ".###.", "#.#.#"});
	}

	private Icons() {
	}

	public static int width(String name) {
		String[] a = ART.get(name);
		return a == null ? 0 : a[0].length();
	}

	public static int height(String name) {
		String[] a = ART.get(name);
		return a == null ? 0 : a.length;
	}

	/** Each run is 4 ints: x, y, length, colour code. Built once per icon. */
	private static int[] runs(String name) {
		int[] r = RUNS.get(name);
		if (r != null) return r;
		String[] art = ART.get(name);
		if (art == null) return new int[0];
		int[] buf = new int[art.length * art[0].length() * 4];
		int n = 0;
		for (int y = 0; y < art.length; y++) {
			String row = art[y];
			int x = 0;
			while (x < row.length()) {
				char c = row.charAt(x);
				int start = x;
				while (x < row.length() && row.charAt(x) == c) x++;
				if (c != '.') {
					buf[n++] = start;
					buf[n++] = y;
					buf[n++] = x - start;
					buf[n++] = c;
				}
			}
		}
		r = java.util.Arrays.copyOf(buf, n);
		RUNS.put(name, r);
		return r;
	}

	public static void draw(Gfx g, String name, int x, int y, int tint) {
		draw(g, name, x, y, tint, 0xFF20242C);
	}

	public static void draw(Gfx g, String name, int x, int y, int tint, int dark) {
		int[] r = runs(name);
		for (int i = 0; i < r.length; i += 4) {
			int c = switch (r[i + 3]) {
				case 'k' -> dark;
				case 'y' -> Theme.YELLOW;
				case 'o' -> Theme.ORANGE;
				default -> tint;
			};
			g.fill(x + r[i], y + r[i + 1], r[i + 2], 1, c);
		}
	}

	/** Draws an icon centred on (cx, cy). */
	public static void drawC(Gfx g, String name, int cx, int cy, int tint) {
		draw(g, name, cx - width(name) / 2, cy - height(name) / 2, tint);
	}
}
