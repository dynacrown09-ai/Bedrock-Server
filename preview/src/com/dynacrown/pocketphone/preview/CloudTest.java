package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Cloud;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.apps.CloudAccountApp;
import com.dynacrown.pocketphone.phone.apps.CloudApp;
import com.dynacrown.pocketphone.phone.apps.HomeScreen;

/** Checks of Dyna Cloud: the server's accounts, and the sign-in page. Run by {@link SelfTest}. */
final class CloudTest {
	private static final String ME = FakeHost.ME;
	private static final String PASS = "lava-bucket9";

	private CloudTest() {
	}

	private static void eq(String what, Object expected, Object actual) {
		SelfTest.check(what, expected, actual);
	}

	private static void ticks(Sim sim, int n) {
		for (int i = 0; i < n; i++) {
			sim.host.manualNow += 50;
			sim.tick();
			sim.renderPixels(-100, -100);
		}
	}

	private static Sim phone(Path dir) throws Exception {
		Sim sim = new Sim(dir, 1, true);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		sim.phone.unlock();
		ticks(sim, 2);
		return sim;
	}

	static void run(Path tmp) throws Exception {
		server(tmp);
		page(tmp);
		noServer(tmp);
	}

	private static String last(List<String> out, String type) {
		for (int i = out.size() - 1; i >= 0; i--) {
			if (out.get(i).contains("\"" + type + "\"")) return out.get(i);
		}
		return "";
	}

	/** The server's side, spoken to directly, as a changed game could. */
	private static void server(Path tmp) throws Exception {
		List<String> out = new ArrayList<>();
		long[] now = {9_000_000};
		PhoneServer srv = new PhoneServer((id, json) -> out.add(id + " " + json), () -> now[0]);
		srv.join("A", "Ann");
		srv.join("B", "Bob");
		srv.cloud.admit("B");

		// Nothing is answered before signing in.
		out.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "hello")));
		eq("cloud: no message gets out before sign-in", false, out.stream().anyMatch(s -> s.startsWith("B ")));
		srv.handle("A", Json.write(Json.map("t", Protocol.DB_POST, "text", "hi all")));
		eq("cloud: no post before sign-in", 0, srv.social.toJson().split("hi all", -1).length - 1);

		now[0] += 2000;
		out.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.CLOUD_HELLO)));
		eq("cloud: a new player has no account", true, last(out, Protocol.CLOUD_STATE).contains("\"account\":false"));
		eq("cloud: the name comes from the server", true, last(out, Protocol.CLOUD_STATE).contains("Ann"));

		String[][] bad = {{"abc", "At least 6"}, {"Ann", "At least 6"}, {"annann", ""}, {"aaaaaaa", "Too easy"}, {"ann", "At least 6"}};
		for (String[] b : bad) {
			now[0] += 2000;
			out.clear();
			srv.handle("A", Json.write(Json.map("t", Protocol.CLOUD_NEW, "pass", b[0])));
			if (!b[1].isEmpty()) eq("cloud: password '" + b[0] + "' refused", true, last(out, Protocol.CLOUD_ERR).contains(b[1]));
		}
		srv.cloud.forget("A");
		now[0] += 2000;
		out.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.CLOUD_NEW, "pass", "Ann")));
		eq("cloud: the name is no password", false, srv.cloud.hasAccount("A"));
		now[0] += 2000;
		srv.handle("A", Json.write(Json.map("t", Protocol.CLOUD_NEW, "pass", "x".repeat(Protocol.PASS_MAX + 1))));
		eq("cloud: too long a password refused", false, srv.cloud.hasAccount("A"));

		now[0] += 2000;
		out.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.CLOUD_NEW, "pass", PASS)));
		String ok = last(out, Protocol.CLOUD_OK);
		eq("cloud: account made", true, srv.cloud.hasAccount("A") && srv.cloud.signedIn("A"));
		String token = String.valueOf(Json.readObject(ok.substring(ok.indexOf('{'))).get("token"));
		eq("cloud: a token comes back", true, token.length() >= 24);

		// Now the server listens.
		out.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.SEND, "to", "B", "text", "hello")));
		eq("cloud: messages go out after sign-in", true, out.stream().anyMatch(s -> s.startsWith("B ") && s.contains("hello")));

		// What is kept holds neither the password nor the token.
		Path dir = Files.createTempDirectory(tmp, "cloud-srv");
		srv.save(dir);
		String kept = Files.readString(dir.resolve("dynacloud.json"));
		eq("cloud: the password is not kept", false, kept.contains(PASS));
		eq("cloud: the token is not kept", false, kept.contains(token));

		// A second account cannot be made over the first.
		now[0] += 2000;
		srv.cloud.dismiss("A");
		out.clear();
		srv.handle("A", Json.write(Json.map("t", Protocol.CLOUD_NEW, "pass", "another-one1")));
		eq("cloud: no second account over the first", false, srv.cloud.signedIn("A"));

		// After a restart: the token signs in, a wrong one does not.
		PhoneServer srv2 = new PhoneServer((id, json) -> out.add(id + " " + json), () -> now[0]);
		srv2.load(dir);
		srv2.join("A", "Ann");
		srv2.join("C", "Cy");
		now[0] += 2000;
		srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_HELLO, "token", "not-the-token")));
		eq("cloud: a wrong token does not sign in", false, srv2.cloud.signedIn("A"));
		now[0] += 2000;
		srv2.handle("C", Json.write(Json.map("t", Protocol.CLOUD_HELLO, "token", token)));
		eq("cloud: a token is no use to another player", false, srv2.cloud.signedIn("C"));
		now[0] += 2000;
		srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_HELLO, "token", token)));
		eq("cloud: the token signs in after a restart", true, srv2.cloud.signedIn("A"));

		// Wrong passwords: five, then a wait that the right password does not shorten.
		srv2.cloud.dismiss("A");
		for (int i = 0; i < Protocol.PASS_TRIES; i++) {
			now[0] += 2000;
			out.clear();
			srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_IN, "pass", "wrong-" + i)));
		}
		eq("cloud: a wait after five wrong tries", true, last(out, Protocol.CLOUD_ERR).contains("\"wait\":30"));
		now[0] += 2000;
		srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_IN, "pass", PASS)));
		eq("cloud: the right password waits too", false, srv2.cloud.signedIn("A"));
		now[0] += 31_000;
		srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_IN, "pass", PASS)));
		eq("cloud: and works after the wait", true, srv2.cloud.signedIn("A"));

		// Signing out forgets the tokens.
		now[0] += 2000;
		srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_OUT)));
		eq("cloud: signed out", false, srv2.cloud.signedIn("A"));
		now[0] += 2000;
		srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_HELLO, "token", token)));
		eq("cloud: the old token is dead after signing out", false, srv2.cloud.signedIn("A"));

		// Nonsense does no harm.
		for (Object junk : new Object[] {null, 7, new ArrayList<>(), "", "\u0000\u0001", "x".repeat(100_000)}) {
			now[0] += 2000;
			srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_IN, "pass", junk)));
			srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_FACE, "d", junk)));
			srv2.handle("A", Json.write(Json.map("t", Protocol.CLOUD_FACES, "ids", junk)));
		}
		eq("cloud: nonsense signs nobody in", false, srv2.cloud.signedIn("A"));
	}

	/** The page a new phone shows. */
	private static void page(Path tmp) throws Exception {
		Path dir = Files.createTempDirectory(tmp, "cloud-page");
		Sim sim = phone(dir);
		Phone p = sim.phone;
		eq("cloud: a new phone asks to sign in", true, p.current() instanceof CloudApp);
		eq("cloud: it is a new account", Cloud.State.NEW, p.cloud.state());
		eq("cloud: the page says so", true, sim.textDrawn("Set up your phone") && sim.textDrawn("REPEAT PASSWORD"));
		eq("cloud: the username is shown", true, sim.textDrawn("Dynacrown"));

		// Nothing behind the page can be reached: going back only puts the phone away.
		p.key(Key.ESCAPE);
		p.back();
		p.goHome();
		ticks(sim, 2);
		sim.openPhone();
		p.unlock();
		ticks(sim, 2);
		eq("cloud: no way round the page", true, p.current() instanceof CloudApp);
		eq("cloud: no messages before sign-in", 0, p.messages.sorted().size());

		p.typed("abc");
		p.key(Key.ENTER);
		p.typed("abc");
		p.key(Key.ENTER);
		ticks(sim, 2);
		eq("cloud: a short password is refused", true, sim.textDrawn("At least 6"));
		p.typed(PASS);
		p.key(Key.ENTER);
		p.typed(PASS + "x");
		p.key(Key.ENTER);
		ticks(sim, 2);
		eq("cloud: two different passwords are refused", true, sim.textDrawn("The two do not match"));
		eq("cloud: the password is never drawn", false, sim.textDrawn(PASS));

		p.typed(PASS);
		p.key(Key.ENTER);
		p.typed(PASS);
		p.key(Key.ENTER);
		ticks(sim, 10);
		eq("cloud: signed in", Cloud.State.IN, p.cloud.state());
		eq("cloud: the home screen follows", true, p.current() instanceof HomeScreen);
		eq("cloud: messages arrive after sign-in", true, p.messages.sorted().size() >= 2);
		eq("cloud: the feed arrives after sign-in", true, p.social.posts().size() >= 3);
		eq("cloud: the phone keeps a token", true, p.store.cloudToken.length() >= 24);
		eq("cloud: and not the password", false, Files.readString(dir.resolve("phone.json")).contains(PASS));

		// Faces: ours goes up, the others come down.
		ticks(sim, 10);
		eq("cloud: our own face is known", true, java.util.Arrays.equals(FakeHost.MY_FACE, strip(p.cloud.face(ME))));
		p.cloud.face(FakeHost.STEVE);
		ticks(sim, 10);
		eq("cloud: a friend's face arrives", true, p.cloud.face(FakeHost.STEVE) != null);
		eq("cloud: nobody's face for a stranger", true, p.cloud.face("nobody-at-all") == null);
		// A new skin shows without being asked for.
		int[] hat = FakeHost.MY_FACE.clone();
		hat[0] = 0x00FF00;
		sim.host.myFace = hat;
		ticks(sim, 120);
		eq("cloud: a changed skin is shared", 0x00FF00, p.cloud.face(ME)[0] & 0xFFFFFF);

		// The same phone again: no password, straight in.
		p.save();
		Sim again = phone(dir);
		ticks(again, 5);
		eq("cloud: the phone signs in by itself next time", Cloud.State.IN, again.phone.cloud.state());
		eq("cloud: no sign-in page then", false, again.phone.current() instanceof CloudApp);

		// Signing out brings the page back, and the right password lets us in again.
		Phone q = again.phone;
		q.launch(new CloudAccountApp());
		ticks(again, 2);
		eq("cloud: the account page", true, again.textDrawn("Signed in") && again.textDrawn("Sign out"));
		q.cloud.signOut();
		ticks(again, 5);
		eq("cloud: signing out shows the page again", true, q.current() instanceof CloudApp);
		eq("cloud: now as a returning player", true, again.textDrawn("Welcome back") && !again.textDrawn("REPEAT PASSWORD"));
		eq("cloud: the token is gone from the phone", "", q.store.cloudToken);
		again.host.manualNow += 2000;
		q.typed("not-my-password");
		q.key(Key.ENTER);
		ticks(again, 10);
		eq("cloud: a wrong password stays out", true, q.current() instanceof CloudApp);
		eq("cloud: and says how many tries are left", true, again.textDrawn("tries left"));
		again.host.manualNow += 2000;
		q.typed(PASS);
		q.key(Key.ENTER);
		ticks(again, 10);
		eq("cloud: the right password signs in", Cloud.State.IN, q.cloud.state());
	}

	private static int[] strip(int[] face) {
		if (face == null) return null;
		int[] out = face.clone();
		for (int i = 0; i < out.length; i++) out[i] &= 0xFFFFFF;
		return out;
	}

	/** Single player, or a server without the mod: the phone still has to be usable. */
	private static void noServer(Path tmp) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, "cloud-off"), 1, true);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.serverMod = false;
		sim.phone.connected();
		sim.openPhone();
		sim.phone.unlock();
		ticks(sim, 3);
		eq("cloud: without a server the page says so", true, sim.phone.current() instanceof CloudApp && sim.textDrawn("No signal"));
		sim.phone.cloud.skip();
		ticks(sim, 2);
		eq("cloud: and lets the player go on", true, sim.phone.current() instanceof HomeScreen);
	}
}
