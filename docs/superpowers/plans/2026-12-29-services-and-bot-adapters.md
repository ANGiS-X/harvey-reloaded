# Services, Shared Commands and Bot Adapters Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Write every rule and command of Harvey once, keep Discord working as it does today, and bring Harvey to Telegram including `/drop`.

**Architecture:** Services hold the money rules, shared commands turn a `Request` into a `Message`, and thin Discord and Telegram adapters translate for their platform. Chains notify users through a `Messenger` and know no platform. One process, one H2 database.

**Tech Stack:** Java 21, Gradle, JDA 4.4.0_352, telegrambots 5.1.1, H2 1.3.148, JUnit 5.11.4. No new dependencies.

**Spec:** `docs/superpowers/specs/2026-12-29-services-and-bot-adapters-design.md`

## Global Constraints

- User IDs never change: Discord is the plain number, Telegram is `t.<numeric id>`. Tickers and deposit memos never change either.
- The account for fees stays the setting `botId`, or the ID of the Discord bot if that is empty.
- Discord texts stay as they are, except where a task says otherwise.
- A failed message must never make a booking look failed. `Messenger.send` never throws.
- Discord is required. Telegram is off unless `t.token` is set.
- The disabled chains (Bitcoin, Litecoin, Dogecoin, Ethereum, Binance, Monero and their tokens) are not cleaned up. They only have to compile.
- The log line `Harvey <version> is running` stays, `deploy/harvey.sh` waits for it.
- Code style of the repository: tabs, `if(`, short Javadoc only where it helps.
- Never start this code with the production `config.properties` or `db/`. Two running Harveys credit each deposit twice.

## Review Focus

1. Telegram delivers a command again after a crash: it is not executed twice (Task 11).
2. A welcome tip has the same operation ID for every user of a server: the second new user still gets one (Task 4).
3. Telegram picks new update numbers after a quiet week, possibly lower ones: Harvey still answers (Task 11).
4. A username moved to another person: nothing is booked, instead of paying the wrong one (Task 10).
5. Names and texts with `_`, `<`, `&` or `*`: the Telegram message is still delivered (Task 9).

## Releases

| Pull request | Branch | Tasks |
|---|---|---|
| 1 | `refactor/messenger` | 1 to 3 |
| 2 | `refactor/services` | 4 and 5 |
| 3 | `refactor/commands` | 6 to 8 |
| 4 | `feat/telegram` | 9 to 11 |
| 5 | `feat/telegram-drop` | 12 |

Start from the updated `origin/main`. The local `main` is behind by the license commits.

**Difference to step 1 of the spec:** today's rules for tip, rain and welcome tip sit inside Discord event handlers and cannot be tested there. Task 2 pins memos and accounts first. The tests for the other rules come with the services in Tasks 4 and 5, using the limits and order of today's code.

## Files

| Path under `src/main/java/harvey/` | Responsibility |
|---|---|
| `Message.java`, `Messenger.java`, `MessageRouter.java` | neutral messages and their delivery |
| `Main.java` | settings, wiring, timers, start |
| `service/TippingService.java`, `WalletService.java`, `AdminService.java` | money rules |
| `command/Command.java`, `Commands.java`, `Request.java`, `Reply.java`, `PlatformInfo.java` | command framework |
| `command/InfoCommands.java`, `WalletCommands.java`, `TippingCommands.java`, `AdminCommands.java` | the commands |
| `command/Drops.java`, `DropBoard.java`, `ActiveUsers.java` | drop with buttons, and rain |
| `discord/DiscordBot.java`, `DiscordMessenger.java`, `DiscordReply.java`, `DiscordDropBoard.java` | Discord adapter |
| `telegram/TelegramApi.java`, `TelegramBot.java`, `TelegramUpdates.java`, `TelegramMarkup.java`, `TelegramMessenger.java`, `TelegramReply.java`, `TipReceivers.java`, `TelegramDropBoard.java` | Telegram adapter |

---

### Task 1: Make the tests green again

Commit `95dc57b` removed the topic `oldcoins` on purpose, but two tests in `FaqTest` still expect it.

**Files:** Modify `src/test/java/harvey/FaqTest.java`, `src/test/java/harvey/FaqComparison.java`

- [ ] **Step 1:** Run `./gradlew test --tests 'harvey.FaqTest'`. Expected: `topicsAboutMoneyAreNeverRewritten` and `everyAnswerFitsIntoAMessage` fail.
- [ ] **Step 2:** Remove `oldcoins` from both topic lists, and every example that starts with `"oldcoins: `, in both files. Do not touch `faq.md`.
- [ ] **Step 3:** Run `./gradlew test`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 4:** Commit: `Remove the topic oldcoins from the tests too`

### Task 2: Message, Messenger and router

**Files:**
- Create: `Message.java`, `Messenger.java`, `MessageRouter.java`, `discord/DiscordMessenger.java`
- Test: `src/test/java/harvey/MessageRouterTest.java`, `src/test/java/harvey/chain/DepositMemoTest.java`

**Interfaces, produced:**

```java
public record Message(String title, String text, List<Field> fields, String footer) {
	public record Field(String name, String text, boolean inline) {}
	public static Message text(String text);               // title and footer null, no fields
	public static Message of(String title, String text);
	public Message withField(String name, String text, boolean inline); // returns a copy
	public Message withFooter(String footer);              // returns a copy
	public boolean isPlain();                              // only a text
}
public interface Messenger {
	/** Never throws. Completes with false if the user could not be reached. */
	CompletableFuture<Boolean> send(String user, Message message);
}
public class MessageRouter implements Messenger {
	public static final String TELEGRAM_PREFIX = "t.";
	/** @param telegram null if Telegram is off */
	public MessageRouter(Messenger discord, Messenger telegram);
}
public class DiscordMessenger implements Messenger {
	public DiscordMessenger(JDA jda);
	public static MessageEmbed toEmbed(Message message);
}
```

- [ ] **Step 1: Pin the memos** in `DepositMemoTest`, still with today's constructors. Use a `Database` in a `@TempDir`, `jda` null, no node, `SIGNUM.passphrase=one` and `SIGNUM_TESTNET.passphrase=two`. Call `showDepositMessage(user, new String[0])` with a fake `TelegramBotInterface` that accepts every user, then assert:

```java
assertEquals("6a6a00b9fa73b805bc6339aa76d479ad", db.getAddress("111", "SIGNUM"));
assertEquals("2b4c6f820c069301f597bc08262e52e5", db.getAddress("t.111", "SIGNUM"));
assertEquals("6b86b877fe066c568ed4fc0fb86afe15", db.getAddress("111", "TSIGNA"));
```

- [ ] **Step 2:** Run `./gradlew test --tests 'harvey.chain.DepositMemoTest'`. Expected: PASS, since this is today's behaviour.
- [ ] **Step 3: Write the failing router tests:**
  - `sendsByThePrefixOfTheUser`: `"111"` reaches only the Discord fake, `"t.111"` only the Telegram fake.
  - `answersFalseWithoutTelegram`: `new MessageRouter(discord, null).send("t.1", m).join()` is `false`, and the Discord fake got nothing.
  - `neverThrows`: with a messenger that throws, and one that returns a failed future, `send(...).join()` is `false`.
- [ ] **Step 4:** Implement the types. `DiscordMessenger` takes over the logic of `Notifier`: no message to the own ID, `retrieveUserById`, then an embed. It must not block the caller, so use `queue`, not `complete`.
- [ ] **Step 5:** Run both test classes. Expected: PASS.
- [ ] **Step 6:** Commit: `Add neutral messages and a router for the platforms`

### Task 3: Chains without Discord

**Files:**
- Modify: `Chain.java`, `chain/SignumChain.java`, `chain/SignumTestnetChain.java`, `chain/SignumTokenChain.java`, `chain/SignumWithdrawals.java`, `DiscordBot.java`
- Delete: `Notifier.java`, `telegram/TelegramBot.java` (the disabled old bot, replaced in Task 11)
- Test: create `src/test/java/harvey/LayerTest.java`; adapt `DepositMemoTest`, `SignumWithdrawalsTest`, `UnmatchedDepositsTest`, `SignumTestnetChainTest`

**Interfaces, consumed:** `Message`, `Messenger`, `MessageRouter` from Task 2.

**Interfaces, produced:**

```java
// Chain
default Message getDepositMessage(String user) throws Exception;   // throws "<ticker> is not available"
default void showDepositMessage(String user, String[] args);       // throws UnsupportedOperationException, only for disabled chains
// constructors
public SignumChain(Properties conf, Database db, Messenger messenger, String botId, Consumer<String> operator) throws Exception;
public SignumTestnetChain(SignumChain mainnet, Properties conf, Database db, Messenger messenger, String botId);
SignumWithdrawals(Database db, String chain, List<Node> nodes, Messenger messenger);
// DiscordBot, moves to Main in Task 8
static String getBotId(Properties conf, Supplier<String> discordId);
```

- [ ] **Step 1: Write the failing tests.**
  - `LayerTest.coreKnowsNoPlatform` reads the sources of `SignumChain`, `SignumTestnetChain`, `SignumTokenChain`, `SignumWithdrawals`, `Database`, `Message`, `Messenger`, `MessageRouter` and every file in `service/` and `command/` that exists. None may contain `net.dv8tion` or `org.telegram`.
  - `DepositMemoTest` now calls `getDepositMessage`. The three memos stay the same, and the text must contain the memo.
  - `usesTheConfiguredBotAccount`: `getBotId` returns `"5"` for `botId=5`, and the Discord ID if the setting is missing or empty.
- [ ] **Step 2:** Run them. Expected: they do not compile, or `LayerTest` fails.
- [ ] **Step 3: Implement.**
  - `getDepositMessage` keeps today's title, text and footer. Errors are thrown instead of swallowed.
  - Deposit notices in both `run()` methods go through `messenger.send`. This also ends the abort of the whole run when a user cannot be reached.
  - `SignumWithdrawals.Messenger` is replaced by `harvey.Messenger`. The redirect of refund users to the operator stays.
  - In `DiscordBot`, `!deposit` sends the returned message with the router. Remove `tbot`.
  - `TelegramBotInterface` stays, because the disabled chains use it.
- [ ] **Step 4:** Run `./gradlew test shadowJar`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5: Check by hand** with a test bot, a test database and testnet: `!deposit TSIGNA`, a deposit (two notices), `!withdraw`, `!bal`.
- [ ] **Step 6:** Commit: `Let the chains send messages without knowing Discord`

### Task 4: TippingService

**Files:**
- Create: `service/TippingService.java`
- Modify: `Drop.java`, `Database.java` (`Drop`, `Drop.Claim`, `getDrop`, `claimDrop` become public), `DiscordBot.java`
- Test: `src/test/java/harvey/service/TippingServiceTest.java`

**Interfaces, produced:**

```java
public class TippingService {
	public static final int MAX_DROP_SHARES = 50;
	public static final long DROP_MILLIS = 60 * 60_000;
	public enum Status { BOOKED, INVALID_AMOUNT, ABOVE_LIMIT, NO_RECEIVERS, TOO_SMALL, NOT_ENOUGH_BALANCE, ALREADY_BOOKED, ALREADY_KNOWN, OFF }
	public record Result(Status status, long amountEach, long total, List<String> receivers) {}

	public TippingService(Database db, Chain signum, String botId, long welcomeTip);
	public Result tip(String sender, Chain chain, long amountEach, Collection<String> receivers, String operationId) throws Exception;
	public Result rain(String sender, Chain chain, long total, Collection<String> activeUsers, String operationId) throws Exception;
	public Result welcome(String user, String operationId) throws Exception;
	/** Amount, limit and balance, before the active users are searched */
	public Status checkRain(String sender, Chain chain, long total) throws Exception;
	public Result startDrop(String id, String channel, String sender, Chain chain, long total, int shares, long now) throws Exception;
	public Drop.Claim claimDrop(String id, String user, long now) throws Exception;
	public Drop getDrop(String id) throws Exception;
	public void setDropMessage(String id, String message) throws Exception;
	public boolean closeDrop(String id) throws Exception;
	public List<Drop> closeExpiredDrops(long now) throws Exception;
}
```

- [ ] **Step 1: Write the failing tests** with a real `Database` and a small fake `Chain` (ticker `TRT`, maximum tip 1000). Alice has 100.
  - `tipPaysEachReceiver`: 30 to Bob and Carol is `BOOKED`, balances are 40, 30, 30.
  - `tipPaysNobodyTwice`: receivers `[bob, bob]` get 30 in total.
  - `tipToOneselfIsAllowed`, as today: `BOOKED`, the balance stays 100.
  - `tipRefusals`: 0 is `INVALID_AMOUNT`, 1001 is `ABOVE_LIMIT`, no receivers is `NO_RECEIVERS`, 51 for two is `NOT_ENOUGH_BALANCE`. The balance stays 100 each time.
  - `sameOperationIsBookedOnce`: the second call with the same ID is `ALREADY_BOOKED`, Bob has 30.
  - `rainSplitsAndKeepsTheRest`: 100 for Alice, Bob, Carol and Dave gives 33 each to the three others. Alice keeps 1 and gets no share.
  - `rainRefusals`: only Alice active is `NO_RECEIVERS`, 2 for three users is `TOO_SMALL`.
  - `welcomeTipForEveryNewUser`: Bob and Carol both get `BOOKED` with the **same** ID `discord:9:0:welc`. Bob again is `ALREADY_KNOWN`. An empty bot account is `NOT_ENOUGH_BALANCE`, and a welcome tip of 0 is `OFF`.
  - `dropKeepsTheRest`: 100 for 3 shares takes 99. 51 shares is `INVALID_AMOUNT`, 2 for 3 shares is `TOO_SMALL`.
  - `expiredDropGoesBack`: after one claim, `closeExpiredDrops(now + DROP_MILLIS)` returns this drop, Alice has 67 and Bob 33.
- [ ] **Step 2:** Run `./gradlew test --tests 'harvey.service.TippingServiceTest'`. Expected: does not compile.
- [ ] **Step 3: Implement.** The order of checks is the order of today's code in `DiscordBot`. `welcome` must not check for `ALREADY_BOOKED`, because all users of a server share the operation ID; it uses `db.hasRecord`. Check and booking run in `synchronized` methods.
- [ ] **Step 4:** Use the service in `DiscordBot` for `!tip`, `!rain`, `!drop`, the button, the expiry timer and the welcome tip. Texts stay the same.
- [ ] **Step 5:** Run `./gradlew test`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 6:** Commit: `Move the rules for tips, rain, drops and welcome tips into a service`

### Task 5: WalletService and AdminService

**Files:**
- Create: `service/WalletService.java`, `service/AdminService.java`
- Modify: `History.java` (public), `DiscordBot.java`
- Test: `src/test/java/harvey/service/WalletServiceTest.java`, `AdminServiceTest.java`

**Interfaces, produced:**

```java
public class WalletService {
	public record Balance(Chain chain, long amount, List<String> pending) {}
	public WalletService(Database db, Map<String, Chain> chains, int withdrawFee);
	public Collection<Chain> getChains();
	public Chain findChain(String name);                    // null if unknown, SIGNA and BURST mean SIGNUM
	public long parseAmount(Chain chain, String amount);    // 0 if it is not a positive number
	public List<Balance> getBalances(String user) throws Exception;  // only with an amount or something pending
	public List<String> getHistory(String user, int limit) throws Exception;
	public void withdraw(String user, Chain chain, String address, String amount) throws Exception; // "0" or null means everything
	public String formatAmount(String ticker, long amount); // null if the coin is unknown
	public float getWithdrawFeePercent();
}
public class AdminService {
	public record UserBalance(Chain chain, long balance, long fromHistory) {}
	public AdminService(Database db, WalletService wallet, String botId, Path databaseFolder);
	public void give(String user, Chain chain, long delta, String operationId) throws Exception; // delta may be negative
	public List<UserBalance> getUserBalances(String user) throws Exception;
	public Map<Chain, Long> getTotals() throws Exception;
	public Map<Chain, Long> getExcess() throws Exception;
	public Map<Chain, Long> fixExcess(String operationId) throws Exception;
	public Map<String, Long> getTopUsers(String ticker, int count) throws Exception; // highest first
	public Path dump() throws Exception;
}
```

- [ ] **Step 1: Write the failing tests.**
  - `WalletServiceTest`: `findChain` for `signa`, `BURST`, `trt` and `nope`; `parseAmount` for `"abc"`, `"-1"`, `"0"` is 0; balances leave out empty coins but show one with only a pending deposit; `withdraw` passes `null` for `"0"` and the fee 5 for `withdrawFee=5`; the percentage is 0.5.
  - `AdminServiceTest`: `give` of -30 lowers the balance and the history alike; the excess is wallet minus users; after `fixExcess` the excess is 0 and the difference is on the bot account; `getTopUsers` returns the highest first and respects the count.
- [ ] **Step 2:** Run both. Expected: does not compile.
- [ ] **Step 3:** Implement, and use them in `DiscordBot`. `give` and `fixExcess` book with `db.book` instead of two separate calls. It refuses a balance below zero, which `!give` allowed until now. That is intended.
- [ ] **Step 4:** Run `./gradlew test shadowJar`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5:** Commit: `Move wallet and admin functions into services`

### Task 6: Command framework and information commands

**Files:**
- Create: `command/Command.java`, `Commands.java`, `Request.java`, `Reply.java`, `PlatformInfo.java`, `InfoCommands.java`, `discord/DiscordReply.java`
- Modify: `Faq.java`, `Clef.java`, `TextModel.java`, `AskLimit.java` (public where needed), `DiscordBot.java`
- Test: `src/test/java/harvey/command/CommandsTest.java`, `InfoCommandsTest.java`, `FakeReply.java`

**Interfaces, produced:**

```java
/** @param community the server on Discord, the group on Telegram
 *  @param rawText everything after the command, mentions as <@id>
 *  @param mentioned user IDs, @param unclear mentions that could not be assigned */
public record Request(String user, String community, String room, boolean isPrivate, boolean isAdmin, String messageId,
		String operationPrefix, String command, List<String> args, String rawText, List<String> mentioned, List<String> unclear) {
	public String operationId(String kind);      // operationPrefix + ":" + kind
	public String mention();                     // <@user>
}
public interface Reply {
	void here(Message message);
	CompletableFuture<Boolean> privately(Message message);
	void typing();
	default void file(Path file) { throw new UnsupportedOperationException(); }
}
public interface Command {
	record Help(String syntax, String text, boolean inline) {}
	List<String> names();                        // without prefix, the first one is the main name
	Help help();                                 // null to hide it
	default boolean isAdminOnly() { return false; }
	void execute(Request request, Reply reply) throws Exception;
}
/** @param needsStart true if users must open the private chat first
 *  @param privateHint how to make private messages possible */
public record PlatformInfo(String name, String botName, String inviteLink, boolean needsStart, String privateHint) {}
public class Commands {
	public Commands(List<Command> commands);     // adds help itself, refuses a name used twice
	public boolean handle(Request request, Reply reply) throws Exception; // false if unknown
	public Set<String> getNames();
}
public class InfoCommands {
	public static List<Command> create(PlatformInfo platform, WalletService wallet, SwapInfo swap, StakingInfo staking,
			Faq faq, Clef clef, TextModel textModel, AskLimit askLimit); // fees, terms, swap, staking, ask; invite only with a link
}
```

- [ ] **Step 1: Write the failing tests.**
  - `CommandsTest`: finds a command by each of its names, ignoring case; `tipsy` is unknown; help lists only registered commands and shows admin commands only to the admin in a private chat; help goes to the private chat, and `help here` to the room; an admin command from others answers `yeah, right` and does not run; two commands with the same name throw `IllegalArgumentException`.
  - `InfoCommandsTest`: `fees` contains each coin and `0.5%`; `terms` contains the bot name, and mentions Cloudflare only with `clef`; there is no `invite` without a link; `ask` above the limit uses the local search and shows the field `Daily limit`; `ask` with `<@111>` in the text passes `someone` on.
- [ ] **Step 2:** Run `./gradlew test --tests 'harvey.command.*'`. Expected: does not compile.
- [ ] **Step 3: Implement.** Move the texts from `DiscordBot` unchanged. In the terms, "discord account" and the bot name come from `PlatformInfo`. `Faq.getQuestion` is replaced by `Faq.withoutMentions(rawText).trim()`; move its tests.
- [ ] **Step 4:** In `DiscordBot`, build a `Request` and ask `Commands` first. Commands that are not moved yet still run through the old code.
  - `operationPrefix` is `discord:<channel>:<message>`. `!bot ` is removed first, and the user becomes the bot account while the check for the admin uses the real author.
  - `args` come from the displayed content and `rawText` from the raw content, as today.
  - `DiscordReply` sends a plain message for `isPlain()`, otherwise an embed.
  - An exception is logged, reported to the monitor and sent to the admin, as today.
- [ ] **Step 5:** Run `./gradlew test`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 6:** Commit: `Add shared commands, starting with the information`

### Task 7: Wallet commands

**Files:**
- Create: `command/WalletCommands.java`
- Modify: `DiscordBot.java`
- Test: `src/test/java/harvey/command/WalletCommandsTest.java`

**Interfaces:** consumes `WalletService`, `Command`, `Reply`, `PlatformInfo`. Produces `WalletCommands.create(PlatformInfo, WalletService)` with `bal` (also `balance`), `deposit`, `history`, `withdraw`.

- [ ] **Step 1: Write the failing tests.**
  - In a room, balance, deposit and history go to the private chat. The room only gets a notice without amounts, addresses or memos.
  - If the private message fails, the room gets `PlatformInfo.privateHint` and still none of the content.
  - `bal here` answers in the room.
  - `withdraw` without an address shows the example. An error of the chain is shown with the mention of the user. In a room the answer is `I'll DM you the withdraw details.`, followed by the hint if `needsStart` is true.
  - An unknown ticker answers `invalid ticker`.
- [ ] **Step 2:** Run `./gradlew test --tests 'harvey.command.WalletCommandsTest'`. Expected: does not compile.
- [ ] **Step 3:** Implement, register for Discord and delete the old code. The Discord hint is `Please allow direct messages from members of this server, then try again.`
- [ ] **Step 4:** Run `./gradlew test`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5:** Commit: `Move the wallet commands to the shared commands`

### Task 8: Tipping and admin commands, new Main

**Files:**
- Create: `command/TippingCommands.java`, `AdminCommands.java`, `Drops.java`, `DropBoard.java`, `ActiveUsers.java`, `discord/DiscordDropBoard.java`, `Main.java`
- Move: `DiscordBot.java` to `discord/DiscordBot.java`
- Modify: `build.gradle` (`mainClass = 'harvey.Main'`), `HealthChecks.java`, `chain/SignumChain.java` and `chain/SignumTestnetChain.java` (use `Main.CONFIG_FILE`)
- Test: `src/test/java/harvey/command/TippingCommandsTest.java`, `DropsTest.java`, `AdminCommandsTest.java`

**Interfaces, produced:**

```java
public interface ActiveUsers {
	/** Users that wrote one of the latest messages and still exist, without bots */
	List<String> find(String room, int messages) throws Exception;
}
public interface DropBoard {
	/** Completes with the ID of the message with the button */
	CompletableFuture<String> show(Drop drop, Message message);
	/** Without the button if the drop is over */
	void update(Drop drop, Message message);
}
public class Drops {
	public static final String BUTTON = "drop:";
	public Drops(TippingService tipping, WalletService wallet, LongSupplier clock);
	/** @param idPrefix drops whose ID starts with it are shown here, the longest match wins; "" for Discord */
	public void addBoard(String idPrefix, DropBoard board);
	public TippingService.Result start(String id, String channel, String sender, Chain chain, long total, int shares) throws Exception;
	public String click(String dropId, String user, String messageId); // the private answer, never throws
	public void closeExpired();                                        // never throws
}
TippingCommands.create(TippingService, WalletService, Drops, ActiveUsers activeUsers /* null: no rain */, LongSupplier clock)
AdminCommands.create(AdminService, WalletService, Runnable shutdown, Function<String, String> userNames)
```

- [ ] **Step 1: Write the failing tests.**
  - Tip: in a private chat it is refused; without mentions and fewer than three arguments it shows the example; with an entry in `unclear` nothing is booked and the answer names it; a success mentions each receiver.
  - Rain: 0 and 1001 messages are refused; a second rain in the same community within 60 seconds is refused; it is not registered without `ActiveUsers`.
  - Drop: if `show` fails, the coins are back at once; a click before the message ID is known stores it; the four answers of `click` match today's texts; `closeExpired` updates the right board for `t:1:2` and `175928847299117063`.
  - Admin: `give` accepts a negative amount; `excessfix` books on the bot account; `dump` calls `reply.file`; `shutdown` runs its `Runnable`.
- [ ] **Step 2:** Run `./gradlew test --tests 'harvey.command.*'`. Expected: does not compile.
- [ ] **Step 3:** Implement and delete the old code, including the parts that are commented out. `DiscordBot` keeps only events, building requests, the welcome message and starting JDA. `Main` does the wiring in this order: monitor, database, JDA, router, chains, services, commands, health checks, timers, log line. As today, a failed start ends the process with exit code 1.
- [ ] **Step 4:** Commands can arrive before the wiring is done. `DiscordBot` ignores events until `Main` calls `setCommands(Commands)`.
- [ ] **Step 5:** Run `./gradlew test shadowJar && unzip -p build/libs/harvey.jar META-INF/MANIFEST.MF`. Expected: `BUILD SUCCESSFUL` and `Main-Class: harvey.Main`.
- [ ] **Step 6: Check by hand** on a Discord test server: every command in `!help`, a drop with two users and one that expires, rain, a welcome tip, `!bot !bal`, and an admin command from a normal user.
- [ ] **Step 7:** Commit: `Turn the Discord bot into an adapter`

### Task 9: Telegram texts

**Files:** Create `telegram/TelegramMarkup.java`; test `src/test/java/harvey/telegram/TelegramMarkupTest.java`

**Interfaces, produced:**

```java
class TelegramMarkup {
	static final int MAX_LENGTH = 4096;
	/** @param names display name for a user like t.123, null if unknown */
	TelegramMarkup(Set<String> commands, Function<String, String> names);
	String toHtml(String text);
	List<String> render(Message message);   // HTML, each part at most MAX_LENGTH
}
```

- [ ] **Step 1: Write the failing tests:**

```java
assertEquals("<b>5 TRT</b> &amp; <code>a_b*c</code>", html("**5 TRT** & `a_b*c`"));
assertEquals("<a href=\"https://x.io/?a=1&amp;b=2\">x_y</a>", html("[x_y](https://x.io/?a=1&b=2)"));
assertEquals("Hello! Use /bal", html("Hello! Use !bal"));
assertEquals("<code>/tip 10 TRT @bob</code>", html("`!tip 10 TRT @bob`"));
assertEquals("wow !nothing", html("wow !nothing"));
assertEquals("<a href=\"tg://user?id=123\">A &lt;b&gt; _c_</a>", html("<@t.123>"));   // name is "A <b> _c_"
assertEquals("a Discord user", html("<@111>"));
assertEquals("30 April 2016", html("<t:1462015105:d>"));
assertEquals("30 April 2016, 11:18 UTC", html("<t:1462015105:R>"));
assertEquals("https://signum.network/exchanges", html("<https://signum.network/exchanges>"));
assertEquals("2 ** 3 &lt; 9", html("2 ** 3 < 9"));
```

  Also: an unknown name becomes `someone`; `render` puts the title in bold, then the text, the fields and the footer in italics; 200 lines of 100 characters give several parts, each within the limit and with balanced tags; one line of 10,000 characters is split too.
- [ ] **Step 2:** Run `./gradlew test --tests 'harvey.telegram.TelegramMarkupTest'`. Expected: does not compile.
- [ ] **Step 3:** Implement. One regular expression finds code, links, bold, mentions, times and commands from left to right. Everything between is escaped (`&`, `<`, `>`, and `"` in attributes). Convert line by line, so that a split never cuts a tag. A line that is too long is cut in the source before it is converted.
- [ ] **Step 4:** Run the test. Expected: PASS.
- [ ] **Step 5:** Commit: `Translate messages for Telegram`

### Task 10: Telegram users and receivers of a tip

**Files:**
- Create: `telegram/TipReceivers.java`
- Modify: `Database.java`
- Test: `src/test/java/harvey/telegram/TipReceiversTest.java`, `src/test/java/harvey/DatabaseTelegramTest.java`

**Interfaces, produced:**

```java
// Database, table telegramusers (id VARCHAR(64) PRIMARY KEY, username VARCHAR(64), name VARCHAR(256))
public synchronized void setTelegramUser(String id, String username, String name) throws Exception; // username may be null
public synchronized String findTelegramUser(String username) throws SQLException;   // ignores case, null if unknown
public synchronized String getTelegramName(String id) throws SQLException;

class TipReceivers {
	interface Members {
		/** @return the current username, empty if there is none, null if not in this chat */
		String getUsername(long chat, long user) throws Exception;
	}
	record Result(List<String> users, List<String> unclear) {}
	TipReceivers(Database db, Members members);
	Result find(org.telegram.telegrambots.meta.api.objects.Message message);
}
```

- [ ] **Step 1: Write the failing tests.** All user IDs are in the form `t.123`.
  - Database: a name is found in any case; if Bob takes over the username of Alice, only Bob has it; a user without a username keeps a display name.
  - `replyIsEnough`: a reply without mentions gives its author.
  - `mentionsWinOverTheReply`: with mentions, the author of the replied message gets nothing.
  - `mentionWithoutUsername`: an entity `text_mention` uses its user directly.
  - `knownName`: `@Bob` is found as `bob` if `Members` confirms it.
  - `nameMovedToSomebodyElse`: `Members` returns another username or null, so `@bob` is unclear.
  - `telegramCannotBeAsked`: `Members` throws, so `@bob` is unclear.
  - `neverBotsOrChannels`: bots, and the sender 777000 that Telegram uses for channel posts, are unclear.
- [ ] **Step 2:** Run both test classes. Expected: does not compile.
- [ ] **Step 3:** Implement. Do not use the old entries `t.<name>` in the table `misc`, they may be outdated.
- [ ] **Step 4:** Run both. Expected: PASS.
- [ ] **Step 5:** Commit: `Find the receivers of a tip on Telegram`

### Task 11: Telegram adapter

**Files:**
- Create: `telegram/TelegramApi.java`, `TelegramBot.java`, `TelegramUpdates.java`, `TelegramMessenger.java`, `TelegramReply.java`
- Modify: `Main.java`, `HealthChecks.java`, `config-sample.properties`, `README.md`
- Test: `src/test/java/harvey/telegram/TelegramUpdatesTest.java`, `TelegramMessengerTest.java`, `src/test/java/harvey/HistoryTest.java`

**Interfaces, consumed:** `Commands`, `Request`, `Reply`, `PlatformInfo`, `TelegramMarkup`, `TipReceivers`, `MessageRouter`.

**Interfaces, produced:**

```java
/** The few calls we need, so that tests work without a network */
interface TelegramApi {
	int send(String chat, String html, String buttonText, String buttonData) throws TelegramApiException; // no button if null
	void edit(String chat, int message, String html, String buttonText, String buttonData) throws TelegramApiException;
	void answerClick(String clickId, String text) throws TelegramApiException;
	void typing(String chat) throws TelegramApiException;
	String getUsername(long chat, long user) throws TelegramApiException;
	void ping() throws TelegramApiException;                 // getMe
}
class TelegramUpdates {
	TelegramUpdates(Database db, TelegramApi api, Commands commands, TipReceivers receivers, String botName,
			BiConsumer<String, Exception> errors, Supplier<Instant> clock);
	void handle(Update update);                              // never throws
}
class TelegramMessenger implements Messenger {
	TelegramMessenger(TelegramApi api, TelegramMarkup markup, ScheduledExecutorService sender);
	CompletableFuture<Integer> sendTo(String chat, Message message, String buttonText, String buttonData);
}
public class TelegramBot {
	/** @return null if t.token is not set */
	public static TelegramBot create(Properties conf, Database db);
	public Messenger getMessenger();
	public void start(Commands commands, BiConsumer<String, Exception> errors) throws Exception;
	public String findConnectionProblem();                   // null if all is fine
}
```

- [ ] **Step 1: Write the failing tests** for `TelegramUpdates`:
  - `/bal`, `/bal@HarveyBot` and `/BAL@harveybot` run; `/bal@OtherBot`, plain text, bots and edited messages do not.
  - `/start` shows the help.
  - `sameUpdateRunsOnce`: the same update number twice, also with a new `TelegramUpdates` on the same database.
  - `storedBeforeItRuns`: a command that throws is not run again, and `errors` is called.
  - `lowerNumbersAfterAQuietWeek`: after update 1000, number 5 is ignored one hour later, but handled 7 days later.
  - `oldCommandsAreIgnored`: a message that is 11 minutes old does not run, one of 9 minutes does.
  - The operation ID of a tip is `t:-100123:<seconds>:<message>:tip`, the user is `t.<id>`, and the author is stored with `setTelegramUser`.
- [ ] **Step 2: Write the failing tests** for `TelegramMessenger` and `History`:
  - The user `t.123` is sent to the chat `123`.
  - An error 403 completes with `false`. An error 429 with `retryAfter` 1 is sent again and completes with `true`.
  - Parts of a long message arrive in order, the button is at the last one.
  - `History` shows `t:-1:1462015105:7:tip` as `tip from <@t.111>, <t:1462015105:d>`. This needs the pattern `(t\.)?\d+` for senders.
- [ ] **Step 3:** Run `./gradlew test --tests 'harvey.telegram.*' --tests 'harvey.HistoryTest'`. Expected: does not compile.
- [ ] **Step 4: Implement.**
  - Store the last update in `misc` as `telegram.lastUpdate` with the value `<number>:<epoch seconds>`, before the command runs. Skip a number that is not higher, unless the stored time is 6 days or more ago.
  - One thread sends all messages, so that waiting for Telegram never blocks a command or a chain.
  - `Request`: `community` and `room` are the chat, `isAdmin` is always false.
- [ ] **Step 5: Wire it in `Main`.** The messenger exists before the chains, polling starts after the wiring.
  - Commands: information, wallet and tip. Drop follows in Task 12. No rain, no admin commands, no invite.
  - A separate `Faq` for Telegram, where `{admin}` is the setting `t.admin`, or `the operator of this bot` if it is empty.
  - `PlatformInfo("Telegram", "@" + username, null, true, "Please [open our private chat](https://t.me/<username>?start=hi), press Start and try again.")`
  - If the start fails, call `monitor.reportError("Telegram start", e)` and go on with Discord only.
  - With Telegram on, add the check `Telegram connection` with 10 minutes of grace time.
- [ ] **Step 6: Document** `t.username`, `t.token` and `t.admin` in `config-sample.properties`, commented out. In the README: create the bot with @BotFather, keep the privacy mode on, tip by replying, and the command list for `/setcommands`.
- [ ] **Step 7:** Run `./gradlew test shadowJar`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 8:** Commit: `Bring Harvey to Telegram`

### Task 12: Drop on Telegram

**Files:**
- Create: `telegram/TelegramDropBoard.java`
- Modify: `Database.java`, `service/TippingService.java`, `command/Drops.java`, `command/TippingCommands.java`, `telegram/TelegramUpdates.java`, `Main.java`, `README.md`
- Test: `src/test/java/harvey/DropTest.java`, `src/test/java/harvey/telegram/TelegramDropBoardTest.java`, `TelegramUpdatesTest.java`

**Interfaces, produced:**

```java
// new parameter operationId in Database.startDrop, TippingService.startDrop and Drops.start, after id
public synchronized boolean startDrop(String id, String operationId, String channel, String sender, String ticker,
		long amountEach, int shares, long expires) throws Exception;
class TelegramDropBoard implements DropBoard {
	TelegramDropBoard(TelegramMessenger messenger, TelegramApi api, TelegramMarkup markup, ScheduledExecutorService sender);
}
```

- [ ] **Step 1: Write the failing tests.**
  - `DropTest`: start, claim and return of a drop with the operation ID `t:-1:1462015105:7:drop` are booked with it, the return with `...:dropback`. A drop in the old table, without the new column, is closed after the update and booked as `discord:9:<id>:dropback`.
  - `TelegramDropBoardTest`: five updates within a second give one edit with the latest state; two edits of a drop are at least 4 seconds apart; the final state is always shown and has no button.
  - `TelegramUpdatesTest`: a click `drop:t:-1:7` answers with a popup without markup; a click by a bot does nothing; the same user clicking twice at once gets one share; clicks on other buttons are answered empty.
- [ ] **Step 2:** Run `./gradlew test --tests 'harvey.DropTest' --tests 'harvey.telegram.*'`. Expected: does not compile.
- [ ] **Step 3: Implement.**
  - Add the column `txid VARCHAR(256)` to `drops` if it is missing, like the column `id` of `transactions`. If it is null, use `discord:<channel>:<id>:drop`.
  - The ID of a Telegram drop is `t:<chat>:<message>`, which fits into 32 characters. Register its board with the prefix `t:`.
  - Answer a click before the message is edited. The popup is plain text of at most 200 characters.
- [ ] **Step 4:** Run `./gradlew test shadowJar`. Expected: `BUILD SUCCESSFUL`.
- [ ] **Step 5: Check by hand** in a private Telegram group with a test bot, a test database and TSIGNA only:
  - All commands in the group and in the private chat, also from a user who never pressed Start.
  - Tips by reply, to a name with `_`, to a user without a username, and to an unknown name.
  - Deposit and withdrawal with both notices.
  - A drop with several users, one that expires, and one that is open during a restart.
  - `/tip`, then stop Harvey at once and start it again: the tip is booked once.
- [ ] **Step 6:** Commit: `Add drops on Telegram`

Announce Telegram and use it with SIGNA only after Step 5 of this task.
