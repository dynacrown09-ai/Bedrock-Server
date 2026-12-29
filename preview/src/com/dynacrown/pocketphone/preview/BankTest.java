package com.dynacrown.pocketphone.preview;

import java.nio.file.Files;
import java.nio.file.Path;

import com.dynacrown.pocketphone.core.BankBook;
import com.dynacrown.pocketphone.core.Protocol;
import com.dynacrown.pocketphone.phone.Bank;
import com.dynacrown.pocketphone.phone.Phone;
import com.dynacrown.pocketphone.phone.apps.BankApp;
import com.dynacrown.pocketphone.phone.apps.BankMoveApp;
import com.dynacrown.pocketphone.phone.apps.HomeScreen;
import com.dynacrown.pocketphone.phone.apps.ShopApp;
import com.dynacrown.pocketphone.phone.apps.ShopLotApp;
import com.dynacrown.pocketphone.phone.apps.ShopSellApp;

/** Checks of DynaBank and the Shop on the phone, against the pretend server. Run by {@link SelfTest}. */
final class BankTest {
	private static final String ME = FakeHost.ME, ALEX = FakeHost.ALEX;
	private static final String EMERALD = "minecraft:emerald", NUGGET = "minecraft:gold_nugget";

	private BankTest() {
	}

	private static void eq(String what, Object expected, Object actual) {
		SelfTest.check(what, expected, actual);
	}

	private static void ticks(Sim sim, int n) {
		for (int i = 0; i < n; i++) {
			sim.host.manualNow += 50;
			sim.tick();
			sim.renderPixels(-100, -100);
		}
	}

	private static String money(Sim sim) {
		Bank b = sim.phone.bank;
		return b.dollars() + "/" + b.coins() + " carried " + sim.host.pockets.count(ME, EMERALD) + "/" + sim.host.pockets.count(ME, NUGGET);
	}

	private static BankBook.Pockets.Slot carried(Sim sim, String who, String item) {
		for (BankBook.Pockets.Slot s : sim.host.pockets.list(who)) {
			if (s.item().equals(item)) return s;
		}
		return null;
	}

	static void run(Path tmp) throws Exception {
		Sim sim = new Sim(Files.createTempDirectory(tmp, "bank"), 1);
		sim.host.manualNow = 1_800_000_000_000L;
		sim.host.emptyWorld = true;
		sim.host.moving = false;
		sim.openPhone();
		Phone p = sim.phone;
		p.unlock();
		ticks(sim, 10);

		eq("bank: both apps are on the home screen", true, p.home().slotOf(BankApp.NAME) != null && p.home().slotOf(ShopApp.NAME) != null);

		// ---------------------------------------------------------------- the account
		BankApp bank = new BankApp();
		p.launch(bank);
		ticks(sim, 10);
		eq("bank: the account and the pockets are shown", "15/15 carried 12/25", money(sim));
		eq("bank: the screen says so", true, sim.textDrawn("BALANCE") && sim.textDrawn("Pockets") && sim.textDrawn("HISTORY") && sim.textDrawn("From Alex"));
		eq("bank: what is carried comes from the server", "12 25", p.bank.carriedDollars() + " " + p.bank.carriedCoins());

		bank.payIn();
		ticks(sim, 4);
		eq("bank: Pay in opens the amount screen", true, p.current() instanceof BankMoveApp && "Pay in".equals(p.current().title()));
		p.typed("5");
		ticks(sim, 2);
		eq("bank: digits can be typed", true, sim.textDrawn("Pay in $5"));
		((BankMoveApp) p.current()).confirm();
		ticks(sim, 10);
		eq("bank: paying in moves emeralds into the account", "20/15 carried 7/25", money(sim));
		eq("bank: and the amount screen closes", true, p.current() == bank);

		BankMoveApp much = new BankMoveApp(BankMoveApp.PAY_IN, null, null);
		p.launch(much);
		ticks(sim, 4);
		much.set(100, 0);
		much.confirm();
		ticks(sim, 10);
		eq("bank: more than is carried is refused, and nothing moves", "20/15 carried 7/25", money(sim));
		eq("bank: the screen stays for another try", true, p.current() == much);
		much.all();
		much.confirm();
		ticks(sim, 10);
		eq("bank: All pays in everything carried", "27/40 carried 0/0", money(sim));

		BankMoveApp out = new BankMoveApp(BankMoveApp.TAKE_OUT, null, null);
		p.launch(out);
		ticks(sim, 4);
		out.set(7, 10);
		out.confirm();
		ticks(sim, 10);
		eq("bank: taking out gives emeralds and nuggets back", "20/30 carried 7/10", money(sim));

		BankMoveApp send = new BankMoveApp(BankMoveApp.SEND, ALEX, "Alex");
		p.launch(send);
		ticks(sim, 4);
		eq("bank: sending names who gets it", true, sim.textDrawn("Alex") && sim.textDrawn("To"));
		send.set(4, 0);
		send.confirm();
		ticks(sim, 10);
		eq("bank: money sent leaves the account", "16/30 carried 7/10", money(sim));
		eq("bank: the history tells it, newest first", true, p.bank.log().get(0).text().contains("Alex"));

		// ---------------------------------------------------------------- buying
		ShopApp shop = new ShopApp();
		p.goHome();
		p.launch(shop);
		ticks(sim, 10);
		eq("shop: what the others sell is listed", 5, shop.shown().size());
		eq("shop: with names and prices", true, sim.textDrawn("Golden Carrot") && sim.textDrawn("Mina_Builds") && sim.textDrawn("Account"));
		Bank.Lot dear = null, iron = null;
		for (Bank.Lot l : shop.shown()) {
			if (l.item().equals("minecraft:diamond_chestplate")) dear = l;
			if (l.item().equals("minecraft:iron_ingot")) iron = l;
		}
		eq("shop: the offers carry what a buyer should know", "Protection IV 45", dear == null ? null : dear.info() + " " + dear.d());
		p.launch(new ShopLotApp(dear.id()));
		ticks(sim, 4);
		eq("shop: what costs too much cannot be bought", true, sim.textDrawn("Not enough money.") && sim.textDrawn("Open DynaBank") && !sim.textDrawn("Buy for"));
		p.back();
		ShopLotApp lot = new ShopLotApp(iron.id());
		p.launch(lot);
		ticks(sim, 4);
		eq("shop: an offer one can pay for has a Buy button", true, sim.textDrawn("Buy for $6") && !lot.mine());
		lot.confirm();
		ticks(sim, 10);
		eq("shop: buying takes the price from the account", "10/30 carried 7/10", money(sim));
		BankBook.Pockets.Slot got = carried(sim, ME, "minecraft:iron_ingot");
		eq("shop: and the things arrive in the inventory", 32, got == null ? 0 : got.count());
		eq("shop: the offer is gone and its page closed", true, shop.shown().size() == 4 && p.current() == shop);

		// ---------------------------------------------------------------- selling
		shop.sell();
		ticks(sim, 10);
		ShopSellApp sell = (ShopSellApp) p.current();
		eq("shop: selling starts with the inventory", true, p.bank.slotsKnown() && sim.textDrawn("YOUR INVENTORY") && sell.chosen() == null);
		Bank.Slot sword = null;
		for (Bank.Slot s : p.bank.slots()) {
			if (s.item().equals("minecraft:diamond_sword")) sword = s;
		}
		eq("shop: the sword is in it, with its enchantments", "Sharpness III, Unbreaking II", sword == null ? null : sword.info());
		sell.choose(sword);
		ticks(sim, 2);
		sell.confirm();
		ticks(sim, 4);
		eq("shop: nothing is put on sale without a price", true, p.current() == sell && carried(sim, ME, "minecraft:diamond_sword") != null);
		sell.price(1, 20, 5);
		ticks(sim, 2);
		eq("shop: the price is said in words", true, sim.textDrawn("Put on sale"));
		sell.confirm();
		ticks(sim, 10);
		eq("shop: the sword leaves the inventory when it goes on sale", true, carried(sim, ME, "minecraft:diamond_sword") == null && p.current() == shop);
		shop.showTab(1);
		ticks(sim, 4);
		eq("shop: it is listed under My offers", "1 Diamond Sword 20 5", shop.shown().size() + " " + shop.shown().get(0).title() + " " + shop.shown().get(0).d() + " " + shop.shown().get(0).c());
		long mineId = shop.shown().get(0).id();
		ShopLotApp own = new ShopLotApp(mineId);
		p.launch(own);
		ticks(sim, 4);
		eq("shop: one's own offer can be taken back, not bought", true, own.mine() && sim.textDrawn("Take back") && !sim.textDrawn("Buy for"));
		own.confirm();
		ticks(sim, 10);
		eq("shop: taking it back returns the sword", true, carried(sim, ME, "minecraft:diamond_sword") != null && shop.shown().isEmpty());
		eq("shop: with its enchantments", "Sharpness III, Unbreaking II", carried(sim, ME, "minecraft:diamond_sword").info());

		// Someone else buys what we sell.
		shop.sell();
		ticks(sim, 10);
		sell = (ShopSellApp) p.current();
		Bank.Slot bread = null;
		for (Bank.Slot s : p.bank.slots()) {
			if (s.item().equals("minecraft:bread")) bread = s;
		}
		sell.choose(bread);
		sell.price(8, 3, 0);
		sell.confirm();
		ticks(sim, 10);
		eq("shop: part of a stack can be sold", 4, carried(sim, ME, "minecraft:bread").count());
		long breadId = shop.shown().get(0).id();
		p.goHome();
		ticks(sim, 4);
		sim.host.bankSay(ALEX, Protocol.SHOP_BUY, "id", breadId);
		ticks(sim, 10);
		eq("shop: when it is bought the money arrives", "13/30 carried 7/10", money(sim));
		eq("shop: and the buyer has the bread", 8, carried(sim, ALEX, "minecraft:bread") == null ? 0 : carried(sim, ALEX, "minecraft:bread").count());
		eq("shop: the phone tells the seller", true, sim.textDrawn("Shop"));
		sim.host.bankSay(ALEX, Protocol.SHOP_BUY, "id", breadId);
		ticks(sim, 10);
		eq("shop: nothing is sold twice", "13/30 carried 7/10", money(sim));
		sim.closePhone();
	}
}
