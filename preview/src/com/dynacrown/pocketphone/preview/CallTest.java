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
import com.dynacrown.pocketphone.phone.Voice;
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
		sound(tmp);
		video(tmp);
		incoming(tmp);
		edges(tmp);
		large(tmp);
		pocket(tmp);
	}

	/** Walking and talking: a call is answered, muted and ended, and a voice recording made, with the phone in the pocket. */
	private static void pocket(Path tmp) throws Exception {
		Sim sim = phone(tmp, "call-pocket");
		Phone p = sim.phone;
		sim.host.moving = false;
		sim.closePhone();
		ticks(sim, 2);
		var clock = sim.host.clock;
		java.awt.image.BufferedImage empty = sim.window(398);
		eq("pocket: with nothing going on the pocket shows nothing", false, p.pocketShows());
		for (Key k : new Key[] {Key.Y, Key.U, Key.M}) sim.key(k);
		eq("pocket: with no call Y, U and M do nothing", "IDLE false", p.calls.state() + " " + sim.open);

		// Somebody rings.
		sim.host.friendCalls(ALEX, false);
		ticks(sim, 4);
		eq("pocket: a call rings in the corner, with the keys that answer and decline", true, p.calls.state() == Calls.State.RINGING && !sim.open && p.pocketShows()
				&& sim.textDrawn("Alex") && sim.textDrawn("is calling you") && sim.textDrawn("Y") && sim.textDrawn("answer") && sim.textDrawn("U") && sim.textDrawn("decline"));
		// The same moment of the day as the picture without a call: the sky does not stand still.
		var later = sim.host.clock;
		sim.host.clock = clock;
		java.awt.image.BufferedImage ringing = sim.window(398);
		sim.host.clock = later;
		double in = covered(ringing, empty, Sim.POCKET_X, Sim.POCKET_Y, com.dynacrown.pocketphone.phone.apps.PocketCard.W, 44);
		double out = covered(ringing, empty, Sim.POCKET_X + com.dynacrown.pocketphone.phone.apps.PocketCard.W + 4, 0, 398 - Sim.POCKET_X - com.dynacrown.pocketphone.phone.apps.PocketCard.W - 4, Sim.VH);
		eq("pocket: the ringing call sits in the corner and nowhere else", true, in > 0.9 && out < 0.02);
		sim.key(Key.M);
		eq("pocket: M does nothing while it rings", Calls.State.RINGING, p.calls.state());
		sim.key(Key.Y);
		ticks(sim, 4);
		eq("pocket: Y answers, the phone stays in the pocket", true, p.calls.state() == Calls.State.ACTIVE && !sim.open && ALEX.equals(sim.host.callWith));
		eq("pocket: the call shows its time and the keys that mute and end it", true, sim.textDrawn("mute") && sim.textDrawn("end") && sim.textDrawn("M") && !sim.textDrawn("answer"));

		// Talking while walking: what is said gets to the other side, and what they say is heard.
		sim.host.botParrots = false;
		int heard = sim.host.botHeardPackets;
		long played = sim.host.speakerSamples;
		sim.host.micSay(tone(Voice.RATE, 300, 9000));
		ticks(sim, 40);
		eq("pocket: our voice gets to the other side while the phone is away", true, sim.host.botHeardPackets - heard >= 20 && sim.host.botHeardPeak > 4000);
		eq("pocket: their voice is played while the phone is away", true, sim.host.speakerSamples > played);
		sim.key(Key.M);
		ticks(sim, 12);
		heard = sim.host.botHeardPackets;
		sim.host.micSay(tone(Voice.RATE, 300, 9000));
		ticks(sim, 30);
		eq("pocket: M mutes us, and the corner says so", true, p.calls.muted() && sim.host.botHeardPackets == heard && sim.textDrawn("unmute") && !sim.open);
		sim.key(Key.M);
		ticks(sim, 2);
		eq("pocket: M again and we are heard again", false, p.calls.muted());
		sim.key(Key.J);
		eq("pocket: no recording during a call, and it says why", true, !p.recorder.recording() && "Voice Recorder".equals(sim.host.alertTitle) && "Not during a call".equals(sim.host.alertBody));
		sim.key(Key.U);
		ticks(sim, 2);
		eq("pocket: U ends the call", true, p.calls.state() == Calls.State.OVER && sim.host.callWith == null && sim.textDrawn("Call ended") && !sim.open);
		ticks(sim, 80);
		eq("pocket: a moment later the corner is empty again", "IDLE false", p.calls.state() + " " + p.pocketShows());
		eq("pocket: the call stands in the list of calls", true, !p.calls.log().isEmpty() && p.calls.log().get(0).name.equals("Alex"));

		// U while it rings says no.
		sim.host.friendCalls(ALEX, true);
		ticks(sim, 4);
		eq("pocket: a video call rings in the corner too", true, p.pocketShows() && !p.callInPocket() && sim.textDrawn("Video call"));
		sim.key(Key.U);
		ticks(sim, 2);
		eq("pocket: U declines a call that rings", true, p.calls.state() == Calls.State.OVER && sim.textDrawn("Declined") && !sim.open);
		ticks(sim, 80);
		sim.host.friendCalls(ALEX, true);
		ticks(sim, 4);
		sim.key(Key.Y);
		ticks(sim, 30);
		eq("pocket: a video call answered with Y goes on in the small picture", true, p.callInPocket() && !sim.open && sim.textDrawn("full screen") && sim.textDrawn("M: mute  U: end"));
		sim.key(Key.U);
		ticks(sim, 80);
		eq("pocket: U ends a video call as well", Calls.State.IDLE, p.calls.state());

		// The voice recorder.
		int before = p.recorder.takes().size();
		sim.key(Key.J);
		ticks(sim, 2);
		eq("pocket: J starts the voice recorder with the phone away", true, p.recorder.recording() && !sim.open && p.pocketShows() && sim.host.micOn
				&& sim.textDrawn("Recording") && sim.textDrawn("stop and keep") && sim.textDrawn("J"));
		sim.host.micSay(tone(Voice.RATE * 2, 500, 9000));
		ticks(sim, 40);
		eq("pocket: it records while walking, and shows how long", true, p.recorder.recordedMs() >= 1800 && p.recorder.level() > 0.1f && sim.textDrawn(com.dynacrown.pocketphone.phone.Clip.time(p.recorder.recordedMs())));
		sim.key(Key.J);
		ticks(sim, 2);
		List<com.dynacrown.pocketphone.phone.Recorder.Take> takes = p.recorder.takes();
		eq("pocket: J again stops and keeps the recording", true, !p.recorder.recording() && !sim.host.micOn && takes.size() == before + 1 && !p.pocketShows()
				&& "Voice Recorder".equals(sim.host.alertTitle) && sim.host.alertBody.startsWith("Saved: Recording "));
		sim.openPhone();
		if (p.locked()) p.unlock();
		p.launch(new com.dynacrown.pocketphone.phone.apps.RecorderApp());
		ticks(sim, 2);
		eq("pocket: the recording made while walking is in the Voice Recorder", true, sim.textDrawn(takes.get(0).name) || sim.textDrawn(takes.get(takes.size() - 1).name));

		// Started in the phone, a recording goes on when the phone is put away.
		p.recorder.start();
		sim.host.micSay(tone(Voice.RATE * 2, 500, 9000));
		ticks(sim, 10);
		sim.closePhone();
		ticks(sim, 20);
		eq("pocket: a recording started in the phone goes on in the pocket", true, p.recorder.recording() && p.pocketShows() && p.recorder.recordedMs() >= 1000);
		sim.host.friendCalls(ALEX, false);
		ticks(sim, 4);
		eq("pocket: a call that comes in keeps the recording and takes the microphone", true, !p.recorder.recording() && p.calls.state() == Calls.State.RINGING
				&& "Recording saved".equals(sim.host.alertBody) && p.recorder.takes().size() == before + 2);
		sim.key(Key.U);
		ticks(sim, 80);

		// A computer without a microphone.
		sim.host.hasMic = false;
		sim.key(Key.J);
		eq("pocket: without a microphone J says so", true, !p.recorder.recording() && "No microphone found".equals(sim.host.alertBody));
		sim.host.hasMic = true;

		// With the phone out the letters are letters.
		sim.openPhone();
		if (p.locked()) p.unlock();
		p.goHome();
		eq("pocket: with the phone out the pocket's keys are not the pocket's", false, p.pocketKey(Key.J) || p.recorder.recording());
		sim.host.friendCalls(ALEX, false);
		ticks(sim, 4);
		p.key(Key.Y);
		ticks(sim, 4);
		eq("pocket: on the call's own screen Y answers too", Calls.State.ACTIVE, p.calls.state());
		p.key(Key.M);
		eq("pocket: and M mutes", true, p.calls.muted());
		p.key(Key.U);
		ticks(sim, 2);
		eq("pocket: and U ends", Calls.State.OVER, p.calls.state());
		ticks(sim, 80);
	}

	/** How much of a picture's rectangle differs from the world behind it: 0 to 1. */
	private static double covered(java.awt.image.BufferedImage with, java.awt.image.BufferedImage without, int x0, int y0, int w, int h) {
		int n = 0;
		for (int y = y0; y < y0 + h; y++) {
			for (int x = x0; x < x0 + w; x++) if (with.getRGB(x, y) != without.getRGB(x, y)) n++;
		}
		return n / (double) (w * h);
	}

	/** The S key: a video call and a game as large as the window, and a call that goes on in the pocket. */
	private static void large(Path tmp) throws Exception {
		Sim sim = phone(tmp, "call-large");
		Phone p = sim.phone;
		sim.host.moving = false;
		// Nothing to enlarge on the home screen, and not in a voice call.
		eq("large: the home screen cannot fill the window", false, p.canFill());
		p.key(Key.S);
		eq("large: S does nothing there", false, p.filling());
		p.calls.start(STEVE, "Steve", false);
		ticks(sim, 80);
		p.key(Key.S);
		eq("large: a voice call stays as it is", "ACTIVE false false", p.calls.state() + " " + p.canFill() + " " + p.filling());
		p.calls.hangUp();
		ticks(sim, 60);

		// A video call.
		p.calls.start(ALEX, "Alex", true);
		ticks(sim, 10);
		eq("large: not while it still rings", false, p.canFill());
		ticks(sim, 70);
		eq("large: a video call can fill the window, and says with which key", true,
				p.calls.state() == Calls.State.ACTIVE && p.canFill() && !p.filling() && sim.textDrawn("Press S for full screen"));
		java.awt.image.BufferedImage small = sim.window(398);
		eq("large: small, the phone stands in the window with its frame", "398x252", small.getWidth() + "x" + small.getHeight());
		p.key(Key.S);
		ticks(sim, 1);
		eq("large: S makes it large, and says how to go back", true, p.filling() && sim.textDrawn("Press S to go back") && !sim.textDrawn("full screen"));
		java.awt.image.BufferedImage big = sim.window(398);
		eq("large: the display is as high as the window", "398x224", big.getWidth() + "x" + big.getHeight());
		p.calls.hangUp();
		ticks(sim, 60);
		p.calls.start(ALEX, "Alex", true);
		ticks(sim, 80);
		eq("large: a new call starts small", "ACTIVE false", p.calls.state() + " " + p.filling());
		tap(sim, CallApp.FILL_X, CallApp.FILL_Y);
		eq("large: the button does what the key does", true, p.filling());
		big = sim.window(398);
		int keyed = 0;
		for (int y = 0; y < big.getHeight(); y++) {
			for (int x = 0; x < big.getWidth(); x++) if ((big.getRGB(x, y) & 0xFFFFFF) == (ImageGfx.KEY & 0xFFFFFF)) keyed++;
		}
		eq("large: the window is filled to its edges", 0, keyed);
		ticks(sim, 110);
		eq("large: the words go away after a few seconds", false, sim.textDrawn("Press S"));
		int got = p.calls.framesGot(), seen = sim.host.callFramesSeen;
		ticks(sim, 20);
		eq("large: the call goes on, twenty pictures a second each way", "20 20", (p.calls.framesGot() - got) + " " + (sim.host.callFramesSeen - seen));
		tap(sim, CallApp.MUTE_X, CallApp.BAR_Y);
		eq("large: the call's buttons still work", true, p.calls.muted());
		tap(sim, CallApp.MUTE_X, CallApp.BAR_Y);
		p.key(Key.S);
		eq("large: S again makes it small, the phone stays out", "false true", p.filling() + " " + sim.open);

		// Into the pocket: the call goes on, small, in the corner of the window.
		sim.closePhone();
		ticks(sim, 2);
		eq("large: put away, the video call goes on in the pocket", true, !sim.open && p.callInPocket() && p.calls.state() == Calls.State.ACTIVE);
		got = p.calls.framesGot();
		seen = sim.host.callFramesSeen;
		ticks(sim, 40);
		eq("large: pictures still come and go while walking", "40 40", (p.calls.framesGot() - got) + " " + (sim.host.callFramesSeen - seen));
		List<String> words = sim.texts();
		eq("large: the small picture names who it is and the key", true, words.contains("Alex") && words.contains("Press S for") && words.contains("full screen"));
		java.awt.image.BufferedImage pocket = sim.window(398);
		p.calls.toggleCam();
		ticks(sim, 2);
		sim.host.friendHangsUp();
		ticks(sim, 60);
		eq("large: the call is over when the other side ends it", "IDLE false", p.calls.state() + " " + p.callInPocket());
		java.awt.image.BufferedImage walking = sim.window(398);
		double in = covered(pocket, walking, Sim.POCKET_X, Sim.POCKET_Y, Phone.POCKET_W, Phone.POCKET_H);
		double out = covered(pocket, walking, Sim.POCKET_X + Phone.POCKET_W + 4, 0, 300, Sim.VH);
		eq("large: the small picture sits in the corner and nowhere else", true, in > 0.9 && out < 0.02);
		eq("large: with no call there is no small picture", false, sim.textDrawn("full screen"));
		sim.key(Key.S);
		eq("large: S with no call leaves the phone in the pocket", false, sim.open);

		// S from the pocket: large at once, and S again goes back to walking.
		sim.host.friendCalls(ALEX, true);
		ticks(sim, 6);
		eq("large: a call that rings is not shown small", "RINGING false", p.calls.state() + " " + p.callInPocket());
		sim.key(Key.S);
		eq("large: S does not answer a call", "RINGING false", p.calls.state() + " " + sim.open);
		sim.openPhone();
		p.calls.accept();
		ticks(sim, 30);
		sim.closePhone();
		ticks(sim, 5);
		sim.key(Key.S);
		ticks(sim, 1);
		eq("large: S in the pocket brings the call up large", true, sim.open && p.filling() && p.calls.state() == Calls.State.ACTIVE && sim.textDrawn("Press S to go back"));
		sim.key(Key.S);
		ticks(sim, 2);
		eq("large: S again puts it back in the pocket, the call still on", true, !sim.open && p.callInPocket() && !p.filling());
		sim.key(Key.S);
		ticks(sim, 1);
		p.key(Key.ESCAPE);
		ticks(sim, 2);
		eq("large: Escape puts the phone away too", true, !sim.open && p.callInPocket() && !p.filling());
		sim.openPhone();
		ticks(sim, 2);
		eq("large: taken out again after Escape, the call is small", "true false", p.canFill() + " " + p.filling());
		sim.closePhone();
		ticks(sim, 2);
		sim.key(Key.S);
		ticks(sim, 1);
		sim.host.friendHangsUp();
		ticks(sim, 3);
		eq("large: when the call ends the display is small again", "false false", p.filling() + " " + p.canFill());
		ticks(sim, 60);
		sim.openPhone();
		p.unlock();

		// A game.
		com.dynacrown.pocketphone.phone.apps.SnakeApp snake = new com.dynacrown.pocketphone.phone.apps.SnakeApp(6);
		p.launch(snake);
		ticks(sim, 1);
		eq("large: a game can fill the window, and says with which key", true, p.canFill() && !p.filling() && sim.textDrawn("Press S for full screen"));
		p.key(Key.S);
		ticks(sim, 1);
		eq("large: S makes the game large", true, p.filling() && sim.textDrawn("Press S to go back"));
		big = sim.window(398);
		eq("large: the game is as high as the window", "398x224", big.getWidth() + "x" + big.getHeight());
		p.key(Key.SPACE);
		p.key(Key.DOWN);
		ticks(sim, 12);
		eq("large: the game is played large", true, p.filling() && p.current() == snake);
		p.key(Key.S);
		eq("large: S makes the game small again, the phone stays out", "false true", p.filling() + " " + sim.open);
		p.key(Key.S);
		p.key(Key.ESCAPE);
		ticks(sim, 1);
		eq("large: leaving the game leaves the large display", "false false", p.filling() + " " + p.canFill());
		p.launch(new com.dynacrown.pocketphone.phone.apps.MergeApp(11));
		ticks(sim, 1);
		eq("large: the next game starts small", "true false", p.canFill() + " " + p.filling());
		p.key(Key.S);
		sim.closePhone();
		ticks(sim, 2);
		sim.openPhone();
		ticks(sim, 1);
		eq("large: a locked phone is not large", false, p.locked() && p.filling());
		// Where letters are text, S is a letter.
		p.unlock();
		p.goHome();
		p.launch(new com.dynacrown.pocketphone.phone.apps.NotesApp());
		ticks(sim, 1);
		p.key(Key.S);
		eq("large: other apps keep their S", "false false", p.canFill() + " " + p.filling());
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
		for (int i = 0; i < 300; i++) srv.handle("A", say(Protocol.CALL_FRAME, "d", "AAAA", "k", false, "n", 3 + i, "b", i % 4, "c", i));
		int strips = count(out, "B", Protocol.CALL_FRAME);
		eq("call: no more packets of pictures a second than a phone films", true, strips <= (Protocol.CALL_FPS + 4) * Protocol.CALL_BANDS && strips >= Protocol.CALL_FPS * Protocol.CALL_BANDS);
		eq("call: strip and count are passed on", true, count(out, "B", "\"b\":3") > 0 && count(out, "B", "\"c\":7}") == 1);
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

	/** How far two pictures are apart: the mean difference of a colour part, 0 to 255. */
	static double apart(int[] a, int[] b) {
		if (a == null || b == null || a.length != b.length || a.length == 0) return 255;
		long sum = 0;
		for (int i = 0; i < a.length; i++) {
			sum += Math.abs((a[i] >> 16 & 255) - (b[i] >> 16 & 255)) + Math.abs((a[i] >> 8 & 255) - (b[i] >> 8 & 255)) + Math.abs((a[i] & 255) - (b[i] & 255));
		}
		return sum / (3.0 * a.length);
	}

	/** How a picture is packed. */
	private static void pictures() {
		java.util.Random r = new java.util.Random(4);
		int w = Calls.W, h = Calls.H;
		int[] px = new int[w * h];
		for (int i = 0; i < px.length; i++) px[i] = 0xFF000000 | (i % w) * 255 / w << 16 | (i / w) * 255 / h << 8 | 0x40;
		eq("call: a picture has four times the pixels the screen counts", true, w == Phone.W * 2 && h == Phone.H * 2);
		byte[] jpg = com.dynacrown.pocketphone.core.Jpg.encode(px, w, h, 0.6f);
		com.dynacrown.pocketphone.core.Jpg.Pic back = com.dynacrown.pocketphone.core.Jpg.decode(jpg, w, h);
		eq("call: a picture survives packing", true, back != null && back.w() == w && back.h() == h && apart(px, back.px()) < 3);
		eq("call: packed, it is a small part of its pixels", true, jpg.length * 20 < w * h * 3);
		int[] size = com.dynacrown.pocketphone.core.Jpg.size(jpg);
		eq("call: its size is read without unpacking it", w + "x" + h, size[0] + "x" + size[1]);
		byte[] cut = java.util.Arrays.copyOf(jpg, jpg.length - 7);
		eq("call: not a picture", true, com.dynacrown.pocketphone.core.Jpg.size(new byte[40]) == null && com.dynacrown.pocketphone.core.Jpg.size(cut) == null
				&& com.dynacrown.pocketphone.core.Jpg.decode("nonsense, no picture".getBytes(), w, h) == null);
		eq("call: a picture larger than allowed is not unpacked", null, com.dynacrown.pocketphone.core.Jpg.decode(jpg, w - 1, h));
		eq("call: the size of a packet leaves room for a part", true, Protocol.CALL_FRAME_CHARS + 100 < Protocol.MAX_C2S_CHARS);

		// A whole picture through sender and receiver.
		Calls.Sender sender = new Calls.Sender();
		List<String> first = sender.picture(px);
		eq("call: a calm picture travels in one packet", true, first.size() == 1 && first.get(0).contains("\"k\":true") && first.get(0).contains("\"b\":0"));
		Calls.Receiver rec = new Calls.Receiver();
		for (String x : first) rec.take(Json.readObject(x));
		eq("call: and arrives", true, rec.view() != null && rec.w() == w && rec.h() == h && rec.frames() == 1 && apart(px, rec.view()) < 4);
		for (int k = 0; k < 30; k++) sender.picture(px);
		eq("call: calm pictures are packed as finely as it goes", Calls.Sender.FINEST, sender.quality());

		// Pure noise is the worst a camera can see: it is squeezed harder until it fits the line.
		int[] noise = new int[px.length];
		for (int i = 0; i < noise.length; i++) noise[i] = r.nextInt() | 0xFF000000;
		List<String> wild = List.of();
		int tries = 0;
		while (wild.isEmpty() && tries++ < 12) wild = sender.picture(noise);
		boolean fits = !wild.isEmpty() && wild.size() <= Calls.PARTS;
		for (String x : wild) fits &= Json.str(Json.readObject(x).get("d"), "").length() <= Protocol.CALL_FRAME_CHARS && x.length() < Protocol.MAX_C2S_CHARS;
		eq("call: even pure noise travels, in a few packets", true, fits && wild.size() > 1 && sender.quality() < 0.5f);
		eq("call: only the last packet of a picture says so", true, wild.get(wild.size() - 1).contains("\"k\":true") && !wild.get(0).contains("\"k\":true"));
		for (String x : wild) rec.take(Json.readObject(x));
		eq("call: the noise arrives too", true, rec.frames() == 2 && apart(noise, rec.view()) < 90);
		int[] shown = rec.view();
		// A packet lost on the way: the picture it belonged to is left out.
		List<String> lost = sender.picture(noise);
		for (int i = 0; i < lost.size(); i++) if (i != 1) rec.take(Json.readObject(lost.get(i)));
		eq("call: a picture that lost a packet is not shown", true, rec.frames() == 2 && rec.view() == shown);
		for (String x : sender.picture(px)) rec.take(Json.readObject(x));
		eq("call: the next one shows again", true, rec.frames() == 3 && apart(px, rec.view()) < 12);
		// Packets of two pictures mixed up, and things that are no picture at all.
		List<String> one = sender.picture(noise), two = sender.picture(noise);
		rec.take(Json.readObject(one.get(0)));
		for (int i = 1; i < two.size(); i++) rec.take(Json.readObject(two.get(i)));
		rec.take(Json.readObject(say(Protocol.CALL_FRAME, "d", "not a picture", "k", true, "n", 77, "b", 0, "c", 1)));
		rec.take(Json.readObject(say(Protocol.CALL_FRAME, "d", "AAAA", "k", true, "n", 78, "b", 9, "c", 2)));
		rec.take(Json.readObject(say(Protocol.CALL_FRAME, "d", "x".repeat(Protocol.CALL_FRAME_CHARS + 1), "k", true, "n", 79, "b", 0, "c", 3)));
		eq("call: mixed-up packets and nonsense show nothing", 3, rec.frames());
		rec.reset();
		eq("call: forgotten", true, rec.view() == null && rec.frames() == 0);
	}

	private static short[] tone(int samples, double hz, int loud) {
		short[] out = new short[samples];
		for (int i = 0; i < samples; i++) out[i] = (short) Math.round(Math.sin(i * 2 * Math.PI * hz / Voice.RATE) * loud);
		return out;
	}

	/** The sound of a call: squeezed, passed on by the server, played; muted when muted. */
	private static void sound(Path tmp) throws Exception {
		// Squeezing and back.
		short[] sine = tone(Voice.FRAME * 6, 440, 8000);
		int[] state = new int[2];
		double err = 0, sig = 0;
		int size = 0;
		for (int f = 0; f < 6; f++) {
			byte[] packet = Voice.encode(sine, f * Voice.FRAME, state);
			size = packet.length;
			short[] back = Voice.decode(packet);
			// The first packet is still finding its step.
			for (int i = 0; f > 0 && i < Voice.FRAME; i++) {
				double d = back[i] - sine[f * Voice.FRAME + i];
				err += d * d;
				sig += (double) sine[f * Voice.FRAME + i] * sine[f * Voice.FRAME + i];
			}
		}
		eq("sound: 40 ms take 323 bytes, 432 characters", "323 432", size + " " + java.util.Base64.getEncoder().encodeToString(new byte[size]).length());
		eq("sound: a tone comes back as itself, within a hundredth of its power", true, err < sig / 100);
		eq("sound: a second of talk is about 8 kB", 8075, size * Voice.RATE / Voice.FRAME);
		byte[] bad = new byte[Voice.PACKET_BYTES];
		bad[2] = 120;
		eq("sound: what is not a packet is refused", true, Voice.decode(new byte[10]) == null && Voice.decode(bad) == null && Voice.decode(null) == null);
		eq("sound: a packet fits its limit", true, Protocol.VOICE_CHARS == (Voice.PACKET_BYTES + 2) / 3 * 4);

		// The server.
		long[] now = {1_000_000};
		List<String> out = new ArrayList<>();
		PhoneServer srv = new PhoneServer((id, json) -> out.add(id + " " + json), () -> now[0]);
		for (String[] who : new String[][] {{"A", "Ann"}, {"B", "Bob"}, {"C", "Cy"}}) {
			srv.join(who[0], who[1]);
			srv.cloud.admit(who[0]);
		}
		out.clear();
		String d = java.util.Base64.getEncoder().encodeToString(Voice.encode(sine, 0, new int[2]));
		srv.handle("A", say(Protocol.CALL_START, "to", "B"));
		srv.handle("A", say(Protocol.CALL_VOICE, "d", d, "n", 1));
		eq("sound: nothing is heard while it rings", 0, count(out, "B", Protocol.CALL_VOICE));
		srv.handle("B", say(Protocol.CALL_ACCEPT));
		out.clear();
		srv.handle("A", say(Protocol.CALL_VOICE, "d", d, "n", 2));
		eq("sound: passed on to the other side only, as it was", true, out.size() == 1 && count(out, "B", d) == 1 && count(out, "B", "\"n\":2") == 1);
		srv.handle("B", say(Protocol.CALL_VOICE, "d", d, "n", 1));
		eq("sound: and the other way", 1, count(out, "A", Protocol.CALL_VOICE));
		srv.handle("C", say(Protocol.CALL_VOICE, "d", d, "n", 1));
		srv.handle("A", say(Protocol.CALL_VOICE, "d", d + "AAAA", "n", 3));
		srv.handle("A", say(Protocol.CALL_VOICE, "d", "", "n", 3));
		eq("sound: none from outside the call, none too long, none empty", 2, out.size());
		srv.handle("A", say(Protocol.CALL_SET, "cam", true, "mute", true));
		out.clear();
		srv.handle("A", say(Protocol.CALL_VOICE, "d", d, "n", 4));
		eq("sound: a muted phone is not passed on, whatever it sends", 0, out.size());
		srv.handle("B", say(Protocol.CALL_VOICE, "d", d, "n", 2));
		eq("sound: the other side still is", 1, count(out, "A", Protocol.CALL_VOICE));
		srv.handle("A", say(Protocol.CALL_SET, "cam", true, "mute", false));
		srv.handle("A", say(Protocol.CALL_VOICE, "d", d, "n", 5));
		eq("sound: unmuted, it is heard again", 1, count(out, "B", Protocol.CALL_VOICE));
		now[0] += 1000;
		out.clear();
		for (int i = 0; i < 100; i++) srv.handle("A", say(Protocol.CALL_VOICE, "d", d, "n", 10 + i));
		eq("sound: no more packets a second than talk needs", Protocol.VOICE_PACKETS, count(out, "B", Protocol.CALL_VOICE));
		srv.handle("A", say(Protocol.CALL_END));
		out.clear();
		srv.handle("A", say(Protocol.CALL_VOICE, "d", d, "n", 200));
		eq("sound: none after the call", 0, count(out, "B", Protocol.CALL_VOICE));

		// The phone.
		Sim sim = phone(tmp, "call-sound");
		Phone p = sim.phone;
		eq("sound: the microphone is off outside calls", false, sim.host.micOn);
		p.calls.start(ALEX, "Alex", false);
		ticks(sim, 10);
		eq("sound: and off while it rings", false, sim.host.micOn);
		ticks(sim, 50);
		eq("sound: on once the call is", true, p.calls.state() == Calls.State.ACTIVE && sim.host.micOn && p.calls.voice().hasMic());
		ticks(sim, 40);
		eq("sound: the other side is heard: their hrmm comes out of the speaker", true, sim.host.speakerSamples >= Voice.RATE / 2 && p.calls.voice().played() == sim.host.speakerSamples);
		eq("sound: silence is not sent", 0L, p.calls.voice().sent());
		// Too quiet to be talk: the hum of a room.
		sim.host.micSay(tone(Voice.RATE / 2, 200, 120));
		ticks(sim, 14);
		eq("sound: neither is a quiet hum", 0L, p.calls.voice().sent());
		sim.host.micSay(tone(Voice.RATE, 330, 7000));
		ticks(sim, 5);
		sim.renderPixels(-100, -100);
		eq("sound: speaking shows", true, p.calls.voice().myLevel() > 0.3f);
		ticks(sim, 25);
		// A second of talk is 25 packets; the ends of words get 12 more.
		long sent = p.calls.voice().sent();
		eq("sound: a second of talk goes out, and stops", true, sent >= 25 && sent <= 25 + 14);
		eq("sound: and arrives as loud as it was said", true, sim.host.botHeardPackets == sent && sim.host.botHeardPeak > 6000 && sim.host.botHeardPeak < 8200);
		long played = sim.host.speakerSamples;
		ticks(sim, 60);
		eq("sound: the other side says it back", true, sim.host.speakerSamples - played >= Voice.RATE && p.calls.voice().sent() == sent);
		eq("sound: their voice shows while it lasts, then not", true, p.calls.voice().peerLevel() < 0.05f);

		// Muted: the microphone is read and thrown away.
		p.calls.toggleMute();
		int heard = sim.host.botHeardPackets;
		sim.host.micSay(tone(Voice.RATE, 330, 7000));
		ticks(sim, 30);
		eq("sound: muted, nothing leaves the phone", true, p.calls.voice().sent() == sent && sim.host.botHeardPackets == heard && p.calls.voice().myLevel() == 0);
		p.calls.toggleMute();
		sim.host.micSay(tone(Voice.RATE / 2, 330, 7000));
		ticks(sim, 30);
		eq("sound: unmuted, it does again", true, sim.host.botHeardPackets > heard);
		p.calls.hangUp();
		eq("sound: hanging up switches the microphone off at once", false, sim.host.micOn);
		sim.host.micSay(tone(Voice.RATE / 2, 330, 7000));
		heard = sim.host.botHeardPackets;
		ticks(sim, 60);
		eq("sound: and nothing is said after", heard, sim.host.botHeardPackets);

		// In a video call too, and when the other side ends it.
		p.calls.start(STEVE, "Steve", true);
		ticks(sim, 60);
		sim.host.micSay(tone(Voice.RATE / 2, 330, 7000));
		ticks(sim, 20);
		eq("sound: a video call carries sound too", true, sim.host.micOn && sim.host.botHeardPackets > heard && sim.host.callFramesSeen > 0);
		sim.host.friendHangsUp();
		ticks(sim, 3);
		eq("sound: the other side hangs up, the microphone goes off", false, sim.host.micOn);
		ticks(sim, 60);

		// A computer without a microphone can still listen.
		sim.host.hasMic = false;
		played = sim.host.speakerSamples;
		p.calls.start(ALEX, "Alex", false);
		ticks(sim, 100);
		eq("sound: without a microphone the call still is heard, and says so", true,
				p.calls.state() == Calls.State.ACTIVE && !p.calls.voice().hasMic() && sim.host.speakerSamples > played && sim.textDrawn("No microphone found"));
		// One is plugged in during the call.
		sim.host.hasMic = true;
		ticks(sim, 2);
		eq("sound: a microphone that appears is used", true, sim.host.micOn && p.calls.voice().hasMic() && !sim.textDrawn("No microphone found"));
		p.calls.hangUp();
		ticks(sim, 60);

		// The computer's own sound: with no sound card (as here) it says no and nothing breaks.
		com.dynacrown.pocketphone.phone.PhoneAudio audio = new com.dynacrown.pocketphone.phone.PhoneAudio();
		boolean mic = audio.mic(true);
		short[] buf = new short[Voice.FRAME];
		int got = audio.micRead(buf, 0, buf.length);
		audio.speaker(sine, Voice.FRAME);
		audio.mic(false);
		eq("sound: a computer without sound is no trouble", true, mic || got == 0);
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
		int[] first = p.calls.peerView().clone();
		int seen = sim.host.callFramesSeen, got = p.calls.framesGot();
		ticks(sim, 20);
		eq("call: twenty pictures a second each way", true, sim.host.callFramesSeen - seen == 20 && p.calls.framesGot() - got == 20 && !java.util.Arrays.equals(first, p.calls.peerView()));
		// What the phone shows is what the other side filmed, pixel for pixel.
		int[] filmed = sim.host.callBotView;
		boolean same = filmed != null;
		same = same && apart(filmed, p.calls.peerView()) < 6;
		eq("call: the picture arrives as it was filmed", true, same);
		eq("call: a picture is twice as fine as the screen counts", true, Calls.W == Phone.W * 2 && Calls.H == Phone.H * 2 && p.calls.peerW() == Calls.W && p.calls.peerH() == Calls.H);
		// The picture really is on the screen, at twice its size: compare a pixel.
		int[] theirs = p.calls.peerView();
		int[] screen = sim.renderPixels(-100, -100);
		int sx = 20, sy = 120;
		eq("call: their picture fills the screen", theirs[sy * 2 * Calls.W + sx * 2] & 0xFFFFFF, screen[(Sim.OY + sy) * Sim.VW + Sim.OX + sx] & 0xFFFFFF);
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
		int[] good = p.calls.peerView().clone();
		int had = p.calls.framesGot();
		// One strip that claims to follow a packet that never came, and one that is no picture at all.
		String black = java.util.Base64.getEncoder().encodeToString(com.dynacrown.pocketphone.core.Jpg.encode(new int[Calls.W * Calls.H], Calls.W, Calls.H, 0.5f));
		p.onPacket(say(Protocol.CALL_FRAME, "d", black, "k", true, "n", 999_999, "b", 1, "c", 999_999));
		p.onPacket(say(Protocol.CALL_FRAME, "d", "not a picture", "k", true, "n", 5, "b", 0, "c", 1_000_000));
		p.onPacket(say(Protocol.CALL_FRAME, "d", black, "k", true, "n", 6, "b", 9, "c", 1_000_001));
		eq("call: a picture out of turn is not shown", true, java.util.Arrays.equals(good, p.calls.peerView()) && p.calls.framesGot() == had);
		ticks(sim, 4);
		int[] filmed2 = sim.host.callBotView;
		eq("call: the next picture is right again", true, apart(filmed2, p.calls.peerView()) < 6 && p.calls.framesGot() > had);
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
