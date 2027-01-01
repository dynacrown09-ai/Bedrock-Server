package com.dynacrown.dynacore.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * Hands the pack of textures to the players' games: a very small web server that knows one
 * file. The game asks for it by the address the server sent; everything else gets "not found".
 */
public final class PackServer {
	private final HttpServer http;
	private final ExecutorService pool;
	private final AtomicInteger served = new AtomicInteger();
	private volatile Pack pack;

	public PackServer(int port) throws IOException {
		http = HttpServer.create(new InetSocketAddress(port), 16);
		// A few at a time are plenty, and no more than a few can be made busy from outside.
		pool = Executors.newFixedThreadPool(4, r -> {
			Thread t = new Thread(r, "DynaCore textures");
			t.setDaemon(true);
			return t;
		});
		http.setExecutor(pool);
		http.createContext("/", this::answer);
		http.start();
	}

	public int port() {
		return http.getAddress().getPort();
	}

	/** How many times the pack was handed out whole. */
	public int served() {
		return served.get();
	}

	public void pack(Pack now) {
		pack = now;
	}

	public void stop() {
		http.stop(0);
		pool.shutdownNow();
	}

	private void answer(HttpExchange x) throws IOException {
		try {
			Pack p = pack;
			String method = x.getRequestMethod();
			boolean head = "HEAD".equals(method);
			if (p == null || !("GET".equals(method) || head) || !x.getRequestURI().getPath().equals("/" + p.name) || !Files.isRegularFile(p.file)) {
				x.sendResponseHeaders(404, -1);
				return;
			}
			x.getResponseHeaders().set("Content-Type", "application/zip");
			x.getResponseHeaders().set("Cache-Control", "public, max-age=31536000, immutable");
			long size = Files.size(p.file);
			if (head) {
				x.getResponseHeaders().set("Content-Length", String.valueOf(size));
				x.sendResponseHeaders(200, -1);
				return;
			}
			x.sendResponseHeaders(200, size);
			try (InputStream in = Files.newInputStream(p.file); OutputStream out = x.getResponseBody()) {
				in.transferTo(out);
			}
			served.incrementAndGet();
		} finally {
			x.close();
		}
	}
}
