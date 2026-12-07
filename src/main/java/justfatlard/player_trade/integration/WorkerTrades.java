package justfatlard.player_trade.integration;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.pandorical.api.TradeApi;
import justfatlard.player_trade.trade.TradeManager;
import justfatlard.player_trade.trade.TradeSession;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The trade screen, for whatever else hands players things through Pandorical: a golem's or an NPC's
 * {@code give} shown as a gift to accept, its {@code trade} as a trade the player pays into, and a demo
 * guide's kit. The worker's side is named after it; the rest is the screen players already know.
 */
public final class WorkerTrades implements TradeApi.Provider {
	private WorkerTrades() {}

	public static void register() {
		PandoricalApi.trades().provide(new WorkerTrades());
	}

	@Override
	public boolean canShow(ServerPlayer player) {
		return TradeManager.getInstance().canTradeWithWorker(player);
	}

	/** Things on loan stay out of a trade, but an offer that moves nothing can still be shown. */
	@Override
	public boolean canShowOnly(ServerPlayer player) {
		return TradeManager.getInstance().canShowWorkerGift(player);
	}

	@Override
	public void offer(ServerPlayer player, Component from, List<ItemStack> items, Consumer<Boolean> done) {
		TradeSession.Worker worker = new TradeSession.Worker(null, "", false, paid -> done.accept(paid != null));
		if (!TradeManager.getInstance().startWorkerTrade(player, from, items, worker)) done.accept(false);
	}

	@Override
	public void show(ServerPlayer player, Component from, List<ItemStack> items, Consumer<Boolean> done) {
		TradeSession.Worker worker = new TradeSession.Worker(null, "", true, paid -> done.accept(paid != null));
		if (!TradeManager.getInstance().startWorkerTrade(player, from, items, worker)) done.accept(false);
	}

	@Override
	public void trade(ServerPlayer player, Component from, List<ItemStack> gives, Component wants,
			Predicate<List<ItemStack>> enough, Consumer<@Nullable List<ItemStack>> done) {
		TradeSession.Worker worker = new TradeSession.Worker(enough, wants.getString(), false, done);
		if (!TradeManager.getInstance().startWorkerTrade(player, from, gives, worker)) done.accept(null);
	}

	@Override
	public void close(ServerPlayer player) {
		TradeManager.getInstance().closeWorkerTrade(player);
	}
}
