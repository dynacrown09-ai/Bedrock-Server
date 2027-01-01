package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;
import com.dynacrown.pocketphone.phone.Wallpaper;

public final class HomeScreen extends App {
	/** {@code name} is the app's full name, as Screen Time lists it. */
	private record Entry(String label, String name, String icon, int top, int bottom, Supplier<App> make) {
	}

	private static final int ICON = 26;
	private static final int PER_PAGE = 9;

	/** The apps every phone has. Nine fit on a page. */
	private static final Entry[] FIRST = {
		new Entry("DynaBook", "DynaBook", "dynabook", 0xFF4C8DFF, 0xFF1A56D6, DynaBookApp::new),
		new Entry("GPS", "GPS", "gps", 0xFF41C7F5, 0xFF1E7FD6, GpsApp::new),
		new Entry("Notes", "Notes", "notes", 0xFFFFD866, 0xFFF0A21E, NotesApp::new),
		new Entry("Weather", "Weather", "weather", 0xFF6FB7FF, 0xFF2E6FE0, WeatherApp::new),
		new Entry("Clock", "Clock", "clock", 0xFF3A3F4B, 0xFF14161B, ClockApp::new),
		new Entry("Calc", "Calculator", "calc", 0xFF5B6475, 0xFF2D323D, CalcApp::new),
		new Entry("Usage", "Screen Time", "hourglass", 0xFF35D6C2, 0xFF0E8F8A, ScreenTimeApp::new),
		new Entry("Settings", "Settings", "settings", 0xFF9AA3B2, 0xFF5B6475, SettingsApp::new),
		new Entry("Store", Catalog.STORE_NAME, "dynastore", 0xFF3D8BFF, 0xFF123A8A, StoreApp::new),
	};
	/** The games that come with the phone start the second page; apps from the store follow them. */
	private static final Entry[] GAMES = {
		new Entry("Bricks", "Brick Breaker", "bricks", 0xFFFF7A59, 0xFFD63A2F, BrickApp::new),
		new Entry("Munch", "Munch", "munch", 0xFF8A5CF6, 0xFF4B2BB8, MunchApp::new),
	};
	/** Sound, streams and locks: on every phone, after the apps from the store. */
	private static final Entry[] MEDIA = {
		new Entry("Music", MusicApp.NAME, "music", 0xFFFF5E7E, 0xFFD6246A, MusicApp::new),
		new Entry("Recorder", RecorderApp.NAME, "recorder", 0xFFFF6B5A, 0xFFB8231E, RecorderApp::new),
		new Entry("Stream", StreamApp.NAME, "stream", 0xFFA56BFF, 0xFF5B2BD6, StreamApp::new),
		new Entry("DynaLock", LockApp.NAME, "padlock", 0xFFFFC24A, 0xFFE0801E, LockApp::new),
	};
	/** Money: on every phone, after the apps from the store. */
	private static final Entry[] MONEY = {
		new Entry("DynaBank", BankApp.NAME, "bank", 0xFF35D48A, 0xFF0E7A4A, BankApp::new),
		new Entry("Shop", ShopApp.NAME, "shop", 0xFFFFB04A, 0xFFE0661E, ShopApp::new),
	};
	/** Only on a server that has the Dyna Laptop mod: the laptop's files. */
	private static final Entry DRIVE = new Entry("Drive", DriveApp.NAME, "folder", 0xFF6FC3FF, 0xFF2A7FD6, DriveApp::new);
	/** Closes the last page since the Phone app took its place in the dock. */
	private static final Entry CONTACTS = new Entry("Contacts", "Contacts", "contacts", 0xFFB48CFF, 0xFF6B3FE0, ContactsApp::new);
	private static final Entry[] DOCK = {
		new Entry("Messages", "Messages", "chat", 0xFF5EE07A, 0xFF1FA84B, MessagesApp::new),
		new Entry("Phone", "Phone", "phone", 0xFF57E389, 0xFF12A150, PhoneApp::new),
		new Entry("Camera", "Camera", "camera", 0xFF4A505C, 0xFF1D2026, CameraApp::new),
		new Entry("Photos", "Photos", "photos", 0xFFFF8FB0, 0xFFE0477A, GalleryApp::new),
	};
	private static final Map<String, Entry> STORE = new HashMap<>();

	static {
		for (Catalog.Item i : Catalog.ITEMS) {
			STORE.put(i.id(), new Entry(i.label(), i.name(), i.icon(), i.top(), i.bottom(), i.make()));
		}
	}

	/** The page asked for, and where the sliding picture currently is (in pages). */
	private int page;
	private double shown;
	private long lastFrame = -1;
	private int swipe;
	private long swipeAt;
	private boolean swiped;
	/** Everything after the first page, in order; rebuilt when the installed apps change. */
	private final List<Entry> more = new ArrayList<>();
	private List<String> moreFor;
	private int moreStamp;
	private boolean moreDrive;

	/** Colour of an app by its full name, for lists that show apps; grey when unknown. */
	public static int colorOf(String name) {
		for (Entry e : FIRST) {
			if (e.name.equals(name)) return e.top;
		}
		for (Entry e : GAMES) {
			if (e.name.equals(name)) return e.top;
		}
		for (Entry e : DOCK) {
			if (e.name.equals(name)) return e.top;
		}
		for (Entry e : MONEY) {
			if (e.name.equals(name)) return e.top;
		}
		for (Entry e : MEDIA) {
			if (e.name.equals(name)) return e.top;
		}
		if (CONTACTS.name.equals(name)) return CONTACTS.top;
		if (DRIVE.name.equals(name)) return DRIVE.top;
		Catalog.Item item = Catalog.byName(name);
		return item != null ? item.top() : 0xFF7A8496;
	}

	private List<Entry> more() {
		List<String> apps = phone.store.apps();
		boolean drive = phone.drive.there();
		if (moreFor == null || moreStamp != Catalog.soonStamp() || !moreFor.equals(apps) || moreDrive != drive) {
			moreDrive = drive;
			moreFor = new ArrayList<>(apps);
			moreStamp = Catalog.soonStamp();
			more.clear();
			more.addAll(List.of(GAMES));
			for (String id : apps) {
				Entry e = STORE.get(id);
				if (e != null && !Catalog.soon(id)) more.add(e);
			}
			more.addAll(List.of(MEDIA));
			more.addAll(List.of(MONEY));
			more.add(CONTACTS);
			if (drive) more.add(DRIVE);
		}
		return more;
	}

	/** Number of home pages; it grows as apps are installed. */
	public int pages() {
		return 1 + (more().size() + PER_PAGE - 1) / PER_PAGE;
	}

	public int page() {
		return page;
	}

	public void showPage(int p) {
		page = Math.max(0, Math.min(pages() - 1, p));
	}

	/** Position of an installed store app: {page, slot}, or null when it is not on the home screen. */
	public int[] slotOf(String name) {
		List<Entry> list = more();
		for (int i = 0; i < list.size(); i++) {
			if (list.get(i).name.equals(name)) return new int[] {1 + i / PER_PAGE, i % PER_PAGE};
		}
		return null;
	}

	@Override
	public String title() {
		return "";
	}

	@Override
	public String usageName() {
		return "Home screen";
	}

	@Override
	public boolean fullScreen() {
		return true;
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Wallpaper.draw(g, phone.store.wallpaper, 0, 0, Phone.W, Phone.H, phone.animSeconds());
		g.gradient(0, 0, Phone.W, 40, 0x60000000, 0x00000000);

		// Small information widget.
		Draw.round(g, 9, 18, Phone.W - 18, 28, 6, 0x78101319);
		String time = phone.timeText();
		g.textScaled(time, 15, 24, 2, Theme.WHITE);
		int tx = 15 + g.textWidth(time) * 2 + 6;
		g.text("Day " + phone.day(), tx, 23, Theme.WHITE);
		g.text(Draw.fit(g, phone.weatherText(), Phone.W - 12 - tx), tx, 33, 0xC8FFFFFF);

		// Pages slide sideways; the speed depends on real time, not on the frame rate.
		long now = phone.host.nowMillis();
		long dt = lastFrame < 0 ? 0 : Math.max(0, Math.min(100, now - lastFrame));
		lastFrame = now;
		shown += (page - shown) * (1 - Math.exp(-dt * 0.02));
		if (Math.abs(page - shown) < 0.004) shown = page;

		List<Entry> rest = more();
		int count = pages();
		if (page >= count) page = count - 1;
		int gap = (Phone.W - 3 * ICON) / 4;
		for (int p = 0; p < count; p++) {
			int ox = (int) Math.round((p - shown) * Phone.W);
			if (Math.abs(ox) >= Phone.W) continue;
			for (int i = 0; i < PER_PAGE; i++) {
				int at = (p - 1) * PER_PAGE + i;
				Entry e = p == 0 ? (i < FIRST.length ? FIRST[i] : null) : (at < rest.size() ? rest.get(at) : null);
				if (e == null) break;
				int x = ox + gap + (i % 3) * (ICON + gap);
				int y = 51 + (i / 3) * 40;
				icon(g, mx, my, e, x, y, true);
			}
		}

		int dockY = Phone.H - 46;
		// Page dots; click one to go to that page.
		for (int p = 0; p < count; p++) {
			int dx = Phone.W / 2 - (count * 8 - 4) / 2 + p * 8;
			Draw.round(g, dx, dockY - 6, 4, 4, 2, p == page ? Theme.WHITE : 0x70FFFFFF);
			int target = p;
			hit(dx - 2, dockY - 9, 8, 9, () -> {
				phone.click();
				showPage(target);
			});
		}
		Draw.round(g, 6, dockY, Phone.W - 12, 34, 9, 0x70101319);
		int dgap = (Phone.W - 12 - 4 * ICON) / 5;
		for (int i = 0; i < DOCK.length; i++) {
			int x = 6 + dgap + i * (ICON + dgap);
			icon(g, mx, my, DOCK[i], x, dockY + 4, false);
		}
	}

	/** Swipe sideways to change page: one page per swipe. */
	@Override
	public void drag(int x, int y, int dx, int dy) {
		long now = phone.host.nowMillis();
		if (now - swipeAt > 350) {
			swipe = 0;
			swiped = false;
		}
		swipeAt = now;
		swipe += dx;
		if (!swiped && Math.abs(swipe) > 16) {
			showPage(page + (swipe < 0 ? 1 : -1));
			swiped = true;
		}
	}

	@Override
	public void scroll(int x, int y, double amount) {
		showPage(page + (amount < 0 ? 1 : -1));
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.LEFT) showPage(page - 1);
		else if (k == Key.RIGHT) showPage(page + 1);
		else return false;
		return true;
	}

	private void icon(Gfx g, int mx, int my, Entry e, int x, int y, boolean label) {
		boolean hot = over(mx, my, x - 2, y - 2, ICON + 4, ICON + (label ? 14 : 4));
		g.fill(x + 2, y + ICON, ICON - 4, 1, 0x40000000);
		AppIcon.draw(g, e.icon, x, y, e.top, e.bottom, hot);
		if (label) {
			String s = Draw.fit(g, e.label, ICON + 22);
			int tw = g.textWidth(s);
			// A dark plate keeps the name readable over a busy or moving wallpaper.
			Draw.round(g, x + ICON / 2 - tw / 2 - 2, y + ICON + 2, tw + 3, 10, 3, 0x66000010);
			g.text(s, x + ICON / 2 - tw / 2 + 1, y + ICON + 4, 0x90000000);
			g.text(s, x + ICON / 2 - tw / 2, y + ICON + 3, Theme.WHITE);
		}
		if (e.icon.equals("chat") || e.icon.equals("dynabook") || e.icon.equals("phone")) {
			int n = e.icon.equals("chat") ? phone.messages.totalUnread() : e.icon.equals("phone") ? phone.calls.unseen() : phone.social.incoming.size();
			if (n > 0) {
				String s = n > 9 ? "9+" : String.valueOf(n);
				int bw = Math.max(9, g.textWidth(s) + 4);
				Draw.round(g, x + ICON - bw + 3, y - 3, bw, 9, 4, Theme.RED);
				Draw.textC(g, s, x + ICON - bw + 3 + bw / 2 + 1, y - 2, Theme.WHITE);
			}
		}
		hit(x - 2, y - 2, ICON + 4, ICON + (label ? 14 : 4), () -> {
			phone.click();
			phone.launch(e.make.get());
		});
	}
}
