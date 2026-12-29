package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.Bank;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

/** DynaBank: how much to pay in, to take out, or to send to another player. */
public final class BankMoveApp extends MoneyApp {
	public static final int PAY_IN = 0, TAKE_OUT = 1, SEND = 2;

	private final int mode;
	private final String to;
	private final String toName;
	private long dollars;
	private long coins;
	/** The box the pad types into: 0 dollars, 1 coins. */
	private int box;
	/** While an answer is waited for: how many the bank had said yes to when it was asked. */
	private int askedAt = -1;
	private int refusedAt;

	public BankMoveApp(int mode, String to, String toName) {
		this.mode = mode;
		this.to = to;
		this.toName = toName == null ? "Player" : toName;
	}

	@Override
	public String title() {
		return mode == PAY_IN ? "Pay in" : mode == TAKE_OUT ? "Take out" : "Send money";
	}

	@Override
	public String usageName() {
		return BankApp.NAME;
	}

	@Override
	public void opened() {
		if (phone.host.serverHasMod()) phone.bank.sync();
	}

	/** The most that can be moved: what the pockets hold when paying in, what the account holds otherwise. */
	private long max(int which) {
		Bank b = phone.bank;
		if (mode == PAY_IN) return which == 0 ? b.carriedDollars() : b.carriedCoins();
		return which == 0 ? b.dollars() : b.coins();
	}

	public void set(long d, long c) {
		dollars = Math.max(0, d);
		coins = Math.max(0, c);
	}

	public void choose(int which) {
		box = which == 1 ? 1 : 0;
	}

	private void digit(int n) {
		long limit = Math.max(0, max(box));
		if (box == 0) dollars = add(dollars, n, limit);
		else coins = add(coins, n, limit);
	}

	private void erase() {
		if (box == 0) dollars /= 10;
		else coins /= 10;
	}

	private void clear() {
		if (box == 0) dollars = 0;
		else coins = 0;
	}

	public void all() {
		dollars = Math.max(0, max(0));
		coins = Math.max(0, max(1));
	}

	/** Asks the bank; the screen closes when it says yes. */
	public void confirm() {
		if (askedAt >= 0) return;
		if (dollars <= 0 && coins <= 0) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Type an amount first");
			return;
		}
		Bank b = phone.bank;
		askedAt = b.done();
		refusedAt = b.refused();
		if (mode == PAY_IN) b.payIn(dollars, coins);
		else if (mode == TAKE_OUT) b.takeOut(dollars, coins);
		else b.pay(to, dollars, coins);
	}

	@Override
	public void tick() {
		if (askedAt < 0) return;
		if (phone.bank.done() != askedAt) {
			askedAt = -1;
			phone.pop();
		} else if (phone.bank.refused() != refusedAt) {
			askedAt = -1;
		}
	}

	@Override
	public boolean typed(String s) {
		boolean any = false;
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (c >= '0' && c <= '9') {
				digit(c - '0');
				any = true;
			}
		}
		return any;
	}

	@Override
	public boolean key(Key k) {
		switch (k) {
			case BACKSPACE -> erase();
			case DELETE -> clear();
			case TAB, LEFT, RIGHT -> box = 1 - box;
			case ENTER -> confirm();
			default -> {
				return false;
			}
		}
		return true;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		if (!ready(g)) return;
		int y = Phone.TOP + 4;
		if (mode == SEND) {
			Draw.round(g, 5, y, Phone.W - 10, 20, 6, Theme.CARD);
			Ui.avatar(g, phone, to, toName, 16, y + 10, 7);
			g.text("To", 28, y + 2, Theme.DIM);
			g.text(Draw.fit(g, toName, Phone.W - 40), 28, y + 11, Theme.TEXT);
		} else {
			String[] words = mode == PAY_IN
					? new String[] {"From your pockets", "into your account."}
					: new String[] {"From your account", "into your pockets."};
			Draw.textC(g, words[0], Phone.W / 2, y + 1, Theme.SUB);
			Draw.textC(g, words[1], Phone.W / 2, y + 11, Theme.SUB);
		}
		y += 24;

		int bw = (Phone.W - 10 - 4) / 2;
		String have = "of ";
		box(g, mx, my, 5, y, bw, 40, 'd', "DOLLARS", dollars, have + max(0), box == 0, () -> box = 0);
		box(g, mx, my, 5 + bw + 4, y, bw, 40, 'c', "COINS", coins, have + max(1), box == 1, () -> box = 1);
		y += 45;

		pad(g, mx, my, y, this::digit, this::erase, this::clear);
		y += PAD_H + 5;

		int aw = 30;
		button(g, mx, my, 5, y, aw, 18, "All", Theme.CARD_HI, Theme.TEXT, this::all);
		boolean any = dollars > 0 || coins > 0;
		String verb = mode == PAY_IN ? "Pay in" : mode == TAKE_OUT ? "Take out" : "Send";
		String label = askedAt >= 0 ? "One moment.." : any ? verb + " " + Bank.price(dollars, coins) : verb;
		button(g, mx, my, 5 + aw + 3, y, Phone.W - 13 - aw, 18, label, any ? accent() : Theme.CARD, any ? Theme.WHITE : Theme.DIM, this::confirm);
		y += 23;
		if (mode == SEND) {
			Draw.textC(g, "It arrives at once.", Phone.W / 2, y, Theme.DIM);
		} else {
			Draw.textC(g, "$ = emeralds", Phone.W / 2, y - 1, Theme.DIM);
			Draw.textC(g, "c = gold nuggets", Phone.W / 2, y + 9, Theme.DIM);
		}
	}
}
