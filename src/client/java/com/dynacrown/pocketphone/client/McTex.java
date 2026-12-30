package com.dynacrown.pocketphone.client;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Supplier;

import com.dynacrown.pocketphone.PocketPhone;
import com.mojang.blaze3d.platform.NativeImage;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

/**
 * Large pictures (the camera, a photo, a video, a call) as textures of the graphics card: one
 * picture is one shape for the game to draw, however many pixels it has.
 *
 * <p>The game's classes for a texture that changes differ between its versions: 26.1 has
 * {@code DynamicTexture}; from 26.4 on there are {@code TextureResources} and a provider. Neither
 * exists in the other, so both are reached by name here. Whatever is missing or fails switches
 * this off for good, says why once in the log, and pictures are drawn as coloured runs again
 * ({@link McGfx#image}).
 *
 * <p>A few textures are kept and used again. A picture is known by its array: the same array as
 * in the frame before is not sent to the graphics card a second time.
 */
final class McTex {
	/** Pictures smaller than this stay coloured runs: thumbnails are many and small. */
	static final int MIN_PIXELS = 126 * 224;
	private static final int SLOTS = 8;
	private static final int MAX_SIDE = 2048;

	private static final class Slot {
		final Identifier id;
		int[] px;
		int w, h, frame = -1;
		long mark;
		NativeImage img;
		/** {@code DynamicTexture} or {@code TextureResources}. */
		Object tex;

		Slot(int n) {
			id = PocketPhone.id("dyn/picture" + n);
		}
	}

	private static final Slot[] slots = new Slot[SLOTS];
	private static int frame;
	private static boolean ready;
	/** Why textures are not used; null while they are. */
	private static String off;
	private static int uploads, blits, made;
	private static String how = "";

	// 26.1
	private static Constructor<?> dynNew;
	private static Method dynUpload, dynClose, register;
	private static Field samplerField;
	// 26.4 and later
	private static Method from2d, from2dSampler, resTexture, resClose, registerProvider, getDevice, createEncoder, write;
	private static Constructor<?> providerNew;
	// both
	private static Method release;
	private static Object sampler;
	private static boolean clamped;

	private McTex() {
	}

	/** A new frame begins: textures used in the one before may be used for other pictures again. */
	static void frame() {
		frame++;
	}

	/** For the log and the test in the game. */
	static String state() {
		if (off != null) return "off (" + off + ")";
		if (!ready) return "not used yet";
		return how + ", " + made + " made, " + uploads + " sent, " + blits + " drawn";
	}

	static boolean on() {
		return off == null;
	}

	static int drawn() {
		return blits;
	}

	private static void init() throws ReflectiveOperationException {
		ready = true;
		Class<?> dyn = find("net.minecraft.client.renderer.texture.DynamicTexture");
		Class<?> systems = Class.forName("com.mojang.blaze3d.systems.RenderSystem");
		release = TextureManager.class.getMethod("release", Identifier.class);
		// A sampler that neither repeats the picture nor shows its pixels as squares, when the game has one by this name.
		Method cache = systems.getMethod("getSamplerCache");
		Object samplers = cache.invoke(null);
		StringBuilder names = new StringBuilder();
		Method clamp = null, repeat = null;
		for (Method m : samplers.getClass().getMethods()) {
			if (m.getDeclaringClass() == Object.class) continue;
			names.append(m.getName()).append('/').append(m.getParameterCount()).append(' ');
			if (m.getParameterCount() != 1 || !m.getParameterTypes()[0].isEnum()) continue;
			if (m.getName().equals("getClampToEdge")) clamp = m;
			if (m.getName().equals("getRepeat")) repeat = m;
		}
		Method pick = clamp != null ? clamp : repeat;
		if (pick != null) {
			for (Object mode : pick.getParameterTypes()[0].getEnumConstants()) {
				if (mode.toString().equals("LINEAR")) sampler = pick.invoke(samplers, mode);
			}
			clamped = clamp != null && sampler != null;
		}
		if (dyn != null) {
			dynNew = dyn.getConstructor(Supplier.class, NativeImage.class);
			dynUpload = dyn.getMethod("upload");
			dynClose = dyn.getMethod("close");
			Class<?> base = Class.forName("net.minecraft.client.renderer.texture.AbstractTexture");
			register = TextureManager.class.getMethod("register", Identifier.class, base);
			try {
				samplerField = base.getDeclaredField("sampler");
				samplerField.setAccessible(true);
			} catch (ReflectiveOperationException | RuntimeException e) {
				samplerField = null;
			}
			how = "DynamicTexture";
		} else {
			Class<?> res = Class.forName("net.minecraft.client.renderer.texture.TextureResources");
			from2d = res.getMethod("from2dImage", Supplier.class, NativeImage.class);
			for (Method m : res.getMethods()) {
				if (m.getName().equals("from2dImage") && m.getParameterCount() == 3) from2dSampler = m;
			}
			resTexture = res.getMethod("texture");
			resClose = res.getMethod("close");
			providerNew = Class.forName("net.minecraft.client.renderer.texture.ExternalTextureProvider").getConstructor(res);
			registerProvider = named(TextureManager.class, "registerProvider", 2);
			getDevice = systems.getMethod("getDevice");
			createEncoder = getDevice.getReturnType().getMethod("createCommandEncoder");
			write = named(NativeImage.class, "writeToGpuTexture", 2);
			how = "TextureResources";
		}
		how += sampler == null ? ", the game's own sampler" : clamped ? ", smooth" : ", smooth (repeating)";
		PocketPhone.LOGGER.info("Pictures are drawn as textures ({}); the game's samplers: {}", how, names.toString().trim());
	}

	private static Class<?> find(String name) {
		try {
			return Class.forName(name);
		} catch (ClassNotFoundException | LinkageError e) {
			return null;
		}
	}

	private static Method named(Class<?> in, String name, int params) throws NoSuchMethodException {
		for (Method m : in.getMethods()) {
			if (m.getName().equals(name) && m.getParameterCount() == params) return m;
		}
		throw new NoSuchMethodException(in.getSimpleName() + "." + name);
	}

	/** A few pixels of a picture: enough to notice an array that was drawn over in place. */
	private static long mark(int[] px, int n) {
		long sum = n;
		int step = Math.max(1, n / 61);
		for (int i = 0; i < n; i += step) sum = sum * 31 + px[i];
		return sum * 31 + px[n - 1];
	}

	/**
	 * Draws the picture into the box, in the phone's own coordinates. False when it was not drawn:
	 * too small to be worth a texture, no texture free in this frame, or textures do not work here.
	 */
	static boolean draw(GuiGraphicsExtractor g, int[] px, int w, int h, int x, int y, int dw, int dh) {
		if (off != null || w * h < MIN_PIXELS || w > MAX_SIDE || h > MAX_SIDE) return false;
		try {
			if (!ready) init();
			Slot s = slot(px, w, h);
			if (s == null) return false;
			long mark = mark(px, w * h);
			if (s.tex == null || s.w != w || s.h != h) {
				free(s);
				create(s, px, w, h);
			} else if (s.px != px || s.mark != mark) {
				fill(s.img, px, w, h);
				if (dynUpload != null) dynUpload.invoke(s.tex);
				else write.invoke(s.img, createEncoder.invoke(getDevice.invoke(null)), resTexture.invoke(s.tex));
				uploads++;
			}
			s.px = px;
			s.mark = mark;
			s.frame = frame;
			// A sampler that repeats would mix the far edge into this one: stay half a pixel inside.
			float iu = clamped || sampler == null ? 0 : 0.5f / w, iv = clamped || sampler == null ? 0 : 0.5f / h;
			g.blit(s.id, x, y, x + dw, y + dh, iu, 1 - iu, iv, 1 - iv);
			blits++;
			return true;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			Throwable why = e.getCause() != null ? e.getCause() : e;
			off = why.toString();
			PocketPhone.LOGGER.warn("Pictures cannot be drawn as textures here, so they are drawn the plain way: {}", off);
			releaseAll();
			return false;
		}
	}

	/** The texture that holds this picture already, or the one unused for longest; null when all are in use in this frame. */
	private static Slot slot(int[] px, int w, int h) {
		for (Slot s : slots) {
			if (s != null && s.tex != null && s.px == px && s.w == w && s.h == h) return s;
		}
		// A picture that moves is a new array every time: it goes into the texture of its size that was
		// drawn longest ago. One drawn in this frame already is on the screen and stays as it is.
		Slot same = null, empty = null, oldest = null;
		for (int i = 0; i < SLOTS; i++) {
			if (slots[i] == null) slots[i] = new Slot(i);
			Slot s = slots[i];
			if (s.tex == null) {
				if (empty == null) empty = s;
			} else if (s.frame != frame) {
				if (s.w == w && s.h == h && (same == null || s.frame < same.frame)) same = s;
				if (oldest == null || s.frame < oldest.frame) oldest = s;
			}
		}
		return same != null ? same : empty != null ? empty : oldest;
	}

	private static void fill(NativeImage img, int[] px, int w, int h) {
		for (int y = 0, i = 0; y < h; y++) {
			for (int x = 0; x < w; x++, i++) img.setPixel(x, y, px[i] | 0xFF000000);
		}
	}

	private static void create(Slot s, int[] px, int w, int h) throws ReflectiveOperationException {
		NativeImage img = new NativeImage(w, h, false);
		try {
			fill(img, px, w, h);
			TextureManager textures = Minecraft.getInstance().getTextureManager();
			Supplier<String> label = () -> "Pocket Phone picture";
			Object tex;
			if (dynNew != null) {
				tex = dynNew.newInstance(label, img);
				if (sampler != null && samplerField != null) {
					try {
						samplerField.set(tex, sampler);
					} catch (ReflectiveOperationException | RuntimeException e) {
						samplerField = null;
					}
				}
				register.invoke(textures, s.id, tex);
			} else {
				tex = sampler != null && from2dSampler != null ? from2dSampler.invoke(null, label, img, sampler) : from2d.invoke(null, label, img);
				registerProvider.invoke(textures, s.id, providerNew.newInstance(tex));
			}
			s.tex = tex;
			s.img = img;
			s.w = w;
			s.h = h;
			made++;
			uploads++;
		} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
			img.close();
			throw e;
		}
	}

	private static void free(Slot s) {
		if (s.tex == null) return;
		Object tex = s.tex;
		NativeImage img = s.img;
		s.tex = null;
		s.img = null;
		s.px = null;
		try {
			release.invoke(Minecraft.getInstance().getTextureManager(), s.id);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// Gone already.
		}
		try {
			// On 26.1 the texture owns the picture's memory and frees it with itself.
			if (dynClose != null) dynClose.invoke(tex);
			else {
				resClose.invoke(tex);
				img.close();
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// Freed already, by the game.
		}
	}

	/** The phone is put away: its pictures leave the graphics card. */
	static void releaseAll() {
		for (Slot s : slots) {
			if (s != null) free(s);
		}
	}
}
