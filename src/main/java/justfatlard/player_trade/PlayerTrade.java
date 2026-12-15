package justfatlard.player_trade;

import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.context.CommandContext;
import java.util.ArrayList;
import java.util.List;

import justfatlard.pandorical.api.PandoricalApi;
import justfatlard.player_trade.screen.TradeScreen;
import justfatlard.player_trade.trade.TradeManager;
import justfatlard.player_trade.trade.TradeSession;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.item.ItemArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


import net.minecraft.commands.CommandPermissionLevels;
public class PlayerTrade implements ModInitializer {
    public static final String MOD_ID = "player-trade";
    public static final Logger LOGGER = LoggerFactory.getLogger("player-trade");

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath("player-trade", path);
    }

    @Override
    public void onInitialize() {
        justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/trade", "Accept a player's offer to trade, or leave the trade you are in");
        justfatlard.pandorical.api.PandoricalApi.commandHelp().describe("/server-trade", "For operators: offer a player stacks from the server, which they accept or decline");
        LOGGER.info("Initializing Player Trade mod");
        this.registerPandoricalHandlers();
        TradeManager.getInstance().listen();
        this.registerPlayerInteraction();
        this.registerCommands();
        this.registerDisconnectHandler();
        this.registerDeathHandler();
        this.registerTipIntegration();
        justfatlard.player_trade.integration.WorkerTrades.register();
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(
            server -> TradeManager.getInstance().forgetAll());
        // Once a second: a trade with somebody whose things are now on loan is called off.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 20 == 0) TradeManager.getInstance().cancelLoaned(server);
        });
        LOGGER.info("Player Trade mod initialized");
    }

    /**
     * Tell people how to trade, at the moment they are looking at somebody to trade with.
     *
     * <p>Guarded class load: TradeTipRegistration names block-tip types, and block-tip is only
     * suggested.
     */
    private void registerTipIntegration() {
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("block-tip")) {
            justfatlard.player_trade.integration.TradeTipRegistration.register();
        }
    }

    private void registerPandoricalHandlers() {
        // Accept button toggles acceptance
        PandoricalApi.screens().onAction(TradeScreen.SCREEN_TYPE, TradeScreen.ACCEPT_BTN, (player, data) -> {
            TradeSession session = TradeManager.getInstance().getTradeSession(player.getUUID());
            if (session != null) {
                boolean newState = !session.hasAccepted(player.getUUID());
                session.setAccepted(player.getUUID(), newState);
                syncTradeToPlayers(session, ((net.minecraft.server.level.ServerLevel) player.level()).getServer());
                if (session.bothAccepted()) {
                    TradeManager.getInstance().completeTrade(player.getUUID(), ((net.minecraft.server.level.ServerLevel) player.level()).getServer());
                }
            }
        });

        // Cancel button cancels trade
        PandoricalApi.screens().onAction(TradeScreen.SCREEN_TYPE, TradeScreen.CANCEL_BTN, (player, data) -> {
            TradeManager.getInstance().cancelTrade(player.getUUID(), ((net.minecraft.server.level.ServerLevel) player.level()).getServer());
        });

        // Slot changes sync to session
        PandoricalApi.screens().onSlotChange(TradeScreen.SCREEN_TYPE, (player, slotIndex, stack) -> {
            TradeSession session = TradeManager.getInstance().getTradeSession(player.getUUID());
            if (session != null) {
                // Only sync "your offer" slots (0-8)
                if (slotIndex < 9) {
                    session.setSlot(player.getUUID(), slotIndex, stack);
                    syncTradeToPlayers(session, ((net.minecraft.server.level.ServerLevel) player.level()).getServer());
                }
            }
        });

        // Container removed: return items
        PandoricalApi.screens().onContainerRemoved(TradeScreen.SCREEN_TYPE, (player) -> {
            TradeSession session = TradeManager.getInstance().getTradeSession(player.getUUID());
            if (session != null) {
                session.returnItemsToPlayer(player);
                TradeManager.getInstance().cancelTrade(player.getUUID(), ((net.minecraft.server.level.ServerLevel) player.level()).getServer());
            }
        });

        // Screen close (from ScreenActionC2S "close")
        PandoricalApi.screens().onClose(TradeScreen.SCREEN_TYPE, (player) -> {
            TradeManager.getInstance().cancelTrade(player.getUUID(), ((net.minecraft.server.level.ServerLevel) player.level()).getServer());
        });
    }

    /**
     * Build and open the trade screen for a player via Pandorical.
     */
    public static void openTradeScreen(ServerPlayer player, Component otherPlayerName, TradeSession session) {
        if (!PandoricalApi.hasCapability(player, "screens")) {
            player.sendSystemMessage(Component.literal("Trade requires Pandorical mod on client.").withStyle(ChatFormatting.RED));
            return;
        }
        TradeScreen.open(player, otherPlayerName, session);
    }

    /**
     * Sync trade state to both players via Pandorical screen updates.
     */
    public static void syncTradeToPlayers(TradeSession session, MinecraftServer server) {
        ServerPlayer player1 = server.getPlayerList().getPlayer(session.getPlayer1Id());
        ServerPlayer player2 = server.getPlayerList().getPlayer(session.getPlayer2Id());
        if (player1 != null) syncTradeToPlayer(session, player1);
        if (player2 != null && !session.isServerTrade()) syncTradeToPlayer(session, player2);
    }

    private static void syncTradeToPlayer(TradeSession session, ServerPlayer player) {
        String screenId = PandoricalApi.getOpenScreenId(player.getUUID());
        if (screenId == null) return;

        PandoricalApi.screens().update(player, screenId, TradeScreen.stateUpdates(session, player));

        // Refresh the counterparty ("You get") display slots (9-17) from the live session offer.
        // The trade screen is backed by a real vanilla container, so writing these server-side
        // slots makes vanilla's per-tick broadcastChanges() push them to the client. These slots
        // stay read-only for the player; only the server mutates them here, so their
        // read-only-ness is preserved.
        Container container = session.getDisplayContainer(player.getUUID());
        if (container != null) {
            List<ItemStack> otherOffer = session.getOtherPlayerOffer(player.getUUID());
            for (int i = 0; i < TradeSession.OFFER_SLOTS; i++) {
                ItemStack stack = (otherOffer != null) ? otherOffer.get(i) : ItemStack.EMPTY;
                container.setItem(TradeSession.OFFER_SLOTS + i, stack.copy());
            }
        }
    }

    private void registerPlayerInteraction() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!(entity instanceof ServerPlayer targetPlayer)) return InteractionResult.PASS;
            if (world.isClientSide()) return InteractionResult.PASS;
            if (!(player instanceof ServerPlayer clickingPlayer)) return InteractionResult.PASS;
            if (!player.isShiftKeyDown()) return InteractionResult.PASS;
            TradeManager.getInstance().sendTradeRequest(clickingPlayer, targetPlayer);
            return InteractionResult.SUCCESS;
        });
    }

    /**
     * Return escrowed trade items if a participant disconnects mid-trade.
     *
     * Fabric fires ServerPlayConnectionEvents.DISCONNECT from Connection.handleDisconnection()
     * immediately BEFORE ServerGamePacketListenerImpl.onDisconnect() runs (verified against the
     * fabric-networking ConnectionMixin: the injection targets the onDisconnect INVOKE with no
     * shift=AFTER). Since onDisconnect is what triggers PlayerList.remove() -> save(player), the
     * disconnecting ServerPlayer is still fully in-world here and any items returned to its
     * inventory are persisted by the subsequent save. Without this, cancelTrade could only reach
     * online players, so a disconnected party's escrow was destroyed.
     */
    private void registerDisconnectHandler() {
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ServerPlayer player = handler.getPlayer();
            if (player != null) {
                TradeManager.getInstance().handleDisconnect(player, server);
            }
        });
    }

    /**
     * Give a dying player their escrow back while they can still hold it.
     *
     * <p>Fabric fires ALLOW_DEATH from {@code LivingEntity.hurtServer}, at the point the game asks
     * whether the blow was fatal and before {@code die()} empties the player's pockets onto the
     * ground. That ordering is the whole reason this is the hook: items handed back here are in the
     * inventory in time to be treated like everything else the player was carrying.
     */
    private void registerDeathHandler() {
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player && player.level() instanceof ServerLevel level) {
                TradeManager.getInstance().handleDeath(player, level.getServer());
            }
            return true;
        });
    }

    private void registerCommands() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            dispatcher.register(
                Commands.literal("trade")
                    .then(Commands.literal("accept")
                        .then(Commands.argument("player", StringArgument.word())
                            .executes(context -> {
                                ServerPlayer acceptor = context.getSource().getPlayerOrException();
                                String senderName = StringArgument.getString(context, "player");
                                TradeManager.getInstance().acceptTradeRequest(acceptor, senderName, context.getSource().getServer());
                                return 1;
                            })
                        )
                    )
                    .then(Commands.literal("cancel")
                        .executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            TradeManager.getInstance().cancelTrade(player.getUUID(), context.getSource().getServer());
                            return 1;
                        })
                    )
            );

            dispatcher.register(
                Commands.literal("server-trade")
                    .requires(Commands.hasPermission(CommandPermissionLevels.LEVEL_ADMINS))
                    .then(buildServerTradeArgs(1))
            );
        });
    }

    private com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> buildServerTradeArgs(int itemIndex) {
        if (itemIndex == 1) {
            return Commands.argument("player", EntityArgument.player())
                .then(buildItemArg(itemIndex));
        }
        return buildItemArg(itemIndex);
    }

    private com.mojang.brigadier.builder.ArgumentBuilder<CommandSourceStack, ?> buildItemArg(int index) {
        var itemArg = Commands.argument("item" + index, ItemArgument.item())
            .executes(ctx -> this.executeServerTrade(ctx, index));

        var countArg = Commands.argument("count" + index, IntegerArgument.integer(1, 64))
            .executes(ctx -> this.executeServerTrade(ctx, index));

        if (index < 9) {
            countArg.then(buildItemArg(index + 1));
        }

        itemArg.then(countArg);
        return itemArg;
    }

    private int executeServerTrade(CommandContext<CommandSourceStack> ctx, int itemCount) {
        try {
            ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
            List<ItemStack> items = new ArrayList<>();

            for (int i = 1; i <= itemCount; i++) {
                ItemStack stack = ItemArgument.getItem(ctx, "item" + i).createItemStack(1);
                int count = 1;
                try {
                    count = IntegerArgument.getInteger(ctx, "count" + i);
                } catch (IllegalArgumentException ignored) {
                }
                stack.setCount(count);
                items.add(stack);
            }

            if (!TradeManager.getInstance().sendServerTradeRequest(target, items)) {
                ctx.getSource().sendFailure(Component.literal("")
                    .append(target.getName())
                    .append(" can't be offered a trade now: busy, held at the gate, or somewhere nothing is sent"));
                return 0;
            }
            ctx.getSource().sendSuccess(
                () -> Component.literal("Sent server trade request to ")
                    .append(target.getName())
                    .append(" with " + items.size() + " item(s)")
                    .withStyle(ChatFormatting.GREEN),
                true
            );
            return 1;
        } catch (Exception e) {
            ctx.getSource().sendFailure(Component.literal("Failed to send server trade: " + e.getMessage()));
            return 0;
        }
    }
}
