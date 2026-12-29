package harvey.telegram;

import java.time.Instant;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.function.BiConsumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

import harvey.Database;
import harvey.Messenger;
import harvey.command.Commands;
import harvey.command.DropBoard;
import harvey.command.Drops;
import harvey.command.PlatformInfo;

/** Harvey on Telegram. */
public class TelegramBot {

	/** Written with a slash in messages. All others, like !rain, are only on Discord */
	private static final Set<String> COMMANDS = Set.of("deposit", "bal", "balance", "tip", "drop", "withdraw", "ask", "history",
			"swap", "staking", "fees", "terms", "help");

	private static final Logger log = LoggerFactory.getLogger(TelegramBot.class);

	private final Database db;
	private final String username;
	private final TelegramClient client;
	private final TelegramMessenger messenger;
	private final DropBoard dropBoard;
	private volatile boolean isStarted;

	private TelegramBot(String username, String token, Database db) {
		this.db = db;
		this.username = username;
		client = new TelegramClient(username, token);
		TelegramMarkup markup = new TelegramMarkup(COMMANDS, this::findName);
		ScheduledExecutorService sender = Executors.newSingleThreadScheduledExecutor(work -> {
			Thread thread = new Thread(work, "Telegram sender");
			thread.setDaemon(true);
			return thread;
		});
		messenger = new TelegramMessenger(client, markup, sender);
		dropBoard = new TelegramDropBoard(messenger, client, markup, sender);
	}

	/** @return null if Telegram is not set up */
	public static TelegramBot create(Properties conf, Database db) {
		String token = conf.getProperty("t.token", "").trim();
		if(token.isEmpty())
			return null;
		String username = conf.getProperty("t.username", "").trim().replaceFirst("^@", "");
		if(username.isEmpty())
			throw new IllegalArgumentException("t.username is needed for t.token");
		return new TelegramBot(username, token, db);
	}

	private String findName(String user) {
		try {
			return db.getTelegramName(user);
		}
		catch (Exception e) {
			log.warn("could not read the name of {}: {}", user, e.getMessage());
			return null;
		}
	}

	public Messenger getMessenger() {
		return messenger;
	}

	public DropBoard getDropBoard() {
		return dropBoard;
	}

	public PlatformInfo getInfo() {
		return new PlatformInfo("Telegram", "@" + username, null, true,
				"Please [open our private chat](https://t.me/" + username + "?start=hi), press Start and try again.");
	}

	/**
	 * Starts to listen.
	 *
	 * @param errors is told where something unexpected happened
	 */
	public void start(Commands commands, Drops drops, BiConsumer<String, Exception> errors) throws Exception {
		TelegramUpdates updates = new TelegramUpdates(db, client, messenger, commands, drops,
				new TipReceivers(db, client::getUsername), username, errors, Instant::now);
		client.setListener(updates::handle);
		new TelegramBotsApi(DefaultBotSession.class).registerBot(client);
		isStarted = true;
		log.info("listening on Telegram as @{}", username);
	}

	/** @return null if all is fine */
	public String findConnectionProblem() {
		if(!isStarted)
			return "The Telegram bot could not be started, see the log. Restart Harvey to try again.";
		try {
			client.ping();
			return null;
		}
		catch (TelegramApiException e) {
			return "Telegram cannot be reached: " + e.getMessage();
		}
	}
}
