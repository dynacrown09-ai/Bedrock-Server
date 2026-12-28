package com.dynacrown.pocketphone.preview;

import java.io.IOException;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.phone.Assistant;

/**
 * A stand-in for the ChatGPT server (backend/), for the self-test and the screenshots ONLY.
 * The phone never uses it: the app talks to a real server, and the answers there come from
 * OpenAI. This one speaks the same protocol from memory so that the app's screens, its errors
 * and its bookkeeping can be checked without a network. Its "answers" say what they are.
 */
final class GptTestServer implements Assistant.Transport {
	static final String URL = "http://chat.test:8000";
	static final String CODE = "test-code";

	private static final class Chat {
		String id;
		String title;
		long updated;
		final List<Map<String, Object>> msgs = new ArrayList<>();
	}

	private final Map<String, Chat> chats = new LinkedHashMap<>();
	private int ids;
	long now = 1_800_000_000_000L;

	String model = "test-model";
	boolean ready = true;
	int maxChars = 1000;
	/** Error code and status for the next question; cleared once used. */
	String failCode;
	int failStatus;
	String failMessage;
	/** "down": nothing listens. "slow": no answer in time. "junk": answers something that is not ours. */
	String trouble = "";
	/** Questions wait this long, so a test can look at the screen while one is out. */
	volatile boolean hold;

	/** Every question received: the request bodies. */
	final List<Map<String, Object>> asked = new ArrayList<>();
	/** Every request: "GET /v1/status". */
	final List<String> calls = new ArrayList<>();
	Map<String, String> lastHeaders = Map.of();
	/** What to answer; by default text that names itself as a test. */
	java.util.function.Function<String, String> answer = q -> "TEST REPLY to: " + q;

	int chatCount() {
		synchronized (this) {
			return chats.size();
		}
	}

	@Override
	public Assistant.Reply send(String method, String url, Map<String, String> headers, String body, int timeoutMillis) throws IOException {
		while (hold && method.equals("POST")) {
			try {
				Thread.sleep(2);
			} catch (InterruptedException e) {
				throw new IOException(e);
			}
		}
		synchronized (this) {
			return answer(method, url, headers, body);
		}
	}

	private static Assistant.Reply error(int status, String code, String message) {
		return new Assistant.Reply(status, Json.write(Json.map("error", Json.map("code", code, "message", message))));
	}

	private static Assistant.Reply ok(Map<String, Object> body) {
		return new Assistant.Reply(200, Json.write(body));
	}

	private Map<String, Object> summary(Chat c) {
		return Json.map("id", c.id, "title", c.title, "persona", "default", "updated", c.updated, "count", c.msgs.size());
	}

	private Assistant.Reply answer(String method, String url, Map<String, String> headers, String body) throws IOException {
		int at = url.indexOf("/v1/");
		String path = at < 0 ? url : url.substring(at);
		calls.add(method + " " + path);
		lastHeaders = new LinkedHashMap<>(headers);
		if (trouble.equals("down")) throw new ConnectException("refused");
		if (trouble.equals("slow")) throw new SocketTimeoutException("timed out");
		if (trouble.equals("junk")) return new Assistant.Reply(200, "<html>hello</html>");
		if (!("Bearer " + CODE).equals(headers.get("Authorization"))) return error(401, "unauthorized", "Wrong access code.");
		String player = headers.get("X-Player-Id");
		if (player == null || !player.matches("[A-Za-z0-9_-]{1,64}")) return error(400, "bad_request", "Who is asking?");

		if (method.equals("GET") && path.equals("/v1/status")) {
			return ok(Json.map("ok", true, "ready", ready, "problem", ready ? null : "The server has no OpenAI key yet.", "model", model, "timeout", 60,
					"limits", Json.map("per_minute", 6, "per_day", 200, "max_chars", maxChars), "personas", List.of(Json.map("id", "default", "name", "ChatGPT"))));
		}
		if (method.equals("GET") && path.equals("/v1/chats")) {
			List<Object> list = new ArrayList<>();
			List<Chat> sorted = new ArrayList<>(chats.values());
			sorted.sort((a, b) -> Long.compare(b.updated, a.updated));
			for (Chat c : sorted) list.add(summary(c));
			return ok(Json.map("chats", list));
		}
		if (path.startsWith("/v1/chats/")) {
			String rest = path.substring("/v1/chats/".length());
			boolean messages = rest.endsWith("/messages");
			Chat c = chats.get(messages ? rest.substring(0, rest.length() - "/messages".length()) : rest);
			if (c == null) return error(404, "no_such_chat", "This chat no longer exists.");
			if (method.equals("GET") && !messages) return ok(Json.map("chat", summary(c), "messages", new ArrayList<Object>(c.msgs)));
			if (method.equals("DELETE")) {
				if (messages) c.msgs.clear();
				else chats.remove(c.id);
				return ok(Json.map("ok", true));
			}
		}
		if (method.equals("POST") && path.equals("/v1/messages")) {
			Map<String, Object> in = Json.readObject(body);
			asked.add(in);
			String text = Json.str(in.get("text"), "").trim();
			if (!ready) return error(503, "not_configured", "The server has no OpenAI key yet.");
			if (text.isEmpty()) return error(400, "empty", "Type a message first.");
			if (text.length() > maxChars) return error(413, "too_long", "That message is too long.");
			if (failCode != null) {
				Assistant.Reply r = error(failStatus, failCode, failMessage);
				failCode = null;
				return r;
			}
			String id = Json.str(in.get("chat_id"), "");
			Chat c;
			if (id.isEmpty()) {
				c = new Chat();
				c.id = "chat" + ++ids;
				c.title = text.length() > 40 ? text.substring(0, 40) : text;
				chats.put(c.id, c);
			} else {
				c = chats.get(id);
				if (c == null) return error(404, "no_such_chat", "This chat no longer exists.");
			}
			now += 1000;
			Map<String, Object> mine = Json.map("id", c.msgs.size() + 1, "role", "user", "text", text, "time", now);
			c.msgs.add(mine);
			Map<String, Object> reply = Json.map("id", c.msgs.size() + 1, "role", "assistant", "text", answer.apply(text), "time", now + 1);
			c.msgs.add(reply);
			c.updated = now + 1;
			return ok(Json.map("chat", summary(c), "message", mine, "reply", reply));
		}
		return error(404, "not_found", "No such page.");
	}

	// ------------------------------------------------------------ over a real socket

	private com.sun.net.httpserver.HttpServer http;

	/** Serves the same answers over real HTTP on a free port, to exercise the phone's own HTTP code. Returns the address. */
	String listen() throws IOException {
		http = com.sun.net.httpserver.HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		http.createContext("/", ex -> {
			Map<String, String> headers = new LinkedHashMap<>();
			for (String name : new String[] {"Authorization", "X-Player-Id", "X-Player-Name"}) {
				String v = ex.getRequestHeaders().getFirst(name);
				if (v != null) headers.put(name, v);
			}
			String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			Assistant.Reply r;
			try {
				r = send(ex.getRequestMethod(), ex.getRequestURI().toString(), headers, body.isEmpty() ? null : body, 0);
			} catch (IOException e) {
				ex.close();
				return;
			}
			byte[] out = r.body().getBytes(StandardCharsets.UTF_8);
			ex.getResponseHeaders().set("Content-Type", "application/json");
			ex.sendResponseHeaders(r.status(), out.length);
			ex.getResponseBody().write(out);
			ex.close();
		});
		http.start();
		return "http://127.0.0.1:" + http.getAddress().getPort();
	}

	void stop() {
		if (http != null) http.stop(0);
	}
}
