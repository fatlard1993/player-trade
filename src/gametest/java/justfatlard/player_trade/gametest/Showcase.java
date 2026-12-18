package justfatlard.player_trade.gametest;

import java.util.UUID;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Pictures;
import justfatlard.player_trade.screen.TradeScreen;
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
 * The picture for the readme and the mod page: the trade screen half way through a trade, both
 * offers in, the other side already accepted and this side still to decide.
 *
 * <p>A test client is one player, so the other side is a name and an offer written into the session
 * the screen is drawn from; the screen is the one a trade between two players opens.
 */
public final class Showcase implements FabricClientGameTest {
	private static final long SEED = 20261005L;

	@Override
	public void runTest(ClientGameTestContext context) {
		// Only a picture comes of this, so without -Ppictures its world is not built at all.
		if (!Pictures.wanted()) return;
		try (TestSingleplayerContext world = Pictures.world(context, SEED)) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			server.waitFor(s -> PandoricalApi.isContentReady(connection.getServerPlayer()));
			Pictures.stage(context, server, Pictures.MORNING);
			Pictures.carry(server, connection,
				new ItemStack(Items.IRON_PICKAXE), new ItemStack(Items.TORCH, 48), new ItemStack(Items.BREAD, 12),
				new ItemStack(Items.OAK_LOG, 40), new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.WHEAT, 20));

			TradeSession session = server.computeOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				UUID other = UUID.nameUUIDFromBytes("Ann".getBytes());
				TradeSession made = new TradeSession(player.getUUID(), other);
				made.setSlot(player.getUUID(), 0, new ItemStack(Items.IRON_INGOT, 32));
				made.setSlot(player.getUUID(), 1, new ItemStack(Items.EMERALD, 12));
				made.setSlot(player.getUUID(), 2, new ItemStack(Items.BOOK, 3));
				made.setSlot(other, 0, new ItemStack(Items.DIAMOND, 4));
				made.setSlot(other, 1, new ItemStack(Items.GOLDEN_APPLE, 2));
				made.setSlot(other, 2, new ItemStack(Items.SADDLE));
				made.setAccepted(other, true);
				TradeScreen.open(player, Component.literal("Ann"), made);
				return made;
			});
			context.waitFor(client -> client.gui.screen() != null);
			context.waitTicks(10);
			// The pips and borders are drawn from updates, as they are when the other side accepts.
			server.runOnServer(s -> {
				ServerPlayer player = connection.getServerPlayer();
				String screen = PandoricalApi.getOpenScreenId(player.getUUID());
				if (screen == null) throw new AssertionError("the trade screen is not open");
				PandoricalApi.screens().update(player, screen, TradeScreen.stateUpdates(session, player));
			});
			context.waitTicks(5);
			Pictures.shootScreen(context, connection, "trade");
		}
	}
}
