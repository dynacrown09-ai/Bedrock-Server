package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.ClipBook;
import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Clip;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Messages;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Tok;
import com.dynacrown.pocketphone.phone.apps.Catalog;
import com.dynacrown.pocketphone.phone.apps.ChatApp;
import com.dynacrown.pocketphone.phone.apps.StoreItemApp;
import com.dynacrown.pocketphone.phone.apps.TokApp;
import com.dynacrown.pocketphone.phone.apps.TokCommentsApp;
import com.dynacrown.pocketphone.phone.apps.TokPostApp;
import com.dynacrown.pocketphone.phone.apps.TokShareApp;

/** Checks of DynaTok: the server's book of videos, and the app. Run by {@link SelfTest}. */
final class TokTest {
	private static final String ALEX = FakeHost.ALEX, STEVE = FakeHost.STEVE, ME = FakeHost.ME;

	private TokTest() {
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

	private static List<int[]> frames(int n, int seed) {
		List<int[]> frames = new ArrayList<>();
		java.util.Random r = new java.util.Random(seed);
		int tint = r.nextInt(64);
		for (int f = 0; f < n; f++) {
			// A sky, ground and a block that moves a little from one picture to the next, as a filmed one does.
			int[] px = new int[Clip.PW * Clip.PH];
			int bx = 20 + (f * 7 + seed * 13) % (Clip.PW - 80), by = 150 + (f * 3) % 120;
			for (int y = 0; y < Clip.PH; y++) {
				for (int x = 0; x < Clip.PW; x++) {
					int c = y < 240 ? 0xFF000000 | (90 + tint + y / 4) << 16 | (150 + y / 4) << 8 | 235 : 0xFF000000 | (70 + tint) << 16 | (150 - (y - 240) / 4) << 8 | 60;
					if (x >= bx && x < bx + 60 && y >= by && y < by + 60) c = 0xFF8A5A2B + (f % 16 << 8);
					px[y * Clip.PW + x] = c;
				}
			}
			frames.add(px);
		}
		return frames;
	}

	private static byte[] video(int n, int seed) {
		return Clip.bytes(1_700_000_000_000L + seed, frames(n, seed));
	}

	/** A file as the camera wrote it when pictures were 54 by 30: blue, with one red pixel at (1, 1). */
	private static byte[] oldVideo(int n) {
		return oldVideo(n, 54, 30, 10);
	}

	private static byte[] oldVideo(int n, int w, int h, int fps) {
		java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
		try {
			java.io.DataOutputStream head = new java.io.DataOutputStream(out);
			head.writeBytes("PPV1");
			head.writeShort(w);
			head.writeShort(h);
			head.writeByte(fps);
			head.writeShort(n);
			head.writeLong(1_600_000_000_000L);
			java.util.zip.DeflaterOutputStream z = new java.util.zip.DeflaterOutputStream(out);
			byte[] first = new byte[w * h * 2];
			for (int i = 0; i < w * h; i++) {
				int v = i == w + 1 ? 0xF800 : 0x001F;
				first[i * 2] = (byte) (v >> 8);
				first[i * 2 + 1] = (byte) v;
			}
			z.write(first);
			// Every further picture is the same: no difference.
			for (int k = 1; k < n; k++) z.write(new byte[w * h * 2]);
			z.finish();
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		return out.toByteArray();
	}

	static void run(Path tmp) throws Exception {
		format();
		book(tmp);
		limits();
		app(tmp);
		sharing(tmp);
		posting(tmp);
		hostile(tmp);
		page(tmp);
		pageOfNewPhone(tmp);
		version();
		desk(tmp);
	}

	// ------------------------------------------------------------------ the photos and videos as a page of the laptop's browser

	private static List<String> shown(com.dynacrown.pocketphone.phone.DeskPhotos d, int w, int h) {
		ImageGfx g = new ImageGfx(w, h, 1);
		List<String> heard = new ArrayList<>();
		g.heard = heard;
		d.render(g, w, h, -100, -100);
		return heard;
	}

	private static void press(com.dynacrown.pocketphone.phone.DeskPhotos d, int[] at) {
		d.down(at[0], at[1]);
		d.up(at[0], at[1]);
	}

	/** The laptop shows what the phone's Photos app shows: the same photos, the same videos. */
	private static void desk(Path tmp) throws Exception {
		Sim sim = phone(tmp, "desk");
		Phone p = sim.phone;
		com.dynacrown.pocketphone.phone.DeskPhotos d = new com.dynacrown.pocketphone.phone.DeskPhotos(p);
		int w = 258, h = 129;
		List<String> photos = sim.host.photos();
		List<String> said = shown(d, w, h);
		eq("desk: the page lists the phone's photos, the newest is looked at (" + d.state() + ")", "tab=photos count=" + photos.size() + " at=0 shown=" + photos.get(0), d.state());
		eq("desk: and says how many there are", true, said.contains("Photos") && said.contains("Videos") && said.contains("1 of " + photos.size()));
		ImageGfx g = new ImageGfx(w, h, 1);
		d.render(g, w, h, -100, -100);
		int[] first = g.px.clone();
		press(d, com.dynacrown.pocketphone.phone.DeskPhotos.cellAt(1));
		shown(d, w, h);
		eq("desk: a click on a small picture shows that photo large", "tab=photos count=" + photos.size() + " at=1 shown=" + photos.get(1), d.state());
		g = new ImageGfx(w, h, 1);
		d.render(g, w, h, -100, -100);
		int differ = 0, viewer = 0;
		for (int y = 0; y < h - 14; y++) {
			for (int x = com.dynacrown.pocketphone.phone.DeskPhotos.LIST_W; x < w; x++) {
				viewer++;
				if (g.px[y * w + x] != first[y * w + x]) differ++;
			}
		}
		eq("desk: and the large picture is another one (" + differ + " of " + viewer + " dots)", true, differ > viewer / 10);
		eq("desk: the arrow keys go through the list", "true at=2 true at=1", d.key(Key.RIGHT) + " " + stateAt(d, w, h) + " " + d.key(Key.LEFT) + " " + stateAt(d, w, h));
		d.scroll(10, 60, -40);
		shown(d, w, h);
		press(d, new int[] {w - 9, h - 6});
		eq("desk: the arrow below goes to the next photo, wherever the list is", "at=2", stateAt(d, w, h));

		// Videos: none at first, then one that plays.
		press(d, com.dynacrown.pocketphone.phone.DeskPhotos.tabAt(true));
		said = shown(d, w, h);
		eq("desk: the videos have their own list; none yet (" + d.state() + ")", true, d.state().startsWith("tab=videos count=0 at=-1") && said.contains("No videos yet"));
		String name = Clip.save(Clip.dir(sim.host), sim.host.manualNow - 5000, frames(20, 7));
		String other = Clip.save(Clip.dir(sim.host), sim.host.manualNow - 90_000, frames(8, 9));
		shown(d, w, h);
		eq("desk: a video filmed with the phone is there, the newest first (" + d.state() + ")", true, d.state().startsWith("tab=videos count=2 at=0 shown=" + name + " paused=false"));
		sim.host.manualNow += 400;
		shown(d, w, h);
		boolean ran = d.state().endsWith("ms=400");
		press(d, new int[] {com.dynacrown.pocketphone.phone.DeskPhotos.LIST_W + 60, 50});
		sim.host.manualNow += 400;
		shown(d, w, h);
		eq("desk: it plays, and a click on it stops it (" + d.state() + ")", "true true", ran + " " + d.state().endsWith("paused=true silent=false ms=400"));
		eq("desk: space lets it go on, M silences it", true, d.key(Key.SPACE) && d.key(Key.M) && d.state().contains("paused=false silent=true"));
		press(d, com.dynacrown.pocketphone.phone.DeskPhotos.cellAt(1));
		shown(d, w, h);
		eq("desk: the other video is chosen from the list, and begins at its beginning (" + d.state() + ")", true, d.state().startsWith("tab=videos count=2 at=1 shown=" + other) && d.state().endsWith("ms=0"));
		Clip.delete(Clip.dir(sim.host), other);
		shown(d, w, h);
		eq("desk: a video deleted on the phone is gone from the page (" + d.state() + ")", true, d.state().startsWith("tab=videos count=1 at=0 shown=" + name));
		press(d, com.dynacrown.pocketphone.phone.DeskPhotos.tabAt(false));
		shown(d, w, h);
		eq("desk: back at the photos, the one looked at before is still chosen", "at=2", stateAt(d, w, h));
		boolean there = d.key(Key.TAB) && d.state().startsWith("tab=videos"), back = d.key(Key.TAB) && d.state().startsWith("tab=photos");
		eq("desk: the tab key changes between photos and videos", "true true", there + " " + back);
		// A small page and a large one: nothing is drawn outside, nothing fails.
		for (int[] size : new int[][] {{120, 60}, {421, 207}, {90, 30}}) {
			ImageGfx any = new ImageGfx(size[0], size[1], 1);
			d.render(any, size[0], size[1], 5, 5);
		}
		eq("desk: the page can be small or fill the screen", true, true);
		// "-Ddesk.pictures=<folder>": the page as pictures, to look at.
		String folder = System.getProperty("desk.pictures");
		if (folder != null) {
			int scale = 3;
			for (int n = 0; n < 2; n++) {
				press(d, com.dynacrown.pocketphone.phone.DeskPhotos.tabAt(n == 1));
				ImageGfx big = new ImageGfx(w * scale, h * scale, scale);
				d.render(big, w, h, -100, -100);
				java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w * scale, h * scale, java.awt.image.BufferedImage.TYPE_INT_RGB);
				img.setRGB(0, 0, w * scale, h * scale, big.px, 0, w * scale);
				javax.imageio.ImageIO.write(img, "png", Path.of(folder, n == 0 ? "desk-photos.png" : "desk-videos.png").toFile());
			}
			System.out.println("desk: " + d.state());
		}
	}

	private static String stateAt(com.dynacrown.pocketphone.phone.DeskPhotos d, int w, int h) {
		shown(d, w, h);
		for (String part : d.state().split(" ")) if (part.startsWith("at=")) return part;
		return "";
	}

	// ------------------------------------------------------------------ DynaTok as a page of the laptop's browser

	/** Whether anything is drawn where the phone's frame is: a column of the picture left of the display. */
	private static boolean frame(Sim sim) {
		int[] px = sim.renderPixels(-100, -100);
		int w = Sim.VW * sim.scale, x = (Sim.OX - 3) * sim.scale;
		for (int y = 0; y < Sim.VH * sim.scale; y++) {
			if (px[y * w + x] != px[0]) return true;
		}
		return false;
	}

	/** The phone shows DynaTok alone: no frame, no status bar, no home bar, and no way to the rest of the phone. */
	private static void page(Path tmp) throws Exception {
		Sim sim = phone(tmp, "page");
		Phone p = sim.phone;
		p.store.install(Catalog.TOK);
		p.launch(new ChatApp(ALEX));
		eq("page: before, the phone shows its clock and whatever was open", true, sim.textDrawn(p.timeText()) && p.current() instanceof ChatApp && !p.guest());
		boolean framed = frame(sim);
		p.guest(new TokApp());
		eq("page: DynaTok is what is shown, and it is the first screen", "true true true", (p.current() instanceof TokApp) + " " + p.guest() + " " + p.guestRoot());
		eq("page: no clock of the phone is drawn", false, sim.textDrawn(p.timeText()));
		eq("page: the phone has a frame, the page has none", "true false", framed + " " + frame(sim));
		tap(sim, Phone.W / 2, Phone.H - 4);
		eq("page: a tap where the home bar was leads nowhere", true, p.current() instanceof TokApp);
		p.back();
		sim.key(Key.ESCAPE);
		eq("page: the way back ends at DynaTok, and the phone is not put away", "true false", (p.current() instanceof TokApp) + " " + sim.host.wantClose);
		sim.host.wantClose = false;
		eq("page: the key for the large picture does nothing", false, p.canFill());
		sim.host.alertTitle = null;
		p.notify("Alex", "are you there?", () -> p.launch(new ChatApp(ALEX)));
		boolean banner = sim.textDrawn("are you there?");
		tap(sim, Phone.W / 2, Phone.STATUS_H + 10);
		eq("page: a message does not come over the page, and cannot be opened from it", "false true Alex", banner + " " + (p.current() instanceof TokApp) + " " + sim.host.alertTitle);
		p.current().onAction();
		eq("page: posting opens over it, with a way back", "true false", (p.current() instanceof TokPostApp) + " " + p.guestRoot());
		p.back();
		eq("page: and back is DynaTok again", true, p.current() instanceof TokApp && p.guestRoot());
		p.guestEnd();
		eq("page: when the page is gone the phone is at its first page", "false false", p.guest() + " " + (p.current() instanceof TokApp));
		p.guest(new TokApp());
		p.open();
		eq("page: taken out of the pocket, it is a whole phone again", "false true", p.guest() + " " + sim.textDrawn(p.timeText()));
	}

	/** The version the phone's Settings show is the version of the mod: the number was left behind once. */
	private static void version() throws Exception {
		Path file = Path.of("gradle.properties");
		if (!Files.isRegularFile(file)) return;
		String mod = "";
		for (String line : Files.readAllLines(file)) if (line.startsWith("mod_version=")) mod = line.substring("mod_version=".length()).trim();
		eq("settings: the version shown is the version of the mod", mod, com.dynacrown.pocketphone.phone.apps.SettingsApp.VERSION);
	}

	/** A new phone has no Dyna Cloud account: the page asks for the password first, as the phone would, and then shows DynaTok. */
	private static void pageOfNewPhone(Path tmp) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, "pagenew"), 1, true);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		Phone p = sim.phone;
		// What the laptop's door does when the page comes up.
		p.open();
		p.unlock();
		p.guest(new TokApp());
		ticks(sim, 2);
		eq("page, new phone: it asks for a Dyna Cloud password in the page", "true true", (p.current() instanceof com.dynacrown.pocketphone.phone.apps.CloudApp) + " " + p.guest());
		eq("page, new phone: and what it asks is drawn, without the phone's clock", "true false", sim.textDrawn("Dyna Cloud") + " " + sim.textDrawn(p.timeText()));
		p.key(Key.ESCAPE);
		p.back();
		eq("page, new phone: there is no way round it", true, p.current() instanceof com.dynacrown.pocketphone.phone.apps.CloudApp);
		p.typed("lava-bucket9");
		p.key(Key.ENTER);
		ticks(sim, 2);
		p.typed("lava-bucket9");
		p.key(Key.ENTER);
		ticks(sim, 10);
		eq("page, new phone: the password typed in the page makes the account, and DynaTok follows", "IN DynaTok true true", p.cloud.state() + " " + p.current().usageName() + " " + p.guest() + " " + p.guestRoot());
		p.key(Key.BACKSPACE);
		p.key(Key.ENTER);
		tap(sim, Phone.W / 2, Phone.H / 2);
		ticks(sim, 2);
		eq("page, new phone: keys and a tap in the page do not lead out of DynaTok", "DynaTok true", p.current().usageName() + " " + p.guest());
	}

	// ------------------------------------------------------------------ what counts as a video

	private static void format() {
		byte[] good = video(12, 1);
		eq("video: a filmed one is taken, with its pictures counted", 12, ClipBook.frames(good));
		eq("video: cut short", -1, ClipBook.frames(Arrays.copyOf(good, good.length - 5)));
		eq("video: with a byte too many", -1, ClipBook.frames(Arrays.copyOf(good, good.length + 1)));
		eq("video: nothing, and no video at all", "-1 -1 -1", ClipBook.frames(null) + " " + ClipBook.frames(new byte[0]) + " " + ClipBook.frames("PPV1 but then just some text that goes on".getBytes()));
		byte[] claims = good.clone();
		claims[10] = 13;
		eq("video: more pictures announced than there are", -1, ClipBook.frames(claims));
		claims[10] = 11;
		eq("video: fewer pictures announced than there are", -1, ClipBook.frames(claims));
		byte[] wide = good.clone();
		wide[5] = (byte) 200;
		eq("video: another picture size than the camera's", -1, ClipBook.frames(wide));
		byte[] many = good.clone();
		many[9] = 0x7F;
		eq("video: more pictures than the camera can film", -1, ClipBook.frames(many));
		eq("video: the longest the camera films still fits the limit", true, 19 + Protocol.CLIP_MAX_FRAMES * (4 + Protocol.CLIP_FRAME_BYTES) <= Protocol.TOK_MAX_BYTES && ClipBook.frames(video(Protocol.CLIP_MAX_FRAMES, 2)) == 400);
		// Videos from before the camera got faster: half as many pictures a second, the same twenty seconds.
		byte[] slow = Clip.bytes(1_700_000_000_000L, frames(200, 3), Protocol.CLIP_FPS_OLD);
		eq("video: twenty seconds at the old speed are accepted", "200 10", ClipBook.frames(slow) + " " + ClipBook.fps(slow));
		eq("video: more than twenty seconds at the old speed is for an admin to post", 201, ClipBook.frames(Clip.bytes(1_700_000_000_000L, frames(201, 3), Protocol.CLIP_FPS_OLD)));
		byte[] fast = good.clone();
		fast[8] = 30;
		eq("video: a speed no camera films at", -1, ClipBook.frames(fast));
		eq("video: the old speed plays at the old speed", 20_000, Clip.read(slow).millis());
		eq("video: what the server takes, the phone can play", 12, Clip.read(good).frames.size());
		eq("video: the camera films upright, four pixels for each one the phone's screen counts", "252x448 126x224 true", Clip.PW + "x" + Clip.PH + " " + Clip.W + "x" + Clip.H + " " + (Clip.W == Phone.W && Clip.H == Phone.H));
		eq("video: a new one says its shape", "252x448", Clip.read(good).w + "x" + Clip.read(good).h);
		// A video from before they were upright: lying on its side. It still plays, in its own shape.
		byte[] lying = oldVideo(3, Clip.OLD_W, Clip.OLD_H, 20);
		Clip lay = Clip.read(lying);
		eq("video: one that lies on its side is still taken and keeps its shape", "3 216x120", ClipBook.frames(lying) + " " + (lay == null ? null : lay.w + "x" + lay.h));
		// One from 0.4: upright, as fine as the screen counts, plain pixels. It still plays.
		byte[] before = oldVideo(3, Clip.W, Clip.H, 20);
		Clip was4 = Clip.read(before);
		eq("video: one filmed before 0.5.0 is still taken and plays", "3 126x224 ff0000ff", ClipBook.frames(before) + " " + (was4 == null ? null : was4.w + "x" + was4.h + " " + Integer.toHexString(was4.frames.get(2)[0])));
		// What says it is a new video but holds no pictures is none.
		byte[] fake = good.clone();
		for (int i = 23; i < 60; i++) fake[i] = 0;
		eq("video: pictures that are no pictures", -1, ClipBook.frames(fake));
		byte[] huge = good.clone();
		huge[4] = 0x7E;
		eq("video: a size no screen has", "-1 true", ClipBook.frames(huge) + " " + (Clip.read(huge) == null));
		eq("video: and is shown whole, in the middle of the screen", "0,77,126,70", java.util.Arrays.toString(Clip.fit(216, 120, 0, 0, Phone.W, Phone.H)).replaceAll("[\\[\\] ]", ""));
		eq("video: an upright one fills the screen", "0,0,126,224", java.util.Arrays.toString(Clip.fit(Clip.PW, Clip.PH, 0, 0, Phone.W, Phone.H)).replaceAll("[\\[\\] ]", ""));

		// A video from before the pictures grew: half as wide, half as high.
		byte[] old = oldVideo(3);
		Clip was = Clip.read(old);
		eq("video: an old, smaller video is still taken", 3, ClipBook.frames(old));
		int[] f2 = was == null ? new int[0] : was.frames.get(2);
		eq("video: and plays, every pixel four wide and four high", true, was != null && was.w == Clip.OLD_W && was.h == Clip.OLD_H && f2.length == Clip.OLD_W * Clip.OLD_H
				&& f2[0] == 0xFF0000FF && f2[3] == f2[0] && f2[3 * Clip.OLD_W + 3] == f2[0]
				&& f2[4 * Clip.OLD_W + 4] == 0xFFFF0000 && f2[7 * Clip.OLD_W + 7] == 0xFFFF0000 && f2[8 * Clip.OLD_W + 8] == 0xFF0000FF);
		// And one from the size in between.
		byte[] mid = oldVideo(3, 108, 60, 20);
		Clip midClip = Clip.read(mid);
		int[] m2 = midClip == null ? new int[0] : midClip.frames.get(1);
		eq("video: a video of the middle size is taken and plays doubled", true, ClipBook.frames(mid) == 3 && midClip != null && m2.length == Clip.OLD_W * Clip.OLD_H
				&& m2[2 * Clip.OLD_W + 2] == 0xFFFF0000 && m2[3 * Clip.OLD_W + 3] == 0xFFFF0000 && m2[4 * Clip.OLD_W + 4] == 0xFF0000FF && m2[Clip.OLD_W + 1] == 0xFF0000FF);
		byte[] odd = old.clone();
		odd[5] = 55;
		eq("video: any other size is not", "-1 true", ClipBook.frames(odd) + " " + (Clip.read(odd) == null));
	}

	// ------------------------------------------------------------------ the server's book

	/** A server with three players, and everything it sent, as "to type". */
	private static final class Server {
		final List<String> sent = new ArrayList<>();
		final List<Map<String, Object>> packets = new ArrayList<>();
		final long[] clock = {1_800_000_000_000L};
		final ClipBook book = new ClipBook((to, json) -> {
			Map<String, Object> p = Json.readObject(json);
			sent.add(to + " " + p.get("t"));
			p.put("to", to);
			packets.add(p);
		}, () -> clock[0]);

		Server() {
			book.join("a", "Ann");
			book.join("b", "Bob");
			book.join("c", "Cy");
		}

		void say(String from, String type, Object... kv) {
			Map<String, Object> m = Json.map(kv);
			m.put("t", type);
			book.handle(from, m);
		}

		void upload(String from, byte[] data, String text) {
			int per = Protocol.TOK_CHUNK_BYTES, parts = (data.length + per - 1) / per;
			say(from, Protocol.TOK_UP, "size", data.length, "parts", parts, "text", text);
			for (int i = 0; i < parts; i++) say(from, Protocol.TOK_CHUNK, "i", i, "d", Base64.getEncoder().encodeToString(Arrays.copyOfRange(data, i * per, Math.min(data.length, (i + 1) * per))));
		}

		Map<String, Object> last(String to, String type) {
			for (int i = packets.size() - 1; i >= 0; i--) {
				if (to.equals(packets.get(i).get("to")) && type.equals(packets.get(i).get("t"))) return packets.get(i);
			}
			return Map.of();
		}

		int count(String to, String type) {
			return (int) sent.stream().filter(s -> s.equals(to + " " + type)).count();
		}

		void later(long ms) {
			clock[0] += ms;
		}
	}

	private static void book(Path tmp) throws Exception {
		Server s = new Server();
		byte[] one = video(30, 3);
		eq("book: the video needs several chunks", true, one.length > 3 * Protocol.TOK_CHUNK_BYTES);
		s.upload("a", one, "  My first\nvideo \u00a7k ");
		Map<String, Object> done = s.last("a", Protocol.TOK_DONE);
		eq("book: put up, and the author is told its number", "true 1", done.get("ok") + " " + done.get("id"));
		Map<String, Object> news = s.last("b", Protocol.TOK_NEW);
		eq("book: everyone hears of it, with author, cleaned text and length", "1 a Ann My first video k 30 " + one.length,
				news.get("id") + " " + news.get("a") + " " + news.get("name") + " " + news.get("x") + " " + news.get("frames") + " " + news.get("size"));
		eq("book: the author too, and nobody twice", "1 1 1", s.count("a", Protocol.TOK_NEW) + " " + s.count("b", Protocol.TOK_NEW) + " " + s.count("c", Protocol.TOK_NEW));

		// Fetching it back, part by part.
		java.io.ByteArrayOutputStream got = new java.io.ByteArrayOutputStream();
		s.say("b", Protocol.TOK_GET, "id", 1, "i", 0);
		long n = Json.num(s.last("b", Protocol.TOK_PART).get("n"), 0);
		for (int i = 0; i < n; i++) {
			s.say("b", Protocol.TOK_GET, "id", 1, "i", i);
			got.write(Base64.getDecoder().decode(Json.str(s.last("b", Protocol.TOK_PART).get("d"), "")));
		}
		eq("book: fetched in parts, it is the same video", true, Arrays.equals(one, got.toByteArray()));
		int parts = s.count("b", Protocol.TOK_PART);
		s.say("b", Protocol.TOK_GET, "id", 1, "i", n);
		s.say("b", Protocol.TOK_GET, "id", 1, "i", -1);
		eq("book: a part that does not exist is not answered", parts, s.count("b", Protocol.TOK_PART));
		s.say("b", Protocol.TOK_GET, "id", 77, "i", 0);
		eq("book: a video that does not exist is said to be gone", 77L, Json.num(s.last("b", Protocol.TOK_GONE).get("id"), 0));
		eq("book: fetching is not watching", 0L, Json.num(s.last("b", Protocol.TOK_UPDATE).get("views"), 0));

		// Watching, liking, commenting.
		s.say("b", Protocol.TOK_VIEW, "id", 1);
		s.say("b", Protocol.TOK_VIEW, "id", 1);
		s.say("c", Protocol.TOK_VIEW, "id", 1);
		eq("book: each player counts once as a viewer", 2L, Json.num(s.last("a", Protocol.TOK_UPDATE).get("views"), 0));
		s.say("b", Protocol.TOK_LIKE, "id", 1);
		Map<String, Object> upd = s.last("c", Protocol.TOK_UPDATE);
		eq("book: a like is told to all, with who and the new count", "1 b true", upd.get("likes") + " " + upd.get("by") + " " + upd.get("on"));
		eq("book: and the author gets a note", "like b 1", s.last("a", Protocol.TOK_NOTE).get("kind") + " " + s.last("a", Protocol.TOK_NOTE).get("from") + " " + s.last("a", Protocol.TOK_NOTE).get("id"));
		s.say("b", Protocol.TOK_LIKE, "id", 1);
		eq("book: liking again takes it back", "0 false", s.last("c", Protocol.TOK_UPDATE).get("likes") + " " + s.last("c", Protocol.TOK_UPDATE).get("on"));
		int notes = s.count("a", Protocol.TOK_NOTE);
		s.say("a", Protocol.TOK_LIKE, "id", 1);
		s.say("a", Protocol.TOK_COMMENT, "id", 1, "text", "thanks all");
		eq("book: no note about what you do to your own video", notes, s.count("a", Protocol.TOK_NOTE));
		s.say("c", Protocol.TOK_COMMENT, "id", 1, "text", "x".repeat(400));
		Map<String, Object> cmt = s.last("b", Protocol.TOK_COMMENTED);
		eq("book: a comment goes to all, cut to its limit", "c 2 " + Protocol.MAX_COMMENT_TEXT, cmt.get("a") + " " + cmt.get("nc") + " " + Json.str(cmt.get("x"), "").length());
		s.say("c", Protocol.TOK_COMMENT, "id", 1, "text", "   ");
		eq("book: an empty comment is none", 2L, Json.num(s.last("b", Protocol.TOK_COMMENTED).get("nc"), 0));
		s.say("b", Protocol.TOK_OPEN, "id", 1);
		Map<String, Object> detail = s.last("b", Protocol.TOK_DETAIL);
		eq("book: opening it gives its facts and comments", "Ann 1 false 2 2", detail.get("name") + " " + detail.get("likes") + " " + detail.get("liked") + " " + detail.get("views") + " " + Json.list(detail.get("comments")).size());
		s.say("a", Protocol.TOK_SYNC);
		Map<String, Object> state = s.last("a", Protocol.TOK_STATE);
		eq("book: the list says whether you liked it", true, Json.obj(Json.list(state.get("videos")).get(0)).get("liked"));

		// A second one; the list is newest first.
		s.later(20_000);
		s.upload("b", video(5, 4), "Bob's");
		s.say("c", Protocol.TOK_SYNC);
		List<Object> list = Json.list(s.last("c", Protocol.TOK_STATE).get("videos"));
		eq("book: newest first", "2 1", Json.obj(list.get(0)).get("id") + " " + Json.obj(list.get(1)).get("id"));

		// Saved and read back.
		Path dir = Files.createTempDirectory(tmp, "tokbook");
		eq("book: there is something to save", true, s.book.dirty());
		s.book.save(dir);
		eq("book: saved: a list and a file for each video", "true true true false", Files.isRegularFile(dir.resolve("dynatok.json")) + " " + Files.isRegularFile(dir.resolve("dynatok/1.ppv")) + " " + Files.isRegularFile(dir.resolve("dynatok/2.ppv")) + " " + s.book.dirty());
		eq("book: the pictures are not in the list file", true, Files.size(dir.resolve("dynatok.json")) < 2000);
		Server back = new Server();
		back.book.load(dir);
		back.say("b", Protocol.TOK_OPEN, "id", 1);
		detail = back.last("b", Protocol.TOK_DETAIL);
		eq("book: read back with likes, viewers and comments", "2 1 2 2 30", back.book.count() + " " + detail.get("likes") + " " + detail.get("views") + " " + Json.list(detail.get("comments")).size() + " " + detail.get("frames"));
		back.later(20_000);
		back.upload("c", video(4, 5), "");
		eq("book: numbers go on where they stopped", 3L, Json.num(back.last("c", Protocol.TOK_DONE).get("id"), 0));

		// Deleting.
		s.say("b", Protocol.TOK_DELETE, "id", 1);
		eq("book: only the author deletes a video", "2 You can only delete your own videos", s.book.count() + " " + s.last("b", Protocol.TOK_ERROR).get("text"));
		s.say("a", Protocol.TOK_DELETE, "id", 1);
		eq("book: deleted, and all are told", "1 1", s.book.count() + " " + s.last("c", Protocol.TOK_GONE).get("id"));
		s.book.save(dir);
		eq("book: its file is deleted too", "false true", Files.exists(dir.resolve("dynatok/1.ppv")) + " " + Files.exists(dir.resolve("dynatok/2.ppv")));

		// Files that were tampered with.
		Files.write(dir.resolve("dynatok/2.ppv"), "not a video".getBytes());
		Server broken = new Server();
		broken.book.load(dir);
		eq("book: a video whose file is no video is left out", 0, broken.book.count());
		Files.writeString(dir.resolve("dynatok.json"), "{ this is not json");
		String problem = "";
		try {
			new Server().book.load(dir);
		} catch (java.io.IOException e) {
			problem = e.getMessage();
		}
		eq("book: an unreadable list is set aside, not lost", true, problem.contains("set aside") && Files.exists(dir.resolve("dynatok.json.broken")));
	}

	private static void limits() {
		Server s = new Server();
		byte[] v = video(3, 6);
		String d = Base64.getEncoder().encodeToString(v);

		s.say("a", Protocol.TOK_UP, "size", Protocol.TOK_MAX_BYTES + 1, "parts", Protocol.TOK_MAX_BYTES / Protocol.TOK_CHUNK_BYTES + 1, "text", "");
		eq("limits: too big", "false That video cannot be posted", s.last("a", Protocol.TOK_DONE).get("ok") + " " + s.last("a", Protocol.TOK_DONE).get("text"));
		s.say("a", Protocol.TOK_UP, "size", v.length, "parts", 5, "text", "");
		s.say("a", Protocol.TOK_UP, "size", 0, "parts", 0, "text", "");
		s.say("a", Protocol.TOK_UP, "size", -5, "parts", 1, "text", "");
		eq("limits: a wrong count of chunks, nothing, less than nothing", 4, s.count("a", Protocol.TOK_DONE));
		s.say("a", Protocol.TOK_CHUNK, "i", 0, "d", d);
		eq("limits: chunks without an announcement are dropped", "4 0", s.count("a", Protocol.TOK_DONE) + " " + s.book.count());

		s.say("a", Protocol.TOK_UP, "size", Protocol.TOK_CHUNK_BYTES + 1, "parts", 2, "text", "");
		s.say("a", Protocol.TOK_CHUNK, "i", 1, "d", d);
		eq("limits: chunks out of order end the upload", "false The video arrived damaged", s.last("a", Protocol.TOK_DONE).get("ok") + " " + s.last("a", Protocol.TOK_DONE).get("text"));
		s.say("a", Protocol.TOK_UP, "size", 10, "parts", 1, "text", "");
		s.say("a", Protocol.TOK_CHUNK, "i", 0, "d", d);
		eq("limits: more bytes than announced", "The video arrived damaged", s.last("a", Protocol.TOK_DONE).get("text"));
		s.say("a", Protocol.TOK_UP, "size", v.length, "parts", 1, "text", "");
		s.say("a", Protocol.TOK_CHUNK, "i", 0, "d", "***");
		eq("limits: what is not even data", 7, s.count("a", Protocol.TOK_DONE));
		byte[] junk = "this is certainly not a video of any kind".getBytes();
		s.upload("a", junk, "");
		eq("limits: what is no video is not put up", "That was not a video 0", s.last("a", Protocol.TOK_DONE).get("text") + " " + s.book.count());
		byte[] padded = Arrays.copyOf(v, v.length + 40);
		s.upload("a", padded, "");
		eq("limits: nor a video with something hidden behind it", "That was not a video 0", s.last("a", Protocol.TOK_DONE).get("text") + " " + s.book.count());
		eq("limits: nothing was announced to the others", 0, s.count("b", Protocol.TOK_NEW));

		// Someone who is not on the server.
		s.say("z", Protocol.TOK_SYNC);
		s.upload("z", v, "");
		eq("limits: a stranger gets nothing and posts nothing", "0 0", s.count("z", Protocol.TOK_STATE) + " " + s.book.count());

		// How often.
		s.later(5000);
		s.upload("a", v, "one");
		s.later(5000);
		s.upload("a", v, "two");
		eq("limits: ten seconds between two videos", "1 Wait a moment before posting again", s.book.count() + " " + s.last("a", Protocol.TOK_DONE).get("text"));
		for (int i = 0; i < Protocol.TOK_PER_PLAYER + 2; i++) {
			s.later(11_000);
			s.upload("a", v, "more " + i);
		}
		eq("limits: ten videos for one player", Protocol.TOK_PER_PLAYER + " You have 10 videos up. Delete one first", s.book.count() + " " + s.last("a", Protocol.TOK_DONE).get("text"));
		s.later(11_000);
		s.say("a", Protocol.TOK_DELETE, "id", 1);
		s.upload("a", v, "room again");
		eq("limits: after deleting one there is room", Protocol.TOK_PER_PLAYER, s.book.count());

		s.later(60_000);
		int before = s.count("b", Protocol.TOK_STATE);
		for (int i = 0; i < 100; i++) s.say("b", Protocol.TOK_SYNC);
		eq("limits: sixty reads in four seconds, the rest is dropped", 60, s.count("b", Protocol.TOK_STATE) - before);
		for (int i = 0; i < 30; i++) s.say("b", Protocol.TOK_LIKE, "id", 2);
		eq("limits: twelve writes in four seconds, then told to slow down", "12 Slow down a little", s.count("c", Protocol.TOK_UPDATE) + " " + s.last("b", Protocol.TOK_ERROR).get("text"));
		s.later(5000);
		for (int i = 0; i < Protocol.MAX_COMMENTS + 3; i++) {
			if (i % 10 == 0) s.later(5000);
			s.say("b", Protocol.TOK_COMMENT, "id", 2, "text", "c" + i);
		}
		eq("limits: fifty comments on one video", Protocol.MAX_COMMENTS + " This video has too many comments", Json.num(s.last("c", Protocol.TOK_COMMENTED).get("nc"), 0) + " " + s.last("b", Protocol.TOK_ERROR).get("text"));

		// The server keeps sixty; the oldest go.
		Server big = new Server();
		for (int p = 0; p < 7; p++) big.book.join("p" + p, "P" + p);
		for (int i = 0; i < 9; i++) {
			big.later(11_000);
			for (int p = 0; p < 7; p++) big.upload("p" + p, v, "");
		}
		big.say("a", Protocol.TOK_OPEN, "id", 3);
		big.say("b", Protocol.TOK_OPEN, "id", 4);
		eq("limits: sixty videos are kept, the oldest make room", "60 3 4", big.book.count() + " " + big.last("a", Protocol.TOK_GONE).get("id") + " " + big.last("b", Protocol.TOK_DETAIL).get("id"));
		big.say("a", Protocol.TOK_SYNC);
		eq("limits: the thirty newest are listed", Protocol.TOK_SYNCED, Json.list(big.last("a", Protocol.TOK_STATE).get("videos")).size());
	}

	// ------------------------------------------------------------------ the app

	private static Sim phone(Path tmp, String name) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, name), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		sim.phone.unlock();
		return sim;
	}

	private static void app(Path tmp) throws Exception {
		Sim sim = phone(tmp, "tok");
		Phone p = sim.phone;
		Catalog.Item item = Catalog.find(Catalog.TOK);
		eq("app: in the store, and not held back", "DynaTok Social false", item.name() + " " + item.category() + " " + Catalog.soon(Catalog.TOK));
		p.launch(new StoreItemApp(item));
		eq("app: its page offers it", true, sim.textDrawn("DynaTok") && sim.textDrawn("Get") && sim.textDrawn("Social"));
		p.goHome();

		eq("link: found in a text", "12 7 -1 -1 -1 -1", Tok.linkIn("dynatok://v/12") + " " + Tok.linkIn("look: dynatok://v/7!") + " " + Tok.linkIn("dynatok://v/") + " " + Tok.linkIn("dynatok://v/0") + " " + Tok.linkIn("nothing here") + " " + Tok.linkIn(null));
		eq("link: made and read back", 345L, Tok.linkIn(Tok.link(345)));
		eq("link: an absurdly long number is cut, not an error", 123456789012L, Tok.linkIn("dynatok://v/1234567890123456789012345"));

		TokApp.open(p, 2);
		eq("link: without the app, a tap leads to its page in the store", true, p.current() instanceof StoreItemApp && sim.textDrawn("DynaTok"));
		p.goHome();
		p.store.install(Catalog.TOK);

		TokApp app = new TokApp();
		p.launch(app);
		ticks(sim, 3);
		Tok tok = p.tok;
		eq("app: four videos are up, newest first", "4 4 3 2 1", tok.videos().size() + " " + tok.videos().get(0).id + " " + tok.videos().get(1).id + " " + tok.videos().get(2).id + " " + tok.videos().get(3).id);
		Tok.Video first = app.current();
		eq("app: the newest shows, with who and what", true, first.id == 4 && sim.textDrawn("Steve") && sim.textDrawn("Morning lap") && sim.textDrawn("1 of 4") && sim.textDrawn("8m"));
		eq("app: its pictures arrived and it plays", true, first.loaded() && !app.paused() && tok.clip(first).frames.size() == 80);
		int f0 = app.frame();
		ticks(sim, 20);
		eq("app: a second later it is ten pictures on", 10, app.frame() - f0);
		ticks(sim, 150);
		eq("app: at the end it starts over", true, app.frame() < 80);
		eq("app: watching counts as one view, however long", 1, first.views);
		eq("app: the one after is fetched ahead, without counting as watched", "true 2", tok.videos().get(1).loaded() + " " + tok.videos().get(1).views);

		tap(sim, 60, TokApp.VIDEO_Y + 20);
		int held = app.frame();
		ticks(sim, 20);
		eq("app: a tap on the video pauses", "true " + held, app.paused() + " " + app.frame());
		p.key(Key.SPACE);
		ticks(sim, 4);
		eq("app: Space plays on", true, !app.paused() && app.frame() != held);

		// Through the videos.
		p.key(Key.DOWN);
		ticks(sim, 8);
		eq("app: Down shows the next one, from its start", true, app.current().id == 3 && sim.textDrawn("Alex") && sim.textDrawn("Rainy day") && sim.textDrawn("2 of 4") && app.frame() < 10);
		tap(sim, Phone.W - 8 - 15, TokApp.NAV_Y + 7);
		ticks(sim, 8);
		eq("app: the arrow at the bottom too", 2L, app.current().id);
		p.scroll(60, 100, -1);
		ticks(sim, 8);
		eq("app: and the wheel", 1L, app.current().id);
		p.key(Key.DOWN);
		eq("app: after the last one there is nothing", 1L, app.current().id);
		p.key(Key.UP);
		p.key(Key.UP);
		ticks(sim, 8);
		eq("app: Up goes back", 3L, app.current().id);
		tap(sim, 8 + 15, TokApp.NAV_Y + 7);
		ticks(sim, 8);
		eq("app: back at the first", 4L, app.current().id);

		// Like.
		Tok.Video v = app.current();
		tap(sim, TokApp.ACTIONS_X + 11, TokApp.ACTIONS_Y + 10);
		ticks(sim, 2);
		eq("app: the heart likes", "1 true", v.likes + " " + v.liked);
		tap(sim, TokApp.ACTIONS_X + 11, TokApp.ACTIONS_Y + 10);
		ticks(sim, 2);
		eq("app: and takes it back", "0 false", v.likes + " " + v.liked);

		// Comments.
		p.key(Key.DOWN);
		p.key(Key.DOWN);
		ticks(sim, 8);
		v = app.current();
		eq("app: the Nether video has two comments", "2 2", v.id + " " + v.commentCount);
		tap(sim, TokApp.ACTIONS_X + 11, TokApp.ACTIONS_Y + 1 * TokApp.ACTION_STEP + 10);
		ticks(sim, 2);
		eq("app: the bubble opens them", true, p.current() instanceof TokCommentsApp && sim.textDrawn("Alex") && sim.textDrawn("lost my whole") && sim.textDrawn("worth it for the"));
		p.typed("how deep is it?");
		p.key(Key.ENTER);
		ticks(sim, 2);
		eq("app: a comment of mine is added", true, v.commentCount == 3 && v.comments.get(2).text().equals("how deep is it?") && v.comments.get(2).author().equals(ME) && sim.textDrawn("how deep is it?"));
		p.key(Key.ENTER);
		eq("app: Enter on an empty line adds nothing", 3, v.commentCount);
		p.back();
		eq("app: back at the video, with the new count", true, p.current() == app && sim.textDrawn("3"));

		// Save to the phone.
		eq("app: no videos on the phone yet", 0, Clip.list(Clip.dir(sim.host)).size());
		tap(sim, TokApp.ACTIONS_X + 11, TokApp.ACTIONS_Y + 3 * TokApp.ACTION_STEP + 10);
		List<String> mine = Clip.list(Clip.dir(sim.host));
		eq("app: Save puts it among the phone's own videos", "1 true", mine.size() + " " + mine.get(0).equals(v.savedAs));
		Clip kept = Clip.load(Clip.dir(sim.host), mine.get(0));
		eq("app: picture for picture the same", true, kept.frames.size() == 70 && Arrays.equals(kept.frames.get(69), tok.clip(v).frames.get(69)));
		for (int i = 0; i < 60; i++) sim.tick();
		tap(sim, TokApp.ACTIONS_X + 11, TokApp.ACTIONS_Y + 3 * TokApp.ACTION_STEP + 10);
		eq("app: saving twice keeps one", 1, Clip.list(Clip.dir(sim.host)).size());

		// Memory: only a few videos are held at once.
		for (int i = 0; i < 400; i++) sim.tick();
		sim.host.serverMod = false;
		eq("app: without the server it says so", true, sim.textDrawn("No signal"));
		sim.host.serverMod = true;
	}

	// ------------------------------------------------------------------ links

	private static void sharing(Path tmp) throws Exception {
		Sim sim = phone(tmp, "tokshare");
		Phone p = sim.phone;
		p.store.install(Catalog.TOK);
		TokApp app = new TokApp();
		p.launch(app);
		ticks(sim, 3);
		tap(sim, TokApp.ACTIONS_X + 11, TokApp.ACTIONS_Y + 2 * TokApp.ACTION_STEP + 10);
		eq("share: Send opens the page with the link", true, p.current() instanceof TokShareApp && sim.textDrawn("dynatok://v/4") && sim.textDrawn("Copy link") && sim.textDrawn("Alex"));
		TokShareApp share = (TokShareApp) p.current();
		tap(sim, 60, Phone.TOP + 5 + 11 + 18 + 6);
		eq("share: Copy link puts it on the clipboard", "dynatok://v/4 1", sim.host.copied + " " + sim.host.copies);
		for (int i = 0; i < 60; i++) sim.tick();
		int likes = p.tok.find(4).likes, views = p.tok.find(4).views;
		share.sendTo(ALEX);
		share.sendTo(ALEX);
		boolean said = sim.textDrawn("Sent to Alex");
		ticks(sim, 2);
		Messages.Conv conv = p.messages.existing(ALEX);
		Messages.Msg last = conv.msgs.get(conv.msgs.size() - 1);
		eq("share: sent to Alex as a message, once", true, last.mine && last.text.equals("dynatok://v/4") && !conv.msgs.get(conv.msgs.size() - 2).text.contains("dynatok") && said);
		ticks(sim, 80);
		eq("share: Alex tapped it: one more view, a like, an answer", "1 1 haha, watched it twice", (p.tok.find(4).views - views) + " " + (p.tok.find(4).likes - likes) + " " + conv.msgs.get(conv.msgs.size() - 1).text);
		eq("share: in the list of chats it reads as a video", "DynaTok video", ChatApp.preview("dynatok://v/4"));
		eq("share: a longer message stays as written", "look dynatok://v/4", ChatApp.preview("look dynatok://v/4"));

		// A friend sends one.
		for (int i = 0; i < 400; i++) sim.tick();
		p.goHome();
		sim.host.friendSendsVideo();
		ticks(sim, 2);
		eq("share: a link from a friend is announced", "Steve DynaTok video", p.notices.get(0).title() + " " + p.notices.get(0).body());
		for (int i = 0; i < 400; i++) sim.tick();
		p.launch(new ChatApp(STEVE));
		eq("share: in the chat it is a card to tap", true, sim.textDrawn("DynaTok video") && sim.textDrawn("Tap to watch") && !sim.textDrawn("dynatok://"));
		eq("share: a tap beside the card does nothing", true, tapChat(sim, Phone.W - 8) && p.current() instanceof ChatApp);
		// Somewhere down the left side is the card.
		tapChat(sim, 40);
		ticks(sim, 3);
		eq("share: the tap opens the app at that very video", true, p.current() instanceof TokApp t && t.current() != null && t.current().id == 2 && sim.textDrawn("Mina_Builds") && sim.textDrawn("3 of 4"));
		eq("share: and it plays", true, ((TokApp) p.current()).current().loaded());
		p.back();
		eq("share: back leads to the chat again", true, p.current() instanceof ChatApp);

		// A link inside a sentence.
		sim.host.incoming(STEVE, "watch this dynatok://v/1 it is great");
		ticks(sim, 2);
		eq("share: a link inside a sentence shows the sentence and can be tapped", true, sim.textDrawn("watch this") && sim.textDrawn("Tap to watch"));
		// The newest message is the lowest: from the bottom up, it is met first.
		for (int y = Phone.BOTTOM - 24; y > Phone.TOP + 3 && p.current() instanceof ChatApp; y -= 5) tap(sim, 30, y);
		ticks(sim, 3);
		eq("share: and opens too", 1L, p.current() instanceof TokApp t && t.current() != null ? t.current().id : -1L);

		// A link to a video that is not there.
		TokApp.open(p, 999);
		ticks(sim, 3);
		eq("share: a link to a deleted video says so", true, sim.textDrawn("This video is gone") && sim.textDrawn("Other videos"));
		tap(sim, 60, Phone.BOTTOM - 44 + 8);
		ticks(sim, 3);
		eq("share: and offers the others", true, ((TokApp) p.current()).current() != null);
	}

	/** Taps down the chat at this x until something other than the chat is in front; true when it reached the end. */
	private static boolean tapChat(Sim sim, int x) {
		for (int y = Phone.TOP + 3; y < Phone.BOTTOM - 22; y += 5) {
			tap(sim, x, y);
			if (!(sim.phone.current() instanceof ChatApp)) return false;
		}
		return true;
	}

	// ------------------------------------------------------------------ putting one up

	private static void posting(Path tmp) throws Exception {
		Sim sim = phone(tmp, "tokpost");
		Phone p = sim.phone;
		p.store.install(Catalog.TOK);
		TokApp app = new TokApp();
		p.launch(app);
		ticks(sim, 3);
		tap(sim, Phone.W - 10, Phone.STATUS_H + 8);
		eq("post: + opens the page; with no videos it says how to get one", true, p.current() instanceof TokPostApp && sim.textDrawn("No videos to post"));
		p.back();
		eq("post: a made-up file name is refused", "That video cannot be read", p.tok.upload("../phone.json", ""));

		String small = Clip.save(Clip.dir(sim.host), sim.host.manualNow - 5000, frames(20, 7));
		String big = Clip.save(Clip.dir(sim.host), sim.host.manualNow, frames(120, 8));
		long size = Clip.size(Clip.dir(sim.host), big);
		eq("post: the video takes many chunks", true, size > 10 * Protocol.TOK_CHUNK_BYTES);
		TokPostApp post = new TokPostApp();
		p.launch(post);
		eq("post: the newest video is chosen", true, big.equals(post.picked()) && sim.textDrawn("CHOOSE A VIDEO") && sim.textDrawn("0:06") && sim.textDrawn("0:01"));
		tap(sim, 6 + Clip.W / 2 + 6 + 20, Phone.TOP + 5 + 11 + 10);
		eq("post: a tap chooses another", small, post.picked());
		tap(sim, 20, Phone.TOP + 5 + 11 + 10);
		p.typed("My new base, finally");
		for (int i = 0; i < 400; i++) sim.tick();
		int notices = p.notices.size();
		tap(sim, 60, Phone.BOTTOM - 42 + 22 + 8);
		eq("post: Post starts sending and goes back to the videos", true, p.current() == app && p.tok.uploading() == Tok.Up.SENDING);
		eq("post: one at a time", "Wait for the other video", p.tok.upload(small, ""));
		int chunks = (int) ((size + Protocol.TOK_CHUNK_BYTES - 1) / Protocol.TOK_CHUNK_BYTES);
		ticks(sim, chunks / 2);
		eq("post: on its way, a chunk each tick", true, p.tok.uploadProgress() > 0.4f && p.tok.uploadProgress() < 0.6f && p.tok.videos().size() == 4);
		ticks(sim, chunks / 2 + 4);
		Tok.Video mine = app.current();
		eq("post: it is up, and the app shows it", true, p.tok.videos().size() == 5 && mine.id == 5 && mine.author.equals(ME) && sim.textDrawn("Dynacrown") && sim.textDrawn("1 of 5") && sim.textDrawn("My new base,"));
		eq("post: with every picture", true, mine.frames == 120 && mine.size == size && mine.loaded() && Arrays.equals(p.tok.clip(mine).frames.get(119), Clip.load(Clip.dir(sim.host), big).frames.get(119)));
		eq("post: no notice while the app is open", notices, p.notices.size());

		// The others react.
		ticks(sim, 130);
		eq("post: the others watched, liked and wrote", "3 2 1", mine.views + " " + mine.likes + " " + mine.commentCount);
		eq("post: and the phone says so", true, p.notices.size() == notices + 3 && p.notices.stream().anyMatch(n -> n.title().equals("Alex") && n.body().equals("liked your video")) && p.notices.stream().anyMatch(n -> n.title().equals("Steve") && n.body().equals("commented on your video")));
		eq("post: watching your own video does not count", false, mine.views > 3);

		// A notice leads to the video.
		p.goHome();
		for (int i = 0; i < 400; i++) sim.tick();
		p.notices.get(0).open().run();
		ticks(sim, 3);
		eq("post: a tap on the notice opens the video", true, p.current() instanceof TokApp t && t.current().id == 5);
		app = (TokApp) p.current();

		// Too soon for another.
		sim.host.tokReacts = false;
		p.tok.upload(small, "second");
		ticks(sim, 12);
		eq("post: a second one at once is refused, with the reason", "FAILED Wait a moment before posting again 5", p.tok.uploading() + " " + p.tok.uploadNote() + " " + p.tok.videos().size());
		sim.host.manualNow += 11_000;
		eq("post: later it goes through", null, p.tok.upload(small, "second"));
		ticks(sim, 12);
		eq("post: and is first", "6 second", p.tok.videos().get(0).id + " " + p.tok.videos().get(0).text);

		// Deleting.
		eq("post: someone else's video has no bin", null, stepTo(sim, app, 4).author.equals(ME) ? "mine" : app.action2());
		stepTo(sim, app, 6);
		eq("post: my own has one", "trash", app.action2());
		// "Your video is up" lies over the top of the screen for a moment.
		for (int i = 0; i < 400; i++) sim.tick();
		tap(sim, Phone.W - 30, Phone.STATUS_H + 8);
		eq("post: the bin asks first", true, sim.textDrawn("Delete video?") && p.tok.videos().size() == 6);
		p.back();
		eq("post: back means no", true, !sim.textDrawn("Delete video?") && sim.textDrawn("1 of 6") && p.tok.videos().size() == 6);
		tap(sim, Phone.W - 30, Phone.STATUS_H + 8);
		tap(sim, Phone.W - 10, Phone.STATUS_H + 8);
		ticks(sim, 3);
		eq("post: yes deletes it, and the next one shows", true, p.tok.videos().size() == 5 && p.tok.find(6) == null && app.current().id == 5);
		p.tok.delete(4);
		ticks(sim, 2);
		eq("post: someone else's video cannot be deleted", true, p.tok.find(4) != null);

		// Posted while away from the app.
		sim.host.manualNow += 11_000;
		p.goHome();
		for (int i = 0; i < 400; i++) sim.tick();
		notices = p.notices.size();
		p.tok.upload(small, "from the home screen");
		ticks(sim, 12);
		eq("post: away from the app, a notice tells when it is up", "DynaTok Your video is up", p.notices.size() == notices + 1 ? p.notices.get(0).title() + " " + p.notices.get(0).body() : "none");

		// A phone without the app hears nothing.
		Sim other = phone(tmp, "tokquiet");
		other.phone.onPacket(Json.write(Json.map("t", Protocol.TOK_NOTE, "kind", "like", "from", ALEX, "id", 1)));
		eq("post: a phone without the app gets no notices about it", 0, other.phone.notices.size());
	}

	private static Tok.Video stepTo(Sim sim, TokApp app, long id) {
		for (int i = 0; i < 20 && app.current().id != id; i++) {
			app.step(app.current().id > id ? 1 : -1);
			ticks(sim, 2);
		}
		return app.current();
	}

	// ------------------------------------------------------------------ a server that means harm

	private static void hostile(Path tmp) throws Exception {
		Sim sim = phone(tmp, "tokhostile");
		Phone p = sim.phone;
		p.store.install(Catalog.TOK);
		Tok tok = p.tok;
		byte[] good = video(10, 9);
		String state = Json.write(Json.map("t", Protocol.TOK_STATE, "videos", List.of(
				Json.map("id", 50, "a", ALEX, "name", "Alex", "x", "fine", "ts", 1, "likes", 1, "nc", 0, "views", 0, "frames", 10, "size", good.length),
				Json.map("id", 51, "a", ALEX, "x", "too long", "frames", 5000, "size", 100),
				Json.map("id", 52, "a", ALEX, "x", "too big", "frames", 10, "size", 50_000_000),
				Json.map("id", -3, "a", ALEX, "frames", 10, "size", 100),
				Json.map("id", 53, "a", "", "frames", 10, "size", 100),
				Json.map("id", 54, "a", STEVE, "name", "Steve\n\u00a7kwith a name that goes on and on and on", "x", "y".repeat(500), "likes", -7, "views", 2_000_000_000, "frames", 10, "size", good.length),
				"not a video at all")));
		// The fake server here is honest; these packets are put straight into the phone.
		sim.host.serverMod = false;
		p.onPacket(state);
		eq("hostile: of a list full of nonsense only what can be true is kept", "2 54 50", tok.videos().size() + " " + tok.videos().get(0).id + " " + tok.videos().get(1).id);
		Tok.Video odd = tok.find(54);
		eq("hostile: names and texts are cut and cleaned, counts kept in bounds", "24 80 0 1000000 false", odd.name.length() + " " + odd.text.length() + " " + odd.likes + " " + odd.views + " " + odd.name.contains("\n"));

		Tok.Video v = tok.find(50);
		sim.host.serverMod = true;
		String d = Base64.getEncoder().encodeToString(good);
		p.onPacket(Json.write(Json.map("t", Protocol.TOK_PART, "id", 50, "i", 3, "n", 4, "d", d)));
		eq("hostile: a part that was not asked for is ignored", "false false", v.loaded() + " " + v.failed);
		p.onPacket(Json.write(Json.map("t", Protocol.TOK_PART, "id", 50, "i", 0, "n", 1, "d", d + d)));
		eq("hostile: more bytes than the video was listed with end it", "false true", v.loaded() + " " + v.failed);
		tok.retry(v);
		p.onPacket(Json.write(Json.map("t", Protocol.TOK_PART, "id", 50, "i", 0, "n", 9000, "d", d)));
		eq("hostile: an absurd number of parts", true, v.failed);
		tok.retry(v);
		p.onPacket(Json.write(Json.map("t", Protocol.TOK_PART, "id", 50, "i", 0, "n", 1, "d", "!!!")));
		eq("hostile: what is not data", true, v.failed);
		tok.retry(v);
		byte[] junk = new byte[good.length];
		p.onPacket(Json.write(Json.map("t", Protocol.TOK_PART, "id", 50, "i", 0, "n", 1, "d", Base64.getEncoder().encodeToString(junk))));
		eq("hostile: the right size but no video: not shown, not saved", "true false Wait until it has loaded", v.failed + " " + v.loaded() + " " + tok.save(v));
		tok.retry(v);
		byte[] other = video(11, 10);
		Tok.Video w = tok.find(54);
		p.onPacket(Json.write(Json.map("t", Protocol.TOK_PART, "id", 54, "i", 0, "n", 1, "d", Base64.getEncoder().encodeToString(Arrays.copyOf(other, good.length)))));
		eq("hostile: a video of another length than listed", true, w.failed && !w.loaded());
		p.onPacket(Json.write(Json.map("t", Protocol.TOK_PART, "id", 50, "i", 0, "n", 1, "d", d)));
		eq("hostile: the true one is taken", true, v.loaded() && tok.clip(v).frames.size() == 10);
		eq("hostile: no video was written to the phone by any of this", 0, Clip.list(Clip.dir(sim.host)).size());

		// A server that never answers.
		sim.host.tokDeaf = true;
		Tok.Video quiet = tok.find(54);
		tok.retry(quiet);
		TokApp app = new TokApp(54);
		p.launch(app);
		ticks(sim, 250);
		eq("hostile: no answer: asked again, still waiting", "false true", quiet.failed + " " + sim.textDrawn("Loading 0%"));
		ticks(sim, 120);
		eq("hostile: after three tries it gives up and says so", true, quiet.failed && sim.textDrawn("Could not load") && sim.textDrawn("Tap to try again"));
		tap(sim, 60, TokApp.VIDEO_Y + 20);
		eq("hostile: a tap tries again", false, quiet.failed);
		sim.host.tokDeaf = false;
		sim.host.serverMod = false;

		p.onPacket("{\"t\":\"tok.part\"}");
		p.onPacket("{\"t\":\"tok.detail\",\"id\":50}");
		p.onPacket("{\"t\":\"tok.upd\",\"id\":50,\"likes\":\"many\"}");
		p.onPacket("{\"t\":\"tok.done\",\"ok\":true,\"id\":9}");
		p.onPacket("{\"t\":\"tok.nonsense\"}");
		eq("hostile: half-empty packets do no harm", "2 NONE", tok.videos().size() + " " + tok.uploading());

		// Many videos: only a few are held in memory.
		List<Object> many = new ArrayList<>();
		for (int i = 1; i <= 12; i++) many.add(Json.map("id", 100 + i, "a", ALEX, "x", "n" + i, "frames", 10, "size", good.length));
		p.onPacket(Json.write(Json.map("t", Protocol.TOK_STATE, "videos", many)));
		sim.host.serverMod = true;
		int held = 0;
		for (Tok.Video each : tok.videos()) {
			tok.want(each);
			p.onPacket(Json.write(Json.map("t", Protocol.TOK_PART, "id", each.id, "i", 0, "n", 1, "d", d)));
			tok.clip(each);
		}
		for (Tok.Video each : tok.videos()) {
			if (each.loaded()) held++;
		}
		eq("hostile: of twelve fetched videos six are kept, the rest is fetched again when wanted", "12 6", tok.videos().size() + " " + held);
	}
}
