package com.dynacrown.pocketphone.preview;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import javax.imageio.ImageIO;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Store;
import com.dynacrown.pocketphone.phone.Wallpaper;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.apps.BrickApp;
import com.dynacrown.pocketphone.phone.apps.Catalog;
import com.dynacrown.pocketphone.phone.Bluetooth;
import com.dynacrown.pocketphone.phone.apps.BluetoothApp;
import com.dynacrown.pocketphone.phone.apps.BrewApp;
import com.dynacrown.pocketphone.phone.apps.BtDeviceApp;
import com.dynacrown.pocketphone.phone.apps.BtPickApp;
import com.dynacrown.pocketphone.phone.apps.PasscodeApp;
import com.dynacrown.pocketphone.phone.apps.TicTacApp;
import com.dynacrown.pocketphone.phone.apps.ChunkApp;
import com.dynacrown.pocketphone.phone.apps.ConvertApp;
import com.dynacrown.pocketphone.phone.apps.DeathApp;
import com.dynacrown.pocketphone.phone.apps.DepthApp;
import com.dynacrown.pocketphone.phone.apps.DiceApp;
import com.dynacrown.pocketphone.phone.apps.DropApp;
import com.dynacrown.pocketphone.phone.apps.GlideApp;
import com.dynacrown.pocketphone.phone.apps.PaintApp;
import com.dynacrown.pocketphone.phone.apps.StoreListApp;
import com.dynacrown.pocketphone.phone.apps.StoreSoonApp;
import com.dynacrown.pocketphone.phone.apps.SweeperApp;
import com.dynacrown.pocketphone.phone.apps.TimersApp;
import com.dynacrown.pocketphone.phone.apps.XpApp;
import com.dynacrown.pocketphone.phone.apps.DashApp;
import com.dynacrown.pocketphone.phone.apps.LightApp;
import com.dynacrown.pocketphone.phone.apps.MergeApp;
import com.dynacrown.pocketphone.phone.apps.RadarApp;
import com.dynacrown.pocketphone.phone.apps.SnakeApp;
import com.dynacrown.pocketphone.phone.apps.StoreApp;
import com.dynacrown.pocketphone.phone.apps.StoreItemApp;
import com.dynacrown.pocketphone.phone.apps.TorchApp;
import com.dynacrown.pocketphone.phone.apps.TokApp;
import com.dynacrown.pocketphone.phone.apps.TokCommentsApp;
import com.dynacrown.pocketphone.phone.apps.TokPostApp;
import com.dynacrown.pocketphone.phone.apps.TokShareApp;
import com.dynacrown.pocketphone.phone.apps.TrackerApp;
import com.dynacrown.pocketphone.phone.apps.VideoApp;
import com.dynacrown.pocketphone.phone.apps.MunchApp;
import com.dynacrown.pocketphone.phone.apps.ScreenTimeApp;
import com.dynacrown.pocketphone.phone.apps.CalcApp;
import com.dynacrown.pocketphone.phone.apps.CameraApp;
import com.dynacrown.pocketphone.phone.apps.ChatApp;
import com.dynacrown.pocketphone.phone.apps.ClockApp;
import com.dynacrown.pocketphone.phone.apps.ComposeApp;
import com.dynacrown.pocketphone.phone.apps.ContactsApp;
import com.dynacrown.pocketphone.phone.apps.DynaBookApp;
import com.dynacrown.pocketphone.phone.apps.GalleryApp;
import com.dynacrown.pocketphone.phone.apps.GpsApp;
import com.dynacrown.pocketphone.phone.apps.GptApp;
import com.dynacrown.pocketphone.phone.apps.GptChatsApp;
import com.dynacrown.pocketphone.phone.apps.GptSetupApp;
import com.dynacrown.pocketphone.phone.apps.MessagesApp;
import com.dynacrown.pocketphone.phone.apps.NoteApp;
import com.dynacrown.pocketphone.phone.apps.NotesApp;
import com.dynacrown.pocketphone.phone.apps.PostApp;
import com.dynacrown.pocketphone.phone.apps.SettingsApp;
import com.dynacrown.pocketphone.phone.apps.WeatherApp;

/** Renders every screen of the phone to PNG files and one overview sheet. */
public final class Shots {
	private static final int SCALE = 3;
	private static final List<BufferedImage> IMAGES = new ArrayList<>();
	private static final List<String> LABELS = new ArrayList<>();
	private static Path out;
	private static int maxRects;
	private static String maxRectsAt = "";

	public static void main(String[] args) throws IOException {
		out = Path.of(args.length > 0 ? args[0] : "preview/out");
		Path data = out.resolve("data-shots");
		deleteTree(data);
		Files.createDirectories(out);

		Sim sim = new Sim(data, SCALE);
		sim.host.moving = false;
		// The moving wallpapers depend on the second of the minute: fix it, so the pictures come out the same each time.
		long real = System.currentTimeMillis();
		sim.host.manualNow = real - real % 60_000 + 60_000 + 21_300;
		Phone p = sim.phone;
		Store s = p.store;

		sim.demoData();

		sim.openPhone();
		sim.tick();
		shot(sim, "01-lock", "Lock screen");
		p.unlock();
		shot(sim, "02-home", "Home screen");

		open(sim, new DynaBookApp(0));
		settle(sim);
		shot(sim, "20-dynabook-feed", "DynaBook: feed");
		open(sim, new PostApp(2));
		settle(sim);
		shot(sim, "21-dynabook-post", "DynaBook: post and comments");
		open(sim, new DynaBookApp(1));
		shot(sim, "22-dynabook-friends", "DynaBook: friends");
		open(sim, new DynaBookApp(2));
		settle(sim);
		shot(sim, "23-dynabook-me", "DynaBook: your profile");
		open(sim, new ComposeApp(sim.host.photos().get(0)));
		p.typed("Exploring the new world today");
		shot(sim, "24-dynabook-compose", "DynaBook: new post");

		open(sim, new MessagesApp());
		shot(sim, "03-messages", "Messages");
		open(sim, new ChatApp(FakeHost.ALEX));
		p.typed("on my way");
		shot(sim, "04-chat", "Chat with a player");
		open(sim, new ContactsApp());
		shot(sim, "05-contacts", "Contacts");
		open(sim, new GpsApp());
		shot(sim, "06-gps", "GPS and waypoints");
		open(sim, new com.dynacrown.pocketphone.phone.apps.WaypointApp(s.waypoints("preview").get(1), false));
		shot(sim, "07-waypoint", "Waypoint");
		open(sim, new NotesApp());
		shot(sim, "08-notes", "Notes");
		open(sim, new NoteApp(s.notes.get(0)));
		shot(sim, "09-note", "Writing a note");
		p.goHome();
		CalcApp calc = new CalcApp();
		p.launch(calc);
		p.typed("128*64");
		p.key(Key.ENTER);
		shot(sim, "10-calculator", "Calculator");
		open(sim, new ClockApp());
		shot(sim, "11-clock", "Clock");
		open(sim, new WeatherApp());
		shot(sim, "12-weather", "Weather");
		sim.host.thunder = true;
		sim.host.clock += 13000;
		shot(sim, "13-weather-storm", "Weather: storm at night");
		sim.host.thunder = false;
		sim.host.clock -= 13000;
		open(sim, new CameraApp());
		shot(sim, "14-camera", "Camera");
		open(sim, new GalleryApp());
		shot(sim, "15-photos", "Photos");
		open(sim, new SettingsApp());
		shot(sim, "16-settings", "Settings");
		p.goHome();
		s.wallpaper = 1;
		s.accent = 4;
		sim.host.incoming(FakeHost.STEVE, "found a stronghold!!");
		for (int i = 0; i < 3; i++) sim.tick();
		shot(sim, "17-home-sunset", "Other wallpaper, new message");
		s.accent = 0;
		for (int i = 0; i < 90; i++) sim.tick();
		s.wallpaper = 6;
		shot(sim, "18-home-warp", "3D wallpaper: Warp");
		s.wallpaper = 8;
		shot(sim, "19-home-tunnel", "3D wallpaper: Tunnel");
		s.wallpaper = Wallpaper.DEFAULT;
		p.key(Key.RIGHT);
		for (int i = 0; i < 40; i++) {
			sim.host.manualNow += 16;
			sim.render(-100, -100);
		}
		sim.host.manualNow -= 40 * 16;
		shot(sim, "29-home-games", "Second page: games");
		p.key(Key.LEFT);
		open(sim, new ScreenTimeApp());
		shot(sim, "30-screen-time", "Screen Time");
		s.usage.nextLimit();
		s.usage.nextLimit();
		s.usage.nextLimit();
		p.scroll(60, 100, -5);
		shot(sim, "31-screen-time-limit", "Screen Time: apps and daily limit");
		s.usage.limitMinutes = 0;

		// The games, a few seconds into play.
		BrickApp bricks = new BrickApp();
		open(sim, bricks);
		shot(sim, "25-bricks-ready", "Brick Breaker: ready");
		GameBot.playBricks(sim, bricks, 14, 2);
		shot(sim, "26-bricks", "Brick Breaker");
		MunchApp munch = new MunchApp(5);
		open(sim, munch);
		shot(sim, "27-munch-ready", "Munch: ready");
		p.key(Key.A);
		GameBot.run(sim, 1.25);
		p.key(Key.W);
		GameBot.run(sim, 1.3);
		shot(sim, "28-munch", "Munch");

		// The camera films the world behind the phone.
		CameraApp cam = new CameraApp();
		open(sim, cam);
		cam.videoMode(true);
		shot(sim, "32-camera-video", "Camera: video");
		sim.host.moving = true;
		cam.shutter();
		for (int i = 0; i < 74; i++) sim.tick();
		shot(sim, "33-camera-filming", "Camera: filming");
		cam.shutter();
		sim.host.manualNow += 4000;
		cam.shutter();
		for (int i = 0; i < 120; i++) sim.tick();
		cam.shutter();
		sim.host.moving = false;
		for (int i = 0; i < 90; i++) sim.tick();
		open(sim, new GalleryApp(true));
		shot(sim, "34-videos", "Photos: videos");
		List<String> clips = Clip.list(Clip.dir(sim.host));
		open(sim, new VideoApp(clips.get(clips.size() - 1)));
		sim.render(-100, -100);
		sim.host.manualNow += 2300;
		shot(sim, "35-video", "Watching a video");

		// DynaBank and the Shop.
		open(sim, new com.dynacrown.pocketphone.phone.apps.BankApp());
		settle(sim);
		shot(sim, "36-bank", "DynaBank");
		com.dynacrown.pocketphone.phone.apps.BankMoveApp payIn = new com.dynacrown.pocketphone.phone.apps.BankMoveApp(com.dynacrown.pocketphone.phone.apps.BankMoveApp.PAY_IN, null, null);
		p.launch(payIn);
		settle(sim);
		payIn.set(8, 20);
		shot(sim, "37-bank-pay-in", "DynaBank: paying in");
		com.dynacrown.pocketphone.phone.apps.ShopApp shop = new com.dynacrown.pocketphone.phone.apps.ShopApp();
		open(sim, shop);
		settle(sim);
		shot(sim, "38-shop", "Shop");
		if (!shop.shown().isEmpty()) {
			p.launch(new com.dynacrown.pocketphone.phone.apps.ShopLotApp(shop.shown().get(0).id()));
			settle(sim);
			shot(sim, "39-shop-offer", "Shop: an offer");
			p.back();
		}
		com.dynacrown.pocketphone.phone.apps.ShopSellApp sell = new com.dynacrown.pocketphone.phone.apps.ShopSellApp();
		p.launch(sell);
		settle(sim);
		shot(sim, "39a-shop-sell", "Shop: what to sell");
		if (!p.bank.slots().isEmpty()) {
			sell.choose(p.bank.slots().get(2));
			sell.price(1, 20, 0);
			shot(sim, "39b-shop-price", "Shop: the price");
		}

		// DynaAPP Store.
		open(sim, new StoreApp());
		shot(sim, "40-store", "DynaAPP Store");
		Catalog.Item dash = Catalog.find(Catalog.DASH);
		p.installer.start(dash.id(), dash.sizeKb(), sim.host.manualNow);
		for (String id : new String[] {Catalog.RADAR, Catalog.TRACKER}) s.install(id);
		sim.host.manualNow += 1700;
		shot(sim, "41-store-download", "Store: downloading");
		open(sim, new StoreItemApp(Catalog.find(Catalog.RADAR)));
		shot(sim, "42-store-item", "Store: an app's page");
		sim.host.manualNow += 5000;
		sim.tick();
		for (Catalog.Item i : Catalog.ITEMS) s.install(i.id());
		for (int i = 0; i < 90; i++) sim.tick();
		p.goHome();
		p.key(Key.RIGHT);
		for (int i = 0; i < 40; i++) {
			sim.host.manualNow += 16;
			sim.render(-100, -100);
		}
		shot(sim, "43-home-apps", "Second page with store apps");
		p.key(Key.LEFT);
		open(sim, new RadarApp());
		shot(sim, "44-radar", "Mob Checker");
		sim.host.lurk();
		for (int i = 0; i < 100; i++) sim.tick();
		shot(sim, "45-radar-danger", "Mob Checker: danger");
		for (int i = 0; i < 400; i++) sim.tick();
		TrackerApp tracker = new TrackerApp();
		open(sim, tracker);
		shot(sim, "46-tracker", "Mob Tracker");
		List<TrackerApp.Kind> kinds = TrackerApp.kinds(sim.host, TrackerApp.RANGE);
		tracker.track(kinds.get(Math.min(2, kinds.size() - 1)));
		shot(sim, "47-tracker-arrow", "Mob Tracker: following");
		open(sim, new LightApp());
		shot(sim, "48-light", "Light Meter");
		open(sim, new TorchApp());
		shot(sim, "49-torch", "Torch");
		MergeApp merge = new MergeApp(11);
		open(sim, merge);
		merge.set(1, 2, 3, 4,  0, 1, 5, 6,  0, 0, 2, 7,  0, 0, 1, 8);
		shot(sim, "50-merge", "Ore Merge");
		SnakeApp snake = new SnakeApp(6);
		open(sim, snake);
		sim.render(-100, -100);
		p.key(Key.SPACE);
		GameBot.run(sim, 0.9);
		p.key(Key.UP);
		GameBot.run(sim, 0.6);
		shot(sim, "51-snake", "Snake");
		p.key(Key.S);
		window(sim, "e3-game-full-screen");
		p.key(Key.S);
		DashApp runner = new DashApp(9);
		open(sim, runner);
		shot(sim, "52-dash-ready", "Danger Dash: ready");
		p.key(Key.SPACE);
		GameBot.run(sim, 2.2);
		shot(sim, "53-dash", "Danger Dash");
		// ChatGPT. The pictures are made without a network, against the preview's stand-in server;
		// what stands in the answer bubble says so. In the game the answers come from OpenAI.
		GptTestServer gpt = new GptTestServer();
		gpt.model = "gpt-5.4-mini";
		p.assistant.transport(gpt);
		open(sim, new StoreItemApp(Catalog.find(Catalog.CHATGPT)));
		shot(sim, "60-chatgpt-store", "ChatGPT in the store: coming soon");
		open(sim, new GptApp());
		if (!p.assistant.configured()) shot(sim, "61-chatgpt-setup", "ChatGPT: no server yet");
		GptSetupApp gptSetup = new GptSetupApp();
		p.launch(gptSetup);
		gptSetup.address().set(GptTestServer.URL);
		gptSetup.code().set(GptTestServer.CODE);
		shot(sim, "62-chatgpt-server", "ChatGPT: server settings");
		gptSetup.connect();
		wait(sim);
		shot(sim, "63-chatgpt-new", "ChatGPT: new chat");
		gpt.answer = q -> "This is **sample text** from the preview's test server, not a real answer. It shows how a reply looks:\n\n1. Long lines wrap inside the bubble.\n2. Lists keep their numbers.\n\nIn the game the answer comes from OpenAI.";
		gpt.hold = true;
		p.typed("How do I find diamonds?");
		p.key(Key.ENTER);
		sim.host.manualNow += 7000;
		shot(sim, "64-chatgpt-thinking", "ChatGPT: waiting for the answer");
		gpt.hold = false;
		wait(sim);
		p.typed("And how deep?");
		shot(sim, "65-chatgpt-chat", "ChatGPT: a conversation (sample text)");
		p.key(Key.ENTER);
		wait(sim);
		for (int i = 0; i < 13; i++) p.key(Key.BACKSPACE);
		gpt.failCode = "rate_limited";
		gpt.failStatus = 429;
		gpt.failMessage = "Slow down: 6 messages a minute. Try again in 20 s.";
		p.typed("Best enchantments for a sword?");
		p.key(Key.ENTER);
		wait(sim);
		shot(sim, "66-chatgpt-error", "ChatGPT: a failed question");
		p.assistant.dismissFailure();
		((GptApp) p.current()).onAction2();
		shot(sim, "67-chatgpt-menu", "ChatGPT: menu");
		((GptApp) p.current()).onAction2();
		p.assistant.newChat();
		gpt.answer = q -> "Sample text from the preview's test server.";
		p.typed("Explain redstone repeaters");
		p.key(Key.ENTER);
		wait(sim);
		p.launch(new GptChatsApp());
		wait(sim);
		shot(sim, "68-chatgpt-chats", "ChatGPT: chats");
		gpt.ready = false;
		p.assistant.reset();
		open(sim, new GptApp());
		wait(sim);
		shot(sim, "69-chatgpt-no-key", "ChatGPT: server without a key");
		gpt.trouble = "down";
		p.assistant.reset();
		open(sim, new GptApp());
		wait(sim);
		shot(sim, "70-chatgpt-offline", "ChatGPT: server not reachable");
		hundred(sim);
		link(sim);
		tok(sim);
		calls(sim);
		cloud(sim);
		media(sim);
		p.goHome();

		// The whole preview: the phone held up in the world.
		s.wallpaper = Wallpaper.DEFAULT;
		ImageIO.write(sim.wide(-100, -100, 448), "png", out.resolve("stage.png").toFile());
		open(sim, new CameraApp());
		for (int i = 0; i < 4; i++) sim.tick();
		ImageIO.write(sim.wide(-100, -100, 448), "png", out.resolve("stage-camera.png").toFile());
		sim.host.manualNow = -1;

		sheet();
		deleteTree(data);
		System.out.println("screens: " + IMAGES.size() + ", most rectangles in one frame: " + maxRects + " (" + maxRectsAt + ")");
	}

	/** Lets requested photos and comments arrive. */
	private static void settle(Sim sim) {
		for (int i = 0; i < 40; i++) {
			sim.render(-100, -100);
			sim.tick();
		}
	}

	/** Lets the ChatGPT app's requests come back. */
	/** DynaTok: the videos, comments, sharing, posting, and a link in a chat. */
	private static void tok(Sim sim) throws IOException {
		Phone p = sim.phone;
		for (int i = 0; i < 400; i++) sim.tick();
		StoreApp store = new StoreApp();
		open(sim, store);
		store.showFilter(3);
		shot(sim, "a0-store-social", "Store: Social");
		p.store.install(Catalog.TOK);
		TokApp app = new TokApp();
		open(sim, app);
		settle(sim);
		for (int i = 0; i < 31; i++) {
			sim.host.manualNow += 100;
			sim.render(-100, -100);
		}
		shot(sim, "a1-tok", "DynaTok: a video");
		app.like();
		app.step(1);
		app.step(1);
		settle(sim);
		for (int i = 0; i < 24; i++) {
			sim.host.manualNow += 100;
			sim.render(-100, -100);
		}
		shot(sim, "a2-tok-next", "DynaTok: further down");
		p.launch(new TokCommentsApp(2));
		settle(sim);
		shot(sim, "a3-tok-comments", "DynaTok: comments");
		p.back();
		TokShareApp share = new TokShareApp(2);
		p.launch(share);
		shot(sim, "a4-tok-share", "DynaTok: send or copy the link");
		share.sendTo(FakeHost.ALEX);
		for (int i = 0; i < 400; i++) sim.tick();
		p.back();
		List<String> clips = Clip.list(Clip.dir(sim.host));
		if (!clips.isEmpty()) {
			TokPostApp post = new TokPostApp();
			p.launch(post);
			post.caption("Look what I found");
			shot(sim, "a5-tok-post", "DynaTok: post a video");
			post.post();
			for (int i = 0; i < 400; i++) {
				sim.host.manualNow += 50;
				sim.tick();
				sim.render(-100, -100);
			}
			for (int i = 0; i < 8; i++) {
				sim.host.manualNow += 100;
				sim.render(-100, -100);
			}
			shot(sim, "a6-tok-mine", "DynaTok: my video, liked");
		}
		for (int i = 0; i < 400; i++) sim.tick();
		sim.host.friendSendsVideo();
		for (int i = 0; i < 3; i++) sim.tick();
		open(sim, new ChatApp(FakeHost.STEVE));
		for (int i = 0; i < 400; i++) sim.tick();
		shot(sim, "a7-tok-link", "A video link in a chat");
		p.goHome();
	}

	private static void run(Sim sim, int n) {
		for (int i = 0; i < n; i++) {
			if (sim.host.manualNow >= 0) sim.host.manualNow += 50;
			sim.tick();
			sim.render(-100, -100);
		}
	}

	/** The Phone app and calls. */
	private static void calls(Sim sim) throws IOException {
		Phone p = sim.phone;
		p.goHome();
		run(sim, 400);
		com.dynacrown.pocketphone.phone.apps.PhoneApp app = new com.dynacrown.pocketphone.phone.apps.PhoneApp();
		p.launch(app);
		app.tab(true);
		shot(sim, "b0-phone-people", "Phone: who to call");
		app.call(FakeHost.STEVE, "Steve", false);
		run(sim, 12);
		shot(sim, "b1-call-out", "Calling Steve");
		run(sim, 50 + 20 * 83);
		shot(sim, "b2-call-voice", "A voice call");
		p.calls.hangUp();
		run(sim, 60);
		sim.host.friendCalls(FakeHost.ALEX, true);
		run(sim, 6);
		shot(sim, "b3-call-in", "Alex video-calls");
		p.calls.accept();
		run(sim, 20 * 47);
		shot(sim, "b4-call-video", "A video call");
		p.calls.flip();
		p.calls.toggleMute();
		run(sim, 30);
		shot(sim, "b5-call-video-back", "Video call: back camera, muted");
		// The S key: the call in the pocket, and as large as the window.
		p.calls.toggleMute();
		sim.closePhone();
		run(sim, 30);
		window(sim, "e0-call-in-the-pocket");
		sim.key(Key.S);
		run(sim, 6);
		window(sim, "e1-call-full-screen");
		sim.key(Key.S);
		run(sim, 6);
		sim.openPhone();
		if (p.locked()) p.unlock();
		run(sim, 2);
		window(sim, "e2-call-small");
		sim.host.friendHangsUp();
		run(sim, 80);
		// Walking and talking: a call that rings, a voice call and a recording, all with the phone away.
		sim.closePhone();
		sim.host.friendCalls(FakeHost.ALEX, false);
		run(sim, 8);
		window(sim, "f0-pocket-ringing");
		sim.key(Key.Y);
		run(sim, 20 * 83);
		window(sim, "f1-pocket-voice-call");
		sim.key(Key.U);
		run(sim, 80);
		boolean room = sim.host.quietRoom;
		sim.host.quietRoom = true;
		sim.key(Key.J);
		run(sim, 20 * 12);
		sim.host.micSay(FakeHost.hrmm(170));
		run(sim, 6);
		window(sim, "f2-pocket-recording");
		sim.key(Key.J);
		run(sim, 4);
		sim.host.quietRoom = room;
		sim.openPhone();
		if (p.locked()) p.unlock();
		run(sim, 2);
		p.goHome();
		sim.host.friendCalls(FakeHost.MINA, false);
		run(sim, 700);
		run(sim, 400);
		shot(sim, "b6-home-missed", "Home: a missed call");
		app = new com.dynacrown.pocketphone.phone.apps.PhoneApp();
		p.launch(app);
		app.tab(false);
		shot(sim, "b7-phone-recents", "Phone: recent calls");
		p.goHome();
	}

	/** Music, the Voice Recorder, Stream and DynaLock. */
	private static void media(Sim sim) throws IOException {
		Phone p = sim.phone;
		FakeHost h = sim.host;
		p.goHome();
		run(sim, 100);
		h.demoSongs();
		p.music.scan();
		open(sim, new com.dynacrown.pocketphone.phone.apps.MusicApp());
		run(sim, 50);
		shot(sim, "d0-music", "Music: your own files");
		p.music.play(0);
		run(sim, 130);
		p.launch(new com.dynacrown.pocketphone.phone.apps.MusicPlayApp());
		run(sim, 4);
		shot(sim, "d1-music-playing", "Music: a song plays");
		p.music.pause();
		p.goHome();

		h.quietRoom = true;
		com.dynacrown.pocketphone.phone.apps.RecorderApp rec = new com.dynacrown.pocketphone.phone.apps.RecorderApp();
		open(sim, rec);
		for (int take = 0; take < 3; take++) {
			rec.toggle();
			for (int i = 0; i < 50 + take * 35; i++) {
				if (i % 16 == 3) h.micSay(FakeHost.hrmm(150 + 40 * (i % 3)));
				run(sim, 1);
			}
			if (take == 2) shot(sim, "d2-recorder", "Voice Recorder: recording");
			rec.toggle();
			run(sim, 4);
		}
		run(sim, 80);
		shot(sim, "d3-recorder-takes", "Voice Recorder: the takes");
		p.goHome();

		com.dynacrown.pocketphone.phone.apps.StreamApp stream = new com.dynacrown.pocketphone.phone.apps.StreamApp();
		open(sim, stream);
		h.friendGoesLive(FakeHost.ALEX, "Building my base");
		run(sim, 100);
		shot(sim, "d4-stream", "Stream: who is live");
		stream.watch(FakeHost.ALEX);
		run(sim, 70);
		shot(sim, "d5-stream-watching", "Stream: watching Alex");
		p.back();
		run(sim, 5);
		h.friendGoesLive(FakeHost.ALEX, "");
		run(sim, 100);
		p.live.clearNote();
		stream.title("Mining trip");
		stream.goLive();
		run(sim, 260);
		shot(sim, "d6-stream-live", "Stream: you are live");
		p.live.stop();
		run(sim, 100);
		p.live.clearNote();
		p.goHome();

		h.use(FakeHost.ME, "door", true);
		run(sim, 5);
		h.use(FakeHost.ME, "chest", true);
		run(sim, 100);
		open(sim, new com.dynacrown.pocketphone.phone.apps.LockApp());
		run(sim, 3);
		shot(sim, "d7-dynalock", "DynaLock: your locks");
		if (!p.locks.locks().isEmpty()) {
			long id = p.locks.locks().get(0).id;
			for (com.dynacrown.pocketphone.phone.Locks.Lock l : p.locks.locks()) if (l.swings) id = l.id;
			com.dynacrown.pocketphone.phone.apps.LockItemApp item = new com.dynacrown.pocketphone.phone.apps.LockItemApp(id);
			p.launch(item);
			run(sim, 3);
			shot(sim, "d8-dynalock-door", "DynaLock: a locked door");
			item.seconds(30);
			item.open();
			run(sim, 6);
			shot(sim, "d9-dynalock-open", "DynaLock: open for 30 seconds");
			item.shut();
			run(sim, 6);
		}
		p.goHome();
	}

	/** Dyna Cloud: a new phone signs in, and whose face shows where. */
	private static void cloud(Sim sim) throws IOException {
		Path dir = Files.createTempDirectory("pocketphone-cloud");
		Sim fresh = new Sim(dir, sim.scale, true);
		fresh.host.manualNow = sim.host.manualNow;
		fresh.host.moving = false;
		fresh.openPhone();
		fresh.phone.unlock();
		run(fresh, 3);
		Phone q = fresh.phone;
		shot(fresh, "b8-cloud-new", "Dyna Cloud: a new phone");
		q.typed("lava-bucket9");
		q.key(Key.ENTER);
		q.typed("lava-bucket");
		shot(fresh, "b9-cloud-typing", "Dyna Cloud: the password");
		q.typed("9");
		q.key(Key.ENTER);
		run(fresh, 20);
		q.launch(new com.dynacrown.pocketphone.phone.apps.CloudAccountApp());
		run(fresh, 3);
		shot(fresh, "c0-cloud-account", "Dyna Cloud: signed in");
		q.cloud.signOut();
		run(fresh, 5);
		fresh.host.manualNow += 3000;
		q.typed("not-my-password");
		q.key(Key.ENTER);
		run(fresh, 10);
		shot(fresh, "c1-cloud-wrong", "Dyna Cloud: wrong password");
		deleteTree(dir);

		Phone p = sim.phone;
		open(sim, new com.dynacrown.pocketphone.phone.apps.DynaBookApp());
		run(sim, 30);
		shot(sim, "c2-faces-dynabook", "Skin faces in DynaBook");
		open(sim, new com.dynacrown.pocketphone.phone.apps.MessagesApp());
		run(sim, 30);
		shot(sim, "c3-faces-messages", "Skin faces in Messages");
		p.goHome();
	}

	/** The passcode and Bluetooth. */
	private static void link(Sim sim) throws IOException {
		Phone p = sim.phone;
		p.goHome();
		SettingsApp settings = new SettingsApp();
		open(sim, settings);
		for (int i = 0; i < 60; i++) {
			p.scroll(60, 120, -1);
			sim.render(-100, -100);
		}
		for (int i = 0; i < 60; i++) sim.render(-100, -100);
		shot(sim, "92-settings-more", "Settings: Bluetooth and passcode");
		PasscodeApp code = new PasscodeApp(PasscodeApp.Mode.SET);
		open(sim, code);
		p.typed("12");
		shot(sim, "93-passcode", "Choosing a passcode");
		p.typed("34");
		p.typed("1234");
		for (int i = 0; i < 400; i++) sim.tick();
		sim.closePhone();
		sim.openPhone();
		p.unlock();
		p.typed("1");
		shot(sim, "94-lock-pad", "The phone asks for the passcode");
		p.typed("999");
		shot(sim, "95-lock-wrong", "A wrong passcode");
		p.typed("1234");
		p.store.clearPasscode();
		for (int i = 0; i < 400; i++) sim.tick();

		p.goHome();
		open(sim, new BluetoothApp());
		shot(sim, "96-bluetooth-off", "Bluetooth: off");
		p.bluetooth.setOn(true);
		shot(sim, "97-bluetooth", "Bluetooth: phones in reach");
		p.bluetooth.pair(FakeHost.ALEX);
		for (int i = 0; i < 400; i++) sim.tick();
		p.onPacket(com.dynacrown.pocketphone.core.Json.write(com.dynacrown.pocketphone.core.Json.map("t", "bt.pair", "f", FakeHost.STEVE, "name", "Steve")));
		for (int i = 0; i < 400; i++) sim.tick();
		shot(sim, "98-bluetooth-paired", "Bluetooth: paired, a request, a photo that arrived");
		p.bluetooth.decline(FakeHost.STEVE);
		open(sim, new BtDeviceApp(FakeHost.ALEX));
		p.launch(new BtPickApp(FakeHost.ALEX, Bluetooth.Kind.PHOTO));
		shot(sim, "99-bt-pick", "Bluetooth: choosing a photo to send");
		p.back();
		List<String> clips = Clip.list(Clip.dir(sim.host));
		if (!clips.isEmpty()) {
			p.bluetooth.send(FakeHost.ALEX, Bluetooth.Kind.VIDEO, clips.get(0));
			sim.tick();
		}
		shot(sim, "9a-bt-device", "Bluetooth: a paired phone");
		for (int i = 0; i < 400; i++) sim.tick();
		p.bluetooth.invite(FakeHost.ALEX);
		open(sim, new TicTacApp());
		for (int i = 0; i < 30; i++) sim.tick();
		for (int cell : new int[] {0, 8, 6}) {
			p.bluetooth.move(cell);
			for (int i = 0; i < 25; i++) sim.tick();
		}
		shot(sim, "9b-three-in-a-row", "Three in a Row over Bluetooth");
		p.bluetooth.move(7);
		for (int i = 0; i < 25; i++) sim.tick();
		shot(sim, "9c-three-end", "Three in a Row: the end");
		// The other games for two.
		p.bluetooth.quitGame();
		p.bluetooth.seed(3);
		p.goHome();
		p.launch(new com.dynacrown.pocketphone.phone.apps.BtDeviceApp(FakeHost.ALEX));
		p.launch(new com.dynacrown.pocketphone.phone.apps.BtGamesApp(FakeHost.ALEX));
		shot(sim, "9d-games", "Games for two over Bluetooth");
		p.bluetooth.invite(FakeHost.ALEX, com.dynacrown.pocketphone.phone.Games.FOUR);
		open(sim, com.dynacrown.pocketphone.phone.apps.BoardGameApp.of(com.dynacrown.pocketphone.phone.Games.FOUR));
		for (int i = 0; i < 30; i++) sim.tick();
		for (int col : new int[] {2, 4, 2, 5, 1, 4, 4}) {
			p.bluetooth.move(col);
			for (int i = 0; i < 25; i++) sim.tick();
		}
		shot(sim, "9e-four-in-a-row", "Four in a Row over Bluetooth");
		p.bluetooth.quitGame();
		// The clock stands still for these pictures, and the server counts packets by the second: a new second.
		if (sim.host.manualNow >= 0) sim.host.manualNow += 5000;
		p.bluetooth.invite(FakeHost.ALEX, com.dynacrown.pocketphone.phone.Games.SEA);
		open(sim, com.dynacrown.pocketphone.phone.apps.BoardGameApp.of(com.dynacrown.pocketphone.phone.Games.SEA));
		for (int i = 0; i < 30; i++) sim.tick();
		for (int cell : new int[] {14, 3, 21, 20, 28, 9, 22, 33, 15}) {
			p.bluetooth.move(cell);
			for (int i = 0; i < 40; i++) sim.tick();
		}
		shot(sim, "9f-sea-battle", "Sea Battle over Bluetooth");
		p.bluetooth.quitGame();
		// Phone Pong: the clock is moved by hand here, a twentieth of a second with every tick, so that the ball flies.
		if (sim.host.manualNow >= 0) sim.host.manualNow += 5000;
		p.bluetooth.invite(FakeHost.ALEX, com.dynacrown.pocketphone.phone.Games.PONG);
		open(sim, com.dynacrown.pocketphone.phone.apps.BoardGameApp.of(com.dynacrown.pocketphone.phone.Games.PONG));
		for (int i = 0; i < 30; i++) sim.tick();
		com.dynacrown.pocketphone.phone.Bluetooth.Game pongGame = p.bluetooth.game();
		for (int i = 0; i < 187 && pongGame != null && pongGame.pong != null; i++) {
			if (sim.host.manualNow >= 0) sim.host.manualNow += 50;
			if (!pongGame.pong.waiting()) pongGame.pong.movePad(pongGame.pong.ballX(sim.host.manualNow) + 7);
			sim.tick();
		}
		shot(sim, "9g-phone-pong", "Phone Pong over Bluetooth");
		p.bluetooth.quitGame();
		p.goHome();
		p.bluetooth.setOn(false);
	}

	/** The list of a hundred apps and the apps added for it. */
	private static void hundred(Sim sim) throws IOException {
		Phone p = sim.phone;
		sim.host.dim = "minecraft:overworld";
		sim.host.px = 128.5;
		sim.host.py = -58.4;
		sim.host.pz = -342.5;
		p.goHome();
		// A death first, and then a wait: its notice lies over the top of the screen for a while.
		p.store.install(Catalog.DEATHS);
		sim.host.hp = 0;
		sim.tick();
		sim.host.hp = 20;
		for (int i = 0; i < 400; i++) sim.tick();
		open(sim, new StoreApp());
		shot(sim, "71-store-all", "Store: the way to all 100");
		StoreListApp all = new StoreListApp();
		open(sim, all);
		shot(sim, "72-all-apps", "All 100 apps");
		all.showFilter(2);
		shot(sim, "73-all-coming", "All apps: coming");
		open(sim, new StoreSoonApp(Catalog.PLAN.get(46)));
		shot(sim, "74-soon", "A planned app");
		open(sim, new StoreSoonApp(Catalog.PLAN.get(3)));
		shot(sim, "75-builtin", "An app every phone has");
		open(sim, new StoreItemApp(Catalog.find(Catalog.DROP)));
		shot(sim, "76-store-drop", "Block Drop in the store");

		DiceApp dice = new DiceApp(new Random(4));
		open(sim, dice);
		dice.choose(1, 3);
		dice.roll();
		dice.flip();
		dice.roll();
		shot(sim, "77-dice", "Dice & Coin");
		XpApp xp = new XpApp();
		open(sim, xp);
		xp.set(12, 30);
		shot(sim, "78-xp", "XP Calculator");
		open(sim, new DepthApp());
		shot(sim, "79-depth", "Depth Gauge");
		ConvertApp conv = new ConvertApp();
		open(sim, conv);
		p.typed("1234");
		shot(sim, "80-convert", "Converter: items");
		conv.showTab(1);
		shot(sim, "81-portal", "Converter: portal");
		open(sim, new TimersApp());
		p.timers.start(p, "Bees come out", 120);
		p.timers.start(p, "Baby grows up", 1200);
		long clock = sim.host.manualNow;
		sim.host.manualNow = sim.host.nowMillis() + 47_000;
		shot(sim, "82-timers", "Farm Timers");
		sim.host.manualNow = clock;
		BrewApp brew = new BrewApp();
		open(sim, brew);
		shot(sim, "83-brew", "Brewing Guide");
		brew.show(BrewApp.find("Invisibility"));
		shot(sim, "84-potion", "Brewing Guide: a potion");
		ChunkApp chunks = new ChunkApp();
		open(sim, chunks);
		shot(sim, "85-chunk", "Chunk Grid: no seed");
		p.store.data("seed:" + sim.host.worldId(), "12345");
		open(sim, new ChunkApp());
		shot(sim, "86-slime", "Chunk Grid: slime chunks");
		open(sim, new DeathApp());
		shot(sim, "87-deaths", "Death Log");
		PaintApp paint = new PaintApp();
		open(sim, paint);
		String[] art = {
			"................", "................", "....gggggggg....", "...gggggggggg...", "...gggggggggg...", "...ggkkggkkgg...",
			"...ggkkggkkgg...", "...ggggkkgggg...", "...gggkkkkggg...", "...gggkkkkggg...", "...ggkggggkgg...", "...gggggggggg...",
			"....gggggggg....", "................", "................", "................"};
		for (int row = 0; row < 16; row++) {
			for (int col = 0; col < 16; col++) {
				char c = art[row].charAt(col);
				if (c == '.') continue;
				paint.pick(c == 'g' ? 8 : 3);
				paint.paint(col, row);
			}
		}
		shot(sim, "88-paint", "Pixel Paint");
		SweeperApp sweeper = new SweeperApp(new Random(3));
		open(sim, sweeper);
		sweeper.dig(4, 5);
		sweeper.dig(0, 0);
		for (int row = 0, flags = 0; row < SweeperApp.ROWS && flags < 3; row++) {
			for (int col = 0; col < SweeperApp.COLS && flags < 3; col++) {
				if (sweeper.hasTnt(col, row)) {
					sweeper.flag(col, row);
					flags++;
				}
			}
		}
		shot(sim, "89-sweeper", "TNT Sweeper");
		GlideApp glide = new GlideApp(new Random(5));
		open(sim, glide);
		glide.flap();
		glide.fly(330, true);
		shot(sim, "90-glide", "Elytra Glide");
		DropApp drop = new DropApp(new Random(11));
		open(sim, drop);
		drop.start();
		for (int i = 0; i < 9; i++) {
			if (i % 3 == 1) drop.rotate();
			for (int m = 0; m < 4; m++) drop.move(i % 2 == 0 ? -1 : 1);
			if (i % 4 == 3) drop.move(-1);
			drop.drop();
		}
		shot(sim, "91-drop", "Block Drop");
		p.goHome();
	}

	private static void wait(Sim sim) {
		long until = System.nanoTime() + 5_000_000_000L;
		do {
			try {
				Thread.sleep(2);
			} catch (InterruptedException e) {
				return;
			}
			sim.tick();
		} while (sim.phone.assistant.busy() && System.nanoTime() < until);
		sim.tick();
		sim.render(-100, -100);
	}

	private static void open(Sim sim, App app) {
		sim.phone.goHome();
		sim.phone.launch(app);
	}

	/** The whole window of the game, as the game lays it out; not part of the overview. */
	private static void window(Sim sim, String file) throws IOException {
		sim.phone.ticks = 0;
		sim.window(420);
		ImageIO.write(sim.window(420), "png", out.resolve(file + ".png").toFile());
	}

	private static void shot(Sim sim, String file, String label) throws IOException {
		sim.phone.ticks = 0;
		// Game time stands still between the two frames, so the picture is the state just reached.
		sim.render(-100, -100);
		BufferedImage img = sim.render(-100, -100);
		if (sim.lastRects > maxRects) {
			maxRects = sim.lastRects;
			maxRectsAt = label;
		}
		ImageIO.write(img, "png", out.resolve(file + ".png").toFile());
		IMAGES.add(img);
		LABELS.add(label);
	}

	private static void sheet() throws IOException {
		int cols = 6;
		int rows = (IMAGES.size() + cols - 1) / cols;
		int cw = IMAGES.get(0).getWidth(), ch = IMAGES.get(0).getHeight();
		int pad = 18, labelH = 40, head = 96;
		BufferedImage sheet = new BufferedImage(pad + cols * (cw + pad), head + rows * (ch + labelH + pad), BufferedImage.TYPE_INT_RGB);
		Graphics2D g = sheet.createGraphics();
		g.setColor(new Color(0x15171C));
		g.fillRect(0, 0, sheet.getWidth(), sheet.getHeight());
		label(sheet, "Pocket Phone 0.4.0 - preview of every screen (DynaBook first)", pad, 22, 4, 0xFFFFFFFF);
		label(sheet, "Drawn by the same code that runs in the game. Lettering here is a stand-in for Minecraft's own font.", pad, 66, 2, 0xFF9BA4B5);
		for (int i = 0; i < IMAGES.size(); i++) {
			int x = pad + (i % cols) * (cw + pad);
			int y = head + (i / cols) * (ch + labelH + pad);
			g.drawImage(IMAGES.get(i), x, y, null);
			label(sheet, LABELS.get(i), x + 2, y + ch + 10, 2, 0xFFE6E9EF);
		}
		g.dispose();
		ImageIO.write(sheet, "png", out.resolve("overview.png").toFile());
	}

	private static void label(BufferedImage img, String text, int x, int y, int scale, int argb) {
		PixelFont.draw(text, x, y, scale, (gx, gy, gw, gh) -> {
			for (int yy = gy; yy < gy + gh; yy++) {
				for (int xx = gx; xx < gx + gw; xx++) {
					if (xx >= 0 && yy >= 0 && xx < img.getWidth() && yy < img.getHeight()) img.setRGB(xx, yy, argb);
				}
			}
		});
	}

	static void deleteTree(Path dir) throws IOException {
		if (!Files.exists(dir)) return;
		try (var walk = Files.walk(dir)) {
			for (Path f : walk.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(f);
		}
	}
}
