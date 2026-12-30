package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Live;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.apps.LiveApp;
import com.dynacrown.pocketphone.phone.apps.StreamApp;
import com.dynacrown.pocketphone.phone.apps.WatchApp;

/** Checks of DynaStream: going live, and watching somebody who is. Run by {@link SelfTest}. */
final class LiveTest {
	private static final String ME = FakeHost.ME, ALEX = FakeHost.ALEX, STEVE = FakeHost.STEVE, MINA = FakeHost.MINA;

	private LiveTest() {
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

	private static void tap(Sim sim, int x, int y) {
		sim.renderPixels(x, y);
		sim.phone.mouseDown(x, y);
		sim.phone.mouseUp(x, y);
		ticks(sim, 1);
	}

	private static void say(Sim sim, String bot, String type, Object... kv) {
		java.util.Map<String, Object> m = Json.map(kv);
		m.put("t", type);
		sim.host.book.handle(bot, Json.write(m));
	}

	private static Sim phone(Path tmp, String name) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, name), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.moving = false;
		sim.openPhone();
		sim.phone.unlock();
		ticks(sim, 10);
		return sim;
	}

	static void run(Path tmp) throws Exception {
		making(tmp);
		watching(tmp);
	}

	private static void making(Path tmp) throws Exception {
		Sim sim = phone(tmp, "live");
		Phone p = sim.phone;
		FakeHost h = sim.host;
		Live l = p.live;
		eq("stream: the app is on the home screen", true, p.home().slotOf(StreamApp.NAME) != null);
		StreamApp app = new StreamApp();
		p.launch(app);
		ticks(sim, 4);
		eq("stream: nobody is live at first", true, sim.textDrawn("Go live") && sim.textDrawn("Nobody is live") && l.synced());

		app.title("  Building the castle ");
		tap(sim, Phone.W / 2, StreamApp.GO_Y + 8);
		ticks(sim, 4);
		eq("stream: Go live starts the stream and opens its screen", "true true Building the castle", l.live() + " " + (p.current() instanceof LiveApp) + " " + l.title());
		eq("stream: the server knows", "true 0", h.book.lives.live(ME) + " " + h.book.lives.viewers(ME));
		eq("stream: the microphone is on", true, h.micOn);
		eq("stream: the maker sees their own camera", true, l.myView() != null && sim.textDrawn("LIVE"));
		long sentAlone = l.framesSent();
		ticks(sim, 10);
		eq("stream: with nobody watching, no picture is sent", "0 0", (l.framesSent() - sentAlone) + " " + h.liveFramesSeen);
		eq("stream: and it says it waits", true, sim.textDrawn("Waiting for viewers.."));

		// Alex tunes in after a second and a half, Mina after three and a half.
		ticks(sim, 30);
		eq("stream: a viewer is counted", "1 1", l.viewers() + " " + h.book.lives.viewers(ME));
		h.micSay(FakeHost.hrmm(170));
		ticks(sim, 40);
		eq("stream: and a second one", 2, l.viewers());
		eq("stream: the picture reaches the viewer, about ten a second", true, h.liveFramesSeen >= 15 && h.liveFramesSeen <= 45);
		eq("stream: and so does the voice", true, h.liveVoiceHeard >= 10 && h.liveVoicePeak > 2500);
		ticks(sim, 30);
		eq("stream: what a viewer writes is shown", true, l.said().size() >= 1 && l.said().get(0).text().equals("hi! nice view") && sim.textDrawn("hi! nice view"));
		ticks(sim, 220);
		eq("stream: hearts are counted", 2L, l.hearts());
		eq("stream: all that was said", "[Alex, Mina_Builds, Alex]", l.said().stream().map(Live.Said::name).toList().toString());

		// Mute: the picture goes on, the voice does not.
		int voice = h.liveVoiceHeard;
		tap(sim, LiveApp.MIC_X, LiveApp.BAR_Y);
		eq("stream: the microphone button mutes", true, l.muted());
		h.liveVoicePeak = 0;
		h.micSay(FakeHost.hrmm(170));
		ticks(sim, 20);
		eq("stream: muted, nothing goes out", "0 0", (h.liveVoiceHeard - voice) + " " + h.liveVoicePeak);
		tap(sim, LiveApp.MIC_X, LiveApp.BAR_Y);
		eq("stream: and again unmutes", false, l.muted());

		// The other camera.
		tap(sim, LiveApp.FLIP_X, LiveApp.BAR_Y);
		eq("stream: the flip button turns the camera", true, l.selfie());
		tap(sim, LiveApp.FLIP_X, LiveApp.BAR_Y);

		// Music that plays goes out with the voice.
		FakeHost.tune(p.music.dir().resolve("Song.wav"), 22050, true, 6, new int[] {0, 4, 7, 12}, 0.25, 1);
		p.music.scan();
		p.music.play(0);
		h.liveVoicePeak = 0;
		voice = h.liveVoiceHeard;
		ticks(sim, 30);
		eq("stream: music that plays is heard by the viewers", true, h.liveVoiceHeard - voice >= 20 && h.liveVoicePeak > 2500);
		p.music.pause();

		// The stream stays on with the phone away.
		int frames = h.liveFramesSeen;
		sim.closePhone();
		ticks(sim, 20);
		eq("stream: putting the phone away keeps the stream on", true, l.live() && h.liveFramesSeen - frames >= 6);
		sim.openPhone();
		p.unlock();
		ticks(sim, 3);

		// What cannot be done while live.
		eq("stream: no recording while live", "Not while you are live", String.valueOf(p.recorder.start()));
		say(sim, STEVE, Protocol.LIVE_START, "title", "Steve's farm");
		ticks(sim, 3);
		l.watch(STEVE);
		ticks(sim, 3);
		eq("stream: whoever is live does not watch at the same time", "true null", l.live() + " " + h.book.lives.watching(ME));
		say(sim, STEVE, Protocol.LIVE_STOP);

		// A viewer leaves.
		say(sim, MINA, Protocol.LIVE_LEAVE);
		ticks(sim, 3);
		eq("stream: a viewer who leaves is not counted", 1, l.viewers());

		// End.
		p.goHome();
		p.launch(new LiveApp());
		ticks(sim, 2);
		tap(sim, LiveApp.END_X, LiveApp.BAR_Y);
		ticks(sim, 3);
		eq("stream: End ends it", "false false false", l.live() + " " + h.book.lives.live(ME) + " " + h.micOn);
		frames = h.liveFramesSeen;
		ticks(sim, 10);
		eq("stream: and nothing is sent after", 0, h.liveFramesSeen - frames);

		// Leaving the server ends the stream for everybody.
		h.liveAudience = false;
		ticks(sim, 45);
		eq("stream: going live again works", null, l.start("again"));
		ticks(sim, 4);
		eq("stream: live again", true, l.live() && h.book.lives.live(ME));
		h.book.leave(ME);
		eq("stream: a maker who leaves the server is live no more", false, h.book.lives.live(ME));

		// No mod on the server.
		Sim off = phone(tmp, "live-off");
		off.host.serverMod = false;
		off.phone.launch(new StreamApp());
		ticks(off, 3);
		eq("stream: a server without the mod is told apart", true, off.textDrawn("No signal"));
		eq("stream: and going live is refused", "This server does not run the mod", String.valueOf(off.phone.live.start("x")));

		// Too many streams: the server takes only so many, and the phone says what it was told.
		java.util.List<String> sent = new java.util.ArrayList<>();
		com.dynacrown.pocketphone.core.LiveBook book = new com.dynacrown.pocketphone.core.LiveBook((to, json) -> sent.add(to + " " + json), () -> 5_000L);
		for (int i = 0; i <= Protocol.LIVE_MAX; i++) book.join("p" + i, "Player" + i);
		for (int i = 0; i <= Protocol.LIVE_MAX; i++) book.handle("p" + i, Json.map("t", Protocol.LIVE_START, "title", "t" + i));
		int on = 0;
		for (int i = 0; i <= Protocol.LIVE_MAX; i++) on += book.live("p" + i) ? 1 : 0;
		String last = sent.get(sent.size() - 1);
		eq("stream: the server takes only so many streams", Protocol.LIVE_MAX + " true", on + " " + (last.startsWith("p" + Protocol.LIVE_MAX + " ") && last.contains(Protocol.LIVE_ERR)));
		Sim full = phone(tmp, "live-full");
		full.host.liveAudience = false;
		String[] others = {ALEX, STEVE, MINA, FakeHost.OLD, "x1", "x2"};
		full.host.book.lives.join("x1", "Xavier");
		full.host.book.lives.join("x2", "Xena");
		full.host.book.lives.join(FakeHost.OLD, "RedstoneRob");
		// The three that are not scripted players go straight to the server's book of streams.
		for (String o : others) full.host.book.lives.handle(o, Json.map("t", Protocol.LIVE_START, "title", ""));
		ticks(full, 3);
		StreamApp fa = new StreamApp();
		full.phone.launch(fa);
		ticks(full, 3);
		eq("stream: the list shows who is live", true, full.phone.live.lives().size() == Protocol.LIVE_MAX && full.textDrawn("Alex") && full.textDrawn("Xena"));
		fa.goLive();
		ticks(full, 4);
		eq("stream: and the phone says so when there is no room", true, !full.phone.live.live() && !full.phone.live.starting() && full.textDrawn("Too many streams"));
		eq("stream: a long list scrolls", true, full.textDrawn("Alex"));
		full.phone.scroll(Phone.W / 2, 150, -6);
		ticks(full, 2);
		eq("stream: down to the last", true, full.textDrawn("Xena"));
		// Viewers: a stream is full at some point too.
		for (int i = 0; i < Protocol.LIVE_VIEWERS + 1; i++) {
			book.join("v" + i, "Viewer" + i);
			book.handle("v" + i, Json.map("t", Protocol.LIVE_WATCH, "id", "p0"));
		}
		eq("stream: a stream has room for so many viewers", Protocol.LIVE_VIEWERS + " true", book.viewers("p0") + " " + sent.get(sent.size() - 1).contains("This stream is full"));
		book.leave("p0");
		eq("stream: when the maker leaves, the viewers are let go", "false null", book.live("p0") + " " + book.watching("v0"));
	}

	private static void watching(Path tmp) throws Exception {
		Sim sim = phone(tmp, "watch");
		Phone p = sim.phone;
		FakeHost h = sim.host;
		Live l = p.live;
		p.goHome();
		ticks(sim, 2);

		h.friendGoesLive(ALEX, "Mining for diamonds");
		ticks(sim, 4);
		eq("watch: a friend going live is known", "1 Alex Mining for diamonds", l.lives().size() + " " + l.lives().get(0).name + " " + l.lives().get(0).title);
		eq("watch: and the phone says so", "Alex is live: Mining for diamonds", p.notices.get(0).title() + ": " + p.notices.get(0).body());

		StreamApp app = new StreamApp();
		p.launch(app);
		ticks(sim, 4);
		eq("watch: the stream is in the list", true, sim.textDrawn("Alex") && sim.textDrawn("Mining for diamonds"));
		tap(sim, 40, StreamApp.LIST_TOP + 10);
		ticks(sim, 3);
		eq("watch: a tap opens it", "true alex true", (p.current() instanceof WatchApp) + " " + (ALEX.equals(l.watching()) ? "alex" : l.watching()) + " " + l.joined());
		eq("watch: the server counts me", "1 " + ALEX, h.book.lives.viewers(ALEX) + " " + h.book.lives.watching(ME));
		long played = l.played();
		long speaker = h.speakerSamples;
		ticks(sim, 100);
		eq("watch: the picture arrives", true, l.view() != null && l.framesGot() >= 30);
		int[] view = l.view();
		int lit = 0;
		for (int px : view) {
			if ((px & 0xFFFFFF) != 0) lit++;
		}
		eq("watch: and it is a picture, not black", true, lit > view.length / 2);
		eq("watch: the voice arrives and is played", true, l.played() - played > 8000 && h.speakerSamples - speaker > 8000);
		eq("watch: the screen names the maker", true, sim.textDrawn("Alex") && sim.textDrawn("LIVE"));

		// Saying something: Alex answers.
		WatchApp w = (WatchApp) p.current();
		tap(sim, 30, WatchApp.BUTTON_Y);
		p.typed("hello Alex");
		ticks(sim, 1);
		w.submit();
		ticks(sim, 60);
		eq("watch: what I write is shown to all, and the maker answers", "[Dynacrown: hello Alex, Alex: hey Dynacrown!]", l.said().stream().map(s -> s.name() + ": " + s.text()).toList().toString());
		eq("watch: on the screen too", true, sim.textDrawn("hello Alex") && sim.textDrawn("hey Dynacrown!"));
		long hearts = l.hearts();
		tap(sim, WatchApp.HEART_X, WatchApp.BUTTON_Y);
		ticks(sim, 3);
		eq("watch: the heart button sends a heart", hearts + 1, l.hearts());

		// Back leaves the stream.
		p.back();
		ticks(sim, 3);
		eq("watch: back leaves the stream", "true  0", (p.current() == app) + " " + l.watching() + " " + h.book.lives.viewers(ALEX));
		long got = l.framesGot();
		ticks(sim, 20);
		eq("watch: nothing arrives after leaving", true, l.framesGot() == got || l.framesGot() == 0);

		// The maker ends the stream while I watch.
		app.watch(ALEX);
		ticks(sim, 30);
		eq("watch: back in", true, l.joined() && p.current() instanceof WatchApp);
		h.friendGoesLive(ALEX, "");
		ticks(sim, 4);
		eq("watch: when the maker ends it, the screen says so", true, l.watching().isEmpty() && sim.textDrawn("Alex's stream has") && sim.textDrawn("Back"));
		eq("watch: and the list is empty again", 0, l.lives().size());
		tap(sim, Phone.W / 2, 144);
		eq("watch: Back goes to the list", true, p.current() == app);

		// The notification opens the stream.
		p.goHome();
		ticks(sim, 45);
		h.friendGoesLive(MINA, "");
		ticks(sim, 3);
		eq("watch: a stream without a title", "Mina_Builds is live: Tap to watch", p.notices.get(0).title() + ": " + p.notices.get(0).body());
		tap(sim, Phone.W / 2, Phone.STATUS_H + 12);
		ticks(sim, 6);
		eq("watch: a tap on the notification opens that stream", true, p.current() instanceof WatchApp && MINA.equals(l.watching()));
		// The phone goes away: watching ends, and goes on when it is taken out again.
		sim.closePhone();
		ticks(sim, 3);
		eq("watch: putting the phone away leaves the stream", " 0", l.watching() + " " + h.book.lives.viewers(MINA));
		sim.openPhone();
		p.unlock();
		ticks(sim, 4);
		eq("watch: and taking it out goes back in", MINA + " 1", l.watching() + " " + h.book.lives.viewers(MINA));
		p.shutDown();
		ticks(sim, 2);
		eq("watch: leaving the world leaves the stream", "", l.watching());

		// Junk from a viewer does no harm.
		say(sim, STEVE, Protocol.LIVE_WATCH, "id", "nobody");
		say(sim, STEVE, Protocol.LIVE_FRAME, "d", "AAAA");
		say(sim, STEVE, Protocol.LIVE_HEART);
		say(sim, STEVE, Protocol.LIVE_SAY, "text", "x".repeat(500));
		ticks(sim, 2);
		eq("watch: what is not allowed is ignored by the server", true, h.book.lives.live(MINA) && !h.book.lives.live(STEVE));
	}
}
