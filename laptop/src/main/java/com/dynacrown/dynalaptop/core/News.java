package com.dynacrown.dynalaptop.core;

import java.util.ArrayList;
import java.util.List;

/** What the operators of the server announce: read in the News app and at servertrends.com. */
public final class News {
	public static final int POSTS = 12, TITLE = 40, BODY = 400;

	public record Post(int id, String title, String body, String author, long time) {
	}

	/** The newest last. */
	private final List<Post> posts = new ArrayList<>();
	private int next = 1;

	public List<Post> posts() {
		return posts;
	}

	public Post add(String title, String body, String author, long time) {
		Post p = new Post(next++, title, body, author, time);
		posts.add(p);
		while (posts.size() > POSTS) posts.remove(0);
		return p;
	}

	public boolean remove(int id) {
		return posts.removeIf(p -> p.id() == id);
	}

	public String toText() {
		StringBuilder b = new StringBuilder();
		for (Post p : posts) b.append(Wire.join("post", "" + p.id(), p.title(), p.body(), p.author(), "" + p.time())).append('\n');
		return b.toString();
	}

	public void fromText(String text) {
		posts.clear();
		for (String line : (text == null ? "" : text).split("\n")) {
			String[] p = Wire.split(line);
			if (p.length < 6 || !p[0].equals("post")) continue;
			long time;
			try {
				time = Long.parseLong(p[5]);
			} catch (RuntimeException e) {
				time = 0;
			}
			int id = Wire.number(p[1], next);
			posts.add(new Post(id, p[2], p[3], p[4], time));
			next = Math.max(next, id + 1);
		}
		while (posts.size() > POSTS) posts.remove(0);
	}
}
