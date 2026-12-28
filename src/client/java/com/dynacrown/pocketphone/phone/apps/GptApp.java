package com.dynacrown.pocketphone.phone.apps;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Assistant;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.GptIcon;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Icons;
import com.dynacrown.pocketphone.phone.Key;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Scroller;
import com.dynacrown.pocketphone.phone.TextField;
import com.dynacrown.pocketphone.phone.Theme;

/**
 * ChatGPT on the phone: a conversation with the real thing. The answers come from OpenAI by way
 * of the ChatGPT server ({@link Assistant} does the talking); nothing here makes up a reply.
 */
public final class GptApp extends App {
	/** The green of the app's icon. */
	static final int GREEN = 0xFF19B38F;
	private static final int INPUT_H = 19;
	/** Widest line of text in a bubble: answers get nearly the whole screen, questions a little less. */
	private static final int AI_W = 104;
	private static final int MINE_W = 80;
	private static final int ROW_H = 17;
	static final String[] IDEAS = {"Find diamonds", "Give me a base idea", "Explain redstone"};

	private final Scroller scroll = new Scroller();
	private final TextField input = new TextField(Assistant.MAX_TEXT, false);
	private boolean menu;
	private boolean wasOnline;
	private boolean confirmClear;
	/** What was on screen at the last frame; when it changes the view follows to the newest message. */
	private Object seenChat;
	private int seenItems = -1;

	public GptApp() {
		input.placeholder = "Ask anything";
	}

	@Override
	public String title() {
		return Assistant.APP_NAME;
	}

	private boolean online() {
		return phone.assistant.link() == Assistant.Link.OK;
	}

	/** New chat. */
	@Override
	public String action() {
		return online() ? "edit" : null;
	}

	@Override
	public void onAction() {
		newChat();
	}

	@Override
	public String action2() {
		return online() ? "menu" : null;
	}

	@Override
	public void onAction2() {
		confirmClear = false;
		menu = !menu;
	}

	public boolean menuOpen() {
		return menu;
	}

	@Override
	public void opened() {
		Assistant ai = phone.assistant;
		// Each time the app is opened: is the server there, and is it ready to answer?
		if (ai.configured()) ai.connect();
		wasOnline = online();
		phone.focus(wasOnline ? input : null);
		scroll.toEnd();
	}

	/** Typing goes to the question field as soon as there is a chat to type into, and not before. */
	@Override
	public void tick() {
		boolean now = online();
		if (now && !wasOnline) phone.focus(input);
		wasOnline = now;
	}

	private void newChat() {
		menu = false;
		phone.assistant.newChat();
		input.clear();
		phone.focus(input);
		scroll.toTop();
	}

	/** Sends what is in the input field. */
	public void submit() {
		ask(input.text());
	}

	private void ask(String text) {
		Assistant ai = phone.assistant;
		String q = text.trim();
		if (q.isEmpty()) return;
		if (ai.waiting()) {
			phone.toast("Still answering..");
			return;
		}
		if (q.length() > ai.maxChars()) {
			phone.sound(Host.Sound.ERROR);
			phone.toast("Too long: max " + ai.maxChars());
			return;
		}
		if (ai.send(q)) {
			input.clear();
			scroll.toEnd();
		}
	}

	// ---------------------------------------------------------------- drawing

	@Override
	public void render(Gfx g, int mx, int my) {
		Assistant ai = phone.assistant;
		if (!ai.configured()) {
			notice(g, mx, my, "Connect to a server", "ChatGPT needs a ChatGPT server. Ask its owner for the address and the access code.", "Set up", this::setup, null, null);
			return;
		}
		if (ai.link() != Assistant.Link.OK) menu = false;
		if (ai.link() == Assistant.Link.FAILED) {
			notice(g, mx, my, "No connection", ai.linkError(), "Try again", ai::connect, "Server settings", this::setup);
			return;
		}
		if (ai.link() != Assistant.Link.OK) {
			int cy = (Phone.TOP + Phone.BOTTOM) / 2;
			Draw.sprite(g, GptIcon.PIXELS, GptIcon.SIZE, GptIcon.SIZE, Phone.W / 2 - 13, cy - 30);
			Draw.textC(g, "Connecting", Phone.W / 2, cy + 4, Theme.SUB);
			dots(g, Phone.W / 2 - 8, cy + 20, Theme.SUB);
			return;
		}
		conversation(g, mx, my, ai);
		inputRow(g, ai);
		if (menu) menu(g, mx, my, ai);
	}

	/** A full-screen message with one or two buttons, for when there is no chat to show. */
	private void notice(Gfx g, int mx, int my, String head, String text, String b1, Runnable a1, String b2, Runnable a2) {
		int y = Phone.TOP + 16;
		Draw.sprite(g, GptIcon.PIXELS, GptIcon.SIZE, GptIcon.SIZE, Phone.W / 2 - 13, y);
		y += 34;
		Draw.textC(g, head, Phone.W / 2, y, Theme.TEXT);
		y += 14;
		for (String l : Draw.wrap(g, text == null ? "" : text, Phone.W - 20)) {
			Draw.textC(g, l, Phone.W / 2, y, Theme.SUB);
			y += 10;
		}
		y += 8;
		button(g, mx, my, 12, y, Phone.W - 24, 18, b1, GREEN, Theme.WHITE, a1);
		if (b2 != null) button(g, mx, my, 12, y + 22, Phone.W - 24, 16, b2, Theme.CARD_HI, Theme.TEXT, a2);
	}

	private void setup() {
		phone.launch(new GptSetupApp());
	}

	private static List<String> lines(Gfx g, Assistant.Msg m) {
		if (m.lines == null) m.lines = Draw.wrap(g, m.shown, m.mine ? MINE_W : AI_W);
		return m.lines;
	}

	private void conversation(Gfx g, int mx, int my, Assistant ai) {
		Assistant.Chat chat = ai.current();
		int top = Phone.TOP;
		int h = Phone.BOTTOM - INPUT_H - top;
		scroll.view(top, h);

		String asked = ai.asked(chat);
		String failure = ai.failure(chat);
		boolean waiting = ai.waiting() && asked != null;
		List<String> askedLines = asked == null ? null : Draw.wrap(g, asked, MINE_W);
		List<String> failLines = failure == null ? null : Draw.wrap(g, failure, Phone.W - 22);
		List<String> warn = ai.serverReady() ? null : Draw.wrap(g, ai.serverProblem(), Phone.W - 22);

		// Follow the conversation: a new message brings the newest into view.
		// The notice of a failure counts for more than the waiting dots it replaces: it is taller, and
		// in a long chat it would otherwise appear half below the edge.
		int items = chat.msgs.size() * 4 + (asked != null ? 1 : 0) + (waiting ? 1 : 0) + (failure != null ? 2 : 0);
		if (chat != seenChat || items != seenItems) {
			if (chat != seenChat || items > seenItems) scroll.toEnd();
			seenChat = chat;
			seenItems = items;
		}

		clip(g, 0, top, Phone.W, h);
		if (chat.loading) {
			Draw.textC(g, "Opening chat", Phone.W / 2, top + h / 2 - 10, Theme.SUB);
			dots(g, Phone.W / 2 - 8, top + h / 2 + 6, Theme.SUB);
			scroll.content(0);
			unclip(g);
			return;
		}
		if (chat.error != null) {
			int y = top + 30;
			for (String l : Draw.wrap(g, chat.error, Phone.W - 20)) {
				Draw.textC(g, l, Phone.W / 2, y, Theme.SUB);
				y += 10;
			}
			button(g, mx, my, 24, y + 8, Phone.W - 48, 16, "Try again", GREEN, Theme.WHITE, () -> ai.open(chat));
			scroll.content(0);
			unclip(g);
			return;
		}

		int y = top + 4 - scroll.off;
		int start = y;
		if (warn != null) {
			int wh = warn.size() * 10 + 7;
			Draw.round(g, 5, y, Phone.W - 10, wh, 5, 0xFF3A3013);
			for (int i = 0; i < warn.size(); i++) g.text(warn.get(i), 11, y + 4 + i * 10, Theme.YELLOW);
			y += wh + 4;
		}
		if (chat.msgs.isEmpty() && asked == null) y = welcome(g, mx, my, y, h - (y - top + scroll.off));

		for (Assistant.Msg m : chat.msgs) {
			List<String> lines = lines(g, m);
			int bh = lines.size() * 10 + 6;
			if (y + bh + 12 > top && y < top + h) {
				bubble(g, lines, y, m.mine, m.mine ? accent() : Theme.CARD_HI, top, h);
				if (!m.mine) {
					boolean hot = over(mx, my, 5, y + bh, 36, 11);
					Icons.draw(g, "copy", 8, y + bh + 2, hot ? Theme.WHITE : Theme.DIM);
					g.text("Copy", 18, y + bh + 2, hot ? Theme.WHITE : Theme.DIM);
					hit(5, y + bh, 36, 11, () -> copy(m));
				}
			}
			y += bh + (m.mine ? 3 : 13);
		}

		if (asked != null) {
			int bh = askedLines.size() * 10 + 6;
			// A question that got no answer stays in view, greyed, until it is sent again or dropped.
			bubble(g, askedLines, y, true, failure != null ? Theme.CARD_HI : accent(), top, h);
			y += bh + 3;
		}
		if (waiting) {
			Draw.round(g, 5, y, 30, 16, 5, Theme.CARD_HI);
			dots(g, 12, y + 6, Theme.WHITE);
			long s = ai.waitingMillis() / 1000;
			if (s >= 5) g.text(s + " s", 40, y + 5, Theme.DIM);
			y += 19;
		}
		if (failure != null) {
			int fh = failLines.size() * 10 + 28;
			Draw.round(g, 5, y, Phone.W - 10, fh, 5, 0xFF3A1A1D);
			Draw.roundOutline(g, 5, y, Phone.W - 10, fh, 5, 0xFF7A2A30);
			for (int i = 0; i < failLines.size(); i++) g.text(failLines.get(i), 11, y + 5 + i * 10, 0xFFFFB4B8);
			int by = y + fh - 19;
			int bw = (Phone.W - 10 - 12 - 4) / 2;
			button(g, mx, my, 11, by, bw, 14, "Retry", GREEN, Theme.WHITE, () -> {
				if (ai.retry()) scroll.toEnd();
			});
			button(g, mx, my, 11 + bw + 4, by, bw, 14, "Dismiss", Theme.CARD_HI, Theme.TEXT, ai::dismissFailure);
			y += fh + 3;
		}
		unclip(g);
		scroll.content(y - start + 6);
		scroll.bar(g, Phone.W);
	}

	/** What an empty chat shows: the mark, a greeting and a few questions to start from. Returns the next free row. */
	private int welcome(Gfx g, int mx, int my, int y, int room) {
		int need = 26 + 8 + 10 + 12 + IDEAS.length * 19;
		y += Math.max(4, (room - need) / 2 - 4);
		Draw.sprite(g, GptIcon.PIXELS, GptIcon.SIZE, GptIcon.SIZE, Phone.W / 2 - 13, y);
		y += 34;
		Draw.textC(g, "How can I help?", Phone.W / 2, y, Theme.TEXT);
		y += 16;
		for (String idea : IDEAS) {
			boolean hot = over(mx, my, 8, y, Phone.W - 16, 16);
			Draw.round(g, 8, y, Phone.W - 16, 16, 5, hot ? Theme.CARD_HI : Theme.CARD);
			Draw.textC(g, Draw.fit(g, idea, Phone.W - 24), Phone.W / 2, y + 4, Theme.SUB);
			hit(8, y, Phone.W - 16, 16, () -> {
				phone.click();
				ask(idea);
			});
			y += 19;
		}
		return y;
	}

	/** One bubble; only the lines inside the view are drawn, so a long answer costs no more than a short one. */
	private static void bubble(Gfx g, List<String> lines, int y, boolean mine, int bg, int top, int h) {
		int bw = 0;
		for (String l : lines) bw = Math.max(bw, g.textWidth(l));
		bw += 10;
		int bh = lines.size() * 10 + 6;
		int bx = mine ? Phone.W - 5 - bw : 5;
		Draw.round(g, bx, y, bw, bh, 5, bg);
		for (int k = 0; k < lines.size(); k++) {
			int ly = y + 4 + k * 10;
			if (ly + 10 > top && ly < top + h) g.text(lines.get(k), bx + 5, ly, Theme.WHITE);
		}
	}

	/** Three dots taking turns: something is on its way. */
	private void dots(Gfx g, int x, int y, int color) {
		int lit = (int) (phone.host.nowMillis() / 300 % 3);
		for (int i = 0; i < 3; i++) {
			Draw.circle(g, x + i * 7, y + 2, 2, i == lit ? color : Draw.alpha(color, 0x60));
		}
	}

	private void copy(Assistant.Msg m) {
		phone.host.copyToClipboard(m.text);
		phone.click();
		phone.toast("Copied");
	}

	private void inputRow(Gfx g, Assistant ai) {
		int iy = Phone.BOTTOM - INPUT_H;
		g.fill(0, iy, Phone.W, INPUT_H, Theme.BG);
		g.fill(0, iy, Phone.W, 1, Theme.LINE);
		Draw.round(g, 4, iy + 3, Phone.W - 26, 13, 6, Theme.CARD);
		input.render(g, 9, iy + 6, Phone.W - 36, phone.focused(input) && !menu, phone.ticks, Theme.TEXT);
		hit(4, iy + 3, Phone.W - 26, 13, () -> phone.focus(input));
		boolean ready = !input.text().trim().isEmpty() && !ai.waiting();
		Draw.circle(g, Phone.W - 11, iy + 9, 6, ready ? GREEN : Theme.CARD_HI);
		Icons.draw(g, "send", Phone.W - 14, iy + 6, ready ? Theme.WHITE : Theme.DIM);
		hit(Phone.W - 20, iy + 1, 20, INPUT_H - 1, () -> {
			phone.click();
			submit();
		});
	}

	private void menu(Gfx g, int mx, int my, Assistant ai) {
		int rows = 5;
		int ph = rows * ROW_H + 8;
		int py = Phone.BOTTOM - ph - 2;
		g.fill(0, Phone.TOP, Phone.W, Phone.BOTTOM - Phone.TOP, 0xA0000000);
		// Anywhere outside the sheet closes it; the rows, registered later, win where they are.
		hit(0, Phone.TOP, Phone.W, Phone.BOTTOM - Phone.TOP, () -> menu = false);
		Draw.round(g, 4, py, Phone.W - 8, ph, 7, Theme.CARD);
		Draw.roundOutline(g, 4, py, Phone.W - 8, ph, 7, Theme.LINE);
		hit(4, py, Phone.W - 8, ph, () -> {
		});
		int y = py + 4;
		y = row(g, mx, my, y, "New chat", null, Theme.TEXT, this::newChat);
		int n = ai.chats().size();
		y = row(g, mx, my, y, "Chats", n == 0 ? "" : String.valueOf(n), Theme.TEXT, () -> {
			menu = false;
			phone.launch(new GptChatsApp());
		});
		y = row(g, mx, my, y, confirmClear ? "Tap again to clear" : "Clear chat", null, confirmClear ? Theme.RED : Theme.TEXT, this::clear);
		boolean share = phone.store.aiShare;
		int ty = y;
		y = row(g, mx, my, y, "Share game info", null, Theme.TEXT, () -> {
			phone.store.aiShare = !phone.store.aiShare;
			phone.save();
		});
		Ui.toggle(g, Phone.W - 30, ty + 3, share, GREEN);
		row(g, mx, my, y, "Server", Draw.fit(g, ai.model(), 62), Theme.TEXT, () -> {
			menu = false;
			setup();
		});
	}

	private int row(Gfx g, int mx, int my, int y, String label, String right, int color, Runnable action) {
		boolean hot = over(mx, my, 6, y, Phone.W - 12, ROW_H - 1);
		if (hot) Draw.round(g, 6, y, Phone.W - 12, ROW_H - 1, 4, Theme.CARD_HI);
		g.text(label, 12, y + 4, color);
		if (right != null) Draw.textR(g, right, Phone.W - 12, y + 4, Theme.SUB);
		hit(6, y, Phone.W - 12, ROW_H - 1, () -> {
			phone.click();
			action.run();
		});
		return y + ROW_H;
	}

	private void clear() {
		if (!confirmClear) {
			confirmClear = true;
			return;
		}
		confirmClear = false;
		menu = false;
		phone.assistant.clear(error -> {
			if (error == null) {
				phone.toast("Chat cleared");
			} else {
				phone.sound(Host.Sound.ERROR);
				phone.toast(error);
			}
		});
	}

	// ---------------------------------------------------------------- input

	@Override
	public boolean back() {
		if (menu) {
			menu = false;
			return true;
		}
		return false;
	}

	@Override
	public boolean key(Key k) {
		if (k == Key.ENTER && !menu) {
			submit();
			return true;
		}
		return false;
	}

	/** Typing with the field out of focus (after a tap elsewhere) goes to the field all the same. */
	@Override
	public boolean typed(String s) {
		if (menu || !online()) return false;
		phone.focus(input);
		input.typed(s);
		return true;
	}

	@Override
	public void scroll(int x, int y, double amount) {
		if (!menu) scroll.wheel(amount);
	}

	@Override
	public void drag(int x, int y, int dx, int dy) {
		if (!menu) scroll.drag(dy);
	}

	// ---------------------------------------------------------------- what the phone tells ChatGPT

	/**
	 * The player's surroundings, sent with a question when "Share game info" is on, so that
	 * "am I safe here?" can be answered. No coordinates apart from the height: where a base is
	 * stays private.
	 */
	public static Map<String, Object> situation(Phone p) {
		Host h = p.host;
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("dimension", Ui.dimName(h.dimension()));
		if (!h.biome().isEmpty()) m.put("biome", h.biome());
		if (h.clockTicks() >= 0) {
			String clock = p.timeText() + (p.amPm().isEmpty() ? "" : " " + p.amPm());
			m.put("time", clock + ", " + (p.night() ? "night" : "day") + " " + p.day());
		}
		m.put("weather", p.weatherText().toLowerCase(java.util.Locale.ROOT));
		m.put("health", Math.round(h.health() * 2) / 2.0);
		m.put("max_health", Math.round(h.maxHealth() * 2) / 2.0);
		m.put("food", h.food());
		m.put("y", (int) Math.floor(h.y()));
		if (h.blockLight() >= 0) m.put("light", h.blockLight());
		List<Host.Mob> near = new ArrayList<>();
		for (Host.Mob mob : h.nearbyMobs(24)) {
			if (mob.hostile()) near.add(mob);
		}
		near.sort((a, b) -> Double.compare(a.distance(h.x(), h.y(), h.z()), b.distance(h.x(), h.y(), h.z())));
		List<Object> names = new ArrayList<>();
		for (Host.Mob mob : near) {
			if (!names.contains(mob.name()) && names.size() < 8) names.add(mob.name());
		}
		if (!names.isEmpty()) m.put("monsters", names);
		return m;
	}
}
