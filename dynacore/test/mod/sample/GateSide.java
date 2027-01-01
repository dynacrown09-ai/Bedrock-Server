package sample;

import java.util.UUID;

import com.dynacrown.dynacore.api.DynaMod;
import com.dynacrown.dynacore.api.DynaServer;
import com.dynacrown.dynacore.api.DynaText;

/** A mod that stands at the door, for the test: everybody is held back until they send "open". */
public class GateSide implements DynaMod {
	private DynaServer server;

	@Override
	public void start(DynaServer server) {
		this.server = server;
	}

	@Override
	public void joined(UUID player, String name) {
		if (!name.startsWith("Free")) server.hold(player, true);
	}

	@Override
	public void received(UUID player, String channel, byte[] data) {
		String text = DynaText.read(data);
		server.log("the gate heard " + text);
		if ("open".equals(text)) server.hold(player, false);
		if ("shut".equals(text)) server.hold(player, true);
	}
}
