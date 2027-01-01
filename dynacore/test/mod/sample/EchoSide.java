package sample;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.UUID;

import com.dynacrown.dynacore.api.DynaMod;
import com.dynacrown.dynacore.api.DynaServer;
import com.dynacrown.dynacore.api.DynaText;

/** A mod's half for the server, for the test: it answers what it is sent, turned round. */
public class EchoSide implements DynaMod {
	private DynaServer server;
	private int ticks;

	@Override
	public void start(DynaServer server) throws Exception {
		this.server = server;
		Files.writeString(server.folder().resolve("started.txt"), server.id());
		server.log("the echo is up");
	}

	@Override
	public void tick() {
		ticks++;
	}

	@Override
	public void joined(UUID player, String name) {
		try {
			Files.writeString(server.folder().resolve("joined-" + name + ".txt"), String.valueOf(ticks));
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	@Override
	public void ready(UUID player) {
		server.send(player, "sample:down", DynaText.write("hello " + server.has(player)));
	}

	@Override
	public void left(UUID player) {
		server.log("left " + player);
	}

	@Override
	public void received(UUID player, String channel, byte[] data) {
		String text = DynaText.read(data);
		if ("boom".equals(text)) throw new IllegalStateException("the echo broke");
		if ("wrong".equals(text)) {
			// A channel that is not the mod's own to send on.
			server.log("sent on another's channel: " + server.send(player, "other:down", data));
			return;
		}
		server.send(player, "sample:down", DynaText.write(new StringBuilder(text == null ? "?" : text).reverse().toString()));
	}

	@Override
	public void stop() {
		try {
			Files.writeString(server.folder().resolve("stopped.txt"), String.valueOf(ticks), StandardCharsets.UTF_8);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}
