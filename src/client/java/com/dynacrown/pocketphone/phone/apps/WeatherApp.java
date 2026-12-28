package com.dynacrown.pocketphone.phone.apps;

import com.dynacrown.pocketphone.phone.App;
import com.dynacrown.pocketphone.phone.Draw;
import com.dynacrown.pocketphone.phone.Gfx;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.Theme;

public final class WeatherApp extends App {
	private static final String[] MOON = {"Full moon", "Waning gibbous", "Last quarter", "Waning crescent", "New moon", "Waxing crescent", "First quarter", "Waxing gibbous"};

	@Override
	public String title() {
		return "Weather";
	}

	@Override
	public void render(Gfx g, int mx, int my) {
		Host h = phone.host;
		int top = Phone.TOP;
		boolean hasSky = h.dimension().equals("minecraft:overworld");
		boolean night = phone.night();
		boolean rain = h.raining();
		boolean thunder = h.thundering();

		int skyTop = !hasSky ? 0xFF2A2E36 : thunder ? 0xFF2B3040 : rain ? 0xFF4A5C78 : night ? 0xFF0B1030 : 0xFF3D8BFF;
		int skyBottom = !hasSky ? 0xFF14161B : thunder ? 0xFF15181F : rain ? 0xFF28344A : night ? 0xFF241A4A : 0xFF9AD0FF;
		Draw.roundGradient(g, 5, top + 5, Phone.W - 10, 78, 7, skyTop, skyBottom);

		int cx = Phone.W / 2, cy = top + 30;
		String headline;
		String detail;
		if (!hasSky) {
			Draw.textC(g, "?", cx + 1, cy - 4, Theme.SUB);
			headline = "No weather";
			detail = "Not in " + Ui.dimName(h.dimension());
		} else {
			if (night) {
				big(g, "moon", cx - (rain ? 10 : 0), cy - (rain ? 6 : 0), 0xFFE8ECFF);
			} else {
				big(g, "sun", cx - (rain ? 10 : 0), cy - (rain ? 6 : 0), Theme.YELLOW);
			}
			if (rain) {
				big(g, "cloud", cx + 2, cy, thunder ? 0xFF8A93A6 : 0xFFE6ECF5);
				if (thunder) big(g, "bolt", cx - 6, cy + 14, Theme.YELLOW);
				big(g, "rain", cx + 8, cy + 14, 0xFF8FC2FF);
			}
			headline = thunder ? "Thunderstorm" : rain ? "Rain" : night ? "Clear night" : "Clear";
			detail = thunder ? "Lightning about" : rain ? "Rain or snow by biome" : night ? "Monsters are about" : "Good day to explore";
		}
		Draw.textC(g, headline, cx, top + 60, Theme.WHITE);
		Draw.textC(g, Draw.fit(g, detail, Phone.W - 20), cx, top + 71, 0xC8FFFFFF);

		int y = top + 90;
		row(g, y, "Time", phone.timeText() + (phone.amPm().isEmpty() ? "" : " " + phone.amPm()));
		row(g, y + 15, "Day", String.valueOf(phone.day()));
		row(g, y + 30, "Moon", hasSky ? MOON[(int) Math.floorMod(phone.day() - 1, 8L)] : "-");
		boolean sleep = hasSky && (night || thunder);
		row(g, y + 45, "Bed", !hasSky ? "Explodes here" : sleep ? "Can sleep now" : "Not yet");
		row(g, y + 60, "Place", Ui.dimName(h.dimension()));
	}

	private void row(Gfx g, int y, String k, String v) {
		g.text(k, 7, y + 3, Theme.SUB);
		Draw.textR(g, Draw.fit(g, v, Phone.W - 14 - g.textWidth(k) - 5), Phone.W - 7, y + 3, Theme.TEXT);
		g.fill(7, y + 13, Phone.W - 14, 1, Theme.LINE);
	}

	/** Draws a small icon at double size. */
	private static void big(Gfx g, String icon, int cx, int cy, int c) {
		BigIcon.draw(g, icon, cx, cy, 2, c);
	}
}
