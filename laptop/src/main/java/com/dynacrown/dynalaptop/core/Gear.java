package com.dynacrown.dynalaptop.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The things that stand around a router and do what a laptop says: printers, switches that give
 * redstone a signal, loudspeakers, and monitors beside a laptop. A thing belongs to whoever put
 * it down, and is on every router that reaches it.
 */
public final class Gear {
	public static final String PRINTER = "printer", SWITCH = "switch", SPEAKER = "speaker", MONITOR = "monitor";
	public static final List<String> KINDS = List.of(PRINTER, SWITCH, SPEAKER, MONITOR);
	/** How near a monitor has to stand to a laptop to be its second screen, in blocks. */
	public static final double BESIDE = 2.5;

	public static final class Device {
		public final Place place;
		public final String kind;
		public UUID owner;
		public String ownerName, name;
		/** A switch: whether it gives its signal. */
		public boolean on;

		Device(Place place, String kind) {
			this.place = place;
			this.kind = kind;
		}

		public String key() {
			return place.key();
		}
	}

	private final Map<String, Device> all = new LinkedHashMap<>();

	public static String title(String kind) {
		return switch (kind) {
			case PRINTER -> "Printer";
			case SWITCH -> "Switch";
			case SPEAKER -> "Speaker";
			default -> "Monitor";
		};
	}

	public Device at(Place place) {
		return place == null ? null : all.get(place.key());
	}

	public Device byKey(String key) {
		return all.get(key);
	}

	public int count() {
		return all.size();
	}

	public Iterable<Device> all() {
		return new ArrayList<>(all.values());
	}

	/** Puts a thing there; it gets the first name of its kind that no other thing of that owner has. */
	public Device put(Place place, String kind, UUID owner, String ownerName) {
		Device d = new Device(place, KINDS.contains(kind) ? kind : MONITOR);
		d.owner = owner;
		d.ownerName = ownerName;
		for (int n = 1; d.name == null; n++) {
			String name = title(d.kind) + " " + n;
			boolean taken = false;
			for (Device other : all.values()) if (other.name.equalsIgnoreCase(name) && other.place.world().equals(place.world())) taken = true;
			if (!taken) d.name = name;
		}
		all.put(place.key(), d);
		return d;
	}

	public Device remove(Place place) {
		return place == null ? null : all.remove(place.key());
	}

	/** The things of that kind (null: of any kind) no farther from there than that, the nearest first. */
	public List<Device> near(Place centre, double range, String kind) {
		List<Device> out = new ArrayList<>();
		if (centre == null) return out;
		for (Device d : all.values()) if ((kind == null || kind.equals(d.kind)) && d.place.distance(centre) <= range) out.add(d);
		out.sort((a, b) -> Double.compare(a.place.distance(centre), b.place.distance(centre)));
		return out;
	}

	public String toText() {
		StringBuilder b = new StringBuilder();
		for (Device d : all.values()) b.append(Wire.join("gear", d.kind, d.place.world(), "" + d.place.x(), "" + d.place.y(), "" + d.place.z(), d.owner.toString(), d.ownerName, d.name, d.on ? "1" : "0")).append('\n');
		return b.toString();
	}

	public void fromText(String text) {
		all.clear();
		for (String line : (text == null ? "" : text).split("\n")) {
			String[] p = Wire.split(line);
			if (p.length < 10 || !p[0].equals("gear") || !KINDS.contains(p[1])) continue;
			try {
				Device d = new Device(new Place(p[2], Integer.parseInt(p[3]), Integer.parseInt(p[4]), Integer.parseInt(p[5])), p[1]);
				d.owner = UUID.fromString(p[6]);
				d.ownerName = p[7];
				d.name = Routers.cleanName(p[8], title(p[1]));
				d.on = "1".equals(p[9]);
				all.put(d.key(), d);
			} catch (RuntimeException e) {
				// A damaged line: the thing is known again when somebody touches it.
			}
		}
	}
}
