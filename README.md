# Player Trade

<a href="https://fatlard1993.github.io/ender-index/mod/github/fatlard1993/player-trade"><img src="https://fatlard1993.github.io/ender-index/badge.svg" alt="Get it on ender index"></a>

Trade face to face without the risk of a drop-and-grab: both sides watch the offer build, and nothing changes hands until both accept.

![The trade screen with Ann: iron, emeralds and books on your side, diamonds, golden apples and a saddle on hers, her side marked ready above the Accept button](screenshots/trade.jpg)

Shift-right-click another player to send a trade request; once accepted, both players get a synced trade screen where they can offer items, see the other side's offer update live, and both must accept before anything actually changes hands.

## Good to know

- **Nothing changes hands until both accept**, and any change to either offer takes both acceptances back.
- **Leaving gives everything back**: closing the screen, disconnecting, dying, or cancelling returns all offered items to their owner.
- **A trade won't complete** if either player lacks the space to receive their side of the deal.
- **`/trade accept <player>`** and **`/trade cancel`** are there for everyone.

## Learn more

- [Trading](docs/trading.md): requests and how long they wait, the trade screen, acceptance, the caps on requests, cancelling, and server trades.
- [Golems, NPCs and guides](docs/golems-npcs-and-guides.md): how copper golems, NPCs and PvP Dimensions guides give and trade through the same screen.

## Learning it

Shift-right-clicking a person is the mod's only front door, and nothing in the game hints that it does anything. The one place the mod explains itself is chat, which only ever speaks after somebody already knew what to do.

With [Block Tip](https://github.com/fatlard1993/block-tip) installed, looking at another player says it while you are looking at them: *"Sneak-click to trade"*, or *"Already trading"* when they are mid-trade and the click would only come back as an error.

## For server owners

### Pandorical

Player Trade goes on the server only, beside [Fabric API](https://modrinth.com/mod/fabric-api), and **[Pandorical](https://github.com/fatlard1993/pandorical) is required there and on every player's client**: a server running it turns away a Java game without it. Pandorical draws the trade screen and the notice tray a request waits in. A request between two players is not sent unless both have it; the one asking is told in chat which of them is missing it. A player without it who accepts a server trade is told the same.

### Server trades

**`/server-trade <player> <item> [count] [<item> [count]] ...`** (operator-only, permission level 3): send a player a preset one-sided offer of up to 9 stacks (count 1 to 64, default 1), which they can accept or decline through the normal trade screen.

### Development

Installing is in [DEVELOPMENT.md](DEVELOPMENT.md).

### License

MIT, see [LICENSE](LICENSE).
