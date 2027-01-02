# Trading

## What it does

- **Player-to-player trading**: shift-right-click another player to send a trade request; it waits in their notice tray for thirty seconds with Accept and Decline on it, and the one who asked is told if it is declined
- **Shift-clicking back accepts**: offering a trade to somebody who has just offered you one starts the trade and clears their request, rather than sending a second one. Two people reaching for each other at once is the ordinary way this happens, and both waiting on an offer the other already made is nobody's idea of a handshake
- **Synced trade screen**: nine slots for what you give and nine showing what the other player offers, updated live as slots change
- **Mutual acceptance required**: items only change hands once both sides accept; pressing Accept again takes it back, and any change to either offer takes both acceptances back
- **Request spam is capped**: a request already standing at somebody cannot be re-sent at them, and there is a three-second pause between asking different people. Shift-click is a gesture people repeat without meaning to
- **Cancel asks first**: with anything in the trade from either side, the first press of Cancel turns it to "Sure?" and the second calls the trade off. Adding or taking out an item, or pressing Accept, puts it back. Refusing a gift from an operator, a golem or an NPC takes one press
- **Safe cancellation**: closing the screen, disconnecting, dying, or explicitly cancelling returns all offered items to their owner. A player who dies mid-trade gets theirs back in time for it to drop with everything else they carried, or stay with them under keepInventory
- **Nothing on loan changes hands**: a player whose things are not their own right now, such as a builder at a [Minicraft](https://github.com/fatlard1993/minicraft) bench, can't trade, and a trade running when that starts is called off with everything handed back. Two on the same loan can trade with each other: two players in one [PvP Dimensions](https://github.com/fatlard1993/pvp-dimensions) arena trade their kits freely, though neither can trade with anyone outside it
- **Inventory-full protection**: a trade won't complete if either player lacks the space to receive their side of the deal
- **`/trade accept <player>`** and **`/trade cancel`** commands for responding to and leaving trades, for everyone
- **Server trades**: an operator can push a one-sided offer of up to nine stacks at a player, who accepts or declines it on the same screen
