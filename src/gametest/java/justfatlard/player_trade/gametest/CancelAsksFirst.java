package justfatlard.player_trade.gametest;

import java.util.List;
import java.util.Map;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.pandorical.protocol.ScreenActionC2S;
import justfatlard.player_trade.screen.TradeScreen;
import justfatlard.player_trade.trade.TradeManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Cancel with things in the trade takes two presses, not a double-click, and gives everything back;
 * a change in between asks again; with nothing put in, one press is enough.
 */
public final class CancelAsksFirst implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "player-trade", session -> {
			session.onServer(server -> {
				ServerPlayer player = session.player();
				open(player);
				press(player);
				check(!trading(player), "with nothing put in, one press of Cancel did not call the trade off");
			});
			session.waitTicks(10);
			session.onServer(server -> {
				ServerPlayer player = session.player();
				player.getInventory().clearContent();
				open(player);
				put(player, 2);
				press(player);
				check(trading(player), "one press of Cancel called off a trade with things in it");
				press(player);
				check(trading(player), "a double-click called off a trade with things in it");
			});
			session.waitTicks(12);
			context.takeScreenshot("trade-cancel-sure");
			session.onServer(server -> {
				ServerPlayer player = session.player();
				put(player, 3);
				press(player);
				check(trading(player), "Cancel did not ask again after the offer changed");
			});
			session.waitTicks(12);
			session.onServer(server -> {
				ServerPlayer player = session.player();
				press(player);
				check(!trading(player), "the second press of Cancel did not call the trade off");
				int back = player.getInventory().countItem(Items.EMERALD);
				check(back == 3, "of 3 emeralds put in " + back + " came back");
			});
		});
		System.out.println("[player-trade test] PASSED CancelAsksFirst");
	}

	private static void open(ServerPlayer player) {
		check(PandoricalApi.trades().trade(player, Component.literal("Shopkeeper"), List.of(new ItemStack(Items.DIAMOND)),
			Component.literal("9 Emerald"), put -> false, ended -> {}), "no trade was opened");
	}

	private static void put(ServerPlayer player, int emeralds) {
		TradeManager.getInstance().getTradeSession(player.getUUID()).setSlot(player.getUUID(), 0, new ItemStack(Items.EMERALD, emeralds));
	}

	private static void press(ServerPlayer player) {
		PandoricalApi.screensImpl().handleAction(player, new ScreenActionC2S(
			PandoricalApi.getOpenScreenId(player.getUUID()), TradeScreen.CANCEL_BTN, "click", Map.of()));
	}

	private static boolean trading(ServerPlayer player) {
		return TradeManager.getInstance().isInTrade(player.getUUID());
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
