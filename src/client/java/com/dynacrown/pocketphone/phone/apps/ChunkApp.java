package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/** Chunk Grid: the chunk you stand in, its borders, and (given the world seed) where slimes spawn. */
public final class ChunkApp extends App {
	/** Chunks shown from the middle to each side. */
	private static final int REACH = 4;
	private static final int CELL = 12;

	private final TextField seedField = new TextField(40, false);
	private String shownFor;

	public ChunkApp() {
		seedField.placeholder = "World seed";
	}

	@Override
	public String title() {
		return "Chunk Grid";
	}

	public static int chunk(double block) {
		return (int) Math.floor(block / 16);
	}

	/** 0 to 15: the block's place inside its chunk. */
	public static int inChunk(double block) {
		return Math.floorMod((int) Math.floor(block), 16);
	}

	/**
	 * A seed as typed: a number is taken as it is, any other text by its hash, as the game does
	 * when a world is created. Null for nothing typed.
	 */
	public static Long seedOf(String typed) {
		String s = typed == null ? "" : typed.trim();
		if (s.isEmpty()) return null;
		try {
			return Long.parseLong(s);
		} catch (NumberFormatException e) {
			return (long) s.hashCode();
		}
	}

	/** Java Edition's rule for slime chunks: one chunk in ten, decided by the seed and the chunk's place. */
	public static boolean slime(long seed, int cx, int cz) {
		Random r = new Random(seed + (int) (cx * cx * 0x4c1906) + (int) (cx * 0x5ac0db) + (int) (cz * cz) * 0x4307a7L + (int) (cz * 0x5f24f) ^ 0x3ad8025fL);
		return r.nextInt(10) == 0;
	}

	private String key() {
		return "seed:" + phone.host.worldId();
	}

	public TextField seedField() {
		return seedField;
	}

	public void saveSeed() {
		phone.store.data(key(), seedField.text().trim());
		phone.save();
		phone.focus(null);
		phone.toast(seedField.text().trim().isEmpty() ? "Seed removed" : "Seed saved");
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Host h = phone.host;
		if (!key().equals(shownFor)) {
			shownFor = key();
			seedField.set(phone.store.data(key()));
		}
		Long seed = seedOf(phone.store.data(key()));
		boolean overworld = "minecraft:overworld".equals(h.dimension());
		int cx = chunk(h.x()), cz = chunk(h.z());
		int bx = inChunk(h.x()), bz = inChunk(h.z());
		int y = Phone.TOP + 4;

		g.text("Chunk", 8, y, Theme.SUB);
		g.text(cx + ", " + cz, 40, y, Theme.TEXT);
		Draw.textR(g, "at " + bx + ", " + bz, Phone.W - 8, y, Theme.SUB);
		y += 11;

		// The map: north is up, your chunk in the middle.
		int n = REACH * 2 + 1, size = n * CELL, x0 = (Phone.W - size) / 2;
		Draw.round(g, x0 - 2, y - 1, size + 4, size + 3, 4, Theme.CARD);
		for (int dz = -REACH; dz <= REACH; dz++) {
			for (int dx = -REACH; dx <= REACH; dx++) {
				int px = x0 + (dx + REACH) * CELL, py = y + 1 + (dz + REACH) * CELL;
				boolean slimy = overworld && seed != null && slime(seed, cx + dx, cz + dz);
				boolean mine = dx == 0 && dz == 0;
				g.fill(px, py, CELL - 1, CELL - 1, slimy ? (mine ? 0xFF4FD06A : 0xFF2E8A45) : mine ? Theme.LINE : Theme.BG);
			}
		}
		// You, inside your chunk, and the way you face.
		int ux = x0 + REACH * CELL + bx * (CELL - 1) / 16, uy = y + 1 + REACH * CELL + bz * (CELL - 1) / 16;
		double a = Math.toRadians(h.yaw());
		Draw.line(g, ux, uy, ux - (int) Math.round(Math.sin(a) * 6), uy + (int) Math.round(Math.cos(a) * 6), Theme.WHITE);
		g.fill(ux - 1, uy - 1, 3, 3, Theme.YELLOW);
		Draw.textC(g, "N", Phone.W / 2 + 1, y + 2, Theme.DIM);
		y += size + 5;

		g.text("Edge", 8, y, Theme.SUB);
		Draw.textR(g, "N " + bz + " E " + (15 - bx) + " S " + (15 - bz) + " W " + bx, Phone.W - 8, y, Theme.TEXT);
		y += 12;

		if (!overworld) {
			g.text("Slimes: Overworld only", 8, y, Theme.DIM);
			return;
		}
		boolean on = phone.focused(seedField);
		Draw.round(g, 5, y, Phone.W - 10 - 34, 16, 5, Theme.CARD);
		if (on) Draw.roundOutline(g, 5, y, Phone.W - 10 - 34, 16, 5, accent());
		g.pushClip(8, y, Phone.W - 10 - 40, 16);
		seedField.render(g, 9, y + 4, Phone.W - 10 - 42, on, phone.ticks, Theme.TEXT);
		g.popClip();
		hit(5, y, Phone.W - 10 - 34, 16, () -> phone.focus(seedField));
		button(g, mx, my, Phone.W - 5 - 31, y, 31, 16, "Save", accent(), Theme.WHITE, this::saveSeed);
		y += 20;
		String tip = seed == null
			? "Type the seed (the /seed command shows it) to see slime chunks."
			: slime(seed, cx, cz) ? "Green = slime chunk. You are in one: slimes spawn here below Y 40." : "Green = slime chunk. Slimes spawn there below Y 40.";
		for (String l : Draw.wrap(g, tip, Phone.W - 16)) {
			if (y + 9 > Phone.BOTTOM) break;
			g.text(l, 8, y, seed != null && slime(seed, cx, cz) ? Theme.GREEN : Theme.DIM);
			y += 10;
		}
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER && phone.focused(seedField)) {
			saveSeed();
			return true;
		}
		return false;
	}
}
