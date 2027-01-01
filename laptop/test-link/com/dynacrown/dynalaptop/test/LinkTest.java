package com.dynacrown.dynalaptop.test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.dynacrown.dynalaptop.core.Desk;
import com.dynacrown.dynalaptop.core.Desks;
import com.dynacrown.dynalaptop.core.PhoneLink;
import com.dynacrown.dynalaptop.core.Wire;
import com.dynacrown.pocketphone.core.Doorway;
import com.dynacrown.pocketphone.core.Json;
import com.dynacrown.pocketphone.core.PhoneServer;
import com.dynacrown.pocketphone.core.Protocol;

/**
 * The laptops and the phones of one server, both real, neither with the game: a laptop signs in
 * with the password made on the phone, and the phone then reads and writes the laptop's files.
 * Needs the Pocket Phone's classes (preview/build.sh in the repository's root) beside the laptop's.
 */
public final class LinkTest {
	private static int passed, failed;

	private LinkTest() {
	}

	private static void check(String what, Object expected, Object actual) {
		if (java.util.Objects.equals(expected, actual)) {
			passed++;
			System.out.println("ok   " + what);
		} else {
			failed++;
			System.out.println("FAIL " + what + ": expected <" + expected + "> but got <" + actual + ">");
		}
	}

	private static String last(List<String> out, String start) {
		for (int i = out.size() - 1; i >= 0; i--) if (out.get(i).startsWith(start)) return out.get(i);
		return "";
	}

	public static void main(String[] args) throws Exception {
		Path dir = Files.createTempDirectory("dynalaptop-link");
		long[] now = {1_800_000_000_000L};
		UUID ann = UUID.randomUUID(), bob = UUID.randomUUID();

		// The laptops, as the mod makes them.
		List<String> toLaptop = new ArrayList<>(), told = new ArrayList<>();
		Desks desks = new Desks(dir, new Desks.Out() {
			@Override
			public void send(UUID to, String text) {
				toLaptop.add(to + " " + text);
			}

			@Override
			public void tell(UUID to, String text) {
				told.add(to + " " + text);
			}

			@Override
			public void lid(UUID of) {
			}

			@Override
			public void warn(String text) {
				System.out.println("     (warned: " + text + ")");
			}
		}, () -> now[0]);

		// Without the phones' server behind the door there is a door, but no cloud to reach.
		check("link: the phone's door is found", true, PhoneLink.start(desks));
		desks.seen(ann, "Ann");
		desks.seen(bob, "Bob");
		desks.open(ann, "Ann");
		check("link: before the phones start, the laptop shows no account", true, last(toLaptop, ann + " " + Wire.CLOUD).contains("new"));

		// The phones, as their mod makes them.
		List<String> toPhone = new ArrayList<>();
		PhoneServer phones = new PhoneServer((id, json) -> toPhone.add(id + " " + json), () -> now[0]);
		Doorway.open(phones);
		phones.join(ann.toString(), "Ann");
		phones.join(bob.toString(), "Bob");

		toLaptop.clear();
		desks.received(ann, "Ann", Wire.join(Wire.CLOUD, "in", "lava-bucket9"));
		check("link: no account on the phone yet, the laptop says so", true, (String.join("|", toLaptop) + String.join("|", told)).contains("no Dyna Cloud account") && !desks.driveOn(ann));

		// Ann makes her account on the phone.
		now[0] += 2000;
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.CLOUD_NEW, "pass", "lava-bucket9")));
		check("link: the account is made on the phone", true, phones.cloud.hasAccount(ann.toString()));
		desks.left(ann);
		toLaptop.clear();
		desks.open(ann, "Ann");
		check("link: the laptop now asks for its password", true, last(toLaptop, ann + " " + Wire.CLOUD).contains("off"));

		now[0] += 2000;
		toLaptop.clear();
		desks.received(ann, "Ann", Wire.join(Wire.CLOUD, "in", "lava-bucket8"));
		check("link: a wrong password is refused, with the phone's words", true, !desks.driveOn(ann) && (String.join("|", toLaptop) + String.join("|", told)).contains("Wrong password"));
		now[0] += 2000;
		desks.received(ann, "Ann", Wire.join(Wire.CLOUD, "in", "lava-bucket9"));
		check("link: the right one signs the laptop in", true, desks.driveOn(ann) && last(toLaptop, ann + " " + Wire.CLOUD).contains("on"));
		check("link: Bob, who has no account, has no drive", false, desks.driveOn(bob));

		// The laptop writes a note; the phone reads it.
		desks.received(ann, "Ann", Wire.join(Wire.SAVE, Desk.NOTE, "Shopping", "12 torches"));
		toPhone.clear();
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_LIST)));
		String files = last(toPhone, ann + " ");
		check("link: the phone sees the laptop's note", true, files.contains("\"state\":\"on\"") && files.contains("Shopping") && files.contains("12 torches"));

		// The phone changes it and writes another; the laptop has both, and is told at once.
		toLaptop.clear();
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", "note", "name", "Shopping", "body", "12 torches\n1 cake")));
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", "note", "name", "Phone note", "body", "Meet at the castle")));
		Desk desk = desks.desk(ann);
		check("link: what the phone wrote is on the laptop", "12 torches\n1 cake|Meet at the castle", desk.files.get(Desk.key("Shopping")).body() + "|" + desk.files.get(Desk.key("Phone note")).body());
		check("link: and the open laptop is told", true, String.join("|", toLaptop).contains("Meet at the castle"));

		// What the laptop would refuse from its own keyboard, it refuses from the phone.
		toPhone.clear();
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", "picture", "name", "Bad", "body", "not a picture")));
		check("link: a picture that is none is refused", true, !desk.files.containsKey(Desk.key("Bad")) && last(toPhone, ann + " ").contains("\"err\""));
		for (int i = desk.files.size(); i < Wire.FILES; i++) phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", "note", "name", "N" + i, "body", "x")));
		toPhone.clear();
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", "note", "name", "One more", "body", "x")));
		check("link: a full drive is full for the phone, too", true, desk.files.size() == Wire.FILES && last(toPhone, ann + " ").contains("full"));

		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_DEL, "name", "Phone note")));
		check("link: the phone deletes a file of the laptop", false, desk.files.containsKey(Desk.key("Phone note")));

		// Bob's phone gets nothing of Ann's.
		phones.cloud.admit(bob.toString());
		toPhone.clear();
		phones.handle(bob.toString(), Json.write(Json.map("t", Protocol.DRIVE_LIST)));
		check("link: another player's phone sees none of it", true, last(toPhone, bob + " ").contains("\"state\":\"off\"") && !last(toPhone, bob + " ").contains("Shopping"));
		phones.handle(bob.toString(), Json.write(Json.map("t", Protocol.DRIVE_SAVE, "kind", "note", "name", "Shopping", "body", "mine now")));
		check("link: and writes none of it", "12 torches\n1 cake", desk.files.get(Desk.key("Shopping")).body());

		// It is kept: a new server with the same folder still shares the drive.
		desks.flush();
		Desks again = new Desks(dir, new Desks.Out() {
			@Override
			public void send(UUID to, String text) {
			}

			@Override
			public void tell(UUID to, String text) {
			}

			@Override
			public void lid(UUID of) {
			}

			@Override
			public void warn(String text) {
			}
		}, () -> now[0]);
		PhoneLink.start(again);
		again.seen(ann, "Ann");
		toPhone.clear();
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_LIST)));
		check("link: after a restart of the server the laptop is still signed in", true, again.driveOn(ann) && last(toPhone, ann + " ").contains("12 torches"));

		// Signing out on the laptop closes the drive to the phone.
		again.open(ann, "Ann");
		again.received(ann, "Ann", Wire.join(Wire.CLOUD, "out"));
		toPhone.clear();
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_LIST)));
		check("link: signed out on the laptop, the phone sees nothing", true, last(toPhone, ann + " ").contains("\"state\":\"off\"") && !last(toPhone, ann + " ").contains("torches"));

		// The laptops stop: the phones have no drive left to ask.
		PhoneLink.stop();
		toPhone.clear();
		phones.handle(ann.toString(), Json.write(Json.map("t", Protocol.DRIVE_LIST)));
		check("link: after the laptops stop there is no drive", true, last(toPhone, ann + " ").contains("\"state\":\"none\""));
		Doorway.open(null);

		System.out.println(passed + " passed, " + failed + " failed");
		if (failed > 0) System.exit(1);
	}
}
