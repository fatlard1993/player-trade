package justfatlard.player_trade.gametest;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.RealmApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_trade.trade.TradeManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Nothing is traded to somebody held at the gate or in a sealed world (spawn-lock's pen and lobby):
 * no offer is put to them, none opens, and a trade already running when the seal closes is called
 * off with nothing handed over. The gate and the seal are stand-ins switched by the test: every
 * player held, and the overworld sealed.
 */
public final class ClosedToTrade implements FabricClientGameTest {
	private static final AtomicBoolean HELD = new AtomicBoolean();
	private static final AtomicBoolean SEALED = new AtomicBoolean();

	static {
		PandoricalApi.heldWhile(player -> HELD.get());
		PandoricalApi.realms().register(new RealmApi.Realm(Identifier.fromNamespaceAndPath("player-trade-gametest", "sealed"),
			Component.literal("the sealed stand-in"), dimension -> SEALED.get() && dimension == Level.OVERWORLD,
			EnumSet.of(RealmApi.Trait.SEALED)));
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		if (!Smoke.full()) return;
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			TestServerConnection connection = world.getConnection();
			connection.waitForChunksRender();
			TradeManager trades = TradeManager.getInstance();
			try {
				for (AtomicBoolean closer : List.of(HELD, SEALED)) {
					String where = closer == HELD ? "held at the gate" : "in a sealed world";
					closer.set(true);
					server.runOnServer(s -> {
						ServerPlayer player = connection.getServerPlayer();
						player.getInventory().clearContent();
						check(!trades.sendServerTradeRequest(player, List.of(new ItemStack(Items.DIAMOND, 2))),
							"an offer was put to a player " + where);
						trades.startServerTrade(player, List.of(new ItemStack(Items.DIAMOND, 2)));
						check(!trades.isInTrade(player.getUUID()), "a trade opened for a player " + where);
						check(!trades.canTradeWithWorker(player) && !trades.canShowWorkerGift(player),
							"a worker could offer a trade to a player " + where);
					});
					closer.set(false);

					// Free, a trade opens; closed again, it is called off with nothing handed over.
					server.runOnServer(s -> trades.startServerTrade(connection.getServerPlayer(), List.of(new ItemStack(Items.DIAMOND, 2))));
					check(server.computeOnServer(s -> trades.isInTrade(connection.getServerPlayer().getUUID())),
						"a trade did not open for a player free to trade");
					context.waitTicks(5);
					closer.set(true);
					context.waitTicks(30);
					check(!server.computeOnServer(s -> trades.isInTrade(connection.getServerPlayer().getUUID())),
						"a running trade was not called off once the player was " + where);
					check(!server.computeOnServer(s -> connection.getServerPlayer().getInventory().hasAnyMatching(stack -> stack.is(Items.DIAMOND))),
						"a trade called off " + where + " handed its diamonds over");
					closer.set(false);
					context.waitTicks(5);
				}
			} finally {
				HELD.set(false);
				SEALED.set(false);
			}
		}
	}

	private static void check(boolean holds, String otherwise) {
		if (!holds) throw new AssertionError(otherwise);
	}
}
