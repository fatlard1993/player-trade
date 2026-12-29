package justfatlard.player_trade.gametest;

import java.util.UUID;
import justfatlard.pandorical.gametest.Smoke;
import justfatlard.player_trade.trade.TradeSession;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What a called-off trade hands back to a pack with room for only part of it: that part in the pack, the rest on the ground, and no more than was put in. */
public final class PartlyFits implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		Smoke.run(context, "player-trade", session -> {
			session.onServer(server -> {
				ServerPlayer player = session.player();
				player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
				var pack = player.getInventory();
				pack.clearContent();
				for (int slot = 0; slot < 36; slot++) pack.setItem(slot, new ItemStack(Items.COBBLESTONE, 64));
				pack.setItem(4, new ItemStack(Items.EMERALD, 60));

				TradeSession trade = new TradeSession(player.getUUID(), UUID.randomUUID());
				trade.setSlot(player.getUUID(), 0, new ItemStack(Items.EMERALD, 10));
				trade.returnItemsToPlayer(player);

				int held = pack.countItem(Items.EMERALD);
				int dropped = player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(8), item -> item.getItem().is(Items.EMERALD))
					.stream().mapToInt(item -> item.getItem().getCount()).sum();
				pack.clearContent();
				if (held != 64 || dropped != 6) throw new AssertionError("of 70 emeralds, " + held + " are in the pack and " + dropped + " on the ground");
			});
			System.out.println("[player-trade test] PASSED PartlyFits");
		});
	}
}
