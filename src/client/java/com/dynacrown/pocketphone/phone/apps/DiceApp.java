package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

import java.util.Random;

/** Dice & Coin: up to six dice of one kind, or a coin, with the last few results kept in view. */
public final class DiceApp extends App {
	public static final int[] SIDES = {4, 6, 8, 10, 12, 20};
	public static final int MAX_DICE = 6;

	private final Random random;
	private int die = 1;
	private int count = 2;
	private int[] rolled = new int[0];
	private String coin;
	private final List<String> history = new ArrayList<>();

	public DiceApp() {
		this(new Random());
	}

	/** With a chosen source of chance, so that tests can know what comes. */
	public DiceApp(Random random) {
		this.random = random;
	}

	@Override
	public String title() {
		return "Dice & Coin";
	}

	/** Which die (an index into {@link #SIDES}) and how many of them. */
	public void choose(int dieIndex, int howMany) {
		die = Math.max(0, Math.min(SIDES.length - 1, dieIndex));
		count = Math.max(1, Math.min(MAX_DICE, howMany));
	}

	public int[] roll() {
		rolled = new int[count];
		for (int i = 0; i < count; i++) rolled[i] = 1 + random.nextInt(SIDES[die]);
		coin = null;
		remember(count + "d" + SIDES[die] + ": " + total());
		return rolled.clone();
	}

	public String flip() {
		coin = random.nextBoolean() ? "Heads" : "Tails";
		rolled = new int[0];
		remember("Coin: " + coin);
		return coin;
	}

	public int total() {
		int t = 0;
		for (int r : rolled) t += r;
		return t;
	}

	public List<String> history() {
		return List.copyOf(history);
	}

	private void remember(String line) {
		history.add(0, line);
		while (history.size() > 6) history.remove(history.size() - 1);
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		int y = Phone.TOP + 5;
		g.text("SIDES", 8, y, Theme.DIM);
		y += 11;
		int cw = 18;
		for (int i = 0; i < SIDES.length; i++) {
			int x = 4 + i * (cw + 2);
			boolean on = die == i;
			Draw.round(g, x, y, cw, 14, 5, on ? accent() : over(mx, my, x, y, cw, 14) ? Theme.CARD_HI : Theme.CARD);
			Draw.textC(g, String.valueOf(SIDES[i]), x + cw / 2 + 1, y + 3, on ? Theme.WHITE : Theme.SUB);
			int idx = i;
			hit(x, y, cw, 14, () -> {
				phone.click();
				die = idx;
			});
		}
		y += 19;

		g.text("How many dice", 8, y + 4, Theme.SUB);
		button(g, mx, my, 86, y, 14, 15, "-", Theme.CARD_HI, Theme.TEXT, () -> count = Math.max(1, count - 1));
		Draw.textC(g, String.valueOf(count), 104, y + 4, Theme.TEXT);
		button(g, mx, my, 108, y, 14, 15, "+", Theme.CARD_HI, Theme.TEXT, () -> count = Math.min(MAX_DICE, count + 1));
		y += 20;

		Draw.round(g, 5, y, Phone.W - 10, 58, 6, Theme.CARD);
		if (coin != null) {
			Draw.circle(g, 32, y + 29, 17, Theme.YELLOW);
			Draw.circle(g, 32, y + 29, 14, 0xFFE0A21E);
			g.textScaled(coin.substring(0, 1), 27, y + 22, 2, Theme.WHITE);
			g.textScaled(coin, 58, y + 22, 2, Theme.TEXT);
		} else if (rolled.length > 0) {
			int w = rolled.length * 17 + (rolled.length - 1) * 2;
			int x = (Phone.W - w) / 2;
			for (int r : rolled) {
				Draw.round(g, x, y + 7, 17, 17, 4, Theme.WHITE);
				Draw.textC(g, String.valueOf(r), x + 9, y + 12, 0xFF14161B);
				x += 19;
			}
			String sum = "Total " + total();
			g.textScaled(sum, (Phone.W - g.textWidth(sum) * 2) / 2, y + 32, 2, Theme.TEXT);
		} else {
			Draw.textC(g, "Roll the dice or", Phone.W / 2, y + 19, Theme.SUB);
			Draw.textC(g, "flip the coin.", Phone.W / 2, y + 30, Theme.SUB);
		}
		y += 63;

		button(g, mx, my, 5, y, 70, 18, "Roll", accent(), Theme.WHITE, this::roll);
		button(g, mx, my, 79, y, 42, 18, "Coin", Theme.CARD_HI, Theme.TEXT, this::flip);
		y += 25;

		if (!history.isEmpty()) {
			g.text("LAST", 8, y, Theme.DIM);
			y += 11;
			for (int i = 0; i < history.size() && y + 9 < Phone.BOTTOM; i++) {
				g.text(history.get(i), 8, y, i == 0 ? Theme.TEXT : Theme.SUB);
				y += 10;
			}
		}
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.SPACE || k == Key.ENTER) {
			roll();
			return true;
		}
		return false;
	}
}
