# Player Trade

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/player-trade"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Trade face to face without the risk of a drop-and-grab: both sides watch the offer build, and nothing changes hands until both accept.

![The trade screen with Ann: iron, emeralds and books on your side, diamonds, golden apples and a saddle on hers, her side marked ready above the Accept button](screenshots/trade.jpg)

Shift-right-click another player to send a trade request; once accepted, both players get a synced trade screen where they can offer items, see the other side's offer update live, and both must accept before anything actually changes hands.

## What it does

- **Player-to-player trading**: shift-right-click another player to send a trade request; it waits in their notice tray for thirty seconds with Accept and Decline on it, and the one who asked is told if it is declined
- **Shift-clicking back accepts**: offering a trade to somebody who has just offered you one starts the trade rather than sending a second request. Two people reaching for each other at once is the ordinary way this happens, and both waiting on an offer the other already made is nobody's idea of a handshake
- **Synced trade screen**: nine slots for what you give and nine showing what the other player offers, updated live as slots change
- **Mutual acceptance required**: items only change hands once both sides accept; pressing Accept again takes it back, and any change to either offer takes both acceptances back
- **Request spam is capped**: a request already standing at somebody cannot be re-sent at them, and there is a three-second pause between asking different people. Shift-click is a gesture people repeat without meaning to
- **Safe cancellation**: closing the screen, disconnecting, dying, or explicitly cancelling returns all offered items to their owner. A player who dies mid-trade gets theirs back in time for it to drop with everything else they carried, or stay with them under keepInventory
- **Nothing on loan changes hands**: a player whose things are not their own right now, such as a builder at a [Minicraft](https://github.com/fatlard1993/minicraft) bench, can't trade, and a trade running when that starts is called off with everything handed back
- **Inventory-full protection**: a trade won't complete if either player lacks the space to receive their side of the deal
- **`/trade accept <player>`** and **`/trade cancel`** commands for responding to and leaving trades, for everyone
- **Server trades**: an operator can push a one-sided offer of up to nine stacks at a player, who accepts or declines it on the same screen

## Golems, NPCs and guides

Other mods hand players things through this screen too, by way of Pandorical: a programmed [copper golem](https://github.com/fatlard1993/copper-golem-workers) or [NPC](https://github.com/fatlard1993/npcd) that gives you something shows it as a gift to accept, one that trades (`trade diamond for 2 emerald`) puts what it gives on its side and waits for you to put the price on yours, and a [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) demo's guide offers its kit here. The worker's side is named after it and accepts by itself once it is paid; anything you put in past the price comes back to you. Turn it down, walk off or close the screen and nothing changes hands.

## Learning it

Shift-right-clicking a person is the mod's only front door, and nothing in the game hints that it does anything. The one place the mod explains itself is chat, which only ever speaks after somebody already knew what to do.

With [Block Tip](https://github.com/fatlard1993/block-tip) installed, looking at another player says it while you are looking at them: *"Sneak-click to trade"*, or *"Already trading"* when they are mid-trade and the click would only come back as an error.

## For server owners

### Pandorical

Player Trade goes on the server only, beside [Fabric API](https://modrinth.com/mod/fabric-api), and **[Pandorical](https://github.com/fatlard1993/pandorical) is required there and on every player's client**: Pandorical draws the trade screen and the notice tray a request waits in. A request between two players is not sent unless both have it; the one asking is told in chat which of them is missing it. A player without it who accepts a server trade is told the same.

### Server trades

**`/server-trade <player> <item> [count] [<item> [count]] ...`** (operator-only, permission level 3): send a player a preset one-sided offer of up to 9 stacks (count 1 to 64, default 1), which they can accept or decline through the normal trade screen.

### Development

Installing is in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
