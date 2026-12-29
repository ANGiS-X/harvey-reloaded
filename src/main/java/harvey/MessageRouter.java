package harvey;

import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Finds the platform of a user by the ID. */
public class MessageRouter implements Messenger {

	/** IDs of Telegram users start with it, all others belong to Discord */
	public static final String TELEGRAM_PREFIX = "t.";

	private static final Logger log = LoggerFactory.getLogger(MessageRouter.class);

	private final Messenger discord;
	private final Messenger telegram;

	/** @param telegram null if Telegram is off */
	public MessageRouter(Messenger discord, Messenger telegram) {
		this.discord = discord;
		this.telegram = telegram;
	}

	@Override
	public CompletableFuture<Boolean> send(String user, Message message) {
		Messenger platform = user.startsWith(TELEGRAM_PREFIX) ? telegram : discord;
		if(platform == null) {
			log.warn("could not message user {}: Telegram is off", user);
			return CompletableFuture.completedFuture(false);
		}
		try {
			return platform.send(user, message).exceptionally(e -> fail(user, e));
		}
		catch (RuntimeException e) {
			return CompletableFuture.completedFuture(fail(user, e));
		}
	}

	private static boolean fail(String user, Throwable e) {
		log.warn("could not message user {}: {}", user, e.toString());
		return false;
	}
}
