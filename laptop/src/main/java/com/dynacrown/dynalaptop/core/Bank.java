package com.dynacrown.dynalaptop.core;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The bank of the laptops: what each player has paid in, in diamonds and emeralds, and a line for everything that happened to it. */
public final class Bank {
	public static final String DIAMOND = "diamond", EMERALD = "emerald";
	/** The most one account holds of one kind, and the receipts that are kept. */
	public static final int MOST = 1_000_000, RECEIPTS = 30;

	public static final class Account {
		public int diamonds, emeralds;
		/** The newest last: when, and what. */
		public final List<String[]> receipts = new ArrayList<>();

		public int of(String item) {
			return DIAMOND.equals(item) ? diamonds : emeralds;
		}

		void add(String item, int n) {
			if (DIAMOND.equals(item)) diamonds += n;
			else emeralds += n;
		}

		void receipt(long time, String text) {
			receipts.add(new String[] {"" + time, text});
			while (receipts.size() > RECEIPTS) receipts.remove(0);
		}
	}

	private final Map<UUID, Account> all = new HashMap<>();

	public static boolean item(String item) {
		return DIAMOND.equals(item) || EMERALD.equals(item);
	}

	/** "1 diamond", "3 emeralds". */
	public static String count(int n, String item) {
		return n + " " + item + (n == 1 ? "" : "s");
	}

	public Account of(UUID id) {
		return all.computeIfAbsent(id, k -> new Account());
	}

	public void paidIn(UUID id, String item, int n, long time) {
		Account a = of(id);
		a.add(item, n);
		a.receipt(time, "Paid in " + count(n, item));
	}

	public void takenOut(UUID id, String item, int n, long time) {
		Account a = of(id);
		a.add(item, -n);
		a.receipt(time, "Took out " + count(n, item));
	}

	public void sent(UUID from, String fromName, UUID to, String toName, String item, int n, long time) {
		Account a = of(from), b = of(to);
		a.add(item, -n);
		b.add(item, n);
		a.receipt(time, "Sent " + count(n, item) + " to " + toName);
		b.receipt(time, "Got " + count(n, item) + " from " + fromName);
	}

	public String toText() {
		StringBuilder b = new StringBuilder();
		for (Map.Entry<UUID, Account> e : all.entrySet()) {
			Account a = e.getValue();
			b.append(Wire.join("account", e.getKey().toString(), "" + a.diamonds, "" + a.emeralds)).append('\n');
			for (String[] r : a.receipts) b.append(Wire.join("receipt", e.getKey().toString(), r[0], r[1])).append('\n');
		}
		return b.toString();
	}

	public void fromText(String text) {
		all.clear();
		for (String line : (text == null ? "" : text).split("\n")) {
			String[] p = Wire.split(line);
			try {
				if (p[0].equals("account") && p.length >= 4) {
					Account a = of(UUID.fromString(p[1]));
					a.diamonds = Math.max(0, Math.min(MOST, Wire.number(p[2], 0)));
					a.emeralds = Math.max(0, Math.min(MOST, Wire.number(p[3], 0)));
				} else if (p[0].equals("receipt") && p.length >= 4) {
					of(UUID.fromString(p[1])).receipts.add(new String[] {p[2], p[3]});
				}
			} catch (RuntimeException e) {
				// A damaged line is left out.
			}
		}
	}
}
