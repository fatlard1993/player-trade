package justfatlard.player_trade.gametest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.util.List;
import java.util.Properties;
import java.util.function.Supplier;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_trade.trade.TradeManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.world.TestWorldSave;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * A player gone in the middle of a trade has what they had put in when they come back, once and whole:
 * their connection dropping, and the world closing around them. The hand-back is the server's own
 * thread's to do, so nothing of the trade moves while that thread is held.
 */
public final class LeavesMidTrade implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		drops(context);
		quits(context);
		System.out.println("[player-trade test] PASSED LeavesMidTrade");
	}

	private static void drops(ClientGameTestContext context) {
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(onFreePort())) {
			TestDedicatedServerConnection connection = server.connect();
			connection.waitForChunksRender();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			ServerPlayer player = server.computeOnServer(s -> connection.getServerPlayer());
			server.runOnServer(s -> putIn(player));
			String wrong = dropHeld(context, server, player, () ->
				TradeManager.getInstance().isInTrade(player.getUUID()) ? null : "the trade was undone off the server's thread");
			server.runOnServer(s -> check(!TradeManager.getInstance().isInTrade(player.getUUID()), "the trade is still open with its player gone"));

			try (TestDedicatedServerConnection again = server.connect()) {
				again.waitForChunksRender();
				server.runOnServer(s -> has(again.getServerPlayer(), "back after a drop"));
			}
			check(wrong == null, wrong);
		}
	}

	private static void quits(ClientGameTestContext context) {
		TestWorldSave save;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			save = world.getWorldSave();
			world.getServer().waitFor(s -> PandoricalApi.isContentReady(world.getConnection().getServerPlayer()));
			world.getServer().runOnServer(s -> putIn(world.getConnection().getServerPlayer()));
		}
		try (TestSingleplayerContext world = save.open()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runOnServer(s -> has(world.getConnection().getServerPlayer(), "back after quitting"));
		}
	}

	/** Two emeralds of the player's three, put in towards a diamond and not yet accepted. */
	private static void putIn(ServerPlayer player) {
		player.getInventory().clearContent();
		player.getInventory().add(new ItemStack(Items.EMERALD, 1));
		check(PandoricalApi.trades().trade(player, Component.literal("Shopkeeper"), List.of(new ItemStack(Items.DIAMOND)),
			Component.literal("2 Emerald"), put -> true, ended -> {}), "no trade was opened");
		TradeManager.getInstance().getTradeSession(player.getUUID()).setSlot(player.getUUID(), 0, new ItemStack(Items.EMERALD, 2));
	}

	private static void has(ServerPlayer player, String when) {
		int emeralds = player.getInventory().countItem(Items.EMERALD), diamonds = player.getInventory().countItem(Items.DIAMOND);
		check(emeralds == 3 && diamonds == 0, when + ": " + emeralds + " emeralds and " + diamonds + " diamonds, not 3 and none");
	}

	/**
	 * Cuts the player's connection while the server's own thread is held, and gives what was wrong by the
	 * end of the hold, or null. What the drop does off that thread is done by then; what waits for it is not.
	 */
	private static @Nullable String dropHeld(ClientGameTestContext context, TestDedicatedServerContext server,
			ServerPlayer player, Supplier<@Nullable String> undone) {
		String wrong = server.computeOnServer(s -> {
			Minecraft.getInstance().getConnection().getConnection().disconnect(Component.literal("cut"));
			for (int i = 0; i < 100 && player.connection.isAcceptingMessages(); i++) sleep(50);
			check(!player.connection.isAcceptingMessages(), "the server never saw the connection drop: the scene is wrong");
			sleep(500);
			return undone.get();
		});
		context.waitFor(client -> client.level == null);
		context.waitTicks(20);
		context.setScreen(TitleScreen::new);
		server.runOnServer(s -> check(s.getPlayerList().getPlayers().isEmpty(), "the player is still on"));
		return wrong;
	}

	private static void sleep(long millis) {
		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			throw new AssertionError(e);
		}
	}

	/** Not the default port: a real server may be running beside the test. */
	private static Properties onFreePort() {
		Properties properties = new Properties();
		try (ServerSocket socket = new ServerSocket(0)) {
			properties.setProperty("server-port", String.valueOf(socket.getLocalPort()));
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return properties;
	}

	private static void check(boolean ok, String complaint) {
		if (!ok) throw new AssertionError(complaint);
	}
}
