package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * The phone's copy of DynaBank and the Shop: what the account holds, what the player carries
 * that counts as money, the account's history, and what is on sale.
 *
 * <p>Dollars are emeralds paid in; coins are gold nuggets paid in. The server keeps the truth;
 * this only shows it and asks for changes.
 */
public final class Bank {
	/** One line of the account's history; {@code d} and {@code c} are what it added or took. */
	public record Line(String kind, String text, long d, long c, long time) {
	}

	/** Something on sale. */
	public record Lot(long id, String seller, String sellerName, String item, String title, String info, int count, long d, long c, long time) {
	}

	/** One place of the player's inventory that holds something that could be sold. */
	public record Slot(int slot, String item, String title, String info, int count) {
	}

	/** News from the server: {@code kind} is "ok", "err", "sold" or "got". */
	public record Note(String kind, String text) {
	}

	private final Host host;
	private long dollars;
	private long coins;
	private int carriedDollars;
	private int carriedCoins;
	private final List<Line> log = new ArrayList<>();
	private final List<Lot> lots = new ArrayList<>();
	private final List<Slot> slots = new ArrayList<>();
	private boolean synced;
	private boolean shopSynced;
	private boolean slotsKnown;
	/** Counts the requests the server has said yes to; a screen that waits for an answer watches it. */
	private int done;
	/** And the ones it has refused. */
	private int refused;

	Bank(Host host) {
		this.host = host;
	}

	/** The connection is new: nothing is known any more. */
	public void reset() {
		dollars = coins = 0;
		carriedDollars = carriedCoins = 0;
		log.clear();
		lots.clear();
		slots.clear();
		synced = shopSynced = slotsKnown = false;
	}

	public boolean synced() {
		return synced;
	}

	public boolean shopSynced() {
		return shopSynced;
	}

	public boolean slotsKnown() {
		return slotsKnown;
	}

	public long dollars() {
		return dollars;
	}

	public long coins() {
		return coins;
	}

	/** Emeralds in the inventory. */
	public int carriedDollars() {
		return carriedDollars;
	}

	/** Gold nuggets in the inventory. */
	public int carriedCoins() {
		return carriedCoins;
	}

	public List<Line> log() {
		return log;
	}

	/** Everything on sale, newest first. */
	public List<Lot> lots() {
		return lots;
	}

	public Lot lot(long id) {
		for (Lot l : lots) {
			if (l.id == id) return l;
		}
		return null;
	}

	public List<Slot> slots() {
		return slots;
	}

	public int done() {
		return done;
	}

	public int refused() {
		return refused;
	}

	public boolean canPay(long d, long c) {
		return dollars >= d && coins >= c;
	}

	/** A price as the phone writes it: "$3", "2c", "$3 + 2c". */
	public static String price(long d, long c) {
		if (d > 0 && c > 0) return "$" + d + " + " + c + "c";
		return d > 0 ? "$" + d : c + "c";
	}

	// ---------------------------------------------------------------- asking

	private void send(String type, Object... kv) {
		Map<String, Object> m = Json.map(kv);
		m.put("t", type);
		host.send(Json.write(m));
	}

	public void sync() {
		send(Protocol.BANK_SYNC);
	}

	public void syncShop() {
		send(Protocol.SHOP_SYNC);
	}

	public void askCarried() {
		send(Protocol.SHOP_POCKETS);
	}

	public void payIn(long d, long c) {
		send(Protocol.BANK_PUT, "d", d, "c", c);
	}

	public void takeOut(long d, long c) {
		send(Protocol.BANK_TAKE, "d", d, "c", c);
	}

	public void pay(String to, long d, long c) {
		send(Protocol.BANK_PAY, "to", to, "d", d, "c", c);
	}

	public void sell(Slot slot, int n, long d, long c) {
		send(Protocol.SHOP_SELL, "slot", slot.slot, "item", slot.item, "n", n, "d", d, "c", c);
	}

	public void buy(long id) {
		send(Protocol.SHOP_BUY, "id", id);
	}

	public void takeBack(long id) {
		send(Protocol.SHOP_DELETE, "id", id);
	}

	// ---------------------------------------------------------------- answers

	private static Lot lot(Map<String, Object> m) {
		return new Lot(Json.num(m.get("id"), 0), Json.str(m.get("by"), ""), Json.str(m.get("name"), "?"), Json.str(m.get("item"), ""),
				Json.str(m.get("title"), "?"), Json.str(m.get("info"), ""), (int) Json.num(m.get("n"), 1), Json.num(m.get("d"), 0),
				Json.num(m.get("c"), 0), Json.num(m.get("time"), 0));
	}

	/** Takes in a packet from the server. Returns news worth telling the player, or null. */
	public Note apply(Map<String, Object> p) {
		switch (Json.str(p.get("t"), "")) {
			case Protocol.BANK_STATE -> {
				dollars = Json.num(p.get("d"), 0);
				coins = Json.num(p.get("c"), 0);
				carriedDollars = (int) Json.num(p.get("pd"), 0);
				carriedCoins = (int) Json.num(p.get("pc"), 0);
				log.clear();
				for (Object o : Json.list(p.get("log"))) {
					Map<String, Object> m = Json.obj(o);
					log.add(new Line(Json.str(m.get("k"), ""), Json.str(m.get("text"), ""), Json.num(m.get("d"), 0), Json.num(m.get("c"), 0), Json.num(m.get("time"), 0)));
				}
				synced = true;
			}
			case Protocol.BANK_NOTE -> {
				String kind = Json.str(p.get("kind"), "");
				if (kind.equals("ok")) done++;
				if (kind.equals("err")) refused++;
				return new Note(kind, Json.str(p.get("text"), ""));
			}
			case Protocol.SHOP_STATE -> {
				lots.clear();
				for (Object o : Json.list(p.get("lots"))) lots.add(0, lot(Json.obj(o)));
				shopSynced = true;
			}
			case Protocol.SHOP_NEW -> {
				Lot l = lot(p);
				lots.removeIf(x -> x.id == l.id);
				lots.add(0, l);
			}
			case Protocol.SHOP_GONE -> {
				long id = Json.num(p.get("id"), 0);
				lots.removeIf(x -> x.id == id);
			}
			case Protocol.SHOP_CARRIED -> {
				slots.clear();
				for (Object o : Json.list(p.get("slots"))) {
					Map<String, Object> m = Json.obj(o);
					slots.add(new Slot((int) Json.num(m.get("slot"), -1), Json.str(m.get("item"), ""), Json.str(m.get("title"), "?"),
							Json.str(m.get("info"), ""), (int) Json.num(m.get("n"), 1)));
				}
				slotsKnown = true;
			}
			default -> {
				// not ours
			}
		}
		return null;
	}
}
