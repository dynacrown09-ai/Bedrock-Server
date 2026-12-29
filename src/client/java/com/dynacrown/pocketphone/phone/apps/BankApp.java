package com.dynacrown.pocketphone.phone.apps;

import java.util.List;

import com.dynacrown.pocketphone.phone.Bank;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.ItemIcon;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * DynaBank: the account. Dollars are emeralds paid in, coins are gold nuggets paid in; both can
 * be taken out again as the real thing, or sent to another player. The Shop pays from here.
 */
public final class BankApp extends MoneyApp {
	public static final String NAME = "DynaBank";
	private static final int ROW = 22;

	private final Scroller scroll = new Scroller();
	private int ticks;

	@Override
	public String title() {
		return NAME;
	}

	@Override
	public void opened() {
		// What the player carries changes without the bank being told: ask whenever the app comes up.
		if (phone.host.serverHasMod()) phone.bank.sync();
	}

	@Override
	public void tick() {
		// And every three seconds while it is looked at.
		if (++ticks % 60 == 0 && phone.host.serverHasMod()) phone.bank.sync();
	}

	public void payIn() {
		phone.launch(new BankMoveApp(BankMoveApp.PAY_IN, null, null));
	}

	public void takeOut() {
		phone.launch(new BankMoveApp(BankMoveApp.TAKE_OUT, null, null));
	}

	public void send() {
		phone.launch(new ContactsApp("Send money to", id -> phone.launch(new BankMoveApp(BankMoveApp.SEND, id, nameOf(id)))));
	}

	private String nameOf(String id) {
		for (var c : phone.messages.contacts()) {
			if (c.id.equals(id)) return c.name;
		}
		for (var p : phone.host.onlinePlayers()) {
			if (p.id().equals(id)) return p.name();
		}
		return "Player";
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!ready(g)) return;
		Bank bank = phone.bank;
		int y = Phone.TOP + 4;

		// What the account holds.
		Draw.roundGradient(g, 5, y, Phone.W - 10, 58, 7, 0xFF1F7A4E, 0xFF12402C);
		g.text("BALANCE", 11, y + 5, 0xC0FFFFFF);
		int half = (Phone.W - 22) / 2;
		amount(g, 11, y + 17, half, 'd', bank.dollars());
		amount(g, 11 + half, y + 17, half, 'c', bank.coins());
		g.text("dollars", 11, y + 35, 0xB0FFFFFF);
		g.text("coins", 11 + half, y + 35, 0xB0FFFFFF);
		g.fill(11, y + 45, Phone.W - 22, 1, 0x30FFFFFF);
		g.text("Pockets", 11, y + 48, 0xB0FFFFFF);
		both(g, bank.carriedDollars(), bank.carriedCoins(), Phone.W - 11, y + 48, Theme.WHITE);
		y += 62;

		// Three in a row: short words, or they would not fit.
		int w1 = (Phone.W - 16) / 3, w2 = w1, w3 = Phone.W - 16 - 2 * w1;
		button(g, mx, my, 5, y, w1, 16, "Pay in", accent(), Theme.WHITE, this::payIn);
		button(g, mx, my, 5 + w1 + 3, y, w2, 16, "Take", Theme.CARD_HI, Theme.TEXT, this::takeOut);
		button(g, mx, my, 5 + w1 + w2 + 6, y, w3, 16, "Send", Theme.CARD_HI, Theme.TEXT, this::send);
		y += 21;

		g.text("HISTORY", 8, y, Theme.DIM);
		y += 10;
		List<Bank.Line> log = bank.log();
		int h = Phone.BOTTOM - y;
		if (log.isEmpty()) {
			int ty = y + 8;
			for (String l : Draw.wrap(g, "Nothing yet. Pay in emeralds for dollars and gold nuggets for coins.", Phone.W - 20)) {
				Draw.textC(g, l, Phone.W / 2, ty, Theme.SUB);
				ty += 10;
			}
			return;
		}
		scroll.view(y, h);
		scroll.content(log.size() * ROW + 2);
		clip(g, 0, y, Phone.W, h);
		int ry = y - scroll.off;
		long now = phone.host.nowMillis();
		for (int i = log.size() - 1; i >= 0; i--) {
			Bank.Line l = log.get(i);
			if (ry + ROW > y && ry < y + h) {
				boolean plus = l.d() > 0 || l.c() > 0;
				int color = plus ? Theme.GREEN : Theme.RED;
				long d = Math.abs(l.d()), c = Math.abs(l.c());
				int pw = ItemIcon.priceWidth(g, d, c);
				ItemIcon.price(g, d, c, Phone.W - 8, ry + 3, color);
				Draw.textR(g, plus ? "+" : "-", Phone.W - 9 - pw, ry + 3, color);
				g.text(Draw.fit(g, l.text(), Phone.W - 26 - pw), 8, ry + 3, Theme.TEXT);
				g.text(Ui.ago(now, l.time()), 8, ry + 12, Theme.DIM);
				g.fill(8, ry + ROW - 1, Phone.W - 16, 1, Theme.LINE);
			}
			ry += ROW;
		}
		unclip(g);
		scroll.bar(g, Phone.W);
	}

	/** One of the two sums of the balance card: the little picture of the money, then the number, large where it fits. */
	private static void amount(Gfx g, int x, int y, int w, char money, long value) {
		if (money == 'd') ItemIcon.dollar(g, x, y + 4);
		else ItemIcon.coin(g, x, y + 4);
		String n = String.valueOf(value);
		int scale = g.textWidth(n) * 2 <= w - 12 ? 2 : 1;
		g.textScaled(n, x + ItemIcon.MONEY + 3, y + (scale == 2 ? 0 : 4), scale, Theme.WHITE);
	}

	@Override
	public void scroll(int x, int y, double amount) {
		scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		scroll.drag(dy);
	}
}
