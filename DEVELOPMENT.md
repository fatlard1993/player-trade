# Player Trade - Development Guide

For what the mod is and how it plays, see [README.md](README.md).

## Installation

Install server-side alongside its declared dependencies (see `fabric.mod.json`); connecting clients need only Pandorical. Version targets live in `gradle.properties` (Minecraft, loader, Fabric API) and `fabric.mod.json` (Java).

## How it is built

The trade screen is laid out in `screen/TradeScreen.java` and driven from the server through Pandorical's `screens()` API: nine offer slots, nine display slots refreshed from the other side's live offer, and the accept and cancel buttons. Whether a player's things are on loan comes from `PandoricalApi.loans()`, and the clickable request prompt goes out through `notices()`. Sessions and requests live in `trade/TradeManager.java`.
