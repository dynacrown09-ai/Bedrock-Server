package com.dynacrown.dynalaptop.core;

import java.util.ArrayList;
import java.util.List;

/** The clock, the moon and the weather of the world, in words, for the Radar app. */
public final class Sky {
	public static final int CLEAR = 0, RAIN = 1, THUNDER = 2;
	private static final String[] MOONS = {"Full moon", "Waning gibbous", "Last quarter", "Waning crescent", "New moon", "Waxing crescent", "First quarter", "Waxing gibbous"};
	private static final String[] WEATHER = {"Clear sky", "Rain", "Thunderstorm"};

	private Sky() {
	}

	/** The hour of the world's day: a day begins at six in the morning. */
	public static String clock(long time) {
		long t = Math.floorMod(time, 24000L);
		return String.format("%02d:%02d", (t / 1000 + 6) % 24, t % 1000 * 60 / 1000);
	}

	public static long day(long time) {
		return Math.floorDiv(time, 24000L) + 1;
	}

	public static int moon(long time) {
		return (int) Math.floorMod(Math.floorDiv(time, 24000L), 8L);
	}

	public static String moonName(int phase) {
		return MOONS[Math.floorMod(phase, 8)];
	}

	/** How much of the moon is lit, in eighths of its face: 8 at full moon, 0 at new moon. */
	public static int moonLit(int phase) {
		int p = Math.floorMod(phase, 8);
		return p <= 4 ? 8 - p * 2 : (p - 4) * 2;
	}

	public static boolean night(long time) {
		long t = Math.floorMod(time, 24000L);
		return t >= 13000 && t < 23000;
	}

	public static String weather(int weather) {
		return WEATHER[Math.max(0, Math.min(2, weather))];
	}

	/** Ticks as a time somebody waits: "40 seconds", "3 minutes", "1 day 2 hours" of the world. */
	public static String span(long ticks) {
		long seconds = Math.max(0, ticks) / 20;
		if (seconds < 90) return seconds + " seconds";
		long minutes = Math.round(seconds / 60.0);
		return minutes + " minutes";
	}

	/**
	 * What comes, as the game has it planned. {@code clear} is how long the sky is held clear (0:
	 * it is not), {@code rain} and {@code thunder} are the ticks until each changes; below zero
	 * means the server does not say.
	 */
	public static List<String> forecast(int weather, long clear, long rain, long thunder) {
		List<String> out = new ArrayList<>();
		if (rain < 0 && clear <= 0) {
			out.add("This server does not say what comes.");
			return out;
		}
		if (clear > 0) {
			out.add("Held clear for " + span(clear) + ".");
			return out;
		}
		if (rain == 0) {
			// A world whose weather stands still (a game rule does that) has no plan.
			out.add(weather == CLEAR ? "No rain is planned." : "No end of it is planned.");
			return out;
		}
		if (weather == CLEAR) {
			out.add("Rain in " + span(rain) + ".");
			if (thunder >= 0 && thunder <= rain) out.add("It may come with thunder.");
		} else {
			out.add("The rain stops in " + span(rain) + ".");
			if (weather == THUNDER && thunder >= 0 && thunder < rain) out.add("The thunder ends in " + span(thunder) + ".");
			else if (weather == RAIN && thunder >= 0 && thunder < rain) out.add("Thunder may join in " + span(thunder) + ".");
		}
		return out;
	}

	/** What the moon means for the night. */
	public static String moonNote(int phase) {
		int lit = moonLit(phase);
		if (lit == 8) return "Most slimes in swamps tonight; monsters pick up more gear.";
		if (lit == 0) return "No slimes in swamps tonight.";
		return lit >= 4 ? "Many slimes in swamps tonight." : "Few slimes in swamps tonight.";
	}
}
