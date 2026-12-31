package com.dynacrown.pocketphone.client;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import com.dynacrown.pocketphone.PocketPhone;
import com.dynacrown.pocketphone.phone.Host;
import com.dynacrown.pocketphone.phone.PhoneAudio;

import com.mojang.blaze3d.pipeline.RenderTarget;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Everything the phone needs from the game: who and where the player is, the weather, the other
 * players, the way to the server, a place for its files, sounds, the camera.
 *
 * <p>Every answer has a harmless one for the moments when the game has no world or no player.
 */
final class McHost implements Host {
	/**
	 * The shape of the phone's screen, and how high a photo is kept at most: as high as the game's
	 * window, up to a 4K one. A photo is the game's own picture, pixel for pixel, cut upright.
	 */
	private static final int PW = 126, PH = 224, PHOTO_H = 2160;
	/** Pixels of photos kept ready for the screen, all together: about 48 MB. */
	private static final int READY_PIXELS = 12_000_000;

	private final Minecraft mc;
	private final Path dir;
	private final String world;
	private final PhoneAudio audio = new PhoneAudio();
	/** What the camera sees: the game's picture as it was when the phone was taken out, or after the last photo. */
	private int[] view;
	private int wantRows;
	private long rowsAt;
	private int readyPixels;
	private String lastPhoto;
	private int viewW, viewH;
	/** Where the game draws its picture. */
	private RenderTarget target;
	/** Game ticks; until which of them a live picture is wanted; whether this tick has one already. */
	private int clock, wantUntil = -1;
	private boolean grabbed, wantSelfie, photoWanted, toldCamera;
	/** Pictures asked of the game that have not come back yet. */
	private int busy, busyTicks;
	private int liveFrames, draws;
	/** The front camera: the game looks at the player, and where it looked before. */
	private boolean turned;
	private CameraType before;
	private final Map<String, Boolean> wide = new HashMap<>();
	private final Map<String, int[]> small = new HashMap<>();
	private List<String> photoNames;

	McHost(Minecraft mc) {
		this.mc = mc;
		String name = null;
		try {
			if (mc.getSingleplayerServer() != null) {
				Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
				name = "world-" + root.getFileName();
			} else {
				String address = Mc.serverAddress(mc);
				if (address != null) name = "server-" + address;
			}
		} catch (RuntimeException e) {
			// A name is found below.
		}
		world = (name == null ? "world" : name).replaceAll("[^A-Za-z0-9._-]", "_");
		dir = mc.gameDirectory.toPath().resolve("pocketphone");
		try {
			Files.createDirectories(photoDir());
		} catch (IOException e) {
			PocketPhone.LOGGER.warn("The phone's folder {} could not be made: {}", dir, e.toString());
		}
	}

	void stop() {
		turnBack();
		try {
			audio.mic(false);
		} catch (RuntimeException e) {
			// It was off.
		}
	}

	private LocalPlayer player() {
		return mc.player;
	}

	private ClientLevel level() {
		return mc.level;
	}

	@Override
	public String playerName() {
		LocalPlayer p = player();
		return p == null ? mc.getGameProfile().name() : p.getGameProfile().name();
	}

	@Override
	public String playerId() {
		LocalPlayer p = player();
		return (p == null ? mc.getGameProfile().id() : p.getUUID()).toString();
	}

	@Override
	public String worldId() {
		return world;
	}

	@Override
	public double x() {
		LocalPlayer p = player();
		return p == null ? 0 : p.getX();
	}

	@Override
	public double y() {
		LocalPlayer p = player();
		return p == null ? 0 : p.getY();
	}

	@Override
	public double z() {
		LocalPlayer p = player();
		return p == null ? 0 : p.getZ();
	}

	@Override
	public float yaw() {
		LocalPlayer p = player();
		return p == null ? 0 : p.getYRot();
	}

	@Override
	public String dimension() {
		ClientLevel l = level();
		return l == null ? "minecraft:overworld" : l.dimension().identifier().toString();
	}

	@Override
	public long clockTicks() {
		ClientLevel l = level();
		return l == null ? 0 : l.getDefaultClockTime();
	}

	@Override
	public boolean raining() {
		ClientLevel l = level();
		return l != null && l.isRaining();
	}

	@Override
	public boolean thundering() {
		ClientLevel l = level();
		return l != null && l.isThundering();
	}

	@Override
	public float health() {
		LocalPlayer p = player();
		return p == null ? 20 : p.getHealth();
	}

	@Override
	public float maxHealth() {
		LocalPlayer p = player();
		return p == null ? 20 : p.getMaxHealth();
	}

	@Override
	public int food() {
		LocalPlayer p = player();
		return p == null ? 20 : p.getFoodData().getFoodLevel();
	}

	@Override
	public List<Host.Player> onlinePlayers() {
		List<Host.Player> out = new ArrayList<>();
		ClientPacketListener c = mc.getConnection();
		if (c != null) {
			for (PlayerInfo info : c.getOnlinePlayers()) out.add(new Host.Player(info.getProfile().id().toString(), info.getProfile().name()));
		}
		if (out.isEmpty()) out.add(new Host.Player(playerId(), playerName()));
		return out;
	}

	@Override
	public List<Host.Nearby> nearbyPhones(double radius) {
		List<Host.Nearby> out = new ArrayList<>();
		LocalPlayer me = player();
		ClientLevel l = level();
		if (me == null || l == null) return out;
		// "Player" alone would mean the phone's own record of a player here; the game's is named in full.
		for (net.minecraft.world.entity.player.Player other : l.players()) {
			if (other == me) continue;
			double d = other.distanceTo(me);
			if (d <= radius) out.add(new Host.Nearby(other.getUUID().toString(), other.getGameProfile().name(), d));
		}
		out.sort((a, b) -> Double.compare(a.distance(), b.distance()));
		return out;
	}

	@Override
	public boolean serverHasMod() {
		return PocketPhoneClient.serverHasMod();
	}

	@Override
	public void send(String json) {
		PocketPhoneClient.send(json);
	}

	@Override
	public Path dataDir() {
		return dir;
	}

	@Override
	public void playSound(Host.Sound sound) {
		Holder<SoundEvent> what;
		float pitch;
		switch (sound) {
			case CLICK -> {
				what = SoundEvents.UI_BUTTON_CLICK;
				pitch = 1.5f;
			}
			case NOTIFY -> {
				what = SoundEvents.NOTE_BLOCK_CHIME;
				pitch = 1.3f;
			}
			case SHUTTER -> {
				what = SoundEvents.NOTE_BLOCK_HAT;
				pitch = 0.8f;
			}
			case ERROR -> {
				what = SoundEvents.NOTE_BLOCK_BASS;
				pitch = 0.7f;
			}
			case ALARM -> {
				what = SoundEvents.NOTE_BLOCK_PLING;
				pitch = 1.6f;
			}
			case RING -> {
				what = SoundEvents.NOTE_BLOCK_BELL;
				pitch = 1.2f;
			}
			default -> {
				what = SoundEvents.NOTE_BLOCK_HARP;
				pitch = 1.0f;
			}
		}
		Mc.sound(mc, what, pitch);
	}

	@Override
	public void alert(String title, String body) {
		Mc.toast(mc, title == null ? "Pocket Phone" : title, body);
	}

	@Override
	public void closePhone() {
		PocketPhoneClient.close();
	}

	@Override
	public String fillKey() {
		return PocketPhoneClient.fillKeyName();
	}

	@Override
	public String keyName(com.dynacrown.pocketphone.phone.Key key) {
		return key == com.dynacrown.pocketphone.phone.Key.S ? fillKey() : PocketPhoneClient.pocketKeyName(key);
	}

	// ---------------------------------------------------------------- camera and photos

	private Path photoDir() {
		return dir.resolve("photos");
	}

	/** Takes the game's picture as it is now: what the camera shows until the first live picture is there. */
	void look() {
		grab(null, 1, null);
	}

	/** Takes the game's picture and keeps it as a photo; {@code after} runs when that is done. */
	void shoot(Runnable after) {
		if (!grab(photoName(), 1, after) && after != null) after.run();
	}

	private String photoName() {
		return new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date(nowMillis())) + ".png";
	}

	private RenderTarget target() {
		if (target == null) target = Mc.mainTarget(mc);
		return target;
	}

	/**
	 * The game has drawn the world and nothing over it yet: this is what the camera sees. While
	 * something on the phone looks through the camera, the picture is taken here once a tick.
	 */
	void worldDrawn() {
		draws++;
		if (photoWanted) {
			photoWanted = false;
			grab(photoName(), 1, null);
			return;
		}
		if (clock > wantUntil || grabbed || busy > 0) return;
		grabbed = true;
		RenderTarget t = target();
		if (t == null) return;
		// The game makes the picture smaller itself, by whole steps: as small as still has every row that was asked for.
		grab(null, Math.max(1, t.height / Math.max(2 * PH, wantRows)), null);
	}

	/** Once a tick. {@code shown}: the phone is in front of the player, so the camera may turn around. */
	void cameraTick(boolean shown) {
		clock++;
		grabbed = false;
		if (busy > 0 && ++busyTicks > 40) busy = 0;
		boolean turn = shown && clock <= wantUntil && wantSelfie;
		try {
			if (turn && !turned) {
				before = mc.options.getCameraType();
				mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
				turned = true;
			} else if (!turn && turned) {
				turnBack();
			}
		} catch (RuntimeException e) {
			turned = false;
		}
	}

	/** The front camera looks at the player; afterwards the game looks where it looked before. */
	private void turnBack() {
		if (!turned) return;
		turned = false;
		try {
			if (mc.options.getCameraType() == CameraType.THIRD_PERSON_FRONT && before != null) mc.options.setCameraType(before);
		} catch (RuntimeException e) {
			// The player turns it back with F5.
		}
	}

	/** How many live pictures the camera has taken, and how often the game has offered one. */
	int liveFrames() {
		return liveFrames;
	}

	int draws() {
		return draws;
	}

	/** For the test in the game: "the camera sees 854x480, the newest photo is 270x480". */
	String sizes() {
		return "the camera sees " + (view == null ? "nothing" : viewW + "x" + viewH) + ", the newest photo is " + (lastPhoto == null ? "none" : lastPhoto);
	}

	private boolean grab(String saveAs, int step, Runnable after) {
		try {
			RenderTarget t = target();
			if (t == null) return false;
			java.util.function.Consumer<com.mojang.blaze3d.platform.NativeImage> got = image -> {
				try (image) {
					int w = image.getWidth(), h = image.getHeight();
					int[] px = image.getPixels();
					if (px != null && px.length >= w * h && w > 0 && h > 0) {
						if (saveAs == null || view == null) {
							view = px;
							viewW = w;
							viewH = h;
						}
						if (saveAs != null) keep(saveAs, px, w, h);
						else if (step > 0) liveFrames++;
					}
				} catch (RuntimeException e) {
					PocketPhone.LOGGER.warn("The camera's picture could not be read: {}", e.toString());
				} finally {
					busy = Math.max(0, busy - 1);
					if (after != null) after.run();
				}
			};
			busy++;
			busyTicks = 0;
			if (step > 1) Screenshot.takeScreenshot(t, step, got);
			else Screenshot.takeScreenshot(t, got);
			return true;
		} catch (RuntimeException e) {
			busy = Math.max(0, busy - 1);
			if (!toldCamera) PocketPhone.LOGGER.warn("The camera could not take a picture: {}", e.toString());
			toldCamera = true;
			return false;
		}
	}

	/** The middle of a picture, cut to the shape w by h and made that small. */
	private static int[] fit(int[] px, int pw, int ph, int w, int h) {
		int[] out = new int[w * h];
		// The largest part of the picture that has the wanted shape.
		int cw = pw, ch = (int) ((long) pw * h / w);
		if (ch > ph) {
			ch = ph;
			cw = (int) ((long) ph * w / h);
		}
		cw = Math.max(1, cw);
		ch = Math.max(1, ch);
		int ox = (pw - cw) / 2, oy = (ph - ch) / 2;
		for (int y = 0; y < h; y++) {
			int sy = oy + (int) ((y + 0.5) * ch / h);
			for (int x = 0; x < w; x++) {
				int sx = ox + (int) ((x + 0.5) * cw / w);
				out[y * w + x] = px[Math.min(ph - 1, sy) * pw + Math.min(pw - 1, sx)] | 0xFF000000;
			}
		}
		return out;
	}

	/** A photo is kept upright, as the camera showed it: the middle of the game's picture. */
	private void keep(String name, int[] px, int w, int h) {
		try {
			int ph = Math.max(PH, Math.min(PHOTO_H, h)), pw = ph * PW / PH;
			int[] shot = fit(px, w, h, pw, ph);
			BufferedImage img = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
			img.setRGB(0, 0, pw, ph, shot, 0, pw);
			Files.createDirectories(photoDir());
			ImageIO.write(img, "png", photoDir().resolve(name).toFile());
			lastPhoto = pw + "x" + ph;
			photoNames = null;
			wide.put(name, false);
		} catch (IOException | RuntimeException e) {
			PocketPhone.LOGGER.warn("A photo could not be kept: {}", e.toString());
		}
	}

	@Override
	public void takePhoto(boolean selfie) {
		// With the live picture the photo is taken there and then. Without it the phone has to step out of the picture first.
		if (liveFrames > 0) photoWanted = true;
		else PocketPhoneClient.photo();
	}

	/** Photos from before the camera filmed upright lie on their side. */
	@Override
	public boolean photoWide(String name) {
		Boolean known = wide.get(name);
		if (known != null) return known;
		boolean is = false;
		Path p = photo(name);
		if (p != null) {
			try (javax.imageio.stream.ImageInputStream in = ImageIO.createImageInputStream(p.toFile())) {
				java.util.Iterator<javax.imageio.ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
				if (readers != null && readers.hasNext()) {
					javax.imageio.ImageReader r = readers.next();
					try {
						r.setInput(in);
						is = r.getWidth(0) > r.getHeight(0);
					} finally {
						r.dispose();
					}
				}
			} catch (IOException | RuntimeException e) {
				// Shown upright.
			}
		}
		if (wide.size() > 500) wide.clear();
		wide.put(name, is);
		return is;
	}

	@Override
	public int[] viewPixels(int w, int h, boolean selfie) {
		if (w <= 0 || h <= 0) return new int[0];
		// Someone looks through the camera: from now on, and for a little while, the picture is taken live.
		// How fine: the finest anybody asked for lately. A photo's viewfinder asks for more rows than a call does.
		if (clock > wantUntil || h >= wantRows || clock - rowsAt > 10) {
			wantRows = h;
			rowsAt = clock;
		}
		wantUntil = clock + 3;
		wantSelfie = selfie;
		if (view != null) return fit(view, viewW, viewH, w, h);
		// Nothing seen yet: an evening sky, so that the camera is not black.
		int[] out = new int[w * h];
		for (int y = 0; y < h; y++) {
			int t = y * 255 / Math.max(1, h - 1);
			int c = 0xFF000000 | (20 + t / 4) << 16 | (28 + t / 3) << 8 | (60 + t / 3);
			for (int x = 0; x < w; x++) out[y * w + x] = c;
		}
		return out;
	}

	@Override
	public List<String> photos() {
		if (photoNames == null) {
			List<String> names = new ArrayList<>();
			try (Stream<Path> files = Files.list(photoDir())) {
				files.map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".png")).forEach(names::add);
			} catch (IOException e) {
				// No photos.
			}
			// Newest first: the names begin with the date.
			names.sort(java.util.Comparator.reverseOrder());
			photoNames = names;
		}
		return List.copyOf(photoNames);
	}

	/** A file in the photo folder by its plain name, or null for anything that is not one. */
	private Path photo(String name) {
		if (name == null || name.isEmpty() || name.contains("/") || name.contains("\\") || name.contains("..")) return null;
		Path p = photoDir().resolve(name);
		return Files.isRegularFile(p) ? p : null;
	}

	@Override
	public int[] photoPixels(String name, int w, int h) {
		if (w <= 0 || h <= 0) return new int[0];
		String key = name + "@" + w + "x" + h;
		int[] have = small.get(key);
		if (have != null) return have;
		int[] out = null;
		Path p = photo(name);
		if (p != null) {
			try {
				BufferedImage img = ImageIO.read(p.toFile());
				if (img != null && img.getWidth() > 0 && img.getHeight() > 0) {
					int iw = img.getWidth(), ih = img.getHeight();
					out = fit(img.getRGB(0, 0, iw, ih, null, 0, iw), iw, ih, w, h);
				}
			} catch (IOException | RuntimeException e) {
				// Shown as an empty picture.
			}
		}
		if (out == null) {
			out = new int[w * h];
			java.util.Arrays.fill(out, 0xFF20242C);
		}
		if (small.size() > 200 || readyPixels + out.length > READY_PIXELS) {
			small.clear();
			readyPixels = 0;
		}
		small.put(key, out);
		readyPixels += out.length;
		return out;
	}

	@Override
	public byte[] photoData(String name) {
		Path p = photo(name);
		if (p == null) return null;
		try {
			return Files.readAllBytes(p);
		} catch (IOException e) {
			return null;
		}
	}

	@Override
	public String savePhoto(String from, byte[] png) {
		if (png == null || png.length == 0) return null;
		try {
			BufferedImage img = ImageIO.read(new ByteArrayInputStream(png));
			if (img == null || img.getWidth() < 1 || img.getHeight() < 1 || img.getWidth() > 4096 || img.getHeight() > 4096) return null;
			String stamp = new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date(nowMillis()));
			Files.createDirectories(photoDir());
			for (int i = 0; i < 100; i++) {
				String name = stamp + (i == 0 ? "" : "-" + i) + "_bt.png";
				Path p = photoDir().resolve(name);
				if (Files.exists(p)) continue;
				// Written anew from what was read: only a picture ends up in the folder, whatever was sent.
				BufferedImage plain = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
				plain.getGraphics().drawImage(img, 0, 0, null);
				ImageIO.write(plain, "png", p.toFile());
				photoNames = null;
				return name;
			}
		} catch (IOException | RuntimeException e) {
			// Not kept.
		}
		return null;
	}

	@Override
	public boolean deletePhoto(String name) {
		Path p = photo(name);
		if (p == null) return false;
		try {
			Files.delete(p);
		} catch (IOException e) {
			return false;
		}
		photoNames = null;
		small.keySet().removeIf(k -> k.startsWith(name + "@"));
		return true;
	}

	// ---------------------------------------------------------------- voice

	@Override
	public boolean mic(boolean on) {
		try {
			return audio.mic(on);
		} catch (RuntimeException | LinkageError e) {
			return false;
		}
	}

	@Override
	public int micRead(short[] buf, int at, int max) {
		try {
			return audio.micRead(buf, at, max);
		} catch (RuntimeException | LinkageError e) {
			return 0;
		}
	}

	@Override
	public void speaker(short[] pcm, int n) {
		try {
			audio.speaker(pcm, n);
		} catch (RuntimeException | LinkageError e) {
			// No sound card.
		}
	}

	// ---------------------------------------------------------------- music and recordings

	@Override
	public Line line(int rate, int channels) {
		try {
			return McSound.line(rate, channels);
		} catch (RuntimeException | LinkageError e) {
			return null;
		}
	}

	/** In the game a tick can take long (a world that saves, a chunk that loads): sound is fed by a thread of its own. */
	@Override
	public boolean soundThread() {
		return true;
	}

	@Override
	public Pcm decodeOgg(Path file) throws IOException {
		try {
			return McSound.ogg(file);
		} catch (LinkageError e) {
			throw new IOException("this game cannot read .ogg files");
		}
	}

	@Override
	public boolean openFolder(Path folder) {
		try {
			Files.createDirectories(folder);
		} catch (IOException e) {
			return false;
		}
		return McSound.openFolder(folder);
	}

	@Override
	public void openPhone() {
		PocketPhoneClient.open();
	}

	// ---------------------------------------------------------------- the rest

	@Override
	public String clipboard() {
		try {
			String s = mc.keyboardHandler.getClipboard();
			return s == null ? "" : s;
		} catch (RuntimeException e) {
			return "";
		}
	}

	@Override
	public void copyToClipboard(String text) {
		try {
			mc.keyboardHandler.setClipboard(text == null ? "" : text);
		} catch (RuntimeException e) {
			// Nothing copied.
		}
	}

	@Override
	public List<Host.Mob> nearbyMobs(double radius) {
		List<Host.Mob> out = new ArrayList<>();
		LocalPlayer me = player();
		ClientLevel l = level();
		if (me == null || l == null) return out;
		for (Entity e : l.entitiesForRendering()) {
			if (!(e instanceof LivingEntity) || e instanceof net.minecraft.world.entity.player.Player || !e.isAlive()) continue;
			if (e.distanceTo(me) > radius) continue;
			out.add(new Host.Mob(EntityType.getKey(e.getType()).toString(), e.getName().getString(), e.getX(), e.getY(), e.getZ(), e instanceof Enemy));
		}
		return out;
	}

	@Override
	public int blockLight() {
		LocalPlayer me = player();
		ClientLevel l = level();
		return me == null || l == null ? 0 : l.getBrightness(LightLayer.BLOCK, me.blockPosition());
	}

	@Override
	public int skyLight() {
		LocalPlayer me = player();
		ClientLevel l = level();
		return me == null || l == null ? 15 : l.getBrightness(LightLayer.SKY, me.blockPosition());
	}

	@Override
	public String biome() {
		LocalPlayer me = player();
		ClientLevel l = level();
		if (me == null || l == null) return "";
		BlockPos at = me.blockPosition();
		String id = Mc.biome(l, at, at.getX(), at.getY(), at.getZ());
		if (id == null) return "";
		// "minecraft:crimson_forest" reads better as "Crimson Forest".
		String plain = id.substring(id.indexOf(':') + 1).replace('_', ' ');
		StringBuilder sb = new StringBuilder();
		for (String word : plain.split(" ")) {
			if (word.isEmpty()) continue;
			if (sb.length() > 0) sb.append(' ');
			sb.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
		}
		return sb.toString();
	}

	@Override
	public long nowMillis() {
		return System.currentTimeMillis();
	}
}
