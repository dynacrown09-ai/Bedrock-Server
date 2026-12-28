package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.MessageBook;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.apps.CalcApp;

/** Checks of the logic that does not need the game. Run: java -cp preview/out/classes ...SelfTest */
public final class SelfTest {
	private static int failed;
	private static int passed;

	private static void eq(String what, Object expected, Object actual) {
		if (String.valueOf(expected).equals(String.valueOf(actual))) {
			passed++;
		} else {
			failed++;
			System.out.println("FAIL " + what + ": expected <" + expected + "> but got <" + actual + ">");
		}
	}

	private static int[] fill(int n, int value) {
		int[] a = new int[n];
		java.util.Arrays.fill(a, value);
		return a;
	}

	private static byte[] deflate(byte[] raw) {
		java.util.zip.Deflater d = new java.util.zip.Deflater();
		d.setInput(raw);
		d.finish();
		byte[] buf = new byte[raw.length + 64];
		int n = d.deflate(buf);
		d.end();
		return java.util.Arrays.copyOf(buf, n);
	}

	private static String calc(String... keys) {
		CalcApp c = new CalcApp();
		for (String k : keys) c.press(k);
		return c.display();
	}

	public static void main(String[] args) throws Exception {
		// --- JSON
		String tricky = "a\"b\\c\n\t\u00e9\u4e2d \ud83d\ude00";
		Map<String, Object> m = Json.readObject(Json.write(Json.map("s", tricky, "n", 12345678901L, "neg", -7, "b", true, "l", List.of(1, "x"), "o", Json.map("k", "v"))));
		eq("json string", tricky, Json.str(m.get("s"), ""));
		eq("json long", 12345678901L, Json.num(m.get("n"), 0));
		eq("json negative", -7L, Json.num(m.get("neg"), 0));
		eq("json bool", true, Json.bool(m.get("b"), false));
		eq("json list", 2, Json.list(m.get("l")).size());
		eq("json nested", "v", Json.str(Json.obj(m.get("o")).get("k"), ""));
		eq("json garbage gives empty object", 0, Json.readObject("{not json").size());
		eq("json wrong type default", "d", Json.str(m.get("n"), "d"));

		// --- Messages on the server
		List<String> sent = new ArrayList<>();
		long[] now = {1_000_000};
		MessageBook book = new MessageBook((id, json) -> sent.add(id + " " + json), () -> now[0]);
		book.join("A", "Ann");
		book.join("B", "Bob");
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "  hi \u00a7cthere\n ")));
		eq("message delivered to both", 2, sent.size());
		Map<String, Object> toB = Json.readObject(sent.get(0).substring(2));
		eq("message type", Protocol.MSG, Json.str(toB.get("t"), ""));
		eq("message text cleaned", "hi cthere", Json.str(toB.get("x"), ""));
		eq("message sender from connection", "A", Json.str(toB.get("f"), ""));
		eq("message time", 1_000_000L, Json.num(toB.get("ts"), 0));
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "x", "f", "B")));
		eq("sender cannot be forged", "A", Json.str(Json.readObject(sent.get(0).substring(2)).get("f"), ""));
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "Z", "text", "x")));
		eq("unknown recipient gives error", Protocol.ERROR, Json.str(Json.readObject(sent.get(0).substring(2)).get("t"), ""));
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "A", "text", "x")));
		eq("cannot message yourself", Protocol.ERROR, Json.str(Json.readObject(sent.get(0).substring(2)).get("t"), ""));
		sent.clear();
		book.handle("Q", Json.write(Json.map("t", Protocol.SEND, "to", "A", "text", "x")));
		eq("unknown sender ignored", 0, sent.size());
		book.handle("A", "x".repeat(Protocol.MAX_C2S_CHARS + 1));
		book.handle("A", "[1,2]");
		book.handle("A", null);
		eq("bad packets ignored", 0, sent.size());
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "y".repeat(1000))));
		eq("long text cut", Protocol.MAX_TEXT, Json.str(Json.readObject(sent.get(0).substring(2)).get("x"), "").length());
		sent.clear();
		for (int i = 0; i < 10; i++) book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "spam" + i)));
		long errors = sent.stream().filter(s -> s.contains("\"error\"")).count();
		eq("rate limit kicks in", true, errors > 0 && errors < 10);
		now[0] += 10_000;
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "later")));
		eq("rate limit recovers", 2, sent.size());
		for (int i = 0; i < Protocol.HISTORY_KEPT + 50; i++) {
			now[0] += 5000;
			book.handle("B", Json.write(Json.map("t", Protocol.SEND, "to", "A", "text", "m" + i)));
		}
		sent.clear();
		book.handle("A", Json.write(Json.map("t", Protocol.HELLO)));
		Map<String, Object> sync = Json.readObject(sent.get(0).substring(2));
		eq("sync type", Protocol.SYNC, Json.str(sync.get("t"), ""));
		eq("sync sends recent history only", Protocol.HISTORY_SYNCED, Json.list(Json.obj(Json.list(sync.get("convs")).get(0)).get("msgs")).size());
		eq("sync fits packet limit", true, sent.get(0).length() < Protocol.MAX_S2C_CHARS);
		Path tmp = Files.createTempDirectory("pp-test");
		book.save(tmp.resolve("messages.json"));
		MessageBook again = new MessageBook((id, json) -> sent.add(id + " " + json), () -> now[0]);
		again.load(tmp.resolve("messages.json"));
		eq("saved messages reload identically", book.toJson(), again.toJson());
		again.join("C", "Cy");
		sent.clear();
		again.handle("C", Json.write(Json.map("t", Protocol.HELLO)));
		eq("stranger sees no conversations", 0, Json.list(Json.readObject(sent.get(0).substring(2)).get("convs")).size());
		Files.writeString(tmp.resolve("bad.json"), "{{{");
		boolean threw = false;
		try {
			new MessageBook((a, b) -> { }, () -> 0).load(tmp.resolve("bad.json"));
		} catch (java.io.IOException e) {
			threw = true;
		}
		eq("damaged save reported", true, threw);
		eq("damaged save set aside", true, Files.exists(tmp.resolve("bad.json.broken")));

		// --- DynaBook on the server
		List<String> ds = new ArrayList<>();
		long[] dnow = {5_000_000};
		com.dynacrown.pocketphone.core.PhoneServer srv = new com.dynacrown.pocketphone.core.PhoneServer((id, json) -> ds.add(id + " " + json), () -> dnow[0]);
		srv.join("A", "Ann");
		srv.join("B", "Bob");
		srv.join("C", "Cy");
		int[] pic = new int[Protocol.IMG_W * Protocol.IMG_H];
		java.util.Random noise = new java.util.Random(1);
		for (int i = 0; i < pic.length; i++) pic[i] = 0xFF000000 | noise.nextInt(0x1000000);
		String worst = com.dynacrown.pocketphone.phone.Social.encode(pic);
		eq("noisy photo still fits the limit", true, worst.length() <= Protocol.IMG_MAX_CHARS);
		int[] round = com.dynacrown.pocketphone.phone.Social.decode(worst);
		eq("photo survives the round trip (4 bits per channel)", true, round != null && (round[7] & 0xF0F0F0) == (pic[7] & 0xF0F0F0) && (round[999] & 0xF0F0F0) == (pic[999] & 0xF0F0F0));
		eq("white stays white", 0xFFFFFFFF, com.dynacrown.pocketphone.phone.Social.decode(com.dynacrown.pocketphone.phone.Social.encode(fill(pic.length, 0xFFFFFFFF)))[0]);
		eq("garbage photo rejected", null, com.dynacrown.pocketphone.phone.Social.decode("AAAA"));
		eq("non-base64 photo rejected", null, com.dynacrown.pocketphone.phone.Social.decode("<script>"));
		String shortPic = java.util.Base64.getEncoder().encodeToString(deflate(new byte[100]));
		eq("too-short photo rejected", null, com.dynacrown.pocketphone.phone.Social.decode(shortPic));
		String longPic = java.util.Base64.getEncoder().encodeToString(deflate(new byte[Protocol.IMG_W * Protocol.IMG_H * 3 + 50]));
		eq("too-long photo rejected", null, com.dynacrown.pocketphone.phone.Social.decode(longPic));

		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", " hello\nworld \u00a7k ", "img", worst, "a", "B", "id", 99)));
		eq("post reaches everyone online", 3, ds.size());
		Map<String, Object> np = Json.readObject(ds.get(1).substring(2));
		eq("post type", Protocol.DB_NEW, Json.str(np.get("t"), ""));
		eq("post author from connection", "A", Json.str(np.get("a"), ""));
		eq("post id from server", 1L, Json.num(np.get("id"), 0));
		eq("post keeps line break, drops formatting code", "hello\nworld k", Json.str(np.get("x"), ""));
		eq("post announces photo without sending it", true, np.get("img"));
		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", "again")));
		eq("second post too soon is refused", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));
		dnow[0] += 60_000;
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_POST, "text", "x", "img", "not base64 !!")));
		eq("bad photo refused", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_POST, "text", "x", "img", "A".repeat(Protocol.IMG_MAX_CHARS + 4))));
		eq("oversized photo refused", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_POST, "text", "   ")));
		eq("empty post ignored", 0, ds.size());
		srv.handle("B", "z".repeat(Protocol.MAX_C2S_CHARS + 1));
		eq("oversized packet ignored", 0, ds.size());

		dnow[0] += 60_000;
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 1)));
		eq("like tells everyone and notifies the author", 4, ds.size());
		eq("like count", 1L, Json.num(Json.readObject(ds.get(0).substring(2)).get("likes"), 0));
		eq("author is told who liked", true, ds.get(3).startsWith("A ") && ds.get(3).contains("\"like\"") && ds.get(3).contains("\"from\":\"B\""));
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 1)));
		eq("second tap removes the like", 0L, Json.num(Json.readObject(ds.get(0).substring(2)).get("likes"), -1));
		eq("unlike does not notify", 3, ds.size());
		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 1)));
		eq("liking your own post does not notify you", 3, ds.size());
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 12345)));
		eq("like on missing post ignored", 0, ds.size());
		srv.handle("C", Json.write(Json.map("t", Protocol.DB_COMMENT, "id", 1, "text", "  nice\nplace  ")));
		eq("comment text cleaned", "nice place", Json.str(Json.readObject(ds.get(0).substring(2)).get("x"), ""));
		ds.clear();
		srv.handle("C", Json.write(Json.map("t", Protocol.DB_OPEN, "id", 1)));
		Map<String, Object> det = Json.readObject(ds.get(0).substring(2));
		eq("detail carries the photo", worst, Json.str(det.get("img"), ""));
		eq("detail carries the comments", 1, Json.list(det.get("comments")).size());
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_DELETE, "id", 1)));
		eq("cannot delete someone else's post", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));

		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "B", "op", "add")));
		eq("request notifies the other player", true, ds.stream().anyMatch(x -> x.startsWith("B ") && x.contains("\"request\"")));
		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "B", "op", "accept")));
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_SYNC)));
		Map<String, Object> stA = Json.readObject(ds.get(ds.size() - 1).substring(2));
		eq("you cannot accept your own request", 0, Json.list(stA.get("friends")).size());
		eq("request shows as sent", "[B]", Json.list(stA.get("out")).toString());
		srv.handle("C", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "B", "op", "accept")));
		ds.clear();
		srv.handle("C", Json.write(Json.map("t", Protocol.DB_SYNC)));
		eq("accepting without a request does nothing", 0, Json.list(Json.readObject(ds.get(0).substring(2)).get("friends")).size());
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "A", "op", "accept")));
		ds.clear();
		srv.handle("B", Json.write(Json.map("t", Protocol.DB_SYNC)));
		Map<String, Object> stB = Json.readObject(ds.get(0).substring(2));
		eq("accepted request makes friends", "[A]", Json.list(stB.get("friends")).toString());
		eq("request list cleared", 0, Json.list(stB.get("in")).size());
		eq("state lists the post with my like state", false, Json.obj(Json.list(stB.get("posts")).get(0)).get("liked"));
		ds.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_FRIEND, "to", "A", "op", "add")));
		eq("cannot befriend yourself", Protocol.ERROR, Json.str(Json.readObject(ds.get(0).substring(2)).get("t"), ""));

		dnow[0] += 60_000;
		ds.clear();
		for (int i = 0; i < 30; i++) srv.handle("C", Json.write(Json.map("t", Protocol.DB_LIKE, "id", 1)));
		eq("spamming likes is rate limited", true, ds.stream().anyMatch(x -> x.contains("Slow down")));
		Path sdir = Files.createTempDirectory("pp-social");
		srv.save(sdir);
		eq("nothing left to save afterwards", false, srv.dirty());
		com.dynacrown.pocketphone.core.PhoneServer srv2 = new com.dynacrown.pocketphone.core.PhoneServer((id, json) -> ds.add(id + " " + json), () -> dnow[0]);
		srv2.load(sdir);
		eq("DynaBook reloads identically", srv.social.toJson(), srv2.social.toJson());
		srv2.join("A", "Ann");
		ds.clear();
		srv2.handle("A", Json.write(Json.map("t", Protocol.DB_DELETE, "id", 1)));
		eq("author can delete after a restart", true, ds.get(0).contains(Protocol.DB_GONE));
		dnow[0] += 60_000;
		ds.clear();
		srv2.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", "new")));
		eq("ids are not reused after a restart", 2L, Json.num(Json.readObject(ds.get(0).substring(2)).get("id"), 0));
		for (int i = 0; i < Protocol.POSTS_KEPT + 20; i++) {
			dnow[0] += 60_000;
			srv2.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", "p" + i)));
		}
		ds.clear();
		srv2.handle("A", Json.write(Json.map("t", Protocol.DB_SYNC)));
		eq("feed sync is limited", Protocol.POSTS_SYNCED, Json.list(Json.readObject(ds.get(0).substring(2)).get("posts")).size());
		Files.writeString(sdir.resolve("dynabook.json"), "][");
		boolean dthrew = false;
		try {
			new com.dynacrown.pocketphone.core.PhoneServer((a, b) -> { }, () -> 0).load(sdir);
		} catch (java.io.IOException e) {
			dthrew = true;
		}
		eq("damaged DynaBook save reported and set aside", true, dthrew && Files.exists(sdir.resolve("dynabook.json.broken")));

		// --- Calculator
		eq("calc add", "5", calc("2", "+", "3", "="));
		eq("calc chain", "20", calc("2", "+", "3", "x", "4", "="));
		eq("calc decimals", "0.3", calc("0", ".", "1", "+", "0", ".", "2", "="));
		eq("calc divide", "2.5", calc("5", "/", "2", "="));
		eq("calc divide by zero", "Error", calc("5", "/", "0", "="));
		eq("calc recovers after error", "7", calc("5", "/", "0", "=", "7"));
		eq("calc negate", "-12", calc("1", "2", "+/-"));
		eq("calc percent", "0.5", calc("5", "0", "%"));
		eq("calc backspace", "1", calc("1", "2", "<"));
		eq("calc operator change", "6", calc("2", "+", "x", "3", "="));
		// Results longer than the display are shortened to 8 significant digits.
		eq("calc thirds", "0.33333333", calc("1", "/", "3", "="));
		// Entry stops at 12 digits, so the 13th zero is ignored on both sides.
		eq("calc big", "1E+22", calc("1", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "x", "1", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "0", "="));
		eq("calc equals alone", "42", calc("4", "2", "="));
		eq("calc clear", "0", calc("9", "+", "9", "C"));

		// --- Text field
		TextField f = new TextField(10, false);
		f.typed("hello");
		f.key(Key.LEFT, null);
		f.key(Key.BACKSPACE, null);
		eq("field backspace mid-text", "helo", f.text());
		f.key(Key.HOME, null);
		f.key(Key.DELETE, null);
		eq("field delete at start", "elo", f.text());
		f.key(Key.END, null);
		f.typed("1234567890");
		eq("field length limit", 10, f.text().length());
		f.clear();
		f.typed("a\nb\u00a7c\u0007");
		eq("field filters control characters", "a bc", f.text());
		f.clear();
		f.key(Key.PASTE, "pasted");
		eq("field paste", "pasted", f.text());
		f.clear();
		f.typed("\ud83d\ude00");
		f.key(Key.BACKSPACE, null);
		eq("field removes whole emoji", "", f.text());
		eq("field enter not used on one line", false, f.key(Key.ENTER, null));

		// --- Storage
		Store st = Store.load(tmp);
		st.wallpaper = 3;
		st.clock24 = false;
		Store.Note n = new Store.Note();
		n.text = "line1\nline \"2\"";
		n.time = 77;
		st.notes.add(n);
		Store.Waypoint w = new Store.Waypoint();
		w.name = "Base";
		w.x = -5;
		w.y = 64;
		w.z = 900;
		w.dim = "minecraft:the_nether";
		st.waypoints("world one").add(w);
		eq("store saves", true, st.save());
		Store back = Store.load(tmp);
		eq("store wallpaper", 3, back.wallpaper);
		eq("store toggle", false, back.clock24);
		eq("store note", n.text, back.notes.get(0).text);
		eq("store waypoint", "Base -5 64 900 minecraft:the_nether", back.waypoints("world one").stream().map(x -> x.name + " " + x.x + " " + x.y + " " + x.z + " " + x.dim).findFirst().orElse(""));
		eq("store other world empty", 0, back.waypoints("elsewhere").size());
		Files.writeString(tmp.resolve("phone.json"), "garbage");
		Store broken = Store.load(tmp);
		eq("damaged store starts fresh", 0, broken.notes.size());
		eq("damaged store reported", true, broken.lastError != null);

		// --- Layout helpers and a full walk through the phone
		ImageGfx g = new ImageGfx(10, 10, 1);
		eq("wrap splits long word", true, Draw.wrap(g, "x".repeat(80), 40).size() > 5);
		for (String l : Draw.wrap(g, "the quick brown fox jumps over the lazy dog " + "y".repeat(40), 50)) {
			if (g.textWidth(l) > 50) eq("wrapped line fits", "<=50", g.textWidth(l));
		}
		eq("fit shortens", true, g.textWidth(Draw.fit(g, "a very long label indeed", 40)) <= 40);
		Sim sim = new Sim(tmp.resolve("sim"), 1);
		sim.demoData();
		sim.openPhone();
		Phone p = sim.phone;
		// Tap everywhere on every screen reachable from home: nothing may throw.
		java.util.Random r = new java.util.Random(7);
		for (int i = 0; i < 12000; i++) {
			int x = r.nextInt(Phone.W), y = r.nextInt(Phone.H);
			if (!sim.open) sim.openPhone();
			sim.render(x, y);
			switch (r.nextInt(12)) {
				case 0 -> p.typed(String.valueOf((char) (32 + r.nextInt(95))));
				case 1 -> p.key(Key.values()[r.nextInt(Key.values().length)]);
				case 2 -> p.scroll(x, y, r.nextInt(7) - 3);
				case 3 -> {
					p.mouseDown(x, y);
					p.mouseMove(x, y + r.nextInt(120) - 60);
					p.mouseUp(x, y);
				}
				case 4 -> {
					if (r.nextBoolean()) sim.host.incoming(FakeHost.ALEX, "ping " + i);
					else sim.host.friendPosts();
				}
				default -> {
					p.mouseDown(x, y);
					p.mouseUp(x, y);
				}
			}
			sim.tick();
		}
		passed++;
		System.out.println("random walk finished; open=" + sim.open + ", notes=" + p.store.notes.size() + ", waypoints=" + p.store.waypoints("preview").size());

		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}
