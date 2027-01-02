package justfatlard.player_trade.trade;

import net.minecraft.util.Prediction;
import java.util.List;
import justfatlard.pandorical.api.NoticeApi;
import justfatlard.pandorical.api.PandoricalApi;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import justfatlard.player_trade.PlayerTrade;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public class TradeManager {
    private static TradeManager instance;
    private final Map<UUID, TradeSession> activeTrades = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> playerToSession = new ConcurrentHashMap<>();
    /** By who was asked, then by who asked: several may be waiting on one player at once. */
    private final Map<UUID, Map<UUID, TradeRequest>> pendingRequests = new ConcurrentHashMap<>();
    private final Map<UUID, List<ItemStack>> pendingServerItems = new ConcurrentHashMap<>();
    /** When each player last had a request actually go out; see {@link #tooSoon}. */
    private final Map<UUID, Long> lastRequestSent = new ConcurrentHashMap<>();

    /** How long after sending one request a player must wait before sending another to anybody. */
    private static final long REQUEST_COOLDOWN_MS = 3000L;

    public static TradeManager getInstance() {
        if (instance == null) {
            instance = new TradeManager();
        }
        return instance;
    }

    public boolean isInTrade(UUID playerId) {
        return this.playerToSession.containsKey(playerId);
    }

    public TradeSession getTradeSession(UUID playerId) {
        UUID sessionId = this.playerToSession.get(playerId);
        return sessionId == null ? null : this.activeTrades.get(sessionId);
    }

    /**
     * Whether this player's game can show the trade screen. A session with somebody who cannot
     * would leave them both "in a trade" that nobody can see or finish.
     */
    static boolean canShow(ServerPlayer player) {
        return justfatlard.pandorical.api.PandoricalApi.hasCapability(player, "screens");
    }

    private static boolean bothCanShow(ServerPlayer asking, ServerPlayer other) {
        if (!canShow(asking)) {
            asking.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.needs_pandorical_self",
                "Trading needs the Pandorical mod on your game.").withStyle(ChatFormatting.RED));
            return false;
        }
        if (!canShow(other)) {
            asking.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.needs_pandorical_other",
                "%s can't trade: their game doesn't have the Pandorical mod.", other.getName()).withStyle(ChatFormatting.RED));
            return false;
        }
        return true;
    }

    /**
     * Whether either of them is carrying things that are not theirs to trade right now, told to
     * both: a builder's materials at a bench, say, which would come out of nothing on one side and
     * be lost when the loan ends on the other. Asked at every step a trade could begin.
     */
    private static boolean onLoan(ServerPlayer one, ServerPlayer other) {
        if (PandoricalApi.loans().together(one, other)) return false;
        Component oneWhy = PandoricalApi.loans().onLoan(one);
        Component otherWhy = PandoricalApi.loans().onLoan(other);
        if (oneWhy == null && otherWhy == null) return false;
        tellLoan(one, other, oneWhy, otherWhy);
        tellLoan(other, one, otherWhy, oneWhy);
        return true;
    }

    private static void tellLoan(ServerPlayer told, ServerPlayer other, Component ownWhy, Component otherWhy) {
        told.sendSystemMessage((ownWhy != null
            ? Component.translatableWithFallback("player-trade.chat.on_loan_self",
                "You can't trade while %s: what you are carrying isn't yours to trade.", ownWhy)
            : Component.translatableWithFallback("player-trade.chat.on_loan_other",
                "%s can't trade while %s.", other.getName(), otherWhy)).withStyle(ChatFormatting.RED));
    }

    /** One player on their own, for the server's offers. */
    private static boolean onLoan(ServerPlayer player) {
        Component why = PandoricalApi.loans().onLoan(player);
        if (why == null) return false;
        player.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.on_loan_self",
            "You can't trade while %s: what you are carrying isn't yours to trade.", why).withStyle(ChatFormatting.RED));
        return true;
    }

    /**
     * Every trade with somebody now on loan, held at the gate or in a sealed world, called off with
     * everything handed back. Stepping into a loan closes the trade screen, which cancels already;
     * this catches whatever does not.
     */
    public void cancelLoaned(MinecraftServer server) {
        for (TradeSession session : List.copyOf(this.activeTrades.values())) {
            ServerPlayer player1 = server.getPlayerList().getPlayer(session.getPlayer1Id());
            ServerPlayer player2 = session.isServerTrade() ? null : server.getPlayerList().getPlayer(session.getPlayer2Id());
            boolean together = player1 != null && player2 != null && PandoricalApi.loans().together(player1, player2);
            boolean lent = (player1 != null && (!together && PandoricalApi.loans().onLoan(player1) != null || PandoricalApi.isClosed(player1)))
                || (player2 != null && (!together && PandoricalApi.loans().onLoan(player2) != null || PandoricalApi.isClosed(player2)));
            if (lent) this.cancelTrade(session.getPlayer1Id(), server);
        }
    }

    /**
     * Either of them closed to trading, told to whoever asked: held short of play (at spawn-lock's
     * gate), or in a world whose mod tells Pandorical it is sealed (spawn-lock's lobby), which
     * nothing is sent into or out of. See {@link PandoricalApi#isClosed}.
     */
    private static boolean closed(ServerPlayer asking, ServerPlayer other) {
        if (PandoricalApi.isClosed(asking)) {
            asking.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.sealed_self",
                "Nothing can be traded from where you are.").withStyle(ChatFormatting.RED));
            return true;
        }
        if (PandoricalApi.isClosed(other)) {
            asking.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.sealed_other",
                "%s can't trade right now.", other.getName()).withStyle(ChatFormatting.RED));
            return true;
        }
        return false;
    }

    public void sendTradeRequest(ServerPlayer sender, ServerPlayer target) {
        UUID senderId = sender.getUUID();
        UUID targetId = target.getUUID();
        if (!bothCanShow(sender, target)) return;
        if (closed(sender, target)) return;
        if (onLoan(sender, target)) return;
        if (this.isInTrade(senderId)) {
            sender.sendSystemMessage(Component.translatable("player-trade.chat.already_trading").withStyle(ChatFormatting.RED));
        } else if (this.isInTrade(targetId)) {
            sender.sendSystemMessage(
                Component.translatable("player-trade.chat.player_busy", target.getName()).withStyle(ChatFormatting.RED)
            );
        } else if (this.offeredUs(senderId, targetId)) {
            // They asked first and we asked back: that is agreement, not a second offer. Two
            // people reaching for the same thing at once is the ordinary way this happens - the
            // request has a thirty second life and a chat button that is easy to miss - and the
            // old behaviour left each of them holding an unanswered offer from the other,
            // waiting on somebody who was already waiting on them.
            this.answer(sender, target);
        } else if (this.alreadyAsked(senderId, targetId)) {
            // The request is already standing. Shift-click is a gesture people repeat without
            // meaning to - it is half the controls in the game - and every repeat used to put
            // another line in the target's chat. Said on the action bar rather than in chat, so
            // a fistful of clicks does not fill the clicker's own log either.
            sender.sendSystemMessage(
                Component.translatable("player-trade.chat.request_pending",
                    target.getName(), this.secondsLeft(targetId, senderId)).withStyle(ChatFormatting.GRAY),
                true
            );
        } else if (this.tooSoon(senderId)) {
            // And the same click aimed around a room: the rule above allows one request per
            // target at a time, this is the one that stops a crowd being worked through at
            // click speed. Never reached by the accept branch above - answering somebody who
            // asked you is not spam, whatever you were clicking a moment ago.
            sender.sendSystemMessage(
                Component.translatable("player-trade.chat.request_too_fast")
                    .withStyle(ChatFormatting.GRAY),
                true
            );
        } else {
            this.offer(sender, target);
        }
    }

    /** This one asked back somebody whose request was standing: that is the yes to it. */
    public void answer(ServerPlayer sender, ServerPlayer target) {
        UUID targetId = target.getUUID();
        drop(sender, targetId);
        sender.sendSystemMessage(
            Component.translatable("player-trade.chat.mutual_accept", target.getName())
                .withStyle(ChatFormatting.GREEN)
        );
        target.sendSystemMessage(
            Component.translatable("player-trade.chat.mutual_accept", sender.getName())
                .withStyle(ChatFormatting.GREEN)
        );
        // Target first: they are the one whose request is being answered, which is the order
        // accepting from chat would have produced
        this.startTrade(target, sender);
    }

    /** A request put to this player, in their tray. */
    public void offer(ServerPlayer sender, ServerPlayer target) {
        UUID senderId = sender.getUUID();
        UUID targetId = target.getUUID();
        TradeRequest request = new TradeRequest(senderId, targetId, System.currentTimeMillis());
        file(request);
        this.lastRequestSent.put(senderId, request.timestamp());
        sender.sendSystemMessage(
            Component.translatable("player-trade.chat.request_sent", target.getName()).withStyle(ChatFormatting.GREEN)
        );
        // Asked in the tray. In chat this was one [Accept] and nothing else: saying no meant
        // ignoring it until it timed out, which is not an answer, it is waiting.
        PandoricalApi.notices().offer(target, new NoticeApi.Notice(
            noticeId(senderId), NOTICE_KIND, "minecraft:emerald",
            Component.translatable("player-trade.chat.trade_request", sender.getName()).getString(),
            List.of(new NoticeApi.Choice("accept", "minecraft:emerald", "Accept"),
                new NoticeApi.Choice("decline", "minecraft:barrier", "Decline")),
            (int) (TradeRequest.EXPIRATION_MS / 1000L)));
    }

    private void file(TradeRequest request) {
        this.pendingRequests.computeIfAbsent(request.targetId(), asked -> new ConcurrentHashMap<>()).put(request.senderId(), request);
    }

    /** The live request this one has in to that one, or null. */
    private TradeRequest standing(UUID askedId, UUID askerId) {
        TradeRequest request = this.pendingRequests.getOrDefault(askedId, Map.of()).get(askerId);
        return request == null || request.isExpired() ? null : request;
    }

    /** A request answered, however it came to be: gone from here and from the tray it was waiting in. */
    private void drop(ServerPlayer asked, UUID askerId) {
        Map<UUID, TradeRequest> waiting = this.pendingRequests.get(asked.getUUID());
        if (waiting != null) waiting.remove(askerId);
        if (askerId.equals(TradeSession.SERVER_UUID)) this.pendingServerItems.remove(asked.getUUID());
        PandoricalApi.notices().withdraw(asked, NOTICE_KIND, noticeId(askerId));
    }

    /** Whether {@code target} has a live request in to {@code sender} right now. */
    public boolean offeredUs(UUID senderId, UUID targetId) {
        return standing(senderId, targetId) != null;
    }

    /** Whether the request we are about to send is one we already have standing to this player. */
    private boolean alreadyAsked(UUID senderId, UUID targetId) {
        return standing(targetId, senderId) != null;
    }

    /** Seconds left on the request standing against this target, for telling the sender to wait. */
    private long secondsLeft(UUID targetId, UUID senderId) {
        TradeRequest standing = standing(targetId, senderId);
        if (standing == null) return 0;
        long remaining = standing.timestamp() + TradeRequest.EXPIRATION_MS - System.currentTimeMillis();
        return Math.max(1, (remaining + 999) / 1000);
    }

    /**
     * Whether this player has sent a request too recently to send another.
     *
     * <p>Only bites across different targets, because a repeat at the same one is already stopped
     * by {@link #alreadyAsked}. Short on purpose: it is here to stop a room being worked through
     * at the speed a mouse can be clicked, not to make asking twice a punishment.
     */
    private boolean tooSoon(UUID senderId) {
        Long last = this.lastRequestSent.get(senderId);
        return last != null && System.currentTimeMillis() - last < REQUEST_COOLDOWN_MS;
    }

    public static final String NOTICE_KIND = "player-trade:request";

    /** One question per asker, so asking twice replaces rather than stacks. */
    private static String noticeId(UUID senderId) {
        return NOTICE_ID + senderId;
    }

    private static final String NOTICE_ID = "trade-";

    /**
     * Answers coming back from the tray.
     *
     * <p>Registered once at init: the handler is per kind, not per request.
     */
    public void listen() {
        PandoricalApi.notices().onChoice(NOTICE_KIND, (player, noticeId, choiceId) -> {
            TradeRequest request = standing(player.getUUID(), UUID.fromString(noticeId.substring(NOTICE_ID.length())));
            if (request == null) return;
            MinecraftServer server = player.level().getServer();
            boolean fromServer = request.senderId().equals(TradeSession.SERVER_UUID);
            ServerPlayer sender = fromServer ? null : server.getPlayerList().getPlayer(request.senderId());
            if ("accept".equals(choiceId)) {
                // The two kinds of offer are accepted by different paths; a server's has no player
                // behind it to look up, which is why it needs asking about rather than assuming.
                if (fromServer) acceptServerTradeRequest(player, server);
                else if (sender != null) acceptTradeRequest(player, sender.getName().getString(), server);
                return;
            }
            // Declining, which chat never offered: the request goes, and the asker is told rather
            // than left watching a timeout they cannot tell from someone being away from the keyboard.
            drop(player, request.senderId());
            if (sender != null) {
                sender.sendSystemMessage(Component.translatable("player-trade.chat.request_declined",
                    player.getName()).withStyle(ChatFormatting.GRAY));
            }
        });
    }

    public void acceptTradeRequest(ServerPlayer acceptor, String senderName, MinecraftServer server) {
        UUID acceptorId = acceptor.getUUID();
        if (senderName.equalsIgnoreCase("Server") && standing(acceptorId, TradeSession.SERVER_UUID) != null) {
            this.acceptServerTradeRequest(acceptor, server);
            return;
        }
        ServerPlayer sender = null;
        ServerPlayer another = null;
        for (UUID askerId : this.pendingRequests.getOrDefault(acceptorId, Map.of()).keySet()) {
            ServerPlayer asker = standing(acceptorId, askerId) == null ? null : server.getPlayerList().getPlayer(askerId);
            if (asker == null) continue;
            if (asker.getName().getString().equalsIgnoreCase(senderName)) sender = asker;
            else another = asker;
        }
        if (sender == null && another != null) {
            // The request stands; it is from somebody else.
            acceptor.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.not_from",
                "No trade request from %s. Yours is from %s.", senderName, another.getName()).withStyle(ChatFormatting.RED));
        } else if (sender == null) {
            acceptor.sendSystemMessage(Component.translatable("player-trade.chat.request_expired").withStyle(ChatFormatting.RED));
        } else if (onLoan(acceptor, sender)) {
            // The request stands: it can still be taken up once the loan is over.
        } else {
            drop(acceptor, sender.getUUID());
            if (this.isInTrade(acceptorId) || this.isInTrade(sender.getUUID())) {
                acceptor.sendSystemMessage(
                    Component.translatable("player-trade.chat.player_busy", sender.getName()).withStyle(ChatFormatting.RED)
                );
            } else {
                this.startTrade(sender, acceptor);
            }
        }
    }

    public void startTrade(ServerPlayer player1, ServerPlayer player2) {
        if (!bothCanShow(player2, player1) || !bothCanShow(player1, player2)) return;
        if (closed(player2, player1) || closed(player1, player2)) return;
        if (onLoan(player1, player2)) return;
        TradeSession session = new TradeSession(player1.getUUID(), player2.getUUID());
        this.activeTrades.put(session.getSessionId(), session);
        // Open first, register second: opening tears down whatever the player had open, and a
        // trade screen's teardown cancels the session it finds by their UUID.
        PlayerTrade.openTradeScreen(player1, player2.getName(), session);
        this.playerToSession.put(player1.getUUID(), session.getSessionId());
        PlayerTrade.openTradeScreen(player2, player1.getName(), session);
        this.playerToSession.put(player2.getUUID(), session.getSessionId());
    }

    /**
     * Drop a session from the active maps.
     *
     * <p>Must run before any closeContainer() on a participant. Closing the menu fires
     * Pandorical's container-removed and close callbacks, and those look the player's session up
     * and cancel whatever they find - so a session still registered at close time gets cancelled
     * by the very act of finishing it, and the player is told the trade completed and then that it
     * was cancelled.
     */
    private void endSession(TradeSession session) {
        this.activeTrades.remove(session.getSessionId());
        this.playerToSession.remove(session.getPlayer1Id());
        this.playerToSession.remove(session.getPlayer2Id());
    }

    public void cancelTrade(UUID playerId, MinecraftServer server) {
        TradeSession session = this.getTradeSession(playerId);
        if (session != null) {
            if (session.isServerTrade()) {
                this.cancelServerTrade(playerId, server);
            } else {
                this.endSession(session);
                ServerPlayer player1 = server.getPlayerList().getPlayer(session.getPlayer1Id());
                ServerPlayer player2 = server.getPlayerList().getPlayer(session.getPlayer2Id());
                if (player1 != null) {
                    session.returnItemsToPlayer(player1);
                    player1.closeContainer();
                    player1.sendSystemMessage(Component.translatable("player-trade.chat.trade_cancelled").withStyle(ChatFormatting.RED));
                }
                if (player2 != null) {
                    session.returnItemsToPlayer(player2);
                    player2.closeContainer();
                    player2.sendSystemMessage(Component.translatable("player-trade.chat.trade_cancelled").withStyle(ChatFormatting.RED));
                }
            }
        }
    }

    /**
     * Handle a participant leaving mid-trade, called while the leaving ServerPlayer is still fully
     * in-world and before its data is saved (see PlayerTrade.registerLeaveHandler).
     *
     * Cancels the disconnecting player's active trade and returns ALL escrowed items to BOTH
     * parties so nothing is destroyed: the leaving player's items go back to its own (still-valid,
     * about-to-be-saved) inventory via the direct player reference, and the counterparty (still
     * online) gets its items back too. returnItemsToPlayer falls back to dropping at the player's
     * position if the inventory is full, so no path can lose items.
     */
    /**
     * Hand a dying player their escrow back before the world takes their pockets.
     *
     * <p>Dying mid-trade destroyed the escrow outright. The screen closing on death ran the same
     * teardown a cancel does, which puts the offered items into the player's inventory - and that
     * inventory was on its way to being emptied onto the ground and replaced. The items went into
     * a corpse and never came out.
     *
     * <p>Called before the death is processed, so the escrow is in the player's own inventory by
     * the time the game decides what happens to it: it drops with everything else they were
     * carrying, or survives with them under keepInventory. Either way it obeys the same rule as the
     * rest of their things, which is the only answer that will not surprise anybody.
     *
     * <p>The counterparty, who did not die, simply gets theirs back as with any other cancel.
     */
    public void handleDeath(ServerPlayer player, MinecraftServer server) {
        // Same shape as a disconnect: tear the session down before returning anything, so nothing
        // can re-enter through the screen closing a moment later and hand the escrow out twice.
        this.handleLeave(player, server);
    }

    public void handleLeave(ServerPlayer player, MinecraftServer server) {
        UUID playerId = player.getUUID();
        // Above the session check, which returns early for the great majority of disconnects:
        // nothing else prunes this map, and a leaving player is owed no cooldown anyway
        this.lastRequestSent.remove(playerId);
        TradeSession session = this.getTradeSession(playerId);
        if (session == null) {
            return;
        }
        if (session.isServerTrade()) {
            // Server trades: only player1 is a real player. Tear down and return its escrow
            // directly (empty in a gift, whose slots are read-only; what was put in to pay a worker).
            this.endSession(session);
            session.returnItemsToPlayer(player);
            session.settle(null);
            return;
        }
        // Player-to-player trade: tear down mappings first so no further action re-enters.
        this.endSession(session);

        // Return the disconnecting player's escrow using its still-valid direct reference,
        // rather than a player-list lookup (which is being torn down as part of this disconnect).
        session.returnItemsToPlayer(player);

        // Return the counterparty's escrow; they are still online.
        UUID otherId = session.getOtherPlayerId(playerId);
        ServerPlayer other = (otherId == null) ? null : server.getPlayerList().getPlayer(otherId);
        if (other != null) {
            session.returnItemsToPlayer(other);
            other.closeContainer();
            other.sendSystemMessage(Component.translatable("player-trade.chat.trade_cancelled").withStyle(ChatFormatting.RED));
        }
    }

    public boolean completeTrade(UUID playerId, MinecraftServer server) {
        TradeSession session = this.getTradeSession(playerId);
        if (session == null || !session.bothAccepted()) {
            return false;
        } else if (session.isServerTrade()) {
            return this.completeServerTrade(playerId, server);
        } else {
            ServerPlayer player1 = server.getPlayerList().getPlayer(session.getPlayer1Id());
            ServerPlayer player2 = server.getPlayerList().getPlayer(session.getPlayer2Id());
            if (player1 == null || player2 == null) {
                this.cancelTrade(playerId, server);
                return false;
            } else if (this.canReceiveItems(player1, session.getOtherPlayerOffer(player1.getUUID()))
                && this.canReceiveItems(player2, session.getOtherPlayerOffer(player2.getUUID()))) {
                this.transferItems(player1, session.getOtherPlayerOffer(player1.getUUID()));
                this.transferItems(player2, session.getOtherPlayerOffer(player2.getUUID()));

                for (int i = 0; i < 9; i++) {
                    session.getPlayerOffer(player1.getUUID()).set(i, ItemStack.EMPTY);
                    session.getPlayerOffer(player2.getUUID()).set(i, ItemStack.EMPTY);
                }

                this.endSession(session);
                player1.sendSystemMessage(Component.translatable("player-trade.chat.trade_complete").withStyle(ChatFormatting.GREEN));
                player2.sendSystemMessage(Component.translatable("player-trade.chat.trade_complete").withStyle(ChatFormatting.GREEN));
                player1.closeContainer();
                player2.closeContainer();
                return true;
            } else {
                player1.sendSystemMessage(Component.translatable("player-trade.chat.inventory_full").withStyle(ChatFormatting.RED));
                player2.sendSystemMessage(Component.translatable("player-trade.chat.inventory_full").withStyle(ChatFormatting.RED));
                return false;
            }
        }
    }

    /**
     * Whether everything offered would actually go in.
     *
     * <p>This used to count empty slots against the number of stacks offered, which asks a
     * different question: it says a player with a full bag has no room for a single cobblestone
     * even when eight of their slots are cobblestone with space on top. {@link #transferItems}
     * puts items in with {@code Inventory#add}, which fills partial stacks before it takes a slot,
     * so the check has to reckon it the same way or it refuses trades the game would have
     * managed.
     *
     * <p>Room is tracked per slot rather than as one total, because two offered stacks of the same
     * thing cannot both be promised the same gap. Partial stacks are filled first, then whole
     * slots, which is the order the real insertion uses.
     *
     * <p>On a server running stackz this matters far more than it looks: a stack there holds
     * millions, so nearly any matching item in the bag has room for the lot, and the old count
     * was refusing trades that had no chance of failing.
     */
    private boolean canReceiveItems(ServerPlayer player, List<ItemStack> items) {
        ItemStack[] held = new ItemStack[36];
        int[] room = new int[36];
        int freeSlots = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack inSlot = player.getInventory().getItem(i);
            if (inSlot.isEmpty()) {
                freeSlots++;
                continue;
            }
            held[i] = inSlot;
            room[i] = Math.max(0, inSlot.getMaxStackSize() - inSlot.getCount());
        }

        for (ItemStack offered : items) {
            if (offered.isEmpty()) continue;
            int left = offered.getCount();

            if (offered.isStackable()) {
                for (int i = 0; i < 36 && left > 0; i++) {
                    if (held[i] == null || room[i] <= 0) continue;
                    if (!ItemStack.isSameItemSameComponents(held[i], offered)) continue;
                    int fits = Math.min(room[i], left);
                    room[i] -= fits;
                    left -= fits;
                }
            }

            while (left > 0 && freeSlots > 0) {
                freeSlots--;
                left -= Math.min(left, offered.getMaxStackSize());
            }
            if (left > 0) return false;
        }
        return true;
    }

    private void transferItems(ServerPlayer player, List<ItemStack> items) {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) TradeSession.giveOrDrop(player, stack);
        }
    }

    public void cleanupExpiredRequests() {
        this.pendingRequests.values().forEach(waiting -> waiting.values().removeIf(TradeRequest::isExpired));
    }

    /**
     * Everything held for anybody, for a server that is stopping. Each trade has already been
     * called off and handed back as its players left; what remains is requests and the server's
     * unanswered offers, which belong to this world and not to the next one singleplayer opens.
     */
    public void forgetAll() {
        // A worker's offer still open gives its worker back what it offered.
        for (TradeSession session : List.copyOf(this.activeTrades.values())) session.settle(null);
        this.activeTrades.clear();
        this.playerToSession.clear();
        this.pendingRequests.clear();
        this.pendingServerItems.clear();
        this.lastRequestSent.clear();
    }

    /** The server's offer of these things, put to the player; false where it cannot be. */
    public boolean sendServerTradeRequest(ServerPlayer target, List<ItemStack> items) {
        UUID targetId = target.getUUID();
        // Nothing is offered into a sealed world, or put to somebody held at the gate.
        if (PandoricalApi.isClosed(target)) return false;
        if (!this.isInTrade(targetId)) {
            TradeRequest request = new TradeRequest(TradeSession.SERVER_UUID, targetId, System.currentTimeMillis());
            file(request);
            this.pendingServerItems.put(targetId, items);
            PandoricalApi.notices().offer(target, new NoticeApi.Notice(
                noticeId(TradeSession.SERVER_UUID), NOTICE_KIND, "minecraft:chest",
                Component.translatable("player-trade.chat.server_trade_request").getString(),
                List.of(new NoticeApi.Choice("accept", "minecraft:emerald", "Accept"),
                    new NoticeApi.Choice("decline", "minecraft:barrier", "Decline")),
                (int) (TradeRequest.EXPIRATION_MS / 1000L)));
            return true;
        }
        return false;
    }

    public void acceptServerTradeRequest(ServerPlayer acceptor, MinecraftServer server) {
        UUID acceptorId = acceptor.getUUID();
        if (standing(acceptorId, TradeSession.SERVER_UUID) == null) {
            acceptor.sendSystemMessage(Component.translatable("player-trade.chat.request_expired").withStyle(ChatFormatting.RED));
            drop(acceptor, TradeSession.SERVER_UUID);
        } else if (this.isInTrade(acceptorId)) {
            acceptor.sendSystemMessage(Component.translatable("player-trade.chat.already_trading").withStyle(ChatFormatting.RED));
            drop(acceptor, TradeSession.SERVER_UUID);
        } else if (onLoan(acceptor)) {
            // The offer stands, to be taken once what they carry is their own again.
        } else if (PandoricalApi.isClosed(acceptor)) {
            // And once they are out of wherever nothing is sent.
            acceptor.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.sealed_self",
                "Nothing can be traded from where you are.").withStyle(ChatFormatting.RED));
        } else {
            List<ItemStack> items = this.pendingServerItems.get(acceptorId);
            drop(acceptor, TradeSession.SERVER_UUID);
            if (items != null && !items.isEmpty()) {
                this.startServerTrade(acceptor, items);
            } else {
                acceptor.sendSystemMessage(Component.translatable("player-trade.chat.request_expired").withStyle(ChatFormatting.RED));
            }
        }
    }

    public void startServerTrade(ServerPlayer player, List<ItemStack> items) {
        if (!canShow(player)) {
            player.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.needs_pandorical_self",
                "Trading needs the Pandorical mod on your game.").withStyle(ChatFormatting.RED));
            return;
        }
        if (onLoan(player)) return;
        if (PandoricalApi.isClosed(player)) {
            player.sendSystemMessage(Component.translatableWithFallback("player-trade.chat.sealed_self",
                "Nothing can be traded from where you are.").withStyle(ChatFormatting.RED));
            return;
        }
        TradeSession session = new TradeSession(player.getUUID(), TradeSession.SERVER_UUID, true);
        session.setServerOffer(items);
        this.activeTrades.put(session.getSessionId(), session);
        PlayerTrade.openTradeScreen(player, Component.literal("Server"), session);
        this.playerToSession.put(player.getUUID(), session.getSessionId());
    }

    public boolean completeServerTrade(UUID playerId, MinecraftServer server) {
        TradeSession session = this.getTradeSession(playerId);
        if (session != null && session.isServerTrade() && session.bothAccepted()) {
            ServerPlayer player = server.getPlayerList().getPlayer(session.getPlayer1Id());
            if (player == null) {
                this.cancelServerTrade(playerId, server);
                return false;
            } else if ((session.getWorker() == null || !session.getWorker().shown())
                && !this.canReceiveItems(player, session.getOtherPlayerOffer(player.getUUID()))) {
                player.sendSystemMessage(Component.translatable("player-trade.chat.inventory_full").withStyle(ChatFormatting.RED));
                return false;
            } else {
                // A gift only shown is the mod's to hand over: the screen moves none of it.
                if (session.getWorker() == null || !session.getWorker().shown()) {
                    this.transferItems(player, session.getOtherPlayerOffer(player.getUUID()));
                }

                for (int i = 0; i < 9; i++) {
                    session.getPlayerOffer(TradeSession.SERVER_UUID).set(i, ItemStack.EMPTY);
                }
                // What the player put in is the worker's now: out of the escrow, so closing returns none of it.
                List<ItemStack> paid = new java.util.ArrayList<>();
                net.minecraft.core.NonNullList<ItemStack> own = session.getPlayerOffer(player.getUUID());
                for (int i = 0; i < 9; i++) {
                    if (!own.get(i).isEmpty()) paid.add(own.get(i).copy());
                    own.set(i, ItemStack.EMPTY);
                }

                this.endSession(session);
                session.settle(paid);
                player.sendSystemMessage(Component.translatable("player-trade.chat.trade_complete").withStyle(ChatFormatting.GREEN));
                player.closeContainer();
                return true;
            }
        } else {
            return false;
        }
    }

    public void cancelServerTrade(UUID playerId, MinecraftServer server) {
        TradeSession session = this.getTradeSession(playerId);
        if (session != null && session.isServerTrade()) {
            this.endSession(session);
            ServerPlayer player = server.getPlayerList().getPlayer(session.getPlayer1Id());
            if (player != null) {
                session.returnItemsToPlayer(player);
                player.closeContainer();
                player.sendSystemMessage(Component.translatable("player-trade.chat.trade_cancelled").withStyle(ChatFormatting.RED));
            }
            session.settle(null);
        }
    }

    /**
     * A golem's, an NPC's or a guide's offer or trade, for another mod through Pandorical's trade
     * hook: the server-trade screen, named after the worker, its side holding {@code gives}. With a
     * price the player fills their side to pay it. False, with nothing opened, where the player
     * cannot be shown it now.
     */
    public boolean startWorkerTrade(ServerPlayer player, Component from, List<ItemStack> gives, TradeSession.Worker worker) {
        if (!(worker.shown() ? this.canShowWorkerGift(player) : this.canTradeWithWorker(player))) return false;
        TradeSession session = new TradeSession(player.getUUID(), TradeSession.SERVER_UUID, true);
        session.setServerOffer(gives);
        session.setWorker(worker);
        this.activeTrades.put(session.getSessionId(), session);
        PlayerTrade.openTradeScreen(player, from, session);
        this.playerToSession.put(player.getUUID(), session.getSessionId());
        return true;
    }

    /** Whether a worker's offer or trade could be shown to this player now. */
    public boolean canTradeWithWorker(ServerPlayer player) {
        return canShow(player) && !this.isInTrade(player.getUUID()) && PandoricalApi.loans().onLoan(player) == null && !PandoricalApi.isClosed(player);
    }

    /** Whether a worker's gift only shown, moving nothing, could be put to this player now: on loan or not. */
    public boolean canShowWorkerGift(ServerPlayer player) {
        return canShow(player) && !this.isInTrade(player.getUUID()) && !PandoricalApi.isClosed(player);
    }

    /** This player's worker offer or trade, called off as refused. */
    public void closeWorkerTrade(ServerPlayer player) {
        TradeSession session = this.getTradeSession(player.getUUID());
        if (session != null && session.getWorker() != null) this.cancelServerTrade(player.getUUID(), player.level().getServer());
    }

    public record TradeRequest(UUID senderId, UUID targetId, long timestamp) {
        public static final long EXPIRATION_MS = 30000L;

        public boolean isExpired() {
            return System.currentTimeMillis() - this.timestamp > 30000L;
        }
    }
}
