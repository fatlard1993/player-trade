package justfatlard.player_trade.gametest;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.player_trade.trade.TradeManager;
import justfatlard.player_trade.trade.TradeSession;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Another mod's worker trading through Pandorical's trade hook: a gift accepted lands in the player's
 * pockets, one refused moves nothing and says so, one only shown is left for the mod to hand over,
 * and a trade with a price waits for the player to pay it, then swaps, handing the worker what was paid.
 */
public final class WorkerTrades implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			TradeManager trades = TradeManager.getInstance();
			AtomicReference<Object> ended = new AtomicReference<>();

			// A gift, accepted.
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().clearContent();
				check(PandoricalApi.trades().available(player), "the trade screen is not offered to a player who can see it");
				check(PandoricalApi.trades().offer(player, Component.literal("Shopkeeper"), List.of(new ItemStack(Items.DIAMOND)), ended::set),
					"the gift was not offered");
				TradeSession session = trades.getTradeSession(player.getUUID());
				check(session != null && session.getWorker() != null && !session.isBarter(), "no worker's gift is open");
				session.setAccepted(player.getUUID(), true);
				trades.completeTrade(player.getUUID(), s);
			});
			context.waitTicks(2);
			server.runOnServer(s -> {
				check(Boolean.TRUE.equals(ended.get()), "the gift's worker was told " + ended.get());
				check(connection.getServerPlayer().getInventory().countItem(Items.DIAMOND) == 1, "the accepted gift is not in the player's pockets");
			});

			// A gift, refused.
			ended.set(null);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				PandoricalApi.trades().offer(player, Component.literal("Shopkeeper"), List.of(new ItemStack(Items.GOLD_INGOT)), ended::set);
				PandoricalApi.trades().close(player);
				check(Boolean.FALSE.equals(ended.get()), "the refused gift's worker was told " + ended.get());
				check(player.getInventory().countItem(Items.GOLD_INGOT) == 0, "the refused gift was handed over anyway");
				check(!trades.isInTrade(player.getUUID()), "the refused gift is still open");
			});

			// A gift only shown: accepted, the mod hands it over itself, and the screen moves nothing.
			ended.set(null);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().clearContent();
				PandoricalApi.trades().show(player, Component.literal("Guide"), List.of(new ItemStack(Items.IRON_SWORD)), ended::set);
				trades.getTradeSession(player.getUUID()).setAccepted(player.getUUID(), true);
				trades.completeTrade(player.getUUID(), s);
				check(Boolean.TRUE.equals(ended.get()), "the shown gift's mod was told " + ended.get());
				check(player.getInventory().countItem(Items.IRON_SWORD) == 0, "the screen handed over a gift that was only shown");
			});

			// On loan: nothing to trade with, but a gift only shown moves nothing, so it is still shown.
			java.util.concurrent.atomic.AtomicBoolean lent = new java.util.concurrent.atomic.AtomicBoolean(true);
			ended.set(null);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				PandoricalApi.loans().register(who -> lent.get() ? Component.literal("a demo") : null);
				check(!PandoricalApi.trades().available(player), "a trade is offered to a player whose things are on loan");
				check(PandoricalApi.trades().show(player, Component.literal("Guide"), List.of(new ItemStack(Items.IRON_SWORD)), ended::set),
					"a gift only shown was not shown to a player on loan");
				trades.getTradeSession(player.getUUID()).setAccepted(player.getUUID(), true);
				trades.completeTrade(player.getUUID(), s);
				check(Boolean.TRUE.equals(ended.get()), "the shown gift on loan was told " + ended.get());
				lent.set(false);
			});

			// A trade: a diamond for two emeralds, paid from the player's side.
			ended.set(null);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				player.getInventory().clearContent();
				player.getInventory().add(new ItemStack(Items.EMERALD, 3));
				PandoricalApi.trades().trade(player, Component.literal("Shopkeeper"), List.of(new ItemStack(Items.DIAMOND)),
					Component.literal("2 Emerald"),
					put -> put.stream().filter(stack -> stack.is(Items.EMERALD)).mapToInt(ItemStack::getCount).sum() >= 2,
					ended::set);
				TradeSession session = trades.getTradeSession(player.getUUID());
				check(session != null && session.isBarter(), "no worker's trade is open");
				check(!session.hasOtherAccepted(player.getUUID()), "the worker accepted before it was paid");
				session.setSlot(player.getUUID(), 0, new ItemStack(Items.EMERALD, 1));
				check(!session.hasOtherAccepted(player.getUUID()), "the worker accepted one emerald for two");
				player.getInventory().removeItem(player.getInventory().findSlotMatchingItem(new ItemStack(Items.EMERALD)), 2);
				session.setSlot(player.getUUID(), 0, new ItemStack(Items.EMERALD, 2));
				check(session.hasOtherAccepted(player.getUUID()), "the worker did not accept two emeralds");
				session.setAccepted(player.getUUID(), true);
				trades.completeTrade(player.getUUID(), s);
			});
			context.waitTicks(2);
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				check(ended.get() instanceof List<?> paid && paid.size() == 1 && ((ItemStack) paid.get(0)).is(Items.EMERALD)
					&& ((ItemStack) paid.get(0)).getCount() == 2, "the worker was paid " + ended.get());
				check(player.getInventory().countItem(Items.DIAMOND) == 1, "the player did not get the diamond");
				check(player.getInventory().countItem(Items.EMERALD) == 1, "the player has " + player.getInventory().countItem(Items.EMERALD) + " emeralds, not 1");
				check(!trades.isInTrade(player.getUUID()), "the finished trade is still open");
			});
			System.out.println("[player-trade-test] a worker's gift accepted and refused, and a paid trade, passed");
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
