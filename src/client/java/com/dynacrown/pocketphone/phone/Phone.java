package com.dynacrown.pocketphone.phone;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.apps.BankApp;
import com.dynacrown.pocketphone.phone.apps.ShopApp;
import com.dynacrown.pocketphone.phone.apps.Catalog;
import com.dynacrown.pocketphone.phone.apps.ChatApp;
import com.dynacrown.pocketphone.phone.apps.ClockApp;
import com.dynacrown.pocketphone.phone.apps.DeathApp;
import com.dynacrown.pocketphone.phone.apps.DynaBookApp;
import com.dynacrown.pocketphone.phone.apps.GptApp;
import com.dynacrown.pocketphone.phone.apps.HomeScreen;
import com.dynacrown.pocketphone.phone.apps.LockScreen;
import com.dynacrown.pocketphone.phone.apps.PocketCard;
import com.dynacrown.pocketphone.phone.apps.PostApp;
import com.dynacrown.pocketphone.phone.apps.RadarApp;
import com.dynacrown.pocketphone.phone.apps.ScreenTimeApp;
import com.dynacrown.pocketphone.phone.apps.TimersApp;
import com.dynacrown.pocketphone.phone.apps.CloudApp;
import com.dynacrown.pocketphone.phone.apps.TokApp;

/**
 * The phone itself: owns the screen stack, routes input, draws the frame, status bar and
 * notifications. It has no Minecraft dependencies; the game (or the browser preview) drives it
 * through {@link Host}, {@link Gfx} and the input methods below.
 */
public final class Phone {
	/** Display size in pixels. */
	public static final int W = 126;
	public static final int H = 224;
	/** Thickness of the body around the display. */
	public static final int BEZEL = 5;
	public static final int STATUS_H = 11;
	public static final int HEADER_H = 17;
	public static final int NAV_H = 9;
	/** Where the tap area of a second header button begins, measured from the right edge. */
	private static final int ACTION2_LEFT_OF_EDGE = 38;
	/** First and last (exclusive) row available to an app's content. */
	public static final int TOP = STATUS_H + HEADER_H;
	public static final int BOTTOM = H - NAV_H;

	public record Notice(String title, String body, Runnable open) {
	}

	public final Host host;
	public final Store store;
	public final Messages messages;
	public final Social social;
	/** The ChatGPT app's connection to its server. */
	public final Assistant assistant;
	public final ClockApp.State clock = new ClockApp.State();
	public final TimersApp.State timers = new TimersApp.State();
	public final DeathApp.Watch deaths = new DeathApp.Watch();
	public final Bluetooth bluetooth = new Bluetooth(this);
	public final Tok tok;
	/** DynaBank and the Shop. */
	public final Bank bank;
	/** Dyna Cloud: the account this phone signs in to before anything else. */
	public final Cloud cloud;
	/** The files of the owner's laptop, where the server has the Dyna Laptop mod. */
	public final Drive drive;
	public final List<Notice> notices = new ArrayList<>();
	/** Downloads from the DynaAPP Store that are on their way. */
	public final Installer installer = new Installer();
	private final MobAlarm mobAlarm = new MobAlarm();
	public long ticks;

	private final List<App> stack = new ArrayList<>();
	private final App home = new HomeScreen();
	private final App lock = new LockScreen();
	/** Shown instead of everything else until the phone has signed in to Dyna Cloud. */
	private final App welcome = new CloudApp();
	/** Shown over everything, the lock screen too, while a call rings or is on. */
	private final App callScreen = new com.dynacrown.pocketphone.phone.apps.CallApp();
	public final Calls calls;
	/** The player's own songs. */
	public final Music music;
	public final Recorder recorder;
	/** DynaStream: going live, and watching. */
	public final Live live;
	/** DynaLock: the doors and chests this player has locked. */
	public final Locks locks;
	/** Screens slide and fade in when they change. Off where a picture has to be the same every time. */
	public boolean motion = true;
	private App shown;
	private int shownDepth;
	private long shownAt;
	private int shownWay;
	private boolean locked = true;
	/** Wrong passcodes in a row before the phone makes you wait. */
	public static final int CODE_TRIES = 5;
	private boolean askCode;
	private String code = "";
	private String codeNote = "";
	private boolean visible;
	private TextField focus;
	private Gfx metrics;

	private boolean pressed;
	private boolean dragging;
	private int pressX;
	private int pressY;
	private int lastX;
	private int lastY;

	private long usageAt;
	private Notice banner;
	private int bannerTicks;

	public Phone(Host host) {
		this.host = host;
		this.store = Store.load(host.dataDir());
		this.messages = new Messages(host);
		this.social = new Social(host);
		this.tok = new Tok(host);
		this.bank = new Bank(host);
		this.cloud = new Cloud(host, store);
		this.drive = new Drive(host);
		this.calls = new Calls(this);
		this.music = new Music(this);
		this.recorder = new Recorder(this);
		this.live = new Live(this);
		this.locks = new Locks(host);
		calls.onMissed = name -> notify("Missed call", name, () -> {
			goHome();
			launch(new com.dynacrown.pocketphone.phone.apps.PhoneApp());
		});
		cloud.onIn = this::signedIn;
		this.assistant = new Assistant(host, store);
		assistant.situation = () -> GptApp.situation(this);
		assistant.onReply = this::assistantReplied;
		assistant.onFailure = this::assistantFailed;
		home.attach(this);
		lock.attach(this);
		welcome.attach(this);
		callScreen.attach(this);
	}

	/** The phone has signed in to Dyna Cloud: now the server answers, so ask it for the rest. */
	private void signedIn() {
		messages.hello();
		social.sync();
		bank.sync();
		live.sync();
		locks.sync();
		drive.sync();
		// A torch that was on stays on in the next world.
		if (torch) sendTorch();
	}

	/** The torch: light around the player, in the world. It stays on while the phone is put away. */
	private boolean torch;

	public boolean torch() {
		return torch;
	}

	public void torch(boolean on) {
		if (torch == on) return;
		torch = on;
		sendTorch();
	}

	private void sendTorch() {
		if (host.serverHasMod()) host.send(Json.write(Json.map("t", Protocol.LAMP_SET, "on", torch)));
	}

	// ---------------------------------------------------------------- state

	public App current() {
		if (calls.showing()) return callScreen;
		if (locked) return lock;
		if (!cloud.ready()) return welcome;
		return stack.isEmpty() ? home : stack.get(stack.size() - 1);
	}

	public HomeScreen home() {
		return (HomeScreen) home;
	}

	public boolean locked() {
		return locked;
	}

	// ---------------------------------------------------------------- large and small

	/** The small picture of a video call that goes on while the phone is in the pocket: its size in phone pixels. */
	public static final int POCKET_W = 72, POCKET_H = 128;
	private static final int HINT_MS = 5000;
	private boolean big, bigFromPocket;
	private Object hintFor;
	private long hintAt;
	private int roomX = BEZEL, roomY = BEZEL;

	// ---------------------------------------------------------------- one app as a page

	private boolean guest;
	private int guestBase;

	/**
	 * Shows one app alone, as a page on another screen (DynaTok in the laptop's browser): no frame,
	 * no status bar, no home bar, and no way from it to the rest of the phone. The way back ends at
	 * that app, notifications do not come over it, and a call is not shown in it. Only the part of
	 * the display between the status bar and the home bar is drawn. A phone that has no Dyna Cloud
	 * account yet asks for its password first, as it always does; a passcode is asked for as well.
	 */
	public void guest(App app) {
		goHome();
		launch(app);
		guest = true;
		guestBase = stack.size();
		big = false;
		bigFromPocket = false;
		banner = null;
	}

	/** The page is gone: the phone is a phone again, at its first page. */
	public void guestEnd() {
		if (!guest) return;
		guest = false;
		goHome();
	}

	public boolean guest() {
		return guest;
	}

	/** True when the way back has nowhere to go: the page's own first screen. Its back arrow is left out then. */
	public boolean guestRoot() {
		return guest && stack.size() <= guestBase;
	}

	/** A call while the phone is a page: the page does not show it, and says so. */
	private boolean guestCall() {
		return guest && calls.showing();
	}

	private void putAway() {
		// A page is not put away by the phone: whoever shows it takes it away.
		if (!guest) host.closePhone();
	}

	/** Whether what the phone shows now can fill the window: a video call that is on, or a game. */
	public boolean canFill() {
		if (guest) return false;
		if (calls.showing()) return calls.state() == Calls.State.ACTIVE && calls.video();
		return !locked && cloud.ready() && focus == null && current().game();
	}

	/** True while the display is as large as the window. Whoever draws the phone lays it out so. */
	public boolean filling() {
		return big && canFill();
	}

	/** True while a video call is on and the phone is put away: it is shown small in a corner then. */
	public boolean callInPocket() {
		return !visible && calls.state() == Calls.State.ACTIVE && calls.video();
	}

	/**
	 * The key for the large picture, pressed with the phone in the pocket and a video call on.
	 * Whoever shows the phone takes it out first and then calls this. The same key puts it back.
	 */
	public void fillFromPocket() {
		if (!canFill()) return;
		big = true;
		bigFromPocket = true;
		hintAt = host.nowMillis();
	}

	/** Large, or small again. From the pocket's small picture it goes back there. */
	public void toggleFill() {
		if (!canFill()) return;
		if (big && bigFromPocket) {
			big = false;
			bigFromPocket = false;
			host.closePhone();
			return;
		}
		big = !big;
		bigFromPocket = false;
		hintAt = host.nowMillis();
	}

	/**
	 * How many phone pixels of window there are beside the display and above it. Only needed
	 * while {@link #filling()}: the frame is left out then and those edges are filled.
	 */
	public void room(int beside, int above) {
		roomX = Math.max(0, beside);
		roomY = Math.max(0, above);
	}

	private void fillTick() {
		if (big && !canFill()) {
			big = false;
			bigFromPocket = false;
		}
	}

	/** Behind the large display: the whole window, dark; in a call the other side's picture spread over it, dimmed. */
	private void backdrop(Gfx g) {
		int w = W + 2 * roomX, h = H + 2 * roomY;
		g.pushClip(-roomX, -roomY, w, h);
		g.fill(-roomX, -roomY, w, h, 0xFF05070A);
		int[] theirs = calls.showing() && calls.peerCam() ? calls.peerView() : null;
		if (theirs != null && roomX > 0 && calls.peerW() > 0) {
			int ih = Math.max(h, (int) Math.ceil(w * (double) calls.peerH() / calls.peerW()));
			g.image(theirs, calls.peerW(), calls.peerH(), -roomX, H / 2 - ih / 2, w, ih);
			g.fill(-roomX, -roomY, w, h, 0xC005070A);
		}
		g.popClip();
	}

	/** "Press S for full screen", for a few seconds after a game or a video call has come up, and after the key. */
	private void fillHint(Gfx g) {
		if (!canFill()) {
			hintFor = null;
			return;
		}
		Object what = calls.showing() ? calls : current();
		long now = host.nowMillis();
		if (what != hintFor) {
			hintFor = what;
			hintAt = now;
		}
		long since = now - hintAt;
		if (since < 0 || since >= HINT_MS) return;
		int a = since > HINT_MS - 500 ? (int) ((HINT_MS - since) * 255 / 500) : 255;
		String s = "Press " + host.fillKey() + (big ? " to go back" : " for full screen");
		int tw = g.textWidth(s), y = calls.showing() ? 152 : H - 30;
		Draw.round(g, W / 2 - tw / 2 - 6, y, tw + 12, 14, 5, Draw.alpha(0xFF10141C, a * 220 / 255));
		Draw.textC(g, s, W / 2, y + 3, Draw.alpha(Theme.WHITE, a));
	}

	/**
	 * True while the pocket has something to show: a call that rings, is being made, is on or is
	 * just over, or a voice recording that runs. All of that goes on while the player walks.
	 */
	public boolean pocketShows() {
		return !visible && (calls.showing() || recorder.recording());
	}

	/** What the pocket shows, drawn from 0,0: see {@link PocketCard}. */
	public void renderPocket(Gfx g) {
		if (pocketShows()) PocketCard.render(this, g);
	}

	/**
	 * A key pressed while the phone is in the pocket: {@link Key#Y} answers the call that rings,
	 * {@link Key#U} declines it or hangs up, {@link Key#M} switches our microphone off and on in a
	 * call, {@link Key#J} starts the voice recorder and stops it. True when the key did something.
	 */
	public boolean pocketKey(Key k) {
		if (visible || k == null) return false;
		Calls.State s = calls.state();
		switch (k) {
			case Y -> {
				if (s != Calls.State.RINGING) return false;
				click();
				calls.accept();
				return true;
			}
			case U -> {
				if (s != Calls.State.RINGING && s != Calls.State.CALLING && s != Calls.State.ACTIVE) return false;
				click();
				calls.hangUp();
				return true;
			}
			case M -> {
				if (s != Calls.State.ACTIVE) return false;
				click();
				calls.toggleMute();
				return true;
			}
			case J -> {
				if (recorder.recording()) {
					Recorder.Take t = recorder.stop();
					host.alert("Voice Recorder", t == null ? "Nothing was recorded" : "Saved: " + t.name);
					return true;
				}
				String why = recorder.start();
				if (why != null && !why.isEmpty()) host.alert("Voice Recorder", why);
				else click();
				return true;
			}
			default -> {
				return false;
			}
		}
	}

	public boolean visible() {
		return visible;
	}

	/**
	 * A running time in seconds for animations; smoother than counting ticks. It starts again
	 * every minute, so animations are built to repeat after 60 seconds and nobody sees the seam.
	 */
	public double animSeconds() {
		return host.nowMillis() % 60_000L / 1000.0;
	}

	public int accent() {
		return Theme.ACCENTS[Math.floorMod(store.accent, Theme.ACCENTS.length)];
	}

	/** Called when the phone screen is shown. */
	public void open() {
		// Taken out of the pocket, it is a phone again, whatever page it was.
		guestEnd();
		if (!visible) {
			usageAt = host.nowMillis();
			store.usage.pickup(usageAt);
		}
		visible = true;
		locked = store.lockScreen || store.hasPasscode();
		askCode = store.hasPasscode() && !store.lockScreen;
		code = "";
		codeNote = "";
		pressed = false;
		if (store.lastError != null) {
			banner(new Notice("Phone storage", store.lastError, null));
		}
	}

	/** Called when the phone screen goes away. */
	public void close() {
		if (visible) recordUsage();
		visible = false;
		pressed = false;
		// Taken out again, it is the size it always is.
		big = false;
		bigFromPocket = false;
		for (App a : stack) a.closed();
		save();
	}

	public void save() {
		if (!store.save()) {
			banner(new Notice("Phone storage", store.lastError, null));
		}
	}

	private boolean callCovers;

	/** Whether the server has said our player is one of its admins: an operator, or the owner of a single player world. */
	private boolean admin;

	public boolean admin() {
		return admin;
	}

	/** How many pictures the camera films at most: twenty seconds, for an admin a minute. */
	public int filmFrames() {
		return admin ? Clip.ADMIN_FRAMES : Clip.MAX_FRAMES;
	}

	/** Called after joining a world or server. */
	public void connected() {
		admin = false;
		tok.admin = false;
		messages.reset();
		social.reset();
		tok.reset();
		bank.reset();
		notices.clear();
		mobAlarm.reset();
		// Everything else is asked for once the phone is signed in: see signedIn().
		calls.reset();
		live.reset();
		locks.reset();
		cloud.reset();
	}

	/** The phone leaves the world for good: what makes sound stops, and a recording that runs is kept. */
	public void shutDown() {
		recorder.stop(true);
		music.stop();
		live.reset();
	}

	/**
	 * Shows the phone again after it hid itself for a moment, as it does to take a photo. Unlike
	 * {@link #open()}, this does not lock: the owner was using it a moment ago.
	 */
	public void reopen() {
		boolean wasLocked = locked, wasAsking = askCode;
		open();
		locked = wasLocked;
		askCode = wasAsking;
	}

	/** Leaves the lock screen; with a passcode set, this only brings up the number pad. */
	public void unlock() {
		if (!locked) return;
		if (store.hasPasscode()) {
			if (!askCode) {
				askCode = true;
				code = "";
				codeNote = "";
				click();
			}
			return;
		}
		locked = false;
		click();
	}

	/** Whether the lock screen shows the number pad. */
	public boolean askingCode() {
		return locked && askCode;
	}

	public int codeLength() {
		return code.length();
	}

	/** What the pad says under the dots: nothing, "Wrong passcode", or how long to wait. */
	public String codeNote() {
		long left = store.passUntil - host.nowMillis();
		return left > 0 ? "Try again in " + (left + 999) / 1000 + " s" : codeNote;
	}

	public void codeErase() {
		if (askingCode() && !code.isEmpty()) code = code.substring(0, code.length() - 1);
	}

	/** One digit of the passcode; the last one decides. Five wrong tries in a row cost a wait. */
	public void codeDigit(int digit) {
		if (!askingCode() || digit < 0 || digit > 9) return;
		long now = host.nowMillis();
		if (now < store.passUntil) {
			sound(Host.Sound.ERROR);
			return;
		}
		code += digit;
		click();
		if (code.length() < Store.CODE_LEN) return;
		boolean right = store.checkPasscode(code);
		code = "";
		if (right) {
			boolean hadFails = store.passFails > 0;
			store.passFails = 0;
			store.passUntil = 0;
			codeNote = "";
			askCode = false;
			locked = false;
			if (hadFails) save();
			return;
		}
		store.passFails++;
		codeNote = "Wrong passcode";
		if (store.passFails >= CODE_TRIES) store.passUntil = now + (store.passFails == CODE_TRIES ? 30_000 : 60_000);
		sound(Host.Sound.ERROR);
		save();
	}

	public void launch(App app) {
		if (!stack.isEmpty()) stack.get(stack.size() - 1).covered();
		app.attach(this);
		stack.add(app);
		focus = null;
		app.opened();
	}

	/** Closes the top screen. */
	public void pop() {
		if (stack.isEmpty()) return;
		stack.remove(stack.size() - 1).closed();
		focus = null;
	}

	public void goHome() {
		while (!stack.isEmpty()) pop();
	}

	public void back() {
		if (calls.showing()) {
			// The call goes on with the phone in the pocket.
			putAway();
			return;
		}
		if (locked) {
			putAway();
			return;
		}
		if (!cloud.ready()) {
			if (!welcome.back()) putAway();
			return;
		}
		if (stack.isEmpty()) {
			putAway();
			return;
		}
		// A page ends at its own first screen: there is nothing of the phone behind it to go back to.
		if (!current().back() && !guestRoot()) pop();
	}

	public void focus(TextField f) {
		focus = f;
	}

	/** What stands in the text box that is being typed in; null when there is none. */
	public String focusText() {
		return focus == null ? null : focus.text();
	}

	public boolean focused(TextField f) {
		return focus == f;
	}

	/** What is in the text field being typed into; empty when there is none. */
	public String focusedText() {
		return focus == null ? "" : focus.text();
	}

	/** True while typing should go to the phone (so hotkeys must not fire). */
	public boolean wantsText() {
		return !locked && focus != null;
	}

	/** The most recent drawing surface, usable for text measurement outside a frame. May be null. */
	public Gfx metrics() {
		return metrics;
	}

	public void click() {
		if (store.sounds) host.playSound(Host.Sound.CLICK);
	}

	public void sound(Host.Sound s) {
		if (store.sounds) host.playSound(s);
	}

	// ---------------------------------------------------------------- notifications

	public void notify(String title, String body, Runnable open) {
		Notice n = new Notice(title, body, open);
		store.usage.alert(host.nowMillis());
		notices.add(0, n);
		while (notices.size() > 8) notices.remove(notices.size() - 1);
		sound(Host.Sound.NOTIFY);
		if (visible && !guest) {
			if (!locked) banner(n);
		} else if (store.notifications) {
			host.alert(title, body);
		}
	}

	public void banner(Notice n) {
		banner = n;
		bannerTicks = 70;
	}

	/** Short confirmation at the top of the screen. */
	public void toast(String text) {
		banner(new Notice(text, null, null));
		bannerTicks = 40;
	}

	/** Somebody has gone live: a notification that opens their stream. */
	private void liveNote(Live.Note n) {
		if (!store.notifications && !visible) return;
		notify(n.title(), n.body(), () -> {
			goHome();
			com.dynacrown.pocketphone.phone.apps.StreamApp streams = new com.dynacrown.pocketphone.phone.apps.StreamApp();
			launch(streams);
			if (live.find(n.id()) != null && !live.live()) streams.watch(n.id());
		});
	}

	/** DynaLock has something to say: a lock went on, somebody tried a door, a locked block is gone. */
	private void lockNote(Locks.Note n) {
		Runnable open = () -> {
			goHome();
			launch(new com.dynacrown.pocketphone.phone.apps.LockApp());
			if (locks.find(n.id()) != null) launch(new com.dynacrown.pocketphone.phone.apps.LockItemApp(n.id()));
		};
		switch (n.kind()) {
			case "new" -> {
				sound(Host.Sound.NOTIFY);
				if (visible) toast(n.text());
			}
			case "knock" -> notify("DynaLock", n.text(), open);
			case "lost" -> notify("DynaLock", n.text(), open);
			default -> {
				sound(Host.Sound.ERROR);
				if (visible) toast(n.text());
			}
		}
	}

	/** Handles a packet from the server. */
	public void onPacket(String json) {
		Map<String, Object> p = Json.readObject(json);
		if (Protocol.ERROR.equals(Json.str(p.get("t"), ""))) {
			sound(Host.Sound.ERROR);
			banner(new Notice("Messages", Json.str(p.get("text"), "Something went wrong"), null));
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.CLOUD)) {
			boolean was = cloud.ready();
			cloud.apply(p);
			// The page that covered everything is gone, or has come: typing goes nowhere until a field is tapped.
			if (was != cloud.ready()) focus = null;
			return;
		}
		if (Protocol.ADMIN.equals(Json.str(p.get("t"), ""))) {
			admin = Json.bool(p.get("on"), false);
			tok.admin = admin;
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.CALL)) {
			calls.apply(p);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.LIVE)) {
			Live.Note n = live.apply(p);
			if (n != null) liveNote(n);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.LOCK)) {
			Locks.Note n = locks.apply(p);
			if (n != null) lockNote(n);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.BT)) {
			bluetooth.onPacket(p);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.TOK)) {
			Tok.Note n = tok.apply(p);
			if (n != null) tokNote(n);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.BANK) || Json.str(p.get("t"), "").startsWith(Protocol.SHOP)) {
			Bank.Note n = bank.apply(p);
			if (n != null) bankNote(n);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.DRIVE)) {
			drive.apply(p);
			return;
		}
		if (Json.str(p.get("t"), "").startsWith(Protocol.DB)) {
			Social.Note n = social.apply(p);
			if (n != null) socialNote(n);
			return;
		}
		String[] from = new String[1];
		Messages.Msg m = messages.apply(p, from);
		if (m == null) return;
		String peer = from[0];
		if (visible && !locked && current() instanceof ChatApp c && c.peer().equals(peer)) {
			messages.markRead(peer);
			sound(Host.Sound.NOTIFY);
			return;
		}
		notify(messages.name(peer), ChatApp.preview(m.text), () -> launch(new ChatApp(peer)));
	}

	private boolean inAssistant() {
		return visible && !locked && Assistant.APP_NAME.equals(current().usageName());
	}

	/** ChatGPT answered. With the app on screen the answer is in view; otherwise it becomes a notification. */
	private void assistantReplied(Assistant.Msg reply) {
		save();
		if (inAssistant()) {
			sound(Host.Sound.NOTIFY);
			return;
		}
		String first = reply.shown.strip();
		int nl = first.indexOf('\n');
		if (nl >= 0) first = first.substring(0, nl);
		notify(Assistant.APP_NAME, first, this::openAssistant);
	}

	private void assistantFailed(String why) {
		if (inAssistant()) {
			sound(Host.Sound.ERROR);
			return;
		}
		notify(Assistant.APP_NAME, "No answer: " + why, this::openAssistant);
	}

	private void openAssistant() {
		goHome();
		launch(new GptApp());
	}

	/** News from DynaBank or the Shop. Answers to what the player just did are said briefly; a sale or a payment is a notification. */
	private void bankNote(Bank.Note n) {
		String app = visible && !locked ? current().usageName() : "";
		boolean inApp = app.equals(BankApp.NAME) || app.equals(ShopApp.NAME);
		switch (n.kind()) {
			case "ok" -> {
				if (inApp) toast(n.text());
			}
			case "err" -> {
				sound(Host.Sound.ERROR);
				if (inApp) toast(n.text());
			}
			case "sold" -> notify(ShopApp.NAME, n.text(), () -> {
				goHome();
				launch(new BankApp());
			});
			case "got" -> notify(BankApp.NAME, n.text(), () -> {
				goHome();
				launch(new BankApp());
			});
			default -> {
				// nothing to say
			}
		}
	}

	private void tokNote(Tok.Note n) {
		boolean inApp = visible && !locked && Catalog.TOK_NAME.equals(current().usageName());
		switch (n.kind()) {
			case "posted" -> {
				if (inApp) toast("Your video is up");
				else notify(Catalog.TOK_NAME, "Your video is up", () -> TokApp.open(this, n.id()));
			}
			case "failed", "error" -> {
				sound(Host.Sound.ERROR);
				if (inApp) toast(n.from());
				else if (n.kind().equals("failed")) notify(Catalog.TOK_NAME, n.from(), null);
			}
			case "like", "comment" -> {
				// A phone without the app hears nothing about it.
				if (!store.installed(Catalog.TOK)) return;
				String who = messages.name(n.from());
				notify(who, n.kind().equals("like") ? "liked your video" : "commented on your video", () -> TokApp.open(this, n.id()));
			}
			default -> {
			}
		}
	}

	private void socialNote(Social.Note n) {
		String who = messages.name(n.from());
		String body = switch (n.kind()) {
			case "like" -> "liked your post";
			case "comment" -> "wrote a comment";
			case "request" -> "wants to be friends";
			case "accept" -> "is now your friend";
			default -> null;
		};
		if (body == null) return;
		boolean friendsTab = n.kind().equals("request") || n.kind().equals("accept");
		Social.Post post = friendsTab ? null : social.find(n.postId());
		notify(who, body, () -> {
			goHome();
			launch(new DynaBookApp(friendsTab ? 1 : 0));
			if (post != null) launch(new PostApp(post.id));
		});
	}

	// ---------------------------------------------------------------- time helpers

	/** In-game time of day as HH:MM (or h:MM AM/PM). */
	public String timeText() {
		long t = host.clockTicks();
		if (t < 0) return "--:--";
		int tod = (int) Math.floorMod(t, 24000L);
		int hour = (tod / 1000 + 6) % 24;
		int min = (tod % 1000) * 60 / 1000;
		if (store.clock24) return String.format("%02d:%02d", hour, min);
		int h12 = hour % 12 == 0 ? 12 : hour % 12;
		return String.format("%d:%02d", h12, min);
	}

	public String amPm() {
		if (store.clock24) return "";
		long t = host.clockTicks();
		if (t < 0) return "";
		int hour = ((int) Math.floorMod(t, 24000L) / 1000 + 6) % 24;
		return hour < 12 ? "AM" : "PM";
	}

	public long day() {
		long t = host.clockTicks();
		return t < 0 ? 0 : t / 24000L + 1;
	}

	/** True between dusk and dawn (when beds work). */
	public boolean night() {
		long t = host.clockTicks();
		if (t < 0) return false;
		int tod = (int) Math.floorMod(t, 24000L);
		return tod >= 12542 && tod < 23460;
	}

	public String weatherText() {
		if (host.thundering()) return "Thunder";
		if (host.raining()) return "Rain";
		return "Clear";
	}

	// ---------------------------------------------------------------- frame

	public void tick() {
		ticks++;
		assistant.pump();
		if (bannerTicks > 0 && --bannerTicks == 0) banner = null;
		clock.tick(this);
		timers.tick(this);
		deaths.tick(this);
		bluetooth.tick();
		tok.tick();
		cloud.tick();
		calls.tick();
		// A call takes the screen: the page under it is told, once.
		if (calls.showing() && !callCovers && !stack.isEmpty()) stack.get(stack.size() - 1).covered();
		callCovers = calls.showing();
		fillTick();
		music.tick();
		recorder.tick();
		live.tick();
		lockShow();
		for (String id : installer.finished(host.nowMillis())) installed(id);
		if (ticks % 10 == 0 && store.mobAlarm && store.installed(Catalog.RADAR)) watchForMonsters();
		if (visible) {
			recordUsage();
			current().tick();
		}
	}

	/** The owner crouched and right clicked a lock of their own: once the phone is out, DynaLock shows it. */
	private long lockToShow = -1;

	private void lockShow() {
		long id = locks.takeShow();
		if (id >= 0) {
			lockToShow = id;
			// In the game the same click takes the phone out; where it does not, the host is asked to.
			if (!visible) host.openPhone();
		}
		if (lockToShow < 0 || !visible || guest || locked || !cloud.ready() || calls.showing()) return;
		long show = lockToShow;
		lockToShow = -1;
		if (locks.find(show) == null) return;
		goHome();
		launch(new com.dynacrown.pocketphone.phone.apps.LockApp());
		launch(new com.dynacrown.pocketphone.phone.apps.LockItemApp(show));
	}

	/** A download is complete: the app goes on the home screen. */
	private void installed(String id) {
		Catalog.Item item = Catalog.find(id);
		if (item == null || !store.install(id)) return;
		save();
		if (visible && !locked && Catalog.STORE_NAME.equals(current().usageName())) {
			// Already looking at the store: a short confirmation is enough.
			sound(Host.Sound.NOTIFY);
			toast(item.name() + " installed");
			return;
		}
		notify(Catalog.STORE_NAME, item.name() + " is ready", () -> {
			goHome();
			launch(item.make().get());
		});
	}

	/** Mob Checker's alarm; it also runs while the phone is in the pocket. */
	private void watchForMonsters() {
		Host.Mob m = mobAlarm.check(host, host.nowMillis());
		if (m == null) return;
		// With the radar on screen the danger is already in view; the sound is enough.
		boolean watching = visible && !locked && current() instanceof RadarApp;
		long blocks = Math.max(1, Math.round(m.distance(host.x(), host.y(), host.z())));
		if (!watching) {
			notify("Monster nearby", m.name() + ", " + blocks + (blocks == 1 ? " block away" : " blocks away"), () -> {
				goHome();
				launch(new RadarApp());
			});
		}
		sound(Host.Sound.ALARM);
	}

	/** Screen time: credits the time since the last call to the app on screen. */
	private void recordUsage() {
		long now = host.nowMillis();
		// A long gap means the game stood still (paused, lagging); that is not time spent looking.
		long spent = Math.max(0, Math.min(1000, now - usageAt));
		usageAt = now;
		store.usage.add(now, current().usageName(), spent);
		if (store.usage.limitReached(now)) {
			notify("Screen Time", "Daily limit reached", () -> {
				goHome();
				launch(new ScreenTimeApp());
			});
		}
	}

	public void render(Gfx g, int mx, int my) {
		metrics = g;
		Scroller.live = motion;
		Scroller.held = pressed;
		fillTick();
		boolean large = filling();
		if (guest) {
			renderGuest(g, mx, my);
			return;
		}
		if (large) {
			backdrop(g);
		} else {
			// Body.
			Draw.round(g, -BEZEL, -BEZEL, W + 2 * BEZEL, H + 2 * BEZEL, 14, Theme.BEZEL);
			Draw.roundOutline(g, -BEZEL, -BEZEL, W + 2 * BEZEL, H + 2 * BEZEL, 14, 0xFF30343D);
			g.fill(W + BEZEL, 44, 1, 24, 0xFF30343D);
			g.fill(-BEZEL - 1, 36, 1, 12, 0xFF30343D);
			g.fill(-BEZEL - 1, 52, 1, 12, 0xFF30343D);
		}

		g.pushClip(0, 0, W, H);
		App a = current();
		a.beginFrame();
		// A screen that has just come slides into place and fades in; one we return to comes from the side.
		int depth = a == callScreen ? 1000 : locked ? -2 : a == welcome ? -1 : stack.size();
		if (a != shown) {
			shownWay = shown == null ? 0 : depth > shownDepth ? 1 : depth < shownDepth ? -1 : 0;
			if (shown == null) shownAt = Long.MIN_VALUE / 2;
			else shownAt = host.nowMillis();
			shown = a;
			shownDepth = depth;
		}
		long since = host.nowMillis() - shownAt;
		Gfx screen = g;
		int veil = 0;
		if (motion && since >= 0 && since < SLIDE_MS) {
			double rest = 1 - since / (double) SLIDE_MS;
			rest = rest * rest * rest;
			int dx = shownWay < 0 ? (int) Math.round(-18 * rest) : 0;
			int dy = shownWay > 0 ? (int) Math.round(16 * rest) : 0;
			if (dx != 0 || dy != 0) screen = new Shifted(g, dx, dy);
			veil = (int) Math.round(210 * rest);
		}
		if (screen != g) g.fill(0, 0, W, H, Theme.BG);
		if (a.fullScreen()) {
			a.render(screen, mx, my);
		} else {
			screen.fill(0, 0, W, H, Theme.BG);
			screen.pushClip(0, TOP, W, H - TOP);
			a.render(screen, mx, my);
			screen.popClip();
			header(screen, a, mx, my);
		}
		if (veil > 0) g.fill(0, 0, W, H, veil << 24 | Theme.BG & 0xFFFFFF);
		fillHint(g);
		statusBar(g);
		if (!locked) {
			Draw.round(g, W / 2 - 17, H - 5, 34, 2, 1, 0xB0FFFFFF);
		}
		if (banner != null) drawBanner(g);
		// The corners are the frame's; without the frame the display is square.
		if (!large) cornerMask(g);
		g.popClip();
	}

	/** The phone as a page: the app alone, between where the status bar and the home bar would be. */
	private void renderGuest(Gfx g, int mx, int my) {
		g.pushClip(0, STATUS_H, W, BOTTOM - STATUS_H);
		g.fill(0, STATUS_H, W, BOTTOM - STATUS_H, Theme.BG);
		if (guestCall()) {
			Draw.textC(g, "A call on your phone", W / 2, H / 2 - 16, Theme.TEXT);
			Draw.textC(g, "Leave this page", W / 2, H / 2 - 2, Theme.SUB);
			Draw.textC(g, "to take it.", W / 2, H / 2 + 8, Theme.SUB);
			g.popClip();
			return;
		}
		App a = current();
		a.beginFrame();
		shown = a;
		shownDepth = stack.size();
		if (a.fullScreen()) {
			a.render(g, mx, my);
		} else {
			g.pushClip(0, TOP, W, BOTTOM - TOP);
			a.render(g, mx, my);
			g.popClip();
			header(g, a, mx, my);
		}
		if (banner != null) drawBanner(g);
		g.popClip();
	}

	private static final int SLIDE_MS = 190;

	/** Draws everything a little to the side: how a screen slides in. Taps are not moved. */
	private static final class Shifted implements Gfx {
		private final Gfx to;
		private final int dx, dy;

		Shifted(Gfx to, int dx, int dy) {
			this.to = to;
			this.dx = dx;
			this.dy = dy;
		}

		@Override
		public void fill(int x, int y, int w, int h, int argb) {
			to.fill(x + dx, y + dy, w, h, argb);
		}

		@Override
		public void gradient(int x, int y, int w, int h, int topArgb, int bottomArgb) {
			to.gradient(x + dx, y + dy, w, h, topArgb, bottomArgb);
		}

		@Override
		public void text(String s, int x, int y, int argb) {
			to.text(s, x + dx, y + dy, argb);
		}

		@Override
		public void textScaled(String s, int x, int y, int scale, int argb) {
			to.textScaled(s, x + dx, y + dy, scale, argb);
		}

		@Override
		public int textWidth(String s) {
			return to.textWidth(s);
		}

		@Override
		public void image(int[] px, int w, int h, int x, int y, int dw, int dh) {
			to.image(px, w, h, x + dx, y + dy, dw, dh);
		}

		@Override
		public boolean item(String item, int x, int y, int size) {
			return to.item(item, x + dx, y + dy, size);
		}

		@Override
		public void pushClip(int x, int y, int w, int h) {
			to.pushClip(x + dx, y + dy, w, h);
		}

		@Override
		public void popClip() {
			to.popClip();
		}
	}

	private void header(Gfx g, App a, int mx, int my) {
		g.fill(0, 0, W, TOP, Theme.BG);
		g.fill(0, TOP - 1, W, 1, Theme.LINE);
		boolean hot = mx >= 0 && mx < 20 && my >= STATUS_H && my < TOP;
		if (!guestRoot() || a.needsBack()) Icons.draw(g, "back", 6, STATUS_H + 4, hot ? Theme.WHITE : accent());
		String act = a.action();
		String act2 = a.action2();
		// The title stays centred, so a second button takes room on both sides.
		int room = act2 != null ? W - 2 * ACTION2_LEFT_OF_EDGE - 4 : W - 44;
		Draw.textC(g, Draw.fit(g, a.title(), room), W / 2, STATUS_H + 4, Theme.TEXT);
		if (act != null) {
			boolean hot2 = mx >= W - 20 && mx < W && my >= STATUS_H && my < TOP;
			Icons.draw(g, act, W - 6 - Icons.width(act), STATUS_H + 4, hot2 ? Theme.WHITE : accent());
		}
		if (act2 != null) {
			boolean hot3 = mx >= W - ACTION2_LEFT_OF_EDGE && mx < W - 20 && my >= STATUS_H && my < TOP;
			Icons.draw(g, act2, W - 24 - Icons.width(act2), STATUS_H + 4, hot3 ? Theme.WHITE : accent());
		}
	}

	private void statusBar(Gfx g) {
		int c = Theme.WHITE;
		g.text(timeText(), 6, 2, c);
		// Battery: mirrors the hunger bar.
		int bx = W - 6 - 13;
		Draw.roundOutline(g, bx, 2, 12, 7, 1, c);
		g.fill(bx + 12, 4, 1, 3, c);
		int level = Math.max(0, Math.min(8, Math.round(host.food() * 8 / 20f)));
		if (level > 0) g.fill(bx + 2, 4, level, 3, level <= 2 ? Theme.RED : c);
		// Signal: full bars when the server has the mod.
		boolean on = host.serverHasMod();
		int sx = bx - 13;
		for (int i = 0; i < 4; i++) {
			int h = 2 + i * 2 - (i == 3 ? 1 : 0);
			g.fill(sx + i * 3, 9 - h, 2, h, on ? c : (i == 0 ? c : 0x55FFFFFF));
		}
		// Front camera.
		Draw.circle(g, W / 2, 5, 2, 0xFF000000);
	}

	private void drawBanner(Gfx g) {
		int slide = Math.min(1, Math.max(0, 70 - bannerTicks)) * 0;
		int y = STATUS_H + 2 + slide;
		boolean one = banner.body() == null;
		int h = one ? 16 : 26;
		Draw.round(g, 4, y, W - 8, h, 5, 0xF02A2F3A);
		Draw.roundOutline(g, 4, y, W - 8, h, 5, 0xFF3A4150);
		if (one) {
			Draw.textC(g, Draw.fit(g, banner.title(), W - 20), W / 2, y + 4, Theme.TEXT);
		} else {
			g.text(Draw.fit(g, banner.title(), W - 20), 9, y + 4, Theme.TEXT);
			g.text(Draw.fit(g, banner.body(), W - 20), 9, y + 14, Theme.SUB);
		}
	}

	private void cornerMask(Gfx g) {
		int[] in = {5, 3, 2, 1, 1};
		for (int i = 0; i < in.length; i++) {
			g.fill(0, i, in[i], 1, Theme.BEZEL);
			g.fill(W - in[i], i, in[i], 1, Theme.BEZEL);
			g.fill(0, H - 1 - i, in[i], 1, Theme.BEZEL);
			g.fill(W - in[i], H - 1 - i, in[i], 1, Theme.BEZEL);
		}
	}

	// ---------------------------------------------------------------- input

	private static boolean inside(int x, int y) {
		return x >= 0 && y >= 0 && x < W && y < H;
	}

	public void mouseDown(int x, int y) {
		if (!inside(x, y)) return;
		pressed = true;
		dragging = false;
		pressX = lastX = x;
		pressY = lastY = y;
	}

	public void mouseMove(int x, int y) {
		if (!pressed) return;
		if (!dragging && (Math.abs(x - pressX) > 3 || Math.abs(y - pressY) > 3)) dragging = true;
		if (dragging && !locked && !calls.showing()) current().drag(x, y, x - lastX, y - lastY);
		lastX = x;
		lastY = y;
	}

	public void mouseUp(int x, int y) {
		if (!pressed) return;
		pressed = false;
		boolean wasDrag = dragging;
		dragging = false;
		if (guestCall()) return;
		if (calls.showing()) {
			if (!wasDrag) callScreen.tap(pressX, pressY);
			return;
		}
		if (locked) {
			if (askCode) lock.tap(pressX, pressY);
			else unlock();
			return;
		}
		if (!wasDrag) tap(pressX, pressY);
	}

	public void scroll(int x, int y, double amount) {
		if (locked || calls.showing() || !inside(x, y)) return;
		current().scroll(x, y, amount);
	}

	private void tap(int x, int y) {
		if (banner != null && y >= STATUS_H && y < STATUS_H + 30) {
			Notice n = banner;
			banner = null;
			bannerTicks = 0;
			if (n.open() != null && !guest) {
				click();
				notices.remove(n);
				n.open().run();
			}
			return;
		}
		if (y >= H - NAV_H) {
			// A page has no home bar, and no home to go to.
			if (guest) return;
			if (!stack.isEmpty()) click();
			goHome();
			return;
		}
		App a = current();
		if (!a.fullScreen() && y < TOP) {
			if (y < STATUS_H) return;
			if (x < 22) {
				click();
				back();
			} else if (x >= W - ACTION2_LEFT_OF_EDGE && x < W - 20 && a.action2() != null) {
				click();
				a.onAction2();
			} else if (x >= W - 22 && a.action() != null) {
				click();
				a.onAction();
			}
			return;
		}
		a.tap(x, y);
	}

	public boolean key(Key k) {
		if (k == Key.S && canFill()) {
			click();
			toggleFill();
			return true;
		}
		if (guestCall()) return true;
		if (calls.showing()) {
			if (k == Key.ESCAPE) putAway();
			else callScreen.key(k);
			return true;
		}
		if (locked) {
			if (k == Key.ESCAPE) putAway();
			else if (!askCode) unlock();
			else if (k == Key.BACKSPACE) codeErase();
			return true;
		}
		if (k == Key.ESCAPE) {
			back();
			return true;
		}
		if (focus != null) {
			// While a text field has focus, letters are text and nothing else.
			if (k.typing()) return false;
			if (focus.key(k, k == Key.PASTE ? host.clipboard() : null)) return true;
		}
		return current().key(k);
	}

	public void keyUp(Key k) {
		if (!locked && !calls.showing()) current().keyUp(k);
	}

	public boolean typed(String s) {
		if (s == null || s.isEmpty()) return false;
		if (calls.showing()) return true;
		if (locked) {
			if (!askCode) unlock();
			for (int i = 0; i < s.length() && askingCode(); i++) {
				if (Character.isDigit(s.charAt(i))) codeDigit(s.charAt(i) - '0');
			}
			return true;
		}
		if (focus != null) {
			focus.typed(s);
			return true;
		}
		return current().typed(s);
	}
}
