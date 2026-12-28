package com.dynacrown.pocketphone.phone;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import com.dynacrown.pocketphone.core.Json;

/**
 * The ChatGPT app's line to the outside: it talks to the ChatGPT server (see the folder
 * {@code backend}), which in turn asks OpenAI. The OpenAI key lives on that server only; the
 * phone knows the server's address and an access code, nothing else.
 *
 * <p>Requests run on background threads so the game never waits for the network. Their results
 * are handed back through {@link #pump()}, which the phone calls on every tick; everything the
 * screens read is therefore only ever changed on the game's own thread.
 */
public final class Assistant {
	public static final String APP_NAME = "ChatGPT";
	/** Longest message the input field takes; the server may allow less and says so. */
	public static final int MAX_TEXT = 1000;
	public static final int MAX_URL = 120;
	public static final int MAX_CODE = 80;

	/** One message. {@code text} is what was written; {@link #shown} is how the phone displays it. */
	public static final class Msg {
		public final boolean mine;
		public final String text;
		public final long time;
		/** The text without Markdown marks and with characters the phone's font has. */
		public final String shown;
		/** Wrapped lines, filled in by the screen the first time the message is drawn. */
		public List<String> lines;

		Msg(boolean mine, String text, long time) {
			this.mine = mine;
			this.text = text;
			this.time = time;
			this.shown = mine ? text : plain(text);
		}
	}

	/** A conversation. A chat that has not been sent to the server yet has no id. */
	public static final class Chat {
		public String id;
		public String title = "";
		public long updated;
		public int count;
		public final List<Msg> msgs = new ArrayList<>();
		/** True once the messages are here (a new chat has none to fetch). */
		public boolean loaded;
		public boolean loading;
		/** Why the messages could not be fetched, or null. */
		public String error;

		public boolean isNew() {
			return id == null;
		}
	}

	public enum Link { UNKNOWN, CHECKING, OK, FAILED }

	public record Reply(int status, String body) {
	}

	/** How requests leave the phone; replaced in tests. */
	public interface Transport {
		Reply send(String method, String url, Map<String, String> headers, String body, int timeoutMillis) throws IOException;
	}

	/** What the app shares about the game with each question, when the player allows it. */
	public interface Situation {
		Map<String, Object> describe();
	}

	private final Host host;
	private final Store store;
	private Transport transport = Assistant::http;
	private final ExecutorService pool = Executors.newCachedThreadPool(r -> {
		Thread t = new Thread(r, "Pocket Phone ChatGPT");
		t.setDaemon(true);
		return t;
	});
	private final ConcurrentLinkedQueue<Runnable> done = new ConcurrentLinkedQueue<>();
	/** Raised when the server settings change: answers to older requests are then dropped. */
	private int epoch;

	private final List<Chat> chats = new ArrayList<>();
	private boolean listLoaded;
	private boolean listLoading;
	private String listError;
	private Chat current = new Chat();

	private Link link = Link.UNKNOWN;
	/** True while the question "are you there?" is out. */
	private boolean checking;
	private String linkError;
	private String model = "";
	private boolean serverReady;
	private String serverProblem;
	private int timeoutSeconds = 60;
	private int maxChars = MAX_TEXT;

	private Chat askedIn;
	private String asked;
	private boolean waiting;
	private long waitingSince;
	private String failure;

	/** Called on the game thread when an answer has arrived. */
	public Consumer<Msg> onReply;
	/** Called on the game thread when a question got no answer, with the reason. */
	public Consumer<String> onFailure;
	public Situation situation;

	public Assistant(Host host, Store store) {
		this.host = host;
		this.store = store;
		current.loaded = true;
	}

	/** For tests: requests go through this instead of the network. */
	public void transport(Transport t) {
		transport = t;
	}

	// ---------------------------------------------------------------- settings

	/** The server address in use: what was typed into the app, else what the computer's settings name. */
	public String url() {
		String u = store.aiUrl.isBlank() ? preset("pocketphone.ai.url", "POCKETPHONE_AI_URL") : store.aiUrl;
		return tidyUrl(u);
	}

	public String code() {
		return (store.aiCode.isBlank() ? preset("pocketphone.ai.code", "POCKETPHONE_AI_CODE") : store.aiCode).trim();
	}

	private static String preset(String property, String variable) {
		String v = System.getProperty(property);
		if (v == null || v.isBlank()) v = System.getenv(variable);
		return v == null ? "" : v;
	}

	/** Adds "http://" when no scheme was typed and drops slashes at the end. */
	public static String tidyUrl(String raw) {
		String u = raw == null ? "" : raw.trim();
		if (u.isEmpty()) return "";
		if (!u.contains("://")) u = "http://" + u;
		while (u.endsWith("/")) u = u.substring(0, u.length() - 1);
		return u;
	}

	/** Null when the address can be used, otherwise what is wrong with it. */
	public static String urlProblem(String url) {
		if (url.isEmpty()) return "Enter the server address";
		String lower = url.toLowerCase(java.util.Locale.ROOT);
		if (!lower.startsWith("http://") && !lower.startsWith("https://")) return "The address must start with http:// or https://";
		try {
			URI uri = URI.create(url);
			if (uri.getHost() == null || uri.getHost().isEmpty()) return "That is not a server address";
		} catch (IllegalArgumentException e) {
			return "That is not a server address";
		}
		return null;
	}

	public boolean configured() {
		return !url().isEmpty() && !code().isEmpty();
	}

	/** Saves a new server address and access code and forgets everything fetched from the old one. */
	public void configure(String url, String code) {
		store.aiUrl = tidyUrl(url);
		store.aiCode = code == null ? "" : code.trim();
		store.aiChat = "";
		reset();
	}

	/** Forgets what was fetched; the next look at the app asks the server again. */
	public void reset() {
		epoch++;
		chats.clear();
		listLoaded = false;
		listLoading = false;
		listError = null;
		current = new Chat();
		current.loaded = true;
		link = Link.UNKNOWN;
		checking = false;
		linkError = null;
		waiting = false;
		asked = null;
		askedIn = null;
		failure = null;
	}

	// ---------------------------------------------------------------- state for the screens

	public Link link() {
		return link;
	}

	/** Why the server could not be reached or would not let us in; null while all is well. */
	public String linkError() {
		return linkError;
	}

	public String model() {
		return model;
	}

	/** False when the server is there but cannot answer (no OpenAI key yet); {@link #serverProblem} says why. */
	public boolean serverReady() {
		return serverReady;
	}

	public String serverProblem() {
		return serverProblem;
	}

	public int maxChars() {
		return maxChars;
	}

	public List<Chat> chats() {
		return chats;
	}

	public boolean listLoaded() {
		return listLoaded;
	}

	public boolean listLoading() {
		return listLoading;
	}

	public String listError() {
		return listError;
	}

	public Chat current() {
		return current;
	}

	/** True while a question is on its way and no answer has come yet. */
	public boolean waiting() {
		return waiting;
	}

	public long waitingMillis() {
		return waiting ? Math.max(0, host.nowMillis() - waitingSince) : 0;
	}

	/** The question that is being answered, or that failed, when it belongs to this chat; else null. */
	public String asked(Chat c) {
		return askedIn == c ? asked : null;
	}

	/** Why the last question in this chat got no answer; null when there is nothing to report. */
	public String failure(Chat c) {
		return askedIn == c && !waiting ? failure : null;
	}

	// ---------------------------------------------------------------- actions

	/** Asks the server whether it is there, lets us in and is ready; then fetches the chats. */
	public void connect() {
		if (checking) return;
		if (!configured()) {
			link = Link.FAILED;
			linkError = "Enter the server address and the access code";
			return;
		}
		checking = true;
		// A server that was there a moment ago is asked again quietly: the chat stays on screen.
		if (link != Link.OK) link = Link.CHECKING;
		linkError = null;
		request("GET", "/v1/status", null, 12, (body, error) -> {
			checking = false;
			if (error != null) {
				link = Link.FAILED;
				linkError = error;
				return;
			}
			link = Link.OK;
			model = Json.str(body.get("model"), "");
			serverReady = Json.bool(body.get("ready"), true);
			serverProblem = serverReady ? null : Json.str(body.get("problem"), "The server is not ready yet");
			timeoutSeconds = (int) Math.max(5, Math.min(600, Json.num(body.get("timeout"), 60)));
			maxChars = (int) Math.max(1, Math.min(MAX_TEXT, Json.num(Json.obj(body.get("limits")).get("max_chars"), MAX_TEXT)));
			refresh();
		});
	}

	/** Fetches the list of chats. */
	public void refresh() {
		if (listLoading || !configured()) return;
		listLoading = true;
		listError = null;
		request("GET", "/v1/chats", null, 15, (body, error) -> {
			listLoading = false;
			if (error != null) {
				listError = error;
				return;
			}
			List<Chat> fresh = new ArrayList<>();
			for (Object o : Json.list(body.get("chats"))) {
				Map<String, Object> m = Json.obj(o);
				String id = Json.str(m.get("id"), "");
				if (id.isEmpty()) continue;
				Chat c = byId(id);
				if (c == null) c = new Chat();
				c.id = id;
				read(c, m);
				fresh.add(c);
			}
			chats.clear();
			chats.addAll(fresh);
			listLoaded = true;
			// Pick up where the player left off.
			if (current.isNew() && current.msgs.isEmpty() && !waiting && !store.aiChat.isEmpty()) {
				Chat last = byId(store.aiChat);
				if (last != null) open(last);
			}
		});
	}

	private static void read(Chat c, Map<String, Object> m) {
		c.title = Json.str(m.get("title"), c.title);
		c.updated = Json.num(m.get("updated"), c.updated);
		c.count = (int) Json.num(m.get("count"), c.count);
	}

	private Chat byId(String id) {
		if (id.equals(current.id)) return current;
		for (Chat c : chats) {
			if (id.equals(c.id)) return c;
		}
		return null;
	}

	/** Shows a chat; its messages are fetched the first time. */
	public void open(Chat c) {
		current = c;
		store.aiChat = c.id == null ? "" : c.id;
		if (c.isNew() || c.loaded || c.loading) return;
		c.loading = true;
		c.error = null;
		request("GET", "/v1/chats/" + c.id, null, 15, (body, error) -> {
			c.loading = false;
			if (error != null) {
				c.error = error;
				return;
			}
			c.msgs.clear();
			for (Object o : Json.list(body.get("messages"))) c.msgs.add(message(Json.obj(o)));
			read(c, Json.obj(body.get("chat")));
			c.loaded = true;
		});
	}

	private static Msg message(Map<String, Object> m) {
		return new Msg("user".equals(Json.str(m.get("role"), "")), Json.str(m.get("text"), ""), Json.num(m.get("time"), 0));
	}

	/** Starts an empty chat. It reaches the server with its first message. */
	public Chat newChat() {
		if (current.isNew() && current.msgs.isEmpty() && asked(current) == null) return current;
		Chat c = new Chat();
		c.loaded = true;
		current = c;
		store.aiChat = "";
		return c;
	}

	/**
	 * Sends a question in the current chat. Returns false, and changes nothing, when it cannot be
	 * sent right now (empty, or an answer is still on its way).
	 */
	public boolean send(String text) {
		String question = text == null ? "" : text.trim();
		if (question.isEmpty() || waiting || !configured()) return false;
		Chat c = current;
		if (!c.loaded) return false;
		askedIn = c;
		asked = question;
		failure = null;
		waiting = true;
		waitingSince = host.nowMillis();
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("text", question);
		if (c.id != null) body.put("chat_id", c.id);
		if (store.aiShare && situation != null) {
			Map<String, Object> s = situation.describe();
			if (s != null && !s.isEmpty()) body.put("context", s);
		}
		request("POST", "/v1/messages", Json.write(body), timeoutSeconds + 20, (answer, error) -> {
			waiting = false;
			if (error != null) {
				failure = error;
				if (onFailure != null) onFailure.accept(error);
				return;
			}
			boolean fresh = c.id == null;
			Map<String, Object> chat = Json.obj(answer.get("chat"));
			c.id = Json.str(chat.get("id"), c.id);
			read(c, chat);
			Map<String, Object> mine = Json.obj(answer.get("message"));
			c.msgs.add(new Msg(true, Json.str(mine.get("text"), question), Json.num(mine.get("time"), host.nowMillis())));
			Msg reply = message(Json.obj(answer.get("reply")));
			c.msgs.add(reply);
			asked = null;
			askedIn = null;
			if (fresh && c.id != null) chats.add(0, c);
			else if (chats.remove(c)) chats.add(0, c);
			if (current == c && c.id != null) store.aiChat = c.id;
			if (onReply != null) onReply.accept(reply);
		});
		return true;
	}

	/** Sends the question that failed once more. */
	public boolean retry() {
		if (waiting || asked == null || askedIn == null) return false;
		String again = asked;
		Chat c = askedIn;
		asked = null;
		askedIn = null;
		failure = null;
		current = c;
		return send(again);
	}

	/** Drops a question that failed, so the chat looks as it did before. */
	public void dismissFailure() {
		if (waiting) return;
		asked = null;
		askedIn = null;
		failure = null;
	}

	/** Empties the current chat, on the server as well. {@code after} hears null on success, else what went wrong. */
	public void clear(Consumer<String> after) {
		Chat c = current;
		if (askedIn == c && !waiting) dismissFailure();
		if (c.isNew()) {
			c.msgs.clear();
			after.accept(null);
			return;
		}
		request("DELETE", "/v1/chats/" + c.id + "/messages", null, 15, (body, error) -> {
			if (error == null) {
				c.msgs.clear();
				c.count = 0;
				c.loaded = true;
			}
			after.accept(error);
		});
	}

	/** Deletes a chat for good. */
	public void delete(Chat c, Consumer<String> after) {
		if (c.isNew()) {
			after.accept(null);
			return;
		}
		request("DELETE", "/v1/chats/" + c.id, null, 15, (body, error) -> {
			// A chat that is already gone on the server is gone here too.
			if (error == null || error.startsWith("This chat no longer exists")) {
				chats.remove(c);
				if (askedIn == c && !waiting) dismissFailure();
				if (current == c) {
					current = new Chat();
					current.loaded = true;
					store.aiChat = "";
				}
				after.accept(null);
			} else {
				after.accept(error);
			}
		});
	}

	/** Hands finished requests over to the game thread. Call once per tick. */
	public void pump() {
		Runnable r;
		while ((r = done.poll()) != null) r.run();
	}

	/** True while any request is still out. */
	public boolean busy() {
		return out > 0 || !done.isEmpty();
	}

	// ---------------------------------------------------------------- the wire

	private interface Then {
		/** Exactly one of the two is null. */
		void done(Map<String, Object> body, String error);
	}

	private volatile int out;

	private void request(String method, String path, String body, int timeoutSeconds, Then then) {
		String base = url();
		String problem = urlProblem(base);
		int mine = epoch;
		if (problem != null) {
			then.done(null, problem);
			return;
		}
		Map<String, String> headers = new LinkedHashMap<>();
		headers.put("Authorization", "Bearer " + code());
		headers.put("X-Player-Id", safe(host.playerId(), 64));
		headers.put("X-Player-Name", safe(host.playerName(), 32));
		headers.put("Accept", "application/json");
		Transport via = transport;
		synchronized (this) {
			out++;
		}
		pool.execute(() -> {
			Map<String, Object> answer = null;
			String error;
			try {
				Reply reply = via.send(method, base + path, headers, body, timeoutSeconds * 1000);
				Map<String, Object> json = parse(reply.body());
				if (reply.status() >= 200 && reply.status() < 300 && json != null) {
					answer = json;
					error = null;
				} else {
					error = explain(reply.status(), json);
				}
			} catch (SocketTimeoutException e) {
				error = "The ChatGPT server did not answer in time. Try again.";
			} catch (ConnectException | UnknownHostException | NoRouteToHostException e) {
				error = "Cannot reach the ChatGPT server. Is it running, and is the address right?";
			} catch (javax.net.ssl.SSLException e) {
				error = "No secure connection to the server. Check http:// or https:// in the address.";
			} catch (IOException | RuntimeException e) {
				error = "The connection to the ChatGPT server broke. Try again.";
			}
			Map<String, Object> a = answer;
			String err = error;
			done.add(() -> {
				synchronized (this) {
					out--;
				}
				if (mine == epoch) then.done(a, err);
			});
		});
	}

	private static Map<String, Object> parse(String text) {
		if (text == null || text.isBlank()) return null;
		try {
			Object o = Json.read(text);
			return o instanceof Map ? Json.obj(o) : null;
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** A sentence for the player from a failed answer of the server. */
	private static String explain(int status, Map<String, Object> json) {
		if (json != null) {
			String message = Json.str(Json.obj(json.get("error")).get("message"), "");
			if (!message.isBlank()) return message.length() > 160 ? message.substring(0, 160) : message;
		}
		if (status == 401 || status == 403) return "The server did not accept the access code.";
		if (status == 404) return "That address is not a ChatGPT server.";
		if (status == 429) return "Too many messages. Wait a moment.";
		if (status >= 500) return "The ChatGPT server has a problem (error " + status + ").";
		return "That address is not a ChatGPT server.";
	}

	/** Header values may only hold plain characters. */
	private static String safe(String s, int max) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; s != null && i < s.length() && b.length() < max; i++) {
			char c = s.charAt(i);
			if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_' || c == '-') b.append(c);
		}
		return b.length() == 0 ? "player" : b.toString();
	}

	/** Plain HTTP with the classes every Java has. */
	private static Reply http(String method, String url, Map<String, String> headers, String body, int timeoutMillis) throws IOException {
		HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
		try {
			c.setRequestMethod(method);
			c.setConnectTimeout(8000);
			c.setReadTimeout(timeoutMillis);
			c.setUseCaches(false);
			c.setInstanceFollowRedirects(false);
			for (Map.Entry<String, String> h : headers.entrySet()) c.setRequestProperty(h.getKey(), h.getValue());
			if (body != null) {
				byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
				c.setDoOutput(true);
				c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
				c.setFixedLengthStreamingMode(bytes.length);
				try (OutputStream out = c.getOutputStream()) {
					out.write(bytes);
				}
			}
			int status = c.getResponseCode();
			InputStream in = status >= 400 ? c.getErrorStream() : c.getInputStream();
			ByteArrayOutputStream buf = new ByteArrayOutputStream();
			if (in != null) {
				try (in) {
					byte[] chunk = new byte[8192];
					int n;
					// An answer is a few kilobytes; anything huge is not from our server.
					while ((n = in.read(chunk)) > 0 && buf.size() < 2_000_000) buf.write(chunk, 0, n);
				}
			}
			return new Reply(status, buf.toString(StandardCharsets.UTF_8));
		} finally {
			c.disconnect();
		}
	}

	// ---------------------------------------------------------------- text for a small screen

	/**
	 * An answer as the phone shows it: Markdown marks taken out, typographic characters replaced
	 * by ones every font has, emoji dropped. The words themselves are never changed, and copying
	 * an answer copies the original.
	 */
	public static String plain(String text) {
		if (text == null) return "";
		StringBuilder out = new StringBuilder(text.length());
		boolean fence = false;
		for (String raw : text.replace("\r", "").split("\n", -1)) {
			String line = raw.replace("\t", "  ");
			String trimmed = line.trim();
			if (trimmed.startsWith("```")) {
				fence = !fence;
				continue;
			}
			if (!fence) {
				int hashes = 0;
				while (hashes < trimmed.length() && trimmed.charAt(hashes) == '#') hashes++;
				if (hashes > 0 && hashes <= 6 && hashes < trimmed.length() && trimmed.charAt(hashes) == ' ') line = trimmed.substring(hashes + 1);
				else if (trimmed.startsWith("* ") || trimmed.startsWith("+ ")) line = "- " + trimmed.substring(2);
				else if (trimmed.matches("[-*_]{3,}")) line = "";
				line = line.replace("**", "").replace("__", "").replace("`", "");
			}
			out.append(letters(line)).append('\n');
		}
		String s = out.toString().replaceAll("\n{3,}", "\n\n").strip();
		return s;
	}

	private static String letters(String s) {
		StringBuilder b = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			switch (cp) {
				case 0x2018, 0x2019, 0x201A, 0x2032 -> b.append('\'');
				case 0x201C, 0x201D, 0x201E, 0x2033 -> b.append('"');
				case 0x2010, 0x2011, 0x2012, 0x2013, 0x2014, 0x2015, 0x2212 -> b.append('-');
				case 0x2026 -> b.append("...");
				case 0x2022, 0x00B7, 0x25CF, 0x25E6, 0x2043 -> b.append('-');
				case 0x00A0, 0x2007, 0x2009, 0x200A, 0x202F -> b.append(' ');
				case 0x00D7 -> b.append('x');
				case 0x2192, 0x21D2, 0x27F6 -> b.append("->");
				case 0x2190 -> b.append("<-");
				case 0x2264 -> b.append("<=");
				case 0x2265 -> b.append(">=");
				case 0x2260 -> b.append("!=");
				case 0x200B, 0x200C, 0x200D, 0xFE0E, 0xFE0F, 0x00A7 -> {
					// zero-width marks, and the sign Minecraft reads as a colour code
				}
				default -> {
					// Emoji and other pictures: no font of the game has them.
					boolean picture = cp >= 0x1F000 || cp >= 0x2600 && cp <= 0x27BF || cp >= 0x2B00 && cp <= 0x2BFF || cp >= 0xE000 && cp <= 0xF8FF;
					if (!picture && (cp >= 0x20 || cp == '\n')) b.appendCodePoint(cp);
				}
			}
		}
		return b.toString();
	}
}
