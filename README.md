# Player Trade

A Fabric mod that lets players trade items with each other safely, without the risk of a scam drop-and-grab. Shift-right-click another player to send a trade request; once accepted, both players get a synced trade screen where they can offer items, see the other side's offer update live, and both must accept before anything actually changes hands. Server operators can also push a one-sided "server trade" offer at a player, letting them accept or decline a bundle of items via the same screen.

## Features

- **Player-to-player trading**: shift-right-click another player to send a trade request; a clickable chat prompt lets them accept, for thirty seconds. With [Couch Controls](https://github.com/fatlard1993/couch-controls), a player on a controller is told which button opens the chat to answer it
- **Shift-clicking back accepts**: offering a trade to somebody who has just offered you one starts the trade rather than sending a second request. Two people reaching for each other at once is the ordinary way this happens, and both waiting on an offer the other already made is nobody's idea of a handshake
- **Synced trade screen**: nine slots for what you give and nine showing what the other player offers, updated live as slots change
- **Mutual acceptance required**: items only change hands once both sides accept; pressing Accept again takes it back, and any change to either offer takes both acceptances back
- **Request spam is capped**: a request already standing at somebody cannot be re-sent at them, and there is a three-second pause between asking different people. Shift-click is a gesture people repeat without meaning to, and every repeat used to be another line in the target's chat
- **Safe cancellation**: closing the screen, disconnecting, dying, or explicitly cancelling returns all offered items to their owner. A player who dies mid-trade gets theirs back in time for it to drop with everything else they carried, or stay with them under keepInventory
- **Nothing on loan changes hands**: a player whose things are not their own right now, such as a builder at a [Minicraft](https://github.com/fatlard1993/minicraft) bench, can't trade, and a trade running when that starts is called off with everything handed back. Another mod says when through Pandorical
- **Inventory-full protection**: a trade won't complete if either player lacks the space to receive their side of the deal
- **`/trade accept <player>`** and **`/trade cancel`** commands for responding to and leaving trades, for everyone
- **`/server-trade <player> <item> [count] [<item> [count]] ...`** (operator-only, permission level 3): send a player a preset one-sided offer of up to 9 stacks (count 1 to 64, default 1), which they can accept or decline through the normal trade screen

## Learning It

Shift-right-clicking a person is the mod's only front door, and nothing in the game hints that it does anything. The one place the mod explains itself is chat, which only ever speaks after somebody already knew what to do.

With [block-tip](https://github.com/fatlard1993/block-tip) installed, looking at another player says it while you are looking at them: *"Sneak-click to trade"*, or *"Already trading"* when they are mid-trade and the click would only come back as an error.

## Pandorical

Player Trade goes on the server only, and **Pandorical is required there and on every player's client**: Pandorical draws the trade screen. A request between two players is not sent unless both have it; the one asking is told in chat which of them is missing it. A player without it who accepts a server trade is told the same.

## Development

Installing is in [DEVELOPMENT.md](DEVELOPMENT.md).

## License

MIT, see [LICENSE](LICENSE).
