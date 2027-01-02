package justfatlard.player_trade.gametest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_trade.trade.TradeManager;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;

/**
 * Offering a trade to somebody who has just offered one is a yes: the trade is taken up and their
 * request leaves the tray. Two who ask the same player at once are two requests, each answered alone.
 *
 * <p>Ann and Cal have no screen to trade on, so a trade taken up is seen by its request being gone
 * and by what the host is told, and the requests are filed as sending one files them.
 */
public final class AsksBack implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		List<String> failed = new ArrayList<>();
		Smoke.run(context, "player-trade", session -> session.onServer(s -> {
			ServerPlayer host = session.player();
			ServerPlayer ann = join(s, "Ann");
			ServerPlayer cal = join(s, "Cal");
			TradeManager trades = TradeManager.getInstance();
			// A first visit has notices of its own waiting.
			int before = waiting(host);
			try {
				trades.offer(ann, host);
				trades.offer(cal, host);
				check(failed, waiting(host) == before + 2, "two asking at once are not both in the tray");
				check(failed, trades.offeredUs(host.getUUID(), ann.getUUID()) && trades.offeredUs(host.getUUID(), cal.getUUID()), "the second to ask took the first one's request away");

				trades.answer(host, ann);
				check(failed, waiting(host) == before + 1, "asking Ann back left her request in the tray");
				check(failed, !trades.offeredUs(host.getUUID(), ann.getUUID()), "asking Ann back left her request standing");
				check(failed, trades.offeredUs(host.getUUID(), cal.getUUID()), "asking Ann back took Cal's request too");

				trades.acceptTradeRequest(host, "Ann", s);
				check(failed, trades.offeredUs(host.getUUID(), cal.getUUID()), "a yes to Ann, who is not asking, was taken as one to Cal");
				trades.acceptTradeRequest(host, "Cal", s);
				check(failed, waiting(host) == before && !trades.offeredUs(host.getUUID(), cal.getUUID()), "a yes to Cal from chat left the request in the tray");
			} finally {
				trades.forgetAll();
				leave(ann);
				leave(cal);
			}
		}));
		if (!failed.isEmpty()) throw new AssertionError(String.join("; ", failed));
		System.out.println("[player-trade-test] asks back passed");
	}

	private static int waiting(ServerPlayer player) {
		return PandoricalApi.notices().waiting(player);
	}

	/** A player joined to the server's list as a connection would be, as Pandorical's ServerSmoke does. */
	private static ServerPlayer join(MinecraftServer server, String name) {
		GameProfile profile = new GameProfile(UUID.randomUUID(), name);
		ServerPlayer player = new ServerPlayer(server, server.overworld(), profile, ClientInformation.createDefault());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		server.getPlayerList().placeNewPlayer(connection, player, CommonListenerCookie.createInitial(profile, false));
		return player;
	}

	private static void leave(ServerPlayer player) {
		if (player.level().getServer().getPlayerList().getPlayer(player.getUUID()) == null) return;
		player.connection.onDisconnect(new DisconnectionDetails(Component.literal("the test is over")));
	}

	private static void check(List<String> failed, boolean holds, String otherwise) {
		if (!holds) failed.add(otherwise);
	}
}
