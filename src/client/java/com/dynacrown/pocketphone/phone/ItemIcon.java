package com.dynacrown.pocketphone.phone;

/**
 * The picture of a thing from the game, for the Shop and DynaBank.
 *
 * <p>Inside the game the drawing surface shows the game's own picture of the item. Where there
 * is none (the preview in a browser), a small picture is drawn here instead: its shape from the
 * kind of thing the name tells of (a sword, an ingot, a block), its colour from the material.
 */
public final class ItemIcon {
	public static final int SIZE = 16;

	private ItemIcon() {
	}

	// 'a' the colour, 'b' its shade, 'c' its light, 'k' an outline, 'w' wood, 'v' dark wood, '.' nothing.
	private static final String[] BLOCK = {
		"................", "......kkkk......", "....kkcccckk....", "..kkcccccccckk..", ".kcccccccccccck.", ".kkkcccccccckkk.", ".kaakkcccckkbbk.", ".kaaaakkkkbbbbk.",
		".kaaaaaakbbbbbk.", ".kaaaaaakbbbbbk.", ".kaaaaaakbbbbbk.", ".kaaaaaakbbbbbk.", "..kkaaaakbbbkk..", "....kkaakbkk....", "......kkkk......", "................",
	};
	private static final String[] GEM = {
		"................", "................", "....kkkkkkkk....", "...kccccccaak...", "..kccaaaaaabak..", ".kccaaaaaaaabak.", ".kcaaaccaaaabbk.", ".kcaaacaaaaabbk.",
		".kcaaaaaaaaabbk.", ".kcaaaaaaaaabbk.", ".kaaaaaaaaabbbk.", "..kaaaaaaabbbk..", "...kabbbbbbbk...", "....kkkkkkkk....", "................", "................",
	};
	private static final String[] NUGGET = {
		"................", "................", "................", "................", "......kkkk......", ".....kccaak.....", "....kccaaaak....", "....kcaaaabkk...",
		"...kcaaaaabbbk..", "...kaaaaabbbbk..", "...kaaabbbbbk...", "....kkbbbbkk....", "......kkkk......", "................", "................", "................",
	};
	private static final String[] INGOT = {
		"................", "................", "................", ".......kkkkkkk..", "......kcccccak..", ".....kcccccaabk.", "....kcccccaabbk.", "...kaaaaaaabbbk.",
		"..kaaaaaaabbbk..", ".kaaaaaaabbbk...", ".kbbbbbbbbbk....", ".kbbbbbbbbk.....", "..kkkkkkkk......", "................", "................", "................",
	};
	private static final String[] SWORD = {
		"................", "............kkk.", "...........kcak.", "..........kcabk.", ".........kcabk..", "........kcabk...", ".......kcabk....", "..kk..kcabk.....",
		"..kbkkcabk......", "...kbbabk.......", "....kbbk........", "...kwkbbk.......", "..kwvk.kbk......", ".kvvk...kk......", ".kkk............", "................",
	};
	private static final String[] PICK = {
		"................", "....kkkkkkk.....", "...kccccaaakk...", "..kcakkkkaaabk..", "...k....kwkabk..", ".......kwvkkabk.", "......kwvk.kabk.", ".....kwvk..kabk.",
		"....kwvk....kbk.", "...kwvk.....kk..", "..kwvk..........", ".kwvk...........", ".kvk............", "..k.............", "................", "................",
	};
	private static final String[] ARMOR = {
		"................", "..kkk......kkk..", ".kcaakk..kkaabk.", ".kcaaaakkaaaabk.", ".kcaaaaaaaaaabk.", ".kkaaaaaaaaaakk.", "...kcaaaaaabk...", "...kcaaaaaabk...",
		"...kcaaaaaabk...", "...kcaaaaaabk...", "...kaaaaaabbk...", "...kaaaaabbbk...", "...kbbbbbbbbk...", "....kkkkkkkk....", "................", "................",
	};
	private static final String[] FOOD = {
		"................", "........kk......", ".......kvk.kk...", ".......kv.kggk..", "....kkkkvkkgk...", "...kccaakaaakk..", "..kccaaaaaaaabk.", "..kcaaaaaaaaabk.",
		"..kcaaaaaaaaabk.", "..kaaaaaaaaabbk.", "..kaaaaaaaabbbk.", "...kaaaaaabbbk..", "...kkabbbbbkk...", ".....kkkkkk.....", "................", "................",
	};
	private static final String[] BOOK = {
		"................", "................", "...kkkkkkkkkk...", "..kaaaaaaaaabk..", "..kaccccccaabk..", "..kaaaaaaaaabk..", "..kaaaaaaaaabk..", "..kaaaaaaaaabk..",
		"..kaaaaaaaaabk..", "..kaaaaaaaaabk..", "..kaaaaaaaaabk..", "..kbbbbbbbbbbk..", "..kwwwwwwwwwwk..", "...kkkkkkkkkk...", "................", "................",
	};
	private static final String[] BOTTLE = {
		"................", "......kkkk......", "......kwwk......", "......kcck......", "......kcck......", ".....kcccck.....", "....kccaaaak....", "...kccaaaaabk...",
		"...kcaaaaaabk...", "...kcaaaaaabk...", "...kaaaaaabbk...", "...kaaaaabbbk...", "....kabbbbbk....", ".....kkkkkk.....", "................", "................",
	};
	private static final String[] STICK = {
		"................", "............kk..", "...........kak..", "..........kabk..", ".........kabk...", "........kabk....", ".......kabk.....", "......kabk......",
		".....kabk.......", "....kabk........", "...kabk.........", "..kabk..........", "..kbk...........", "..kk............", "................", "................",
	};

	private static boolean has(String name, String... words) {
		for (String w : words) {
			if (name.contains(w)) return true;
		}
		return false;
	}

	private static String[] shape(String name) {
		if (has(name, "nugget", "seeds", "button", "pearl")) return NUGGET;
		if (has(name, "sword", "trident", "mace")) return SWORD;
		if (has(name, "pickaxe", "_axe", "shovel", "hoe", "fishing_rod", "shears")) return PICK;
		if (has(name, "helmet", "chestplate", "leggings", "boots", "elytra", "shield")) return ARMOR;
		if (has(name, "potion", "bottle", "bucket")) return BOTTLE;
		if (has(name, "book", "map", "paper", "banner_pattern")) return BOOK;
		if (has(name, "ingot", "brick", "scrap")) return name.endsWith("bricks") ? BLOCK : INGOT;
		if (has(name, "stick", "arrow", "bone", "rod", "feather", "string")) return name.contains("block") ? BLOCK : STICK;
		if (has(name, "apple", "bread", "beef", "porkchop", "mutton", "chicken", "rabbit", "cod", "salmon", "carrot", "potato", "cookie", "melon_slice", "berries", "stew", "pie", "egg", "beetroot")) return FOOD;
		if (name.endsWith("_block") || name.endsWith("_ore")) return BLOCK;
		if (has(name, "emerald", "diamond", "amethyst_shard", "quartz", "lapis", "redstone", "coal", "flint", "dye", "gunpowder", "glowstone_dust", "sugar", "shard", "crystal", "star")) return GEM;
		return BLOCK;
	}

	private static final Object[] COLORS = {
		"emerald", 0xFF17DD62, "diamond", 0xFF4AEDD9, "netherite", 0xFF4A4245, "gold", 0xFFF9D849, "iron", 0xFFD8D8D8, "copper", 0xFFE0734D,
		"redstone", 0xFFD01E1E, "lapis", 0xFF2A55C6, "charcoal", 0xFF3A322B, "coal", 0xFF2E2E2E, "quartz", 0xFFE9E3D8, "amethyst", 0xFF9A5CC6,
		"dark_oak", 0xFF4F3218, "spruce", 0xFF7A5A34, "birch", 0xFFD7C185, "jungle", 0xFFB1805C, "acacia", 0xFFBA6337, "mangrove", 0xFF773934,
		"cherry", 0xFFE7B9B3, "bamboo", 0xFFC6B24D, "crimson", 0xFF7E3A56, "warped", 0xFF398382, "pale_oak", 0xFFE4DCD9,
		"oak", 0xFFB8945F, "wooden", 0xFFB8945F, "planks", 0xFFB8945F, "log", 0xFF6B5130, "stick", 0xFF8A6A3A, "chest", 0xFFA8762A, "crafting", 0xFFB8945F,
		"deepslate", 0xFF4D4D50, "cobble", 0xFF7F7F7F, "stone", 0xFF8A8A8A, "andesite", 0xFF888A88, "diorite", 0xFFBDBDBE, "granite", 0xFF9A6B58,
		"dirt", 0xFF8A5F3C, "grass", 0xFF6DAA3E, "sand", 0xFFDDD3A0, "gravel", 0xFF837F7E, "clay", 0xFFA1A7B1, "glass", 0xFFBFE6F0, "obsidian", 0xFF2A1B3D,
		"leather", 0xFFA0522D, "chainmail", 0xFF9AA0A6, "apple", 0xFFD9342B, "bread", 0xFFC08A3E, "beef", 0xFFC0504D, "porkchop", 0xFFE08A8A,
		"carrot", 0xFFF08A1D, "potato", 0xFFD9B45A, "wheat", 0xFFD9BE55, "ender", 0xFF1F8B7A, "blaze", 0xFFF5A21B, "slime", 0xFF7BC85C, "bone", 0xFFE8E4D4,
		"string", 0xFFF0F0F0, "tnt", 0xFFD8362B, "torch", 0xFFFFD24A, "leaves", 0xFF3F8F2F, "sapling", 0xFF4FA83A, "snow", 0xFFF0FAFF, "ice", 0xFF9CC8F5,
		"nether", 0xFF6E2A2A, "end_stone", 0xFFDEE0A4, "prismarine", 0xFF63A795, "honey", 0xFFF2A72A, "book", 0xFF8A4B2A, "paper", 0xFFEDEDED,
		"potion", 0xFFE05AD0, "water", 0xFF3B6FE0, "lava", 0xFFF07A1D, "milk", 0xFFF4F4F4, "arrow", 0xFFBDBDBD, "bow", 0xFF8A6A3A, "flint", 0xFF3F3F3F,
		"white", 0xFFEDEDED, "orange", 0xFFF08A1D, "magenta", 0xFFC64FBD, "light_blue", 0xFF3AB3DA, "yellow", 0xFFF9D849, "lime", 0xFF80C71F,
		"pink", 0xFFF38BAA, "light_gray", 0xFF9D9D97, "gray", 0xFF474F52, "cyan", 0xFF169C9C, "purple", 0xFF8932B8, "blue", 0xFF3C44AA,
		"brown", 0xFF835432, "green", 0xFF5E7C16, "red", 0xFFB02E26, "black", 0xFF1D1D21,
	};

	/** The colour a thing is drawn in where the game's own picture is not at hand. */
	public static int color(String item) {
		String name = name(item);
		for (int i = 0; i < COLORS.length; i += 2) {
			if (name.contains((String) COLORS[i])) return (int) COLORS[i + 1];
		}
		// Nothing known: a colour of its own, always the same for the same thing.
		int h = name.hashCode();
		int r = 96 + (h & 0x7F), g = 96 + ((h >> 7) & 0x7F), b = 96 + ((h >> 14) & 0x7F);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static String name(String item) {
		int colon = item.indexOf(':');
		return (colon >= 0 ? item.substring(colon + 1) : item).toLowerCase(java.util.Locale.ROOT);
	}

	private static void art(Gfx g, String[] art, int x, int y, int scale, int color) {
		int shade = Draw.darken(color, 0.3f), light = Draw.lighten(color, 0.35f), line = Draw.darken(color, 0.72f);
		for (int row = 0; row < art.length; row++) {
			String r = art[row];
			int col = 0;
			while (col < r.length()) {
				char c = r.charAt(col);
				int start = col;
				while (col < r.length() && r.charAt(col) == c) col++;
				int argb = switch (c) {
					case 'a' -> color;
					case 'b' -> shade;
					case 'c' -> light;
					case 'k' -> line;
					case 'w' -> 0xFF8A6A3A;
					case 'v' -> 0xFF5A4220;
					case 'g' -> 0xFF4FA83A;
					default -> 0;
				};
				if (argb != 0) g.fill(x + start * scale, y + row * scale, (col - start) * scale, scale, argb);
			}
		}
	}

	/** Draws the thing {@code size} pixels wide and high: 16, or a multiple of it, looks best. */
	public static void draw(Gfx g, String item, int x, int y, int size) {
		if (item == null || item.isEmpty()) return;
		if (g.item(item, x, y, size)) return;
		int scale = Math.max(1, size / SIZE);
		int pad = (size - SIZE * scale) / 2;
		String name = name(item);
		art(g, shape(name), x + pad, y + pad, scale, color(item));
	}

	// ---------------------------------------------------------------- the two kinds of money

	private static final String[] SMALL_GEM = {".kkkkk.", "kccaaak", "kcaaabk", "kcaaabk", "kaaabbk", ".kabbk.", "..kkk.."};
	private static final String[] SMALL_NUGGET = {".......", "..kkk..", ".kccak.", "kcaaabk", "kaaabbk", ".kbbbk.", "..kkk.."};
	public static final int MONEY = 7;
	public static final int DOLLAR_COLOR = 0xFF17DD62;
	public static final int COIN_COLOR = 0xFFF9D849;

	/** A small emerald: a dollar. */
	public static void dollar(Gfx g, int x, int y) {
		art(g, SMALL_GEM, x, y, 1, DOLLAR_COLOR);
	}

	/** A small gold nugget: a coin. */
	public static void coin(Gfx g, int x, int y) {
		art(g, SMALL_NUGGET, x, y, 1, COIN_COLOR);
	}

	/** How wide {@link #price} draws. */
	public static int priceWidth(Gfx g, long d, long c) {
		int w = 0;
		if (d > 0 || c <= 0) w += MONEY + 2 + g.textWidth(String.valueOf(d));
		if (c > 0) w += (w > 0 ? 4 : 0) + MONEY + 2 + g.textWidth(String.valueOf(c));
		return w;
	}

	/** A price with its two little pictures, its right end at {@code right}: an emerald and the dollars, a nugget and the coins. */
	public static void price(Gfx g, long d, long c, int right, int y, int color) {
		int x = right - priceWidth(g, d, c);
		if (d > 0 || c <= 0) {
			dollar(g, x, y);
			x += MONEY + 2;
			String s = String.valueOf(d);
			g.text(s, x, y, color);
			x += g.textWidth(s) + 4;
		}
		if (c > 0) {
			coin(g, x, y);
			x += MONEY + 2;
			g.text(String.valueOf(c), x, y, color);
		}
	}
}
