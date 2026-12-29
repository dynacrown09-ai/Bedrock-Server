package com.dynacrown.pocketphone.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/**
 * Server side of DynaBank and the Shop.
 *
 * <p>The bank keeps two kinds of money for every player: dollars, which are emeralds paid in, and
 * coins, which are gold nuggets paid in. Both come out again as the items they were. The shop
 * holds things players put on sale; whoever buys one pays from their account into the seller's.
 *
 * <p>Like the other books it has no Minecraft dependencies: the game's inventories are reached
 * through {@link Pockets}. Nothing a client sends is trusted: who is asking comes from the
 * connection, amounts are checked against what is really there, and a thing leaves an inventory
 * before it is on sale and enters one before it is paid for. Money and things are only ever
 * moved, never made.
 */
public final class BankBook {
	/** The players' inventories, as the game has them. Called on the server's own thread. */
	public interface Pockets {
		/**
		 * One place in an inventory: what lies there, by the game's name for it ({@code item}) and
		 * in words ({@code title}); {@code info} is what else a buyer should know, such as its
		 * enchantments, or empty.
		 */
		record Slot(int slot, String item, String title, int count, String info) {
		}

		/** Things that were taken out of an inventory; {@code data} is all the game needs to make them again. */
		record Taken(String item, String title, int count, String data, String info) {
		}

		/** How many of an item the player carries; 0 when the player is not there. */
		int count(String player, String item);

		/** Removes exactly {@code n} of an item, or nothing. True when it was done. */
		boolean take(String player, String item, int n);

		/** Hands over {@code n} of an item. What does not fit lies at the player's feet. False, and nothing given, when the player is not there. */
		boolean give(String player, String item, int n);

		/** Everything the player carries that could be sold. */
		List<Slot> list(String player);

		/** Takes {@code n} things out of a slot, if {@code item} still lies there and there are that many. Null otherwise, and nothing taken. */
		Taken takeSlot(String player, int slot, String item, int n);

		/** Hands over what {@link #takeSlot} took. False, and nothing given, when the player is not there or the things cannot be made again. */
		boolean giveBack(String player, String data);
	}

	private record Line(String kind, String text, long d, long c, long time) {
	}

	private static final class Account {
		String name = "";
		long dollars;
		long coins;
		final Deque<Line> log = new ArrayDeque<>();
	}

	private static final class Lot {
		long id;
		String seller;
		String item;
		String title;
		String info = "";
		int count;
		String data;
		long d;
		long c;
		long time;
	}

	/** For a server that knows nothing of inventories: nobody carries anything, nothing can be handed over. */
	public static final Pockets NOTHING = new Pockets() {
		@Override
		public int count(String player, String item) {
			return 0;
		}

		@Override
		public boolean take(String player, String item, int n) {
			return false;
		}

		@Override
		public boolean give(String player, String item, int n) {
			return false;
		}

		@Override
		public List<Slot> list(String player) {
			return List.of();
		}

		@Override
		public Taken takeSlot(String player, int slot, String item, int n) {
			return null;
		}

		@Override
		public boolean giveBack(String player, String data) {
			return false;
		}
	};

	static final String FILE = "bank.json";
	private static final int RATE_COUNT = 12;
	private static final int READ_COUNT = 40;
	private static final long RATE_WINDOW_MS = 4000;

	private final MessageBook.Out out;
	private final LongSupplier clock;
	private final Pockets pockets;
	private final Map<String, Account> accounts = new LinkedHashMap<>();
	private final List<Lot> lots = new ArrayList<>();
	private final Set<String> online = new LinkedHashSet<>();
	private final Map<String, Deque<Long>> writes = new HashMap<>();
	private final Map<String, Deque<Long>> reads = new HashMap<>();
	private long nextId = 1;
	private boolean dirty;

	public BankBook(MessageBook.Out out, LongSupplier clock, Pockets pockets) {
		this.out = out;
		this.clock = clock;
		this.pockets = pockets;
	}

	public void join(String id, String name) {
		Account a = accounts.get(id);
		if (a == null) {
			a = new Account();
			accounts.put(id, a);
			dirty = true;
		}
		if (!name.equals(a.name)) {
			a.name = name;
			dirty = true;
		}
		online.add(id);
	}

	public void leave(String id) {
		online.remove(id);
		writes.remove(id);
		reads.remove(id);
	}

	public boolean dirty() {
		return dirty;
	}

	/** What an account holds: {dollars, coins}; zeros for a player the bank has never seen. */
	public long[] balance(String id) {
		Account a = accounts.get(id);
		return a == null ? new long[] {0, 0} : new long[] {a.dollars, a.coins};
	}

	/** How many offers the shop holds. */
	public int offers() {
		return lots.size();
	}

	/** A price in words: "$3", "2 coins", "$3 + 2 coins". */
	public static String price(long d, long c) {
		String coins = c == 1 ? "1 coin" : c + " coins";
		if (d > 0 && c > 0) return "$" + d + " + " + coins;
		return d > 0 ? "$" + d : c > 0 ? coins : "nothing";
	}

	/** "3 Oak Log", or just the name for a single thing. */
	private static String things(int count, String title) {
		return count == 1 ? title : count + " x " + title;
	}

	// ---------------------------------------------------------------- packets

	/** Handles one parsed packet. {@code id} must come from the connection, never from the packet. */
	public void handle(String id, Map<String, Object> p) {
		Account me = accounts.get(id);
		if (me == null || !online.contains(id)) return;
		String type = Json.str(p.get("t"), "");
		switch (type) {
			case Protocol.BANK_SYNC -> {
				if (!tooFast(reads, id, READ_COUNT)) state(id);
				return;
			}
			case Protocol.SHOP_SYNC -> {
				if (!tooFast(reads, id, READ_COUNT)) out.send(id, Json.write(shopState()));
				return;
			}
			case Protocol.SHOP_POCKETS -> {
				if (!tooFast(reads, id, READ_COUNT)) carried(id);
				return;
			}
			default -> {
				// the rest changes something
			}
		}
		if (tooFast(writes, id, RATE_COUNT)) {
			note(id, "err", "Slow down a little");
			return;
		}
		switch (type) {
			case Protocol.BANK_PUT -> put(id, me, Json.num(p.get("d"), 0), Json.num(p.get("c"), 0));
			case Protocol.BANK_TAKE -> take(id, me, Json.num(p.get("d"), 0), Json.num(p.get("c"), 0));
			case Protocol.BANK_PAY -> pay(id, me, Json.str(p.get("to"), ""), Json.num(p.get("d"), 0), Json.num(p.get("c"), 0));
			case Protocol.SHOP_SELL -> sell(id, me, (int) Json.num(p.get("slot"), -1), Json.str(p.get("item"), ""),
					Json.num(p.get("n"), 0), Json.num(p.get("d"), 0), Json.num(p.get("c"), 0));
			case Protocol.SHOP_BUY -> buy(id, me, Json.num(p.get("id"), 0));
			case Protocol.SHOP_DELETE -> takeBack(id, Json.num(p.get("id"), 0));
			default -> {
				// ignore unknown packets
			}
		}
	}

	private boolean tooFast(Map<String, Deque<Long>> log, String id, int limit) {
		long now = clock.getAsLong();
		Deque<Long> times = log.computeIfAbsent(id, k -> new ArrayDeque<>());
		while (!times.isEmpty() && now - times.peekFirst() > RATE_WINDOW_MS) times.pollFirst();
		if (times.size() >= limit) return true;
		times.addLast(now);
		return false;
	}

	private void note(String id, String kind, String text) {
		out.send(id, Json.write(Json.map("t", Protocol.BANK_NOTE, "kind", kind, "text", text)));
	}

	private void log(Account a, String kind, String text, long d, long c) {
		a.log.addFirst(new Line(kind, text, d, c, clock.getAsLong()));
		while (a.log.size() > Protocol.BANK_LOG) a.log.pollLast();
		dirty = true;
	}

	private void state(String id) {
		Account a = accounts.get(id);
		if (a == null || !online.contains(id)) return;
		List<Object> lines = new ArrayList<>();
		for (Line l : a.log) lines.add(Json.map("k", l.kind, "text", l.text, "d", l.d, "c", l.c, "time", l.time));
		out.send(id, Json.write(Json.map("t", Protocol.BANK_STATE, "d", a.dollars, "c", a.coins,
				"pd", pockets.count(id, Protocol.ITEM_DOLLAR), "pc", pockets.count(id, Protocol.ITEM_COIN), "log", lines)));
	}

	private void carried(String id) {
		List<Object> slots = new ArrayList<>();
		for (Pockets.Slot s : pockets.list(id)) {
			if (s.count() <= 0) continue;
			slots.add(Json.map("slot", s.slot(), "item", s.item(), "title", title(s.title(), s.item()), "n", s.count(), "info", info(s.info())));
		}
		out.send(id, Json.write(Json.map("t", Protocol.SHOP_CARRIED, "slots", slots)));
	}

	private static String title(String title, String item) {
		String t = MessageBook.clean(title == null ? "" : title, 48, false);
		if (!t.isEmpty()) return t;
		int colon = item.indexOf(':');
		return colon >= 0 ? item.substring(colon + 1) : item;
	}

	private static String info(String info) {
		return MessageBook.clean(info == null ? "" : info, 240, false);
	}

	/** True when an amount of each kind of money is one that can be moved: none negative, not both nothing. */
	private static boolean amounts(long d, long c, long max) {
		return d >= 0 && c >= 0 && d <= max && c <= max && d + c > 0;
	}

	// ---------------------------------------------------------------- the bank

	private void put(String id, Account me, long d, long c) {
		if (!amounts(d, c, Protocol.BANK_MOVE_MAX)) {
			note(id, "err", "Choose how much to pay in");
			return;
		}
		if (me.dollars + d > Protocol.BANK_MAX || me.coins + c > Protocol.BANK_MAX) {
			note(id, "err", "Your account is full");
			return;
		}
		if (pockets.count(id, Protocol.ITEM_DOLLAR) < d) {
			note(id, "err", "You do not carry that many emeralds");
			state(id);
			return;
		}
		if (pockets.count(id, Protocol.ITEM_COIN) < c) {
			note(id, "err", "You do not carry that many gold nuggets");
			state(id);
			return;
		}
		if (d > 0 && !pockets.take(id, Protocol.ITEM_DOLLAR, (int) d)) {
			note(id, "err", "The emeralds could not be taken");
			state(id);
			return;
		}
		if (c > 0 && !pockets.take(id, Protocol.ITEM_COIN, (int) c)) {
			// The emeralds are out already: back with them, so that nothing is lost.
			if (d > 0) pockets.give(id, Protocol.ITEM_DOLLAR, (int) d);
			note(id, "err", "The gold nuggets could not be taken");
			state(id);
			return;
		}
		me.dollars += d;
		me.coins += c;
		log(me, "in", "Paid in", d, c);
		note(id, "ok", "Paid in " + price(d, c));
		state(id);
	}

	private void take(String id, Account me, long d, long c) {
		if (!amounts(d, c, Protocol.BANK_MOVE_MAX)) {
			note(id, "err", "Choose how much to take out");
			return;
		}
		if (me.dollars < d || me.coins < c) {
			note(id, "err", "There is not that much in your account");
			state(id);
			return;
		}
		// The account first, then the items: a failure in between leaves money in the bank, never twice in the world.
		if (d > 0) {
			if (!pockets.give(id, Protocol.ITEM_DOLLAR, (int) d)) {
				note(id, "err", "The emeralds could not be handed over");
				return;
			}
			me.dollars -= d;
			dirty = true;
		}
		if (c > 0) {
			if (!pockets.give(id, Protocol.ITEM_COIN, (int) c)) {
				if (d > 0) log(me, "out", "Taken out", -d, 0);
				note(id, "err", "The gold nuggets could not be handed over");
				state(id);
				return;
			}
			me.coins -= c;
			dirty = true;
		}
		log(me, "out", "Taken out", -d, -c);
		note(id, "ok", "Taken out " + price(d, c));
		state(id);
	}

	private void pay(String id, Account me, String to, long d, long c) {
		Account other = accounts.get(to);
		if (other == null || to.equals(id)) {
			note(id, "err", "Choose who gets the money");
			return;
		}
		if (!amounts(d, c, Protocol.BANK_MAX)) {
			note(id, "err", "Choose how much to send");
			return;
		}
		if (me.dollars < d || me.coins < c) {
			note(id, "err", "There is not that much in your account");
			state(id);
			return;
		}
		if (other.dollars + d > Protocol.BANK_MAX || other.coins + c > Protocol.BANK_MAX) {
			note(id, "err", other.name + "'s account is full");
			return;
		}
		me.dollars -= d;
		me.coins -= c;
		other.dollars += d;
		other.coins += c;
		log(me, "sent", "Sent to " + other.name, -d, -c);
		log(other, "got", "From " + me.name, d, c);
		note(id, "ok", "Sent " + price(d, c) + " to " + other.name);
		state(id);
		if (online.contains(to)) {
			note(to, "got", me.name + " sent you " + price(d, c));
			state(to);
		}
	}

	// ---------------------------------------------------------------- the shop

	private Lot find(long id) {
		for (Lot l : lots) {
			if (l.id == id) return l;
		}
		return null;
	}

	private Map<String, Object> lot(Lot l) {
		Account seller = accounts.get(l.seller);
		return Json.map("id", l.id, "by", l.seller, "name", seller == null ? "?" : seller.name, "item", l.item,
				"title", l.title, "info", l.info, "n", l.count, "d", l.d, "c", l.c, "time", l.time);
	}

	private Map<String, Object> shopState() {
		List<Object> list = new ArrayList<>();
		for (Lot l : lots) list.add(lot(l));
		return Json.map("t", Protocol.SHOP_STATE, "lots", list);
	}

	private void toAll(Map<String, Object> packet) {
		String json = Json.write(packet);
		for (String id : online) out.send(id, json);
	}

	private void sell(String id, Account me, int slot, String item, long n, long d, long c) {
		if (!amounts(d, c, Protocol.PRICE_MAX)) {
			note(id, "err", "Set a price first");
			return;
		}
		if (n < 1 || n > 9999 || slot < 0 || item.isEmpty()) {
			note(id, "err", "Choose what to sell");
			return;
		}
		int mine = 0;
		for (Lot l : lots) {
			if (l.seller.equals(id)) mine++;
		}
		if (mine >= Protocol.SHOP_PER_PLAYER) {
			note(id, "err", "You have " + Protocol.SHOP_PER_PLAYER + " offers up already");
			return;
		}
		if (lots.size() >= Protocol.SHOP_KEPT) {
			note(id, "err", "The shop is full");
			return;
		}
		Pockets.Taken taken = pockets.takeSlot(id, slot, item, (int) n);
		if (taken == null) {
			note(id, "err", "That is not in your inventory any more");
			carried(id);
			return;
		}
		if (taken.data() == null || taken.data().isEmpty() || taken.data().length() > Protocol.SHOP_ITEM_CHARS) {
			// Too much to keep safely: it goes straight back.
			if (taken.data() != null && !taken.data().isEmpty()) pockets.giveBack(id, taken.data());
			note(id, "err", "This holds too much to be sold");
			carried(id);
			return;
		}
		Lot l = new Lot();
		l.id = nextId++;
		l.seller = id;
		l.item = taken.item();
		l.title = title(taken.title(), taken.item());
		l.info = info(taken.info());
		l.count = taken.count();
		l.data = taken.data();
		l.d = d;
		l.c = c;
		l.time = clock.getAsLong();
		lots.add(l);
		dirty = true;
		Map<String, Object> packet = lot(l);
		packet.put("t", Protocol.SHOP_NEW);
		toAll(packet);
		note(id, "ok", "On sale: " + things(l.count, l.title));
		carried(id);
		state(id);
	}

	private void buy(String id, Account me, long lotId) {
		Lot l = find(lotId);
		if (l == null) {
			note(id, "err", "Somebody else was faster");
			out.send(id, Json.write(Json.map("t", Protocol.SHOP_GONE, "id", lotId)));
			return;
		}
		if (l.seller.equals(id)) {
			note(id, "err", "That is your own offer");
			return;
		}
		if (me.dollars < l.d || me.coins < l.c) {
			note(id, "err", "You need " + price(l.d, l.c) + " in your account");
			state(id);
			return;
		}
		Account seller = accounts.get(l.seller);
		if (seller == null) {
			seller = new Account();
			accounts.put(l.seller, seller);
		}
		if (seller.dollars + l.d > Protocol.BANK_MAX || seller.coins + l.c > Protocol.BANK_MAX) {
			note(id, "err", "The seller's account is full");
			return;
		}
		// The thing first: only when it is in the buyer's hands does money move.
		if (!pockets.giveBack(id, l.data)) {
			note(id, "err", "It could not be handed over. Nothing was paid.");
			return;
		}
		lots.remove(l);
		me.dollars -= l.d;
		me.coins -= l.c;
		seller.dollars += l.d;
		seller.coins += l.c;
		String what = things(l.count, l.title);
		log(me, "bought", "Bought " + what, -l.d, -l.c);
		log(seller, "sold", "Sold " + what + " to " + me.name, l.d, l.c);
		toAll(Json.map("t", Protocol.SHOP_GONE, "id", l.id));
		note(id, "ok", "Bought " + what);
		state(id);
		if (online.contains(l.seller)) {
			note(l.seller, "sold", me.name + " bought " + what + ": +" + price(l.d, l.c));
			state(l.seller);
		}
	}

	private void takeBack(String id, long lotId) {
		Lot l = find(lotId);
		if (l == null || !l.seller.equals(id)) {
			note(id, "err", "That offer is gone");
			out.send(id, Json.write(Json.map("t", Protocol.SHOP_GONE, "id", lotId)));
			return;
		}
		if (!pockets.giveBack(id, l.data)) {
			note(id, "err", "It could not be handed back");
			return;
		}
		lots.remove(l);
		dirty = true;
		toAll(Json.map("t", Protocol.SHOP_GONE, "id", l.id));
		note(id, "ok", "Taken back: " + things(l.count, l.title));
		carried(id);
	}

	// ---------------------------------------------------------------- keeping

	public void save(Path dir) throws IOException {
		Map<String, Object> all = new LinkedHashMap<>();
		for (Map.Entry<String, Account> e : accounts.entrySet()) {
			Account a = e.getValue();
			List<Object> lines = new ArrayList<>();
			for (Line l : a.log) lines.add(Json.map("k", l.kind, "text", l.text, "d", l.d, "c", l.c, "time", l.time));
			all.put(e.getKey(), Json.map("name", a.name, "d", a.dollars, "c", a.coins, "log", lines));
		}
		List<Object> list = new ArrayList<>();
		for (Lot l : lots) {
			list.add(Json.map("id", l.id, "by", l.seller, "item", l.item, "title", l.title, "info", l.info, "n", l.count, "data", l.data,
					"d", l.d, "c", l.c, "time", l.time));
		}
		Files.createDirectories(dir);
		Path file = dir.resolve(FILE), tmp = dir.resolve(FILE + ".tmp");
		Files.writeString(tmp, Json.write(Json.map("v", 1, "next", nextId, "accounts", all, "lots", list)), StandardCharsets.UTF_8);
		Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
		dirty = false;
	}

	public void load(Path dir) throws IOException {
		Path file = dir.resolve(FILE);
		if (!Files.isRegularFile(file)) return;
		try {
			Map<String, Object> root = Json.readObject(Files.readString(file, StandardCharsets.UTF_8));
			Map<String, Account> read = new LinkedHashMap<>();
			for (Map.Entry<String, Object> e : Json.obj(root.get("accounts")).entrySet()) {
				Map<String, Object> m = Json.obj(e.getValue());
				Account a = new Account();
				a.name = Json.str(m.get("name"), "");
				a.dollars = Math.max(0, Math.min(Protocol.BANK_MAX, Json.num(m.get("d"), 0)));
				a.coins = Math.max(0, Math.min(Protocol.BANK_MAX, Json.num(m.get("c"), 0)));
				for (Object o : Json.list(m.get("log"))) {
					Map<String, Object> l = Json.obj(o);
					if (a.log.size() < Protocol.BANK_LOG) {
						a.log.addLast(new Line(Json.str(l.get("k"), ""), Json.str(l.get("text"), ""), Json.num(l.get("d"), 0),
								Json.num(l.get("c"), 0), Json.num(l.get("time"), 0)));
					}
				}
				read.put(e.getKey(), a);
			}
			List<Lot> offers = new ArrayList<>();
			long next = Math.max(1, Json.num(root.get("next"), 1));
			for (Object o : Json.list(root.get("lots"))) {
				Map<String, Object> m = Json.obj(o);
				Lot l = new Lot();
				l.id = Json.num(m.get("id"), 0);
				l.seller = Json.str(m.get("by"), "");
				l.item = Json.str(m.get("item"), "");
				l.title = Json.str(m.get("title"), "");
				l.info = Json.str(m.get("info"), "");
				l.count = (int) Json.num(m.get("n"), 1);
				l.data = Json.str(m.get("data"), "");
				l.d = Math.max(0, Json.num(m.get("d"), 0));
				l.c = Math.max(0, Json.num(m.get("c"), 0));
				l.time = Json.num(m.get("time"), 0);
				if (l.id <= 0 || l.seller.isEmpty() || l.data.isEmpty()) continue;
				next = Math.max(next, l.id + 1);
				offers.add(l);
			}
			accounts.clear();
			accounts.putAll(read);
			lots.clear();
			lots.addAll(offers);
			nextId = next;
			dirty = false;
		} catch (RuntimeException e) {
			Files.move(file, file.resolveSibling(FILE + ".broken"), StandardCopyOption.REPLACE_EXISTING);
			throw new IOException("the bank's books were unreadable and have been set aside as " + FILE + ".broken", e);
		}
	}
}
