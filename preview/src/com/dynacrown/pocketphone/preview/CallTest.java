package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.dynacrown.pocketphone.core.CallBook;
import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Calls;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.apps.CallApp;
import com.dynacrown.pocketphone.phone.apps.HomeScreen;
import com.dynacrown.pocketphone.phone.apps.LockScreen;
import com.dynacrown.pocketphone.phone.apps.PhoneApp;

/** Checks of calls: the server's exchange, the Phone app and the call screen. Run by {@link SelfTest}. */
final class CallTest {
	private static final String ALEX = FakeHost.ALEX, STEVE = FakeHost.STEVE, MINA = FakeHost.MINA, ME = FakeHost.ME;

	private CallTest() {
	}

	private static void eq(String what, Object expected, Object actual) {
		SelfTest.check(what, expected, actual);
	}

	private static void tap(Sim sim, int x, int y) {
		sim.renderPixels(-100, -100);
		sim.phone.mouseDown(x, y);
		sim.phone.mouseUp(x, y);
		sim.renderPixels(-100, -100);
	}

	private static void ticks(Sim sim, int n) {
		for (int i = 0; i < n; i++) {
			sim.host.manualNow += 50;
			sim.tick();
			sim.renderPixels(-100, -100);
		}
	}

	private static Sim phone(Path tmp, String name) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, name), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.moving = false;
		sim.openPhone();
		sim.phone.unlock();
		ticks(sim, 3);
		return sim;
	}

	static void run(Path tmp) throws Exception {
		exchange();
		pictures();
		voice(tmp);
		video(tmp);
		incoming(tmp);
		edges(tmp);
	}

	private static String say(String type, Object... kv) {
		java.util.Map<String, Object> m = Json.map(kv);
		m.put("t", type);
		return Json.write(m);
	}

	private static int count(List<String> out, String who, String part) {
		int n = 0;
		for (String s : out) {
			if (s.startsWith(who + " ") && s.contains(part)) n++;
		}
		return n;
	}

	/** The server, spoken to directly. */
	private static void exchange() {
		List<String> out = new ArrayList<>();
		long[] now = {7_000_000};
		PhoneServer srv = new PhoneServer((id, json) -> out.add(id + " " + json), () -> now[0]);
		for (String[] who : new String[][] {{"A", "Ann"}, {"B", "Bob"}, {"C", "Cy"}, {"D", "Dee"}}) srv.join(who[0], who[1]);
		for (String who : new String[] {"A", "B", "C"}) srv.cloud.admit(who);

		srv.handle("D", say(Protocol.CALL_START, "to", "A", "video", false));
		eq("call: nobody rings before signing in to Dyna Cloud", 0, count(out, "A", Protocol.CALL_RING));
		now[0] += 2000;
		srv.handle("A", say(Protocol.CALL_START, "to", "D"));
		eq("call: and nobody who has not signed in can be rung", true, count(out, "A", "\"why\":\"offline\"") == 1 && count(out, "D", Protocol.CALL_RING) == 0);
		now[0] += 2000;
		srv.handle("A", say(Protocol.CALL_START, "to", "A"));
		eq("call: nobody rings themselves", null, srv.calls.peer("A"));
		srv.handle("A", say(Protocol.CALL_START, "to", "nobody"));

		now[0] += 2000;
		out.clear();
		srv.handle("A", say(Protocol.CALL_START, "to", "B", "video", true, "from", "C", "name", "Cy"));
		eq("call: it rings, under the caller's real name", true,
				count(out, "B", Protocol.CALL_RING) == 1 && count(out, "B", "\"from\":\"A\"") == 1 && count(out, "B", "Ann") == 1 && count(out, "B", "Cy") == 0);
		eq("call: the caller hears it ring", 1, count(out, "A", Protocol.CALL_OUT));
		now[0] += 2000;
		srv.handle("C", say(Protocol.CALL_START, "to", "B"));
		eq("call: a third player gets busy", 1, count(out, "C", "\"why\":\"busy\""));
		srv.handle("A", say(Protocol.CALL_FRAME, "d", "AAAA", "k", true, "n", 1));
		eq("call: no pictures while it rings", 0, count(out, "B", Protocol.CALL_FRAME));
		srv.handle("A", say(Protocol.CALL_ACCEPT));
		srv.handle("C", say(Protocol.CALL_ACCEPT));
		eq("call: only the one who is rung can pick up", false, srv.calls.talking("A"));
		srv.handle("B", say(Protocol.CALL_ACCEPT));
		eq("call: picked up", true, srv.calls.talking("A") && srv.calls.talking("B") && count(out, "A", Protocol.CALL_ON) == 1 && count(out, "B", Protocol.CALL_ON) == 1);

		out.clear();
		srv.handle("A", say(Protocol.CALL_FRAME, "d", "AAAA", "k", true, "n", 1));
		eq("call: a picture goes to the other side only", true, count(out, "B", Protocol.CALL_FRAME) == 1 && out.size() == 1);
		srv.handle("C", say(Protocol.CALL_FRAME, "d", "AAAA", "k", true, "n", 1));
		srv.handle("A", say(Protocol.CALL_FRAME, "d", "x".repeat(Protocol.CALL_FRAME_CHARS + 1), "k", true, "n", 2));
		srv.handle("A", say(Protocol.CALL_FRAME, "d", "", "k", true, "n", 2));
		eq("call: no pictures from outside, none too large, none empty", 1, out.size());
		for (int i = 0; i < 100; i++) srv.handle("A", say(Protocol.CALL_FRAME, "d", "AAAA", "k", false, "n", 3 + i));
		eq("call: no more pictures a second than a phone films", true, count(out, "B", Protocol.CALL_FRAME) <= Protocol.CALL_FPS + 4);
		now[0] += 1000;
		out.clear();
		srv.handle("B", say(Protocol.CALL_SET, "cam", false, "mute", true));
		eq("call: camera and microphone are told to the other side", 1, count(out, "A", "\"cam\":false"));
		srv.handle("B", say(Protocol.CALL_END));
		eq("call: hanging up ends it for both", true, srv.calls.peer("A") == null && srv.calls.peer("B") == null && count(out, "A", Protocol.CALL_END) == 1 && count(out, "B", Protocol.CALL_END) == 1);

		// A voice call carries no pictures.
		now[0] += 2000;
		srv.handle("A", say(Protocol.CALL_START, "to", "B", "video", false));
		srv.handle("B", say(Protocol.CALL_ACCEPT));
		out.clear();
		srv.handle("A", say(Protocol.CALL_FRAME, "d", "AAAA", "k", true, "n", 1));
		eq("call: a voice call carries no pictures", 0, out.size());
		srv.leave("B");
		eq("call: leaving the game ends the call", true, srv.calls.peer("A") == null && count(out, "A", "\"why\":\"" + CallBook.LEFT + "\"") == 1);
		srv.join("B", "Bob");
		srv.cloud.admit("B");

		// Declined, given up, and never answered.
		now[0] += 2000;
		out.clear();
		srv.handle("A", say(Protocol.CALL_START, "to", "B"));
		srv.handle("B", say(Protocol.CALL_DECLINE));
		eq("call: declined", 1, count(out, "A", "\"why\":\"declined\""));
		now[0] += 2000;
		srv.handle("A", say(Protocol.CALL_START, "to", "B"));
		srv.handle("A", say(Protocol.CALL_END));
		eq("call: the caller gives up, the other missed it", 1, count(out, "B", "\"why\":\"missed\""));
		now[0] += 2000;
		srv.handle("A", say(Protocol.CALL_START, "to", "B"));
		now[0] += Protocol.CALL_RING_MS + 6000;
		out.clear();
		srv.handle("C", say(Protocol.CALL_START, "to", "B"));
		eq("call: a call that rang too long makes way for the next", true, "C".equals(srv.calls.peer("B")) && count(out, "A", "\"why\":\"noanswer\"") == 1);
		srv.handle("C", say(Protocol.CALL_END));

		// Nonsense.
		for (Object junk : new Object[] {null, 7, new ArrayList<>(), "", "x".repeat(20_000)}) {
			now[0] += 2000;
			srv.handle("A", say(Protocol.CALL_START, "to", junk, "video", junk));
			srv.handle("A", say(Protocol.CALL_FRAME, "d", junk, "k", junk, "n", junk));
			srv.handle("A", say(Protocol.CALL_SET, "cam", junk, "mute", junk));
			srv.handle("A", say("call.nothing", "x", junk));
		}
		eq("call: nonsense starts no call", null, srv.calls.peer("A"));
	}

	/** How a picture is packed. */
	private static void pictures() {
		java.util.Random r = new java.util.Random(4);
		int[] px = new int[Calls.W * Calls.H];
		for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | (i % Calls.W) * 4 << 16 | (i / Calls.W) * 2 << 8 | 0x40;
		byte[] a = Calls.raw(px);
		String whole = Calls.pack(a, null);
		eq("call: a picture survives packing", true, java.util.Arrays.equals(a, Calls.unpack(whole)));
		int[] next = px.clone();
		for (int k = 0; k < 40; k++) next[r.nextInt(next.length)] = 0xFFFFFFFF;
		byte[] b = Calls.raw(next);
		String diff = Calls.pack(b, a);
		eq("call: a picture that hardly changed is far smaller", true, diff.length() * 4 < whole.length());
		byte[] back = Calls.unpack(diff);
		for (int i = 0; i < back.length; i++) back[i] ^= a[i];
		eq("call: and comes back right", true, java.util.Arrays.equals(b, back));
		int[] noise = new int[px.length];
		for (int i = 0; i < noise.length; i++) noise[i] = r.nextInt();
		eq("call: pure noise does not fit and is known not to", true, Calls.pack(Calls.raw(noise), null).length() > Protocol.CALL_FRAME_CHARS);
		eq("call: the size of a packet leaves room for a picture", true, Protocol.CALL_FRAME_CHARS + 60 < Protocol.MAX_C2S_CHARS);
		eq("call: not a picture", true, Calls.unpack("!!") == null && Calls.unpack("") == null && Calls.unpack("AAAA") == null);
		// Too short, and too long: one picture exactly or nothing.
		java.util.zip.Deflater d = new java.util.zip.Deflater();
		byte[] big = new byte[a.length + 10], buf = new byte[a.length + 200];
		d.setInput(big);
		d.finish();
		String tooLong = java.util.Base64.getEncoder().encodeToString(java.util.Arrays.copyOf(buf, d.deflate(buf)));
		d.end();
		eq("call: a picture with something after it is refused", null, Calls.unpack(tooLong));
	}

	private static void voice(Path tmp) throws Exception {
		Sim sim = phone(tmp, "call-voice");
		Phone p = sim.phone;
		// The Phone app is on every phone: second in the dock.
		tap(sim, 47, 204);
		eq("call: the Phone app is in the dock", true, p.current() instanceof PhoneApp);
		PhoneApp app = (PhoneApp) p.current();
		eq("call: with no calls yet it shows the people", true, app.onPeople() && sim.textDrawn("Alex") && sim.textDrawn("Steve") && sim.textDrawn("Online") && sim.textDrawn("Offline"));

		// The first row is Alex: the round button with the handset.
		tap(sim, PhoneApp.VOICE_X, Phone.TOP + 20 + 13);
		eq("call: tapping the handset rings", true, p.calls.state() == Calls.State.CALLING && p.calls.peer().equals(ALEX) && !p.calls.video());
		eq("call: the call screen takes over", true, p.current() instanceof CallApp && sim.textDrawn("Voice call") && sim.textDrawn("Alex") && sim.textDrawn("Cancel"));
		ticks(sim, 60);
		eq("call: Alex picks up", Calls.State.ACTIVE, p.calls.state());
		eq("call: the game is told who we talk to", ALEX + " false", sim.host.voicePeer + " " + sim.host.voiceMuted);
		ticks(sim, 100);
		eq("call: the time runs", true, p.calls.seconds() == 5 && sim.textDrawn("0:05") && sim.textDrawn("Mute") && sim.textDrawn("End"));
		eq("call: no pictures in a voice call", true, sim.host.callFramesSeen == 0 && p.calls.peerView() == null && p.calls.myView() == null);
		tap(sim, CallApp.LEFT_X, CallApp.BUTTON_Y);
		eq("call: the microphone button mutes", true, p.calls.muted() && sim.host.voiceMuted && sim.textDrawn("Muted"));
		tap(sim, CallApp.LEFT_X, CallApp.BUTTON_Y);
		eq("call: and unmutes", false, p.calls.muted() || sim.host.voiceMuted);

		// Nothing else on the phone can be reached during a call; putting it away keeps the call.
		p.goHome();
		tap(sim, 63, Phone.H - 3);
		p.typed("hello");
		eq("call: the call screen stays", true, p.current() instanceof CallApp);
		p.key(Key.ESCAPE);
		ticks(sim, 20);
		eq("call: the call goes on with the phone put away", true, !sim.open && p.calls.state() == Calls.State.ACTIVE && p.calls.seconds() == 6);
		sim.openPhone();
		p.unlock();
		ticks(sim, 2);
		tap(sim, CallApp.RIGHT_X, CallApp.BUTTON_Y);
		eq("call: the red button ends it", true, p.calls.state() == Calls.State.OVER && sim.textDrawn("Call ended") && sim.host.voicePeer == null && sim.host.callWith == null);
		ticks(sim, 50);
		eq("call: afterwards the phone is where it was", true, p.calls.state() == Calls.State.IDLE && p.current() instanceof HomeScreen);

		// Declined; nobody there; no answer.
		p.launch(app);
		app.call(MINA, "Mina_Builds", false);
		ticks(sim, 70);
		eq("call: Mina declines", true, p.calls.state() == Calls.State.OVER && sim.textDrawn("Declined"));
		ticks(sim, 50);
		app.call(FakeHost.OLD, "RedstoneRob", false);
		ticks(sim, 3);
		eq("call: somebody who is not online", true, sim.textDrawn("Not online"));
		ticks(sim, 50);
		eq("call: nobody can ring themselves", "Nobody to call", p.calls.start(ME, "Dynacrown", false));
		sim.host.callAnswers = false;
		app.call(STEVE, "Steve", true);
		eq("call: a second call cannot start during one", "Already in a call", p.calls.start(ALEX, "Alex", false));
		ticks(sim, 590);
		eq("call: it rings for half a minute", Calls.State.CALLING, p.calls.state());
		ticks(sim, 20);
		eq("call: then gives up", true, p.calls.state() == Calls.State.OVER && sim.textDrawn("No answer"));
		ticks(sim, 50);
		sim.host.callAnswers = true;

		// The list of calls, and that it is kept.
		app.tab(false);
		ticks(sim, 2);
		List<Calls.Entry> log = p.calls.log();
		eq("call: four calls in the list, newest first", "4 Steve true out 0 / Alex false out 6",
				log.size() + " " + log.get(0).name + " " + log.get(0).video + " " + log.get(0).kind + " " + log.get(0).seconds
						+ " / " + log.get(3).name + " " + log.get(3).video + " " + log.get(3).kind + " " + log.get(3).seconds);
		eq("call: Recents shows them", true, sim.textDrawn("Steve") && sim.textDrawn("Voice, 0:06") && sim.textDrawn("Video"));
		tap(sim, 60, Phone.TOP + 20 + 3 * 26 + 13);
		eq("call: tapping a past call rings again", true, p.calls.state() == Calls.State.CALLING && p.calls.peer().equals(ALEX));
		p.calls.hangUp();
		eq("call: giving up says so", true, sim.textDrawn("Cancelled"));
		ticks(sim, 50);
		Sim again = new Sim(sim.host.dataDir(), 1);
		eq("call: the list is still there next time", 5, again.phone.calls.log().size());
		Files.writeString(sim.host.dataDir().resolve("calls.json"), "{\"calls\":[7,{\"peer\":\"\"},{\"peer\":\"x\",\"kind\":\"odd\",\"s\":-5},\"x\"]}");
		Sim odd = new Sim(sim.host.dataDir(), 1);
		eq("call: a damaged list does no harm", "1 out 0", odd.phone.calls.log().size() + " " + odd.phone.calls.log().get(0).kind + " " + odd.phone.calls.log().get(0).seconds);
	}

	private static void video(Path tmp) throws Exception {
		Sim sim = phone(tmp, "call-video");
		Phone p = sim.phone;
		PhoneApp app = new PhoneApp();
		p.launch(app);
		ticks(sim, 2);
		// Steve is the third row; the camera button is the right one.
		tap(sim, PhoneApp.VIDEO_X, Phone.TOP + 20 + 2 * 26 + 13);
		eq("call: the camera button rings with video", true, p.calls.state() == Calls.State.CALLING && p.calls.video() && p.calls.peer().equals(STEVE) && sim.textDrawn("Video call"));
		ticks(sim, 80);
		eq("call: the video call is on", Calls.State.ACTIVE, p.calls.state());
		eq("call: their picture arrives, ours goes out", true, p.calls.peerView() != null && p.calls.peerView().length == Calls.W * Calls.H && p.calls.myView() != null && sim.host.callFramesSeen > 20);
		int[] first = p.calls.peerView();
		int seen = sim.host.callFramesSeen;
		ticks(sim, 20);
		eq("call: twenty pictures a second each way", true, sim.host.callFramesSeen - seen == 20 && p.calls.peerView() != first);
		// The picture really is on the screen, at twice its size: compare a pixel.
		int[] theirs = p.calls.peerView();
		int[] screen = sim.renderPixels(-100, -100);
		int sx = 20, sy = 120;
		eq("call: their picture fills the screen", theirs[sy / 2 * Calls.W + sx / 2] & 0xFFFFFF, screen[(Sim.OY + sy) * Sim.VW + Sim.OX + sx] & 0xFFFFFF);
		eq("call: name and time lie over it", true, sim.textDrawn("Steve") && sim.textDrawn("0:0"));

		tap(sim, CallApp.CAM_X, CallApp.BAR_Y);
		seen = sim.host.callFramesSeen;
		ticks(sim, 10);
		eq("call: camera off sends nothing", true, !p.calls.camOn() && sim.host.callFramesSeen == seen && p.calls.myView() == null);
		tap(sim, CallApp.CAM_X, CallApp.BAR_Y);
		ticks(sim, 3);
		int[] selfie = p.calls.myView().clone();
		tap(sim, CallApp.FLIP_X, CallApp.BAR_Y);
		ticks(sim, 3);
		eq("call: flipping films the other way", true, !p.calls.selfie() && !java.util.Arrays.equals(selfie, p.calls.myView()));
		tap(sim, CallApp.MUTE_X, CallApp.BAR_Y);
		eq("call: mute in a video call", true, p.calls.muted());
		sim.host.friendHangsUp();
		ticks(sim, 3);
		eq("call: the other side hangs up", true, p.calls.state() == Calls.State.OVER && sim.textDrawn("Call ended"));
		ticks(sim, 50);
		eq("call: the Phone app is back", true, p.current() instanceof PhoneApp);

		// A lost picture: the phone shows nothing wrong, and recovers at the next whole one.
		app.call(STEVE, "Steve", true);
		ticks(sim, 80);
		int[] good = p.calls.peerView();
		p.onPacket(say(Protocol.CALL_FRAME, "d", Calls.pack(new byte[Calls.W * Calls.H * 2], null), "k", false, "n", 999_999));
		p.onPacket(say(Protocol.CALL_FRAME, "d", "not a picture", "k", true, "n", 5));
		eq("call: a picture out of turn is not shown", true, p.calls.peerView() == good);
		ticks(sim, 45);
		eq("call: the next whole picture puts it right", true, p.calls.peerView() != good);
		p.calls.hangUp();
		ticks(sim, 50);
	}

	private static void incoming(Path tmp) throws Exception {
		Sim sim = phone(tmp, "call-in");
		Phone p = sim.phone;
		sim.host.friendCalls(STEVE, false);
		ticks(sim, 2);
		eq("call: a friend rings", true, p.calls.state() == Calls.State.RINGING && p.current() instanceof CallApp
				&& sim.textDrawn("Incoming voice call") && sim.textDrawn("Steve") && sim.textDrawn("Accept") && sim.textDrawn("Decline"));
		tap(sim, CallApp.RIGHT_X, CallApp.BUTTON_Y);
		ticks(sim, 2);
		eq("call: the green button picks up", true, p.calls.state() == Calls.State.ACTIVE && STEVE.equals(sim.host.callWith));
		p.calls.hangUp();
		ticks(sim, 50);

		sim.host.friendCalls(ALEX, true);
		ticks(sim, 2);
		eq("call: a video call says so", true, sim.textDrawn("Incoming video call"));
		tap(sim, CallApp.LEFT_X, CallApp.BUTTON_Y);
		eq("call: the red button declines", true, p.calls.state() == Calls.State.OVER && sim.textDrawn("Declined"));
		ticks(sim, 50);
		eq("call: nothing is filmed for a declined call", 0, sim.host.callFramesSeen);

		// Not answered: a missed call, with a notice and a number on the icon.
		sim.host.friendCalls(STEVE, true);
		ticks(sim, 620);
		eq("call: not answered, it stops by itself", true, p.calls.state() == Calls.State.OVER || p.calls.state() == Calls.State.IDLE);
		ticks(sim, 50);
		eq("call: one missed call", "1 missed Steve", p.calls.unseen() + " " + p.calls.log().get(0).kind + " " + p.calls.log().get(0).name);
		eq("call: a notice says who", true, String.valueOf(p.notices.get(0)).contains("Missed call") && String.valueOf(p.notices.get(0)).contains("Steve"));
		p.launch(new PhoneApp());
		ticks(sim, 2);
		eq("call: opening the app shows it and clears the number", true, p.calls.unseen() == 0 && sim.textDrawn("Missed"));
		p.goHome();
		ticks(sim, 400);

		// With the phone put away: it rings, and taking the phone out shows who.
		sim.closePhone();
		sim.host.friendCalls(STEVE, false);
		ticks(sim, 5);
		eq("call: it rings with the phone put away", Calls.State.RINGING, p.calls.state());
		sim.openPhone();
		ticks(sim, 2);
		eq("call: taking it out shows the call, before the lock screen", true, p.current() instanceof CallApp && p.locked());
		p.key(Key.ENTER);
		ticks(sim, 2);
		eq("call: enter picks up", Calls.State.ACTIVE, p.calls.state());
		p.calls.hangUp();
		ticks(sim, 50);
		eq("call: after the call the phone is locked as before", true, p.current() instanceof LockScreen);
		p.unlock();

		// While we ring somebody, another call gets busy and does not disturb.
		p.calls.start(MINA, "Mina_Builds", false);
		ticks(sim, 2);
		sim.host.friendCalls(STEVE, false);
		ticks(sim, 2);
		eq("call: a second caller does not take over", true, p.calls.peer().equals(MINA) && p.calls.state() == Calls.State.CALLING);
		ticks(sim, 120);
	}

	private static void edges(Path tmp) throws Exception {
		Sim sim = phone(tmp, "call-edges");
		Phone p = sim.phone;
		// Packets a changed server could send while no call is on.
		for (String type : new String[] {Protocol.CALL_ON, Protocol.CALL_FRAME, Protocol.CALL_PEER, Protocol.CALL_END, Protocol.CALL_OUT}) {
			p.onPacket(say(type, "peer", STEVE, "d", "AAAA", "k", true, "n", 1, "why", "x"));
		}
		p.onPacket(say(Protocol.CALL_RING, "from", "", "name", "x"));
		eq("call: packets out of nowhere start nothing", Calls.State.IDLE, p.calls.state());
		p.onPacket(say(Protocol.CALL_RING, "from", "stranger", "name", "A\nvery\u0000long name that goes on and on and on and on", "video", "yes"));
		ticks(sim, 1);
		eq("call: a name from the server is cleaned", true, p.calls.state() == Calls.State.RINGING && p.calls.peerName().length() <= 32 && !p.calls.peerName().contains("\n"));
		p.calls.decline();
		ticks(sim, 50);

		// No server: the app says so and does not pretend to ring.
		sim.host.serverMod = false;
		PhoneApp app = new PhoneApp();
		p.launch(app);
		app.call(STEVE, "Steve", false);
		ticks(sim, 1);
		eq("call: no call without a server", true, p.calls.state() == Calls.State.IDLE && sim.textDrawn("No signal"));
		sim.host.serverMod = true;
		ticks(sim, 400);

		// Joining a server again ends whatever was on.
		app.call(STEVE, "Steve", false);
		ticks(sim, 60);
		eq("call: on before the reconnect", Calls.State.ACTIVE, p.calls.state());
		p.connected();
		eq("call: a reconnect ends the call", true, p.calls.state() == Calls.State.IDLE && sim.host.voicePeer == null);
	}
}
