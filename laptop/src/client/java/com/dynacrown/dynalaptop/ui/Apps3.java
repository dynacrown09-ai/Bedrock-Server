package com.dynacrown.dynalaptop.ui;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.dynacrown.dynalaptop.core.Bank;
import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Gear;
import com.dynacrown.dynalaptop.core.Guide;
import com.dynacrown.dynalaptop.core.News;
import com.dynacrown.dynalaptop.core.Sky;
import com.dynacrown.dynalaptop.core.Tunes;
import com.dynacrown.dynalaptop.core.Wire;

/** The small calculator on the desktop: whole numbers, one sum after the other, as a pocket calculator does it. */
final class Sums {
	private BigDecimal kept;
	private String entry = "", shown = "0";
	private char op;

	String shown() {
		return shown;
	}

	void press(char k) {
		if (k == 'C') {
			kept = null;
			entry = "";
			op = 0;
			shown = "0";
		} else if (k >= '0' && k <= '9') {
			if (entry.length() >= 9) return;
			entry = entry.equals("0") ? "" + k : entry + k;
			shown = entry;
		} else if (k == '+' || k == '-' || k == '*' || k == '/' || k == '=') {
			if (!entry.isEmpty()) {
				BigDecimal v = new BigDecimal(entry);
				entry = "";
				if (kept == null || op == 0) kept = v;
				else if (op == '/' && v.signum() == 0) {
					kept = null;
					op = 0;
					shown = "Cannot";
					return;
				} else {
					kept = switch (op) {
						case '+' -> kept.add(v);
						case '-' -> kept.subtract(v);
						case '*' -> kept.multiply(v);
						default -> kept.divide(v, MathContext.DECIMAL32);
					};
				}
			}
			op = k == '=' ? 0 : k;
			if (kept != null) {
				String s = kept.stripTrailingZeros().toPlainString();
				shown = s.length() > 11 ? s.substring(0, 11) : s;
			}
		}
	}
}

/** What runs on the laptop, what it takes, and a way to stop it. */
final class TaskApp extends App {
	private long asked = -1;

	TaskApp(Os os) {
		super(os, "tasks", 236, 150);
	}

	@Override
	String heading() {
		return "Task Manager";
	}

	private static boolean game(String id) {
		return id.equals("snake") || id.equals("trails") || id.equals("sweeper") || id.equals("slide");
	}

	/** What an app takes of the processor, in tenths of a percent. The laptop has no processor: the numbers are made up, and steady enough to look true. */
	int cpu(App app, boolean front) {
		int seed = Math.floorMod(app.id.hashCode(), 997);
		long beat = os.now / 1000;
		return 4 + seed % 23 + (int) Math.floorMod(beat * 7 + seed, 9) + (front ? 38 : 0) + (game(app.id) ? 61 : 0);
	}

	/** Its memory, in megabytes: made up as well, larger for a larger window. */
	int memory(App app) {
		return 9 + Math.floorMod(app.id.hashCode(), 31) + app.w0 * app.h0 / 900;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (os.online() && (asked < 0 || os.now - asked >= 2000 || os.now < asked)) {
			asked = os.now;
			os.ping();
		}
		List<App> apps = os.running();
		u.text("App", x + 20, y + 4, Os.SOFT);
		u.text("CPU", x + 120, y + 4, Os.SOFT);
		u.text("Memory", x + 152, y + 4, Os.SOFT);
		u.fill(x + 3, y + 14, w - 6, 1, Os.RULE);
		int cpuAll = 21, memAll = 64;
		for (int i = 0; i < apps.size(); i++) {
			App app = apps.get(i);
			int cpu = cpu(app, app == this && u.front()), mem = memory(app);
			cpuAll += cpu;
			memAll += mem;
			if (i >= 7) continue;
			int ry = y + 17 + i * 13;
			if (u.over(x + 3, ry - 1, w - 6, 13)) u.fill(x + 3, ry - 1, w - 6, 13, 0xFFE3E5EE);
			u.icon(app.id, x + 4, ry, 1);
			u.text(u.fit(app.heading(), 96), x + 20, ry + 2, Os.INK);
			u.text(cpu / 10 + "." + cpu % 10 + "%", x + 120, ry + 2, Os.INK);
			u.text(mem + " MB", x + 152, ry + 2, Os.INK);
			u.button("end:" + app.id, "End", x + w - 34, ry, 30);
		}
		if (apps.size() > 7) u.text("and " + (apps.size() - 7) + " more", x + 20, y + 17 + 7 * 13 + 2, Os.SOFT);
		int by = y + h - 38;
		u.fill(x + 3, by, w - 6, 1, Os.RULE);
		bar(u, "CPU", Math.min(1000, cpuAll), 1000, cpuAll / 10 + "%", x + 4, by + 4);
		bar(u, "Memory", Math.min(512, memAll), 512, memAll + " of 512 MB", x + 4, by + 15);
		String net = !os.online() ? "Network: none" : "Router \"" + os.linkName + "\": " + (os.ping < 0 ? "asking.." : "answers in " + os.ping + " ms");
		u.text(u.fit(net, w - 8), x + 4, by + 27, os.online() ? Os.INK : Os.SOFT);
	}

	private void bar(Os.Ui u, String name, int value, int of, String words, int x, int y) {
		u.text(name, x, y, Os.SOFT);
		u.box(x + 44, y, 90, 8, 0xFF8A8D9A, Os.WHITE);
		u.fill(x + 45, y + 1, Math.max(1, 88 * value / of), 6, value * 10 > of * 8 ? 0xFFD9453C : os.accent());
		u.text(words, x + 140, y, Os.INK);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.startsWith("end:")) os.end(what.substring(4));
	}

	@Override
	String state() {
		return "apps=" + os.running().size() + " ping=" + os.ping;
	}
}

/** The things around the router: the switches are turned from here. */
final class HomeApp extends App {
	private static final int ROWS = 7;
	private int top;
	private String chosen = "";
	private final Field name = field("f:name", Wire.NAME, false);

	HomeApp(Os os) {
		super(os, "home", 252, 150);
		os.send(Wire.GEAR);
	}

	@Override
	String heading() {
		return "Smart Home";
	}

	private Os.Dev chosen() {
		for (Os.Dev d : os.gear) if (d.key().equals(chosen)) return d;
		return null;
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (!os.online()) {
			u.icon("home", x + 6, y + 6, 2);
			u.text("Smart Home", x + 38, y + 8, Os.INK);
			List<String> lines = u.wrap("This laptop is on no network. Join a router in the Network app: the switches, printers and speakers within " + 24 + " blocks of it show here.", w - 12);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 6, y + 38 + i * Surface.LINE, Os.SOFT);
			u.button("net", "Network", x + 6, y + h - 18, 56, true);
			return;
		}
		List<Os.Dev> all = os.gear;
		top = Math.max(0, Math.min(top, all.size() - ROWS));
		u.text(u.fit("Around \"" + os.linkName + "\": " + all.size() + (all.size() == 1 ? " thing" : " things"), w - 60), x + 4, y + 4, Os.SOFT);
		u.button("look", "Refresh", x + w - 52, y + 1, 48);
		u.fill(x + 3, y + 15, w - 6, 1, Os.RULE);
		if (all.isEmpty()) {
			List<String> lines = u.wrap("Nothing yet. Put a switch, a printer, a speaker or a monitor within 24 blocks of the router.", w - 12);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 6, y + 22 + i * Surface.LINE, Os.SOFT);
		}
		for (int i = top; i < all.size() && i < top + ROWS; i++) {
			Os.Dev d = all.get(i);
			int ry = y + 18 + (i - top) * 15;
			boolean on = d.key().equals(chosen);
			if (on) u.fill(x + 3, ry - 1, w - 6, 15, (os.accent() & 0xFFFFFF) | 0x70000000);
			else if (u.over(x + 3, ry - 1, w - 6, 15)) u.fill(x + 3, ry - 1, w - 6, 15, 0xFFE3E5EE);
			u.icon(d.kind(), x + 4, ry, 1);
			u.text(u.fit(d.name(), 88), x + 20, ry + 2, Os.INK);
			u.text(u.fit(d.where(), 84), x + 112, ry + 2, Os.SOFT);
			u.hot("row:" + i, x + 3, ry - 1, w - 6, 15);
			if (Gear.SWITCH.equals(d.kind())) u.button("sw:" + i, d.on() ? "On" : "Off", x + w - 38, ry, 34, d.on());
		}
		int by = y + h - 16;
		Os.Dev d = chosen();
		if (d == null) u.text("Choose one to give it a name.", x + 4, by + 3, Os.SOFT);
		else {
			u.field("f:name", name, x + 3, by, 130, 13);
			u.button("name", "Rename", x + 136, by, 50);
			u.text(u.fit("of " + d.owner(), w - 194), x + 190, by + 3, Os.SOFT);
		}
	}

	@Override
	void act(String what, int px, int py) {
		List<Os.Dev> all = os.gear;
		if (what.startsWith("row:") || what.startsWith("sw:")) {
			int i = Wire.number(what.substring(what.indexOf(':') + 1), -1);
			if (i < 0 || i >= all.size()) return;
			Os.Dev d = all.get(i);
			if (what.startsWith("sw:")) os.send(Wire.SW, d.key(), d.on() ? "0" : "1");
			else {
				chosen = d.key();
				name.set(d.name());
			}
			return;
		}
		switch (what) {
			case "look" -> os.send(Wire.GEAR);
			case "net" -> os.open("net");
			case "name" -> {
				if (chosen() != null) os.send(Wire.GNAME, chosen, name.text());
			}
			default -> {
			}
		}
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER) act("name", 0, 0);
		else super.key(k);
	}

	@Override
	void scroll(int lines) {
		top -= lines;
	}

	@Override
	String state() {
		StringBuilder b = new StringBuilder("things=" + os.gear.size());
		for (Os.Dev d : os.gear) b.append(' ').append(d.kind()).append(':').append(d.name()).append(Gear.SWITCH.equals(d.kind()) ? d.on() ? "=on" : "=off" : "");
		return b.toString();
	}
}

/** Music over the router: old tunes, played note by note at its speakers. */
final class DynafyApp extends App {
	DynafyApp(Os os) {
		super(os, "dynafy", 236, 150);
		os.send(Wire.TUNE, "");
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		u.fill(x, y, w, 26, 0xFF14151C);
		u.icon("dynafy", x + 5, y + 1, 2);
		boolean playing = os.online() && os.tune >= 0 && os.tune < Tunes.ALL.size();
		u.text(playing ? u.fit(Tunes.ALL.get(os.tune).name(), w - 84) : "Dynafy", x + 36, y + 4, Os.WHITE);
		u.text(u.fit(!os.online() ? "No network: join a router first." : playing ? "chosen by " + os.tuneBy : "Nothing plays. Choose a tune.", w - 84), x + 36, y + 14, 0xFFB9BCC8);
		if (playing) {
			// Three bars that dance while it plays.
			for (int i = 0; i < 3; i++) {
				int high = 4 + (int) Math.floorMod(os.now / 180 + i * 5L, 9);
				u.fill(x + w - 62 + i * 4, y + 19 - high, 3, high, os.accent());
			}
			u.button("stop", "Stop", x + w - 44, y + 6, 40);
		}
		for (int i = 0; i < Tunes.ALL.size(); i++) {
			Tunes.Tune t = Tunes.ALL.get(i);
			int ry = y + 29 + i * 14;
			boolean on = playing && os.tune == i;
			if (on) u.fill(x + 3, ry - 1, w - 6, 14, (os.accent() & 0xFFFFFF) | 0x70000000);
			else if (u.over(x + 3, ry - 1, w - 6, 14)) u.fill(x + 3, ry - 1, w - 6, 14, 0xFFE3E5EE);
			u.text(u.fit(t.name(), 92), x + 6, ry + 2, Os.INK);
			u.text(u.fit(t.by(), 74), x + 100, ry + 2, Os.SOFT);
			int seconds = t.ticks() / 20;
			String len = seconds / 60 + ":" + String.format("%02d", seconds % 60);
			u.text(len, x + w - 44 - u.s.textWidth(len), ry + 2, Os.SOFT);
			u.button("play:" + i, on ? "Again" : "Play", x + w - 40, ry, 36, !on);
		}
		String where = !os.online() ? "" : os.speakers == 0 ? "No speaker on this router: it plays at the laptops." : os.speakers + (os.speakers == 1 ? " speaker plays it." : " speakers play it.");
		u.text(u.fit(where, w - 8), x + 4, y + h - 10, Os.SOFT);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("stop")) os.send(Wire.TUNE, "stop");
		else if (what.startsWith("play:")) os.send(Wire.TUNE, "play", what.substring(5));
	}

	@Override
	String state() {
		return "tune=" + os.tune + " by=" + os.tuneBy + " speakers=" + os.speakers;
	}
}

/** What a player looks up again and again: brewing, the villagers' trades, and what the anvil asks. */
final class CraftApp extends App {
	private int tab, scroll, total;
	private int first, second, weight;
	private boolean renamed;

	CraftApp(Os os) {
		super(os, "craft", 264, 156);
		stretch = true;
	}

	@Override
	String heading() {
		return "CraftApp";
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		String[] tabs = {Guide.TITLES[0], Guide.TITLES[1], Guide.TITLES[2], "Cost"};
		for (int i = 0; i < tabs.length; i++) u.button("tab:" + i, tabs[i], x + 3 + i * 54, y + 3, 52, i == tab);
		u.fill(x + 3, y + 18, w - 6, 1, Os.RULE);
		if (tab == 3) {
			cost(u, x, y + 22);
			return;
		}
		List<String[]> rows = new ArrayList<>();
		String page = Guide.page(Guide.PAGES[tab]);
		for (String line : (page == null ? "" : page).split("\n")) {
			if (line.equals("---")) rows.add(new String[] {"-", ""});
			else if (line.startsWith("# ")) rows.add(new String[] {"#", line.substring(2)});
			else for (String part : u.wrap(line, w - 14)) rows.add(new String[] {"", part});
		}
		int fit = Math.max(1, (h - 24) / Surface.LINE);
		total = rows.size();
		scroll = Math.max(0, Math.min(scroll, total - fit));
		for (int i = scroll; i < rows.size() && i < scroll + fit; i++) {
			int ry = y + 22 + (i - scroll) * Surface.LINE;
			String[] row = rows.get(i);
			if (row[0].equals("-")) u.fill(x + 6, ry + 4, w - 18, 1, Os.RULE);
			else u.text(row[1], x + 6, ry, row[0].equals("#") ? 0xFF7A3FC0 : Os.INK);
		}
		if (total > fit) {
			int track = h - 26, knob = Math.max(8, track * fit / total);
			u.fill(x + w - 5, y + 22, 2, track, Os.RULE);
			u.fill(x + w - 5, y + 22 + (track - knob) * scroll / Math.max(1, total - fit), 2, knob, Os.SOFT);
		}
		u.hot("page", x + 3, y + 20, w - 6, h - 22);
	}

	private void cost(Os.Ui u, int x, int y) {
		u.text("What the anvil asks to join two things", x + 6, y, 0xFF7A3FC0);
		stepper(u, "first", "First: anvil uses", first + (first == 1 ? " time" : " times"), x, y + 14);
		stepper(u, "second", "Second: anvil uses", second + (second == 1 ? " time" : " times"), x, y + 30);
		stepper(u, "weight", "Enchantment weight", "" + weight, x, y + 46);
		u.text("A new name", x + 6, y + 65, Os.INK);
		u.button("renamed", renamed ? "Yes" : "No", x + 150, y + 62, 38, renamed);
		int levels = Guide.anvil(first, second, weight, renamed);
		u.fill(x + 3, y + 80, w - 6, 1, Os.RULE);
		boolean dear = levels >= Guide.TOO_DEAR;
		u.text(levels + (levels == 1 ? " level" : " levels"), x + 6, y + 86, Os.INK);
		u.text(dear ? "Too Expensive!" : levels == 0 ? "Nothing to do." : "The anvil does it.", x + 80, y + 86, dear ? 0xFFD9453C : 0xFF2F8F47);
		List<String> lines = u.wrap("For each enchantment that moves over count its level times its weight (see Anvil; a book has half), and add them up.", w - 12);
		for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 6, y + 100 + i * Surface.LINE, Os.SOFT);
	}

	private void stepper(Os.Ui u, String id, String label, String value, int x, int y) {
		u.text(label, x + 6, y + 3, Os.INK);
		u.button(id + "-", "-", x + 150, y, 16);
		u.text(value, x + 170 + (48 - u.s.textWidth(value)) / 2, y + 3, Os.INK);
		u.button(id + "+", "+", x + 222, y, 16);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.startsWith("tab:")) {
			tab = Math.floorMod(Wire.number(what.substring(4), 0), 4);
			scroll = 0;
			return;
		}
		switch (what) {
			case "first-" -> first = Math.max(0, first - 1);
			case "first+" -> first = Math.min(6, first + 1);
			case "second-" -> second = Math.max(0, second - 1);
			case "second+" -> second = Math.min(6, second + 1);
			case "weight-" -> weight = Math.max(0, weight - 1);
			case "weight+" -> weight = Math.min(60, weight + 1);
			case "renamed" -> renamed = !renamed;
			default -> {
			}
		}
	}

	@Override
	void scroll(int lines) {
		scroll -= lines * 2;
	}

	@Override
	String state() {
		return "tab=" + tab + " lines=" + total + " cost=" + Guide.anvil(first, second, weight, renamed);
	}
}

/** Where did I put it: the chests in the router's reach, searched by what they hold. */
final class StockApp extends App {
	private static final int ROWS = 8;
	private final Field find = field("f:find", 40, false);
	private int top, came;
	private boolean waiting;

	StockApp(Os os) {
		super(os, "stock", 264, 156);
		came = os.stockCame;
	}

	@Override
	String heading() {
		return "StockApp";
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (waiting && os.stockCame != came) waiting = false;
		u.text("Find", x + 4, y + 6, Os.SOFT);
		u.field("f:find", find, x + 30, y + 3, w - 84, 13);
		u.button("find", "Search", x + w - 50, y + 3, 46, true);
		u.fill(x + 3, y + 19, w - 6, 1, Os.RULE);
		if (!os.online()) {
			List<String> lines = u.wrap("This laptop is on no network. The chests and barrels within 24 blocks of a router are searched through it: join one in the Network app.", w - 12);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 6, y + 26 + i * Surface.LINE, Os.SOFT);
			return;
		}
		if (os.stockCame == 0) {
			List<String> lines = u.wrap("Type what you look for (\"iron\", \"oak\") and press Search. With nothing typed, every chest in reach is listed.", w - 12);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 6, y + 26 + i * Surface.LINE, Os.SOFT);
			return;
		}
		List<Os.Row> rows = os.stock;
		top = Math.max(0, Math.min(top, rows.size() - ROWS));
		String head = os.stockBoxes == 0 ? "No chest or barrel within 24 blocks of the router." : os.stockFind.isEmpty() ? os.stockBoxes + (os.stockBoxes == 1 ? " chest" : " chests") + " in reach"
				: os.stockFound == 0 ? "\"" + os.stockFind + "\" is in none of the " + os.stockBoxes + " chests in reach." : "\"" + os.stockFind + "\" is in " + os.stockFound + " of " + os.stockBoxes + " chests";
		u.text(u.fit(head, w - 8), x + 4, y + 23, Os.SOFT);
		for (int i = top; i < rows.size() && i < top + ROWS; i++) {
			Os.Row r = rows.get(i);
			int ry = y + 34 + (i - top) * 14;
			if (u.over(x + 3, ry - 1, w - 6, 14)) u.fill(x + 3, ry - 1, w - 6, 14, 0xFFE3E5EE);
			u.text(u.fit(r.kind(), 50), x + 6, ry + 2, Os.INK);
			u.text(u.fit(r.count() == 0 ? "empty" : r.count() + " x " + r.best(), 88), x + 60, ry + 2, r.count() == 0 ? Os.SOFT : Os.INK);
			u.text(u.fit(r.where(), 62), x + 152, ry + 2, Os.SOFT);
			u.button("show:" + i, "Show", x + w - 40, ry, 36);
		}
		if (os.stockFound > rows.size()) u.text("and " + (os.stockFound - rows.size()) + " more", x + 6, y + h - 10, Os.SOFT);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.equals("find")) {
			came = os.stockCame;
			waiting = true;
			top = 0;
			os.send(Wire.STOCK, find.text());
		} else if (what.startsWith("show:")) {
			int i = Wire.number(what.substring(5), -1);
			if (i >= 0 && i < os.stock.size()) os.send(Wire.GLOW, os.stock.get(i).key());
		}
	}

	@Override
	void key(Os.Key k) {
		if (k == Os.Key.ENTER) act("find", 0, 0);
		else super.key(k);
	}

	@Override
	void scroll(int lines) {
		top -= lines;
	}

	@Override
	String state() {
		StringBuilder b = new StringBuilder("find=" + os.stockFind + " boxes=" + os.stockBoxes + " found=" + os.stockFound);
		for (Os.Row r : os.stock) b.append(" [").append(r.kind()).append(' ').append(r.count()).append(" x ").append(r.best()).append(" at ").append(r.where()).append(']');
		return b.toString();
	}
}

/** The clock of the world, its moon, and the weather that comes. */
final class RadarApp extends App {
	private long asked = -1;

	RadarApp(Os os) {
		super(os, "radar", 236, 142);
	}

	/** The sky now: what the server said, moved on by the time that went by since (twenty ticks a second). */
	private long[] now() {
		long[] s = os.sky;
		if (s == null) return null;
		long gone = Math.max(0, os.now - os.skyAt) / 50;
		return new long[] {s[0] + gone, s[1], s[2] > 0 ? Math.max(1, s[2] - gone) : s[2], s[3] >= 0 ? Math.max(0, s[3] - gone) : s[3], s[4] >= 0 ? Math.max(0, s[4] - gone) : s[4]};
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (asked < 0 || os.now - asked >= 3000 || os.now < asked) {
			asked = os.now;
			os.send(Wire.SKY);
		}
		long[] s = now();
		if (s == null) {
			u.icon("radar", x + 6, y + 6, 2);
			u.text(os.skyCame == 0 ? "Looking at the sky.." : "This server does not tell the laptop the time.", x + 38, y + 12, Os.SOFT);
			return;
		}
		long time = s[0];
		int weather = (int) s[1], phase = Sky.moon(time);
		boolean night = Sky.night(time);
		// The sky as it is: blue by day, dark at night, grey under rain.
		int top = weather != Sky.CLEAR ? 0xFF5B6472 : night ? 0xFF171B3A : 0xFF5AA6E8;
		u.fill(x + 3, y + 3, w - 6, 50, top);
		u.fill(x + 3, y + 45, w - 6, 8, night ? 0xFF1F3A2A : 0xFF4E9A4A);
		if (night) moon(u, x + 14, y + 10, phase);
		else {
			u.fill(x + 16, y + 12, 14, 14, 0xFFFFE070);
			u.fill(x + 18, y + 10, 10, 18, 0xFFFFE070);
			u.fill(x + 14, y + 14, 18, 10, 0xFFFFE070);
		}
		if (weather != Sky.CLEAR) {
			for (int i = 0; i < 9; i++) u.fill(x + 60 + i * 18 + (int) Math.floorMod(os.now / 120 + i * 3L, 5), y + 26 + (int) Math.floorMod(os.now / 60 + i * 7L, 16), 1, 4, 0xFFB8D4F0);
			if (weather == Sky.THUNDER && Math.floorMod(os.now / 400, 7) == 0) u.fill(x + 150, y + 8, 2, 30, 0xFFFFF6B0);
		}
		String clock = Sky.clock(time);
		u.text(clock, x + 44, y + 9, Os.WHITE);
		u.text("Day " + Sky.day(time) + (night ? ", night" : ""), x + 44, y + 19, 0xFFE4E8F4);
		String sky = Sky.weather(weather);
		u.text(sky, x + w - 8 - u.s.textWidth(sky), y + 9, Os.WHITE);
		int ly = y + 58;
		u.text("Moon", x + 6, ly, Os.SOFT);
		u.text(Sky.moonName(phase), x + 50, ly, Os.INK);
		u.text(u.fit(Sky.moonNote(phase), w - 56), x + 50, ly + Surface.LINE, Os.SOFT);
		ly += Surface.LINE * 2 + 4;
		u.text("Comes", x + 6, ly, Os.SOFT);
		List<String> forecast = Sky.forecast(weather, s[2], s[3], s[4]);
		for (int i = 0; i < forecast.size() && i < 2; i++) u.text(u.fit(forecast.get(i), w - 56), x + 50, ly + i * Surface.LINE, Os.INK);
		ly += Surface.LINE * 2 + 4;
		u.text("Night", x + 6, ly, Os.SOFT);
		long t = Math.floorMod(time, 24000L);
		String bed = weather == Sky.THUNDER ? "Sleep through the storm now." : t >= 12542 && t < 23460 ? "You can sleep now." : "A bed works in " + Sky.span(12542 - t) + ".";
		u.text(u.fit(bed, w - 56), x + 50, ly, Os.INK);
		u.text(u.fit("3 days awake bring phantoms.", w - 56), x + 50, ly + Surface.LINE, Os.SOFT);
	}

	/** The moon, sixteen dots across: the lit part pale, the rest dark. It wanes from the right and waxes from the left, as in the game. */
	private static void moon(Os.Ui u, int x, int y, int phase) {
		int lit = Sky.moonLit(phase);
		boolean waning = Math.floorMod(phase, 8) <= 4;
		int[] half = {3, 5, 6, 7, 7, 8, 8, 8, 8, 8, 8, 7, 7, 6, 5, 3};
		for (int r = 0; r < 16; r++) {
			int wide = half[r] * 2, left = x + 8 - half[r], bright = wide * lit / 8;
			u.fill(left, y + r, wide, 1, 0xFF3A3F5C);
			if (bright > 0) u.fill(waning ? left : left + wide - bright, y + r, bright, 1, 0xFFF1F0DC);
		}
	}

	@Override
	String state() {
		long[] s = now();
		return s == null ? "sky=unknown" : "clock=" + Sky.clock(s[0]) + " day=" + Sky.day(s[0]) + " moon=" + Sky.moonName(Sky.moon(s[0])) + " weather=" + Sky.weather((int) s[1]) + " comes=" + Sky.forecast((int) s[1], s[2], s[3], s[4]);
	}
}

/** Diamonds and emeralds in an account: paid in, taken out, sent to another player. */
final class BankApp extends App {
	private final Field amount = field("f:amount", 7, false), to = field("f:to", 16, false);
	private String item = Bank.DIAMOND, cloudWas = "";

	BankApp(Os os) {
		super(os, "bank", 252, 158);
		os.send(Wire.BANK);
		cloudWas = os.cloud;
	}

	@Override
	String heading() {
		return "Dyna Bank";
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		// Signed in to Dyna Cloud meanwhile, or out: the bank is asked again.
		if (!os.cloud.equals(cloudWas)) {
			cloudWas = os.cloud;
			os.send(Wire.BANK);
		}
		if (!os.bank.equals("ok")) {
			u.icon("bank", x + 6, y + 6, 2);
			u.text("Dyna Bank", x + 38, y + 8, Os.INK);
			boolean cloud = os.bank.equals("cloud");
			u.text(cloud ? "Not signed in" : "Asking the bank..", x + 38, y + 19, Os.SOFT);
			if (!cloud) return;
			u.fill(x + 4, y + 34, w - 8, 1, Os.RULE);
			List<String> lines = u.wrap("On a server with the Pocket Phone the bank is part of your Dyna Cloud account. Sign in to Dyna Cloud in the Cloud app, and your account opens here.", w - 12);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 6, y + 40 + i * Surface.LINE, Os.INK);
			u.button("cloud", "Open Cloud", x + 6, y + h - 18, 70, true);
			return;
		}
		card(u, Bank.DIAMOND, "Diamonds", 0xFF45D6D0, os.bankDiamonds, os.carriedDiamonds, x + 4, y + 4);
		card(u, Bank.EMERALD, "Emeralds", 0xFF3FBF5A, os.bankEmeralds, os.carriedEmeralds, x + 128, y + 4);
		u.text("Amount", x + 4, y + 43, Os.SOFT);
		u.field("f:amount", amount, x + 44, y + 40, 52, 13);
		u.button("put", "Pay in", x + 100, y + 40, 46, true);
		u.button("take", "Take out", x + 149, y + 40, 52);
		u.text("Send to", x + 4, y + 59, Os.SOFT);
		u.field("f:to", to, x + 44, y + 56, 102, 13);
		u.button("pay", "Send", x + 149, y + 56, 52);
		u.fill(x + 3, y + 73, w - 6, 1, Os.RULE);
		u.text("Receipts", x + 4, y + 77, Os.SOFT);
		if (os.receipts.isEmpty()) u.text("None yet.", x + 4, y + 88, Os.SOFT);
		DateTimeFormatter f = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.ENGLISH);
		for (int i = 0; i < os.receipts.size() && i < 7; i++) {
			String[] r = os.receipts.get(i);
			String when = "";
			try {
				when = f.format(Instant.ofEpochMilli(Long.parseLong(r[0])).atZone(ZoneId.systemDefault()));
			} catch (NumberFormatException e) {
				// A receipt without its day.
			}
			u.text(when, x + 4, y + 88 + i * Surface.LINE, Os.SOFT);
			u.text(u.fit(r[1], w - 78), x + 72, y + 88 + i * Surface.LINE, Os.INK);
		}
	}

	private void card(Os.Ui u, String id, String title, int gem, int account, int carried, int x, int y) {
		boolean on = item.equals(id);
		u.box(x, y, 120, 32, on ? os.accent() : Os.RULE, on ? Os.WHITE : 0xFFE9EBF2);
		if (on) u.box(x + 1, y + 1, 118, 30, os.accent(), Os.WHITE);
		// A cut stone: a square on its corner.
		for (int i = 0; i < 5; i++) {
			u.fill(x + 12 - i, y + 7 + i, 2 + i * 2, 1, gem);
			u.fill(x + 12 - i, y + 17 - i, 2 + i * 2, 1, gem);
		}
		u.fill(x + 8, y + 12, 10, 1, gem);
		u.fill(x + 11, y + 9, 2, 2, Os.WHITE);
		u.text(title, x + 26, y + 4, Os.INK);
		u.text(u.fit(account + " in the account", 90), x + 26, y + 13, Os.INK);
		u.text(u.fit(carried + " carried", 90), x + 26, y + 22, Os.SOFT);
		u.hot("item:" + id, x, y, 120, 32);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.startsWith("item:")) {
			item = what.substring(5);
			return;
		}
		switch (what) {
			case "cloud" -> os.open("cloud");
			case "put" -> os.send(Wire.BANK, "put", item, amount.text().trim());
			case "take" -> os.send(Wire.BANK, "take", item, amount.text().trim());
			case "pay" -> os.send(Wire.BANK, "pay", to.text().trim(), item, amount.text().trim());
			default -> {
			}
		}
	}

	@Override
	void typed(String t) {
		// The amount is a number: nothing else goes into its box.
		if (focus == amount) {
			StringBuilder digits = new StringBuilder();
			for (int i = 0; i < t.length(); i++) if (t.charAt(i) >= '0' && t.charAt(i) <= '9') digits.append(t.charAt(i));
			amount.type(digits.toString());
		} else super.typed(t);
	}

	@Override
	String state() {
		return "bank=" + os.bank + " diamonds=" + os.bankDiamonds + " emeralds=" + os.bankEmeralds + " carried=" + os.carriedDiamonds + "," + os.carriedEmeralds + " item=" + item + " receipts=" + os.receipts.size()
				+ (os.receipts.isEmpty() ? "" : " last=" + os.receipts.get(0)[1]);
	}
}

/** The news of the server: its operators write, everybody reads. */
final class NewsApp extends App {
	private final Field title = field("f:title", News.TITLE, false), body = field("f:body", News.BODY, true);
	private int chosen = -1;
	private boolean writing;

	NewsApp(Os os) {
		super(os, "news", 264, 158);
		os.send(Wire.NEWS);
	}

	@Override
	String heading() {
		return "Server News";
	}

	private News.Post chosen() {
		for (News.Post p : os.news) if (p.id() == chosen) return p;
		return os.news.isEmpty() ? null : os.news.get(0);
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		if (writing && !os.admin) writing = false;
		if (writing) {
			u.text("Headline", x + 4, y + 6, Os.SOFT);
			u.field("f:title", title, x + 50, y + 3, w - 54, 13);
			u.field("f:body", body, x + 3, y + 20, w - 6, h - 40);
			u.text(body.text().length() + " of " + News.BODY, x + 4, y + h - 13, Os.SOFT);
			u.button("cancel", "Cancel", x + w - 104, y + h - 16, 46);
			u.button("post", "Publish", x + w - 54, y + h - 16, 50, true);
			return;
		}
		News.Post now = chosen();
		int listW = 96;
		u.fill(x, y, listW, h + 1, 0xFFE6E8F0);
		u.text("Headlines", x + 4, y + 4, Os.SOFT);
		for (int i = 0; i < os.news.size() && i < 10; i++) {
			News.Post p = os.news.get(i);
			int ry = y + 16 + i * 12;
			boolean on = now != null && p.id() == now.id();
			if (on) u.fill(x, ry - 1, listW, 12, os.accent());
			else if (u.over(x, ry - 1, listW, 12)) u.fill(x, ry - 1, listW, 12, 0xFFFFFFFF);
			u.text(u.fit(p.title(), listW - 8), x + 4, ry + 1, on ? Os.inkOn(os.accent()) : Os.INK);
			u.hot("post:" + p.id(), x, ry - 1, listW, 12);
		}
		if (os.admin) u.button("write", "Write", x + 4, y + h - 16, 44, true);
		int px = x + listW + 6, pw = w - listW - 10;
		if (now == null) {
			List<String> lines = u.wrap(os.admin ? "Nothing is published yet. Press Write: you are an operator of this server." : "Nothing is published yet. The operators of this server write here.", pw);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), px, y + 6 + i * Surface.LINE, Os.SOFT);
			return;
		}
		List<String> head = u.wrap(now.title(), pw);
		int ly = y + 5;
		for (int i = 0; i < head.size() && i < 2; i++, ly += Surface.LINE) u.text(head.get(i), px, ly, 0xFF7A3FC0);
		String when = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH).format(Instant.ofEpochMilli(now.time()).atZone(ZoneId.systemDefault()));
		u.text(u.fit("by " + now.author() + ", " + when, pw), px, ly, Os.SOFT);
		ly += Surface.LINE + 2;
		u.fill(px, ly, pw, 1, Os.RULE);
		ly += 4;
		List<String> lines = u.wrap(now.body(), pw);
		int floor = y + h - (os.admin ? 18 : 2);
		for (int i = 0; i < lines.size() && ly + Surface.LINE <= floor; i++, ly += Surface.LINE) u.text(lines.get(i), px, ly, Os.INK);
		if (os.admin) u.button("del", "Delete", x + w - 50, y + h - 16, 46);
	}

	@Override
	void act(String what, int px, int py) {
		if (what.startsWith("post:")) {
			chosen = Wire.number(what.substring(5), -1);
			return;
		}
		switch (what) {
			case "write" -> {
				writing = true;
				focus = title;
			}
			case "cancel" -> writing = false;
			case "post" -> {
				os.send(Wire.NEWS, "post", title.text(), body.text());
				if (!title.text().trim().isEmpty() && body.text().length() <= News.BODY) {
					writing = false;
					title.set("");
					body.set("");
					chosen = -1;
				}
			}
			case "del" -> {
				News.Post p = chosen();
				if (p != null) os.send(Wire.NEWS, "del", "" + p.id());
				chosen = -1;
			}
			default -> {
			}
		}
	}

	@Override
	void key(Os.Key k) {
		if (writing) super.key(k);
	}

	@Override
	void typed(String t) {
		if (writing) super.typed(t);
	}

	@Override
	String state() {
		News.Post p = chosen();
		return "posts=" + os.news.size() + " admin=" + os.admin + " writing=" + writing + (p == null ? "" : " shown=" + p.title() + " by " + p.author());
	}
}

/** A picture of Paint tried on: as a shirt, as a cape, as a banner. */
final class SkinApp extends App {
	private static final String[] MODES = {"Shirt", "Cape", "Banner"};
	private static final int CELL = 3, SKIN = 0xFFC68E6A, SKIN_DARK = 0xFF9C6A4A, HAIR = 0xFF4A2E1A, LEGS = 0xFF3B4FA0, LEGS_DARK = 0xFF2A3873, SLEEVE = 0xFF2DB5A8;
	private int mode, top;
	private boolean back;
	private String chosen = "";

	SkinApp(Os os) {
		super(os, "skin", 264, 158);
	}

	@Override
	String heading() {
		return "Skin Studio";
	}

	private List<Desk.File> pictures() {
		List<Desk.File> out = new ArrayList<>();
		for (Desk.File f : os.files.values()) if (Desk.PICTURE.equals(f.kind()) && Desk.pictureSize(f.body()) > 0) out.add(f);
		return out;
	}

	private Desk.File chosen() {
		Desk.File f = os.files.get(chosen);
		if (f != null && Desk.PICTURE.equals(f.kind())) return f;
		List<Desk.File> all = pictures();
		return all.isEmpty() ? null : all.get(0);
	}

	/** The colour of the picture at that place of a cloth of cols by rows cells. */
	private static int ink(Desk.File f, int col, int row, int cols, int rows) {
		int side = Desk.pictureSize(f.body()), from = f.body().indexOf(':') + 1;
		int px = Math.min(side - 1, col * side / cols), py = Math.min(side - 1, row * side / rows);
		return PaintApp.COLOURS[Math.max(0, Character.digit(f.body().charAt(from + py * side + px), 16))];
	}

	/** Darker: the side of a thing that is turned away from the light. */
	private static int shade(int argb) {
		return 0xFF000000 | ((argb >> 16 & 255) * 7 / 10) << 16 | ((argb >> 8 & 255) * 7 / 10) << 8 | (argb & 255) * 7 / 10;
	}

	/** A cloth of the picture, cols by rows cells; cells of one colour side by side go as one. */
	private static void cloth(Os.Ui u, Desk.File f, int x, int y, int cols, int rows, boolean mirrored) {
		for (int r = 0; r < rows; r++) {
			for (int c = 0; c < cols;) {
				int ink = ink(f, mirrored ? cols - 1 - c : c, r, cols, rows), end = c + 1;
				while (end < cols && ink(f, mirrored ? cols - 1 - end : end, r, cols, rows) == ink) end++;
				u.fill(x + c * CELL, y + r * CELL, (end - c) * CELL, CELL, ink);
				c = end;
			}
		}
	}

	/** A box seen a little from the right and from above: its front, with its side and its top behind it. */
	private static void solid(Os.Ui u, int x, int y, int wide, int high, int colour, int deep) {
		for (int i = deep; i >= 1; i--) u.fill(x + i, y - i, wide, high, shade(colour));
		u.fill(x, y, wide, high, colour);
	}

	private void figure(Os.Ui u, Desk.File f, int x, int y) {
		int c = CELL, deep = 4;
		boolean cape = mode == 1;
		// The cape hangs behind: seen from the front only its edges show.
		if (cape && f != null && !back) {
			u.fill(x + 3 * c, y + 8 * c, 10 * c, 16 * c, shade(ink(f, 5, 8, 10, 16)));
		}
		solid(u, x + 4 * c, y + 20 * c, 4 * c, 12 * c, LEGS, deep);
		solid(u, x + 8 * c, y + 20 * c, 4 * c, 12 * c, LEGS_DARK, deep);
		solid(u, x, y + 8 * c, 4 * c, 12 * c, SKIN, deep);
		solid(u, x + 12 * c, y + 8 * c, 4 * c, 12 * c, SKIN, deep);
		u.fill(x, y + 8 * c, 4 * c, 4 * c, SLEEVE);
		u.fill(x + 12 * c, y + 8 * c, 4 * c, 4 * c, SLEEVE);
		solid(u, x + 4 * c, y + 8 * c, 8 * c, 12 * c, SLEEVE, deep);
		if (f != null && mode == 0) cloth(u, f, x + 4 * c, y + 8 * c, 8, 12, back);
		solid(u, x + 4 * c, y, 8 * c, 8 * c, back ? HAIR : SKIN, deep);
		for (int i = deep; i >= 1; i--) u.fill(x + 4 * c + i, y - i, 8 * c, 1, HAIR);
		if (!back) {
			u.fill(x + 4 * c, y, 8 * c, 2 * c, HAIR);
			u.fill(x + 4 * c, y + 2 * c, c, c, HAIR);
			u.fill(x + 11 * c, y + 2 * c, c, c, HAIR);
			u.fill(x + 5 * c, y + 4 * c, 2 * c, c, Os.WHITE);
			u.fill(x + 9 * c, y + 4 * c, 2 * c, c, Os.WHITE);
			u.fill(x + 6 * c, y + 4 * c, c, c, 0xFF3A3FA8);
			u.fill(x + 9 * c, y + 4 * c, c, c, 0xFF3A3FA8);
			u.fill(x + 7 * c, y + 6 * c, 2 * c, c, SKIN_DARK);
		}
		if (cape && f != null && back) cloth(u, f, x + 3 * c, y + 8 * c, 10, 16, false);
	}

	private void banner(Os.Ui u, Desk.File f, int x, int y) {
		// A pole, a bar across it, and the cloth hanging from the bar: twice as high as wide, as a banner is.
		u.fill(x + 23, y, 3, 104, 0xFF6B4A2A);
		u.fill(x - 2, y + 2, 53, 3, 0xFF8A6238);
		if (f == null) u.fill(x, y + 5, 48, 90, Os.WHITE);
		else cloth(u, f, x, y + 5, 16, 30, false);
		u.fill(x + 48, y + 6, 1, 90, 0x40000000);
	}

	@Override
	void draw(Os.Ui u, int x, int y) {
		List<Desk.File> all = pictures();
		Desk.File f = chosen();
		int listW = 84;
		u.fill(x, y, listW, h + 1, 0xFFE6E8F0);
		u.text("Pictures", x + 4, y + 4, Os.SOFT);
		top = Math.max(0, Math.min(top, all.size() - 9));
		for (int i = top; i < all.size() && i < top + 9; i++) {
			Desk.File p = all.get(i);
			int ry = y + 16 + (i - top) * 12;
			boolean on = f != null && Desk.key(p.name()).equals(Desk.key(f.name()));
			if (on) u.fill(x, ry - 1, listW, 12, os.accent());
			else if (u.over(x, ry - 1, listW, 12)) u.fill(x, ry - 1, listW, 12, 0xFFFFFFFF);
			u.text(u.fit(p.name(), listW - 8), x + 4, ry + 1, on ? Os.inkOn(os.accent()) : Os.INK);
			u.hot("pic:" + i, x, ry - 1, listW, 12);
		}
		if (all.isEmpty()) {
			List<String> lines = u.wrap("No picture yet. Paint one and save it.", listW - 8);
			for (int i = 0; i < lines.size(); i++) u.text(lines.get(i), x + 4, y + 18 + i * Surface.LINE, Os.SOFT);
		}
		u.button("paint", all.isEmpty() ? "Paint" : "Edit", x + 4, y + h - 16, 36);
		if (f != null) u.button("print", "Print", x + 43, y + h - 16, 37);
		// The stage.
		int sx = x + listW + 4, sw = 108;
		u.fill(sx, y + 3, sw, h - 6, 0xFF2A2C38);
		u.fill(sx, y + h - 34, sw, 31, 0xFF34364A);
		if (mode == 2) banner(u, f, sx + 30, y + 14);
		else figure(u, f, sx + 28, y + 22);
		int bx = sx + sw + 4, bw = w - (bx - x) - 4;
		for (int i = 0; i < MODES.length; i++) u.button("mode:" + i, MODES[i], bx, y + 4 + i * 16, bw, i == mode);
		if (mode != 2) u.button("turn", back ? "Front" : "Back", bx, y + 58, bw);
		List<String> note = u.wrap("A preview only: the game keeps your own skin.", bw);
		for (int i = 0; i < note.size() && i < 6; i++) u.text(note.get(i), bx, y + 78 + i * Surface.LINE, Os.SOFT);
	}

	@Override
	void act(String what, int px, int py) {
		Desk.File f = chosen();
		if (what.startsWith("pic:")) {
			List<Desk.File> all = pictures();
			int i = Wire.number(what.substring(4), -1);
			if (i >= 0 && i < all.size()) chosen = Desk.key(all.get(i).name());
		} else if (what.startsWith("mode:")) {
			mode = Math.floorMod(Wire.number(what.substring(5), 0), MODES.length);
			back = mode == 1;
		} else if (what.equals("turn")) back = !back;
		else if (what.equals("paint")) {
			if (f != null) os.openFile(f);
			else os.open("paint");
		} else if (what.equals("print") && f != null) os.send(Wire.PRINT, f.name());
	}

	@Override
	void scroll(int lines) {
		top -= lines;
	}

	@Override
	String state() {
		Desk.File f = chosen();
		return "mode=" + MODES[mode].toLowerCase(Locale.ROOT) + " back=" + back + " picture=" + (f == null ? "" : f.name());
	}
}
