package com.dynacrown.pocketphone.phone;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.dynacrown.pocketphone.core.Json;

/**
 * Screen time: how long the phone was looked at, per day and per app, how often it was taken out
 * and how many alerts arrived. Days are calendar days of the player's computer. Kept for two weeks.
 */
public final class Usage {
	public static final int KEEP_DAYS = 14;
	/** Choices for the daily reminder in minutes; 0 is off. */
	public static final int[] LIMITS = {0, 15, 30, 60, 120};
	private static final int MAX_APPS_PER_DAY = 40;

	public static final class Day {
		/** Milliseconds per app name. */
		public final Map<String, Long> apps = new LinkedHashMap<>();
		public int pickups;
		public int alerts;

		public long total() {
			long t = 0;
			for (long v : apps.values()) t += v;
			return t;
		}

		/** App names, most used first. */
		public List<String> ranked() {
			List<String> names = new ArrayList<>(apps.keySet());
			names.sort((a, b) -> Long.compare(apps.get(b), apps.get(a)));
			return names;
		}
	}

	private final TreeMap<String, Day> days = new TreeMap<>();
	/** Daily reminder in minutes, 0 for none. */
	public int limitMinutes;
	/** The day the reminder was last shown, so it comes once a day. */
	private String remindedOn = "";

	private long dayStart = 1;
	private long dayEnd;
	private String dayKey = "";

	/** The calendar day of a moment, as 2026-12-28. */
	public String dayKey(long now) {
		if (now < dayStart || now >= dayEnd) {
			ZoneId zone = ZoneId.systemDefault();
			LocalDate d = LocalDate.ofInstant(Instant.ofEpochMilli(now), zone);
			dayStart = d.atStartOfDay(zone).toInstant().toEpochMilli();
			dayEnd = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
			dayKey = d.toString();
		}
		return dayKey;
	}

	/** The last {@code n} days ending today, oldest first. */
	public List<String> lastDays(long now, int n) {
		LocalDate today = LocalDate.parse(dayKey(now));
		List<String> out = new ArrayList<>();
		for (int i = n - 1; i >= 0; i--) out.add(today.minusDays(i).toString());
		return out;
	}

	/** One letter for the weekday of a day key: M T W T F S S. */
	public static char weekday(String key) {
		return "MTWTFSS".charAt(LocalDate.parse(key).getDayOfWeek().getValue() - 1);
	}

	/** The record of a day; an empty one when nothing was recorded. Never null. */
	public Day day(String key) {
		Day d = days.get(key);
		return d == null ? new Day() : d;
	}

	public Day today(long now) {
		return day(dayKey(now));
	}

	private Day touch(long now) {
		String key = dayKey(now);
		Day d = days.get(key);
		if (d == null) {
			d = new Day();
			days.put(key, d);
			while (days.size() > KEEP_DAYS) days.pollFirstEntry();
		}
		return d;
	}

	/** Adds time spent in an app. */
	public void add(long now, String app, long millis) {
		if (millis <= 0 || app == null || app.isEmpty()) return;
		Day d = touch(now);
		if (!d.apps.containsKey(app) && d.apps.size() >= MAX_APPS_PER_DAY) app = "Other";
		d.apps.merge(app, millis, Long::sum);
	}

	/** The phone was taken out. */
	public void pickup(long now) {
		touch(now).pickups++;
	}

	/** An alert arrived. */
	public void alert(long now) {
		touch(now).alerts++;
	}

	/** True once on the day today's time first passes the reminder. */
	public boolean limitReached(long now) {
		if (limitMinutes <= 0) return false;
		String key = dayKey(now);
		if (key.equals(remindedOn)) return false;
		if (day(key).total() < limitMinutes * 60_000L) return false;
		remindedOn = key;
		return true;
	}

	/** Moves to the next reminder choice. */
	public void nextLimit() {
		int at = 0;
		for (int i = 0; i < LIMITS.length; i++) {
			if (LIMITS[i] == limitMinutes) at = i;
		}
		limitMinutes = LIMITS[(at + 1) % LIMITS.length];
		// A new choice may remind again today.
		remindedOn = "";
	}

	public void clear() {
		days.clear();
		remindedOn = "";
	}

	/** Average time per day over the days that have any, in milliseconds. */
	public long average(List<String> keys) {
		long sum = 0;
		int n = 0;
		for (String k : keys) {
			long t = day(k).total();
			if (t > 0) {
				sum += t;
				n++;
			}
		}
		return n == 0 ? 0 : sum / n;
	}

	// ---------------------------------------------------------------- saving

	public Map<String, Object> toJson() {
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("limit", limitMinutes);
		out.put("reminded", remindedOn);
		Map<String, Object> ds = new LinkedHashMap<>();
		for (Map.Entry<String, Day> e : days.entrySet()) {
			Day d = e.getValue();
			ds.put(e.getKey(), Json.map("pickups", d.pickups, "alerts", d.alerts, "apps", new LinkedHashMap<String, Object>(d.apps)));
		}
		out.put("days", ds);
		return out;
	}

	public void fromJson(Map<String, Object> in) {
		days.clear();
		limitMinutes = 0;
		int limit = (int) Json.num(in.get("limit"), 0);
		for (int l : LIMITS) {
			if (l == limit) limitMinutes = l;
		}
		remindedOn = Json.str(in.get("reminded"), "");
		for (Map.Entry<String, Object> e : Json.obj(in.get("days")).entrySet()) {
			try {
				LocalDate.parse(e.getKey());
			} catch (RuntimeException bad) {
				continue;
			}
			Map<String, Object> m = Json.obj(e.getValue());
			Day d = new Day();
			d.pickups = (int) Math.max(0, Math.min(1_000_000, Json.num(m.get("pickups"), 0)));
			d.alerts = (int) Math.max(0, Math.min(1_000_000, Json.num(m.get("alerts"), 0)));
			for (Map.Entry<String, Object> a : Json.obj(m.get("apps")).entrySet()) {
				if (d.apps.size() >= MAX_APPS_PER_DAY) break;
				long ms = Math.max(0, Math.min(86_400_000L, Json.num(a.getValue(), 0)));
				if (ms > 0) d.apps.put(a.getKey(), ms);
			}
			days.put(e.getKey(), d);
		}
		while (days.size() > KEEP_DAYS) days.pollFirstEntry();
	}
}
