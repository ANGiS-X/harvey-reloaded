# Harvey: services, shared commands and bot adapters

Status: draft, waiting for approval

Points marked **(call)** were not discussed. They are proposals to check while reading.

## Why

Harvey should run on Telegram as well as on Discord. Today `DiscordBot` (1,314 lines) mixes Discord code, command parsing, texts, money rules and database access. `TelegramBot` is a copy of parts of it that fell behind and is switched off. It books tips to an account named `t.null` and fails on `/bal`.

After this change, a rule or command is written once and works on both platforms.

## Goals

- Money rules, database access and chain code know nothing about Discord or Telegram.
- Commands and their texts are shared. A bot only translates between its platform and Harvey.
- Discord users notice no change, apart from the exceptions listed under "Behaviour that changes".
- Telegram starts with: help, deposit, withdraw, balance, tip, drop, history, ask, fees, swap, staking, terms.

## Non-goals

- Rain, welcome tips and admin commands on Telegram **(call)**. The structure must allow adding them later.
- Linking the Discord and Telegram accounts of a person, or tips between platforms.
- Running without Discord **(call)**. Telegram is optional, Discord stays required.
- Reviving, deleting or cleaning up the disabled chains (BTC, LTC, DOGE, ETH, BNB, Monero and their tokens).
- Spring, Gradle modules, a separate core process, or a new database.

## Must not happen

- A changed user ID, ticker, bot account or deposit memo. Balances and deposits hang on them.
- A payment that is reported as failed because only the message failed.
- A command that is executed twice because Telegram delivered it again.
- One big rewrite. Every step is releasable on its own.

## Approaches

| | Benefit | Cost |
|---|---|---|
| A. Services only | smallest change | every bot repeats parsing and texts, so they drift apart again |
| **B. Services and shared commands (chosen)** | a command is written once | needs a neutral message format |
| C. Separate core process with an API | independent deployments | too much for one server and an embedded database |

## Structure

One application, one process. Dependencies only point downwards.

```
harvey.Main              reads the settings and connects everything
harvey.discord           Discord adapter
harvey.telegram          Telegram adapter
        |
harvey.command           shared commands: arguments in, Message out
        |
harvey.service           money rules
        |
harvey, harvey.chain     Database, chains, Faq, Monitor, Message, Messenger
```

Existing classes such as `Database`, `Faq` and `Monitor` stay in `harvey`, to keep the diff small **(call)**. Methods and types that services need, such as `Drop` and `claimDrop`, become public.

A test scans the sources of the services, commands, `Database`, `SignumChain`, `SignumTestnetChain`, `SignumTokenChain` and `Notifier`'s replacement, and fails if one imports `net.dv8tion` or `org.telegram`.

### Message and Messenger

```java
record Message(String title, String text, List<Field> fields, String footer) {}

interface Messenger {
    /** Never throws. Completes with false if the user could not be reached. */
    CompletableFuture<Boolean> send(String user, Message message);
}
```

- Both adapters implement `Messenger`. A small router picks one by the user ID: `t.` means Telegram, everything else Discord. It replaces `Notifier`.
- `SignumChain` and `SignumTestnetChain` get the router instead of `JDA` and `TelegramBotInterface`.
- The router exists before the chains, because they start their timers in the constructor. Notices to a platform that is not configured are logged.
- Texts keep the markup they use today: `**bold**`, `` `code` ``, `[label](url)`, `<@user>`, `<t:seconds:style>` and commands as `!bal`. Discord shows it as is. The Telegram adapter translates it, so `faq.md` stays unchanged.

### Services

| Service | Responsible for |
|---|---|
| `WalletService` | balances with pending payments, deposit instructions, withdrawals, fees, history |
| `TippingService` | tip, rain, drop, welcome tip: limits, splitting, booking |
| `AdminService` | give, totals, excess, top users, dump |

- Results are typed, for example `BOOKED`, `NOT_ENOUGH_BALANCE`, `ABOVE_LIMIT`. The commands turn them into texts.
- Services receive user IDs and an operation ID. They never see a platform object.
- Rain receives the active users from the adapter, and only decides who gets how much.
- `TippingService` refuses an operation ID that is already booked.
- `Faq`, `Clef`, `TextModel`, `AskLimit`, `SwapInfo` and `StakingInfo` are already independent. The commands use them directly.

### Commands

```java
record Request(String user, String room, boolean isPrivate, String operationId,
               String command, List<String> args, String rawText, List<String> mentioned) {}

interface Reply {
    void here(Message message);
    CompletableFuture<Boolean> privately(Message message);
    void typing();
}
```

- Each command is a small class with its names, its help text and an `execute(Request, Reply)`. `!help` is built from this list.
- A platform registers the commands it supports, so help never shows one that does not work there.
- Rain and drop need more than a reply: past messages, buttons and editing. The adapters offer this as separate small interfaces. Both implement buttons and editing for drop, only Discord implements past messages for rain.
- Admin commands are registered only for Discord. The check for the admin and for a private chat stays as strict as today. `!bot` still runs a command as the bot account.

### Chains

- `Chain` gets `Message getDepositMessage(String user)`. The active chains return the text, and the command sends it.
- The method has a default that reports the coin as not available, so the disabled chains still compile. `showDepositMessage` and `TelegramBotInterface` stay only as long as those chains do.
- The bot account, which receives the fees, is passed in as `botId`. It stays the `botId` setting, or the ID of the Discord bot if that is empty.

## Telegram adapter

It replaces `TelegramBot` completely and is off unless `t.token` is set. `t.username` and `t.token` are added to `config-sample.properties`.

**Users.** The ID stays `t.<numeric id>`. A new table keeps the ID, the current username and the display name, updated with each message Harvey sees.

**Who gets a tip:**
1. The author of the message that is replied to.
2. A mention that carries the user ID, as Telegram sends for people without a username.
3. An `@name` that Harvey knows, ignoring case. Before booking, Harvey asks Telegram whether this ID is still in the group and still has this name.

If one receiver is unclear, nothing is booked and Harvey says who is missing. Bots cannot be tipped.

**Commands.** Both `/tip` and `/tip@HarveyBot` work. Commands for other bots are ignored.

**No double execution.** Harvey stores the update ID before it handles a command. After a crash, a command may be lost but never repeated. Commands older than 10 minutes are ignored **(call)**.

**Operation IDs** look like `t:CHAT:SECONDS:MESSAGE:tip`, so `History` still finds the kind and the date.

**Messages** use Telegram's HTML mode with everything escaped, because names with `_` break the Markdown mode. Texts above 4,096 characters are split between lines. If Telegram asks to slow down, sending waits and tries again.

**Drop** works as on Discord: a button below the message, one share per user, and the rest goes back after an hour.
- The answer to a click is a small popup that only this user sees. Users can claim without having pressed Start, because the share is only booked.
- The drop ID contains the chat, because Telegram counts messages per chat. The `drops` table gets a column for the operation ID. Today `Database` always builds it with `discord:`, and existing drops keep that form.
- Many clicks in a short time are shown with one edit every few seconds, to stay below Telegram's limits. The booking itself is immediate.
- The end is shown as a time in UTC, since the relative time of Discord does not exist here.
- Expired drops are closed by one shared timer, and the adapter of the platform updates the message.

**Private messages** need the user to press Start first. If one cannot be delivered, Harvey says so in the group and links to the private chat. Balances and deposit memos are never posted to a group instead.

**Monitoring.** A "Telegram connection" check is added if Telegram is on. A Telegram failure at the start is reported and does not stop Discord.

## Behaviour that changes on Discord

- Command names must match exactly, for example `!tip` or `!balance`. Today `!tipsy` also counts as `!tip` **(call)**.
- A deposit notice to a user who cannot be reached no longer interrupts the processing of the other deposits. Today an error there ends the whole run, which is tried again 30 seconds later.

## Steps

Each step is a pull request that can be released.

1. **Protect the money rules.** Tests for tip, rain, drop, welcome tip and withdrawal checks as they work today. A fixed test for deposit memos and the bot account.
2. **Free the chains.** `Message`, `Messenger` and the router. Active chains without Discord imports.
3. **Services.** `DiscordBot` calls them, texts stay where they are.
4. **Shared commands.** Move them in groups: information, wallet, tipping, admin. `DiscordBot` becomes the Discord adapter, and `harvey.Main` starts the application. The log line `Harvey ... is running` stays, because `deploy/harvey.sh` waits for it.
5. **Telegram.** The new adapter with all commands except drop.
6. **Drop on Telegram.** Then a test of everything in a private group with TSIGNA, before Telegram is announced and used with SIGNA.

## Tests

- Services: with a real H2 database in a temporary folder, like the present database tests.
- Commands: with a fake `Reply`, checking bookings and texts.
- Telegram: markup, splitting, receivers, repeated updates, names with `_`, and drops with simultaneous and repeated clicks, without a network.
- Discord: by hand on a test server after steps 2 to 4, since JDA is hard to fake.

## Left to the builder

Names and the exact signatures, how commands are grouped in files, the columns of the new table, and whether the Telegram library is updated from 5.1.1.
