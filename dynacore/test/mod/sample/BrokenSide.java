package sample;

import com.dynacrown.dynacore.api.DynaMod;
import com.dynacrown.dynacore.api.DynaServer;

/** A mod that cannot start, and one that stumbles at every tick (when told to by its id). */
public class BrokenSide implements DynaMod {
	private boolean ticking;

	@Override
	public void start(DynaServer server) {
		if (server.id().equals("stumbler")) {
			ticking = true;
			return;
		}
		throw new IllegalStateException("no luck today");
	}

	@Override
	public void tick() {
		if (ticking) throw new IllegalStateException("tripped");
	}
}
