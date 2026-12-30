package harvey.telegram;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;

import harvey.Message;
import harvey.MessageRouter;
import harvey.Messenger;

/** Sends messages to Telegram in the background, slower if Telegram asks for it. */
class TelegramMessenger implements Messenger {

	private static final int MAX_TRIES = 5;
	private static final int MAX_POPUP = 200;
	private static final int TOO_MANY_REQUESTS = 429;

	private static final Logger log = LoggerFactory.getLogger(TelegramMessenger.class);

	private final TelegramApi api;
	private final TelegramMarkup markup;
	private final ScheduledExecutorService sender;

	/** @param sender must have a single thread, so that messages keep their order */
	TelegramMessenger(TelegramApi api, TelegramMarkup markup, ScheduledExecutorService sender) {
		this.api = api;
		this.markup = markup;
		this.sender = sender;
	}

	@Override
	public CompletableFuture<Boolean> send(String user, Message message) {
		// the private chat has the ID of the user
		String chat = user.substring(MessageRouter.TELEGRAM_PREFIX.length());
		return sendTo(chat, null, message, null, null).thenApply(id -> true).exceptionally(e -> {
			log.warn("could not message user {}: {}", user, e.getMessage());
			return false;
		});
	}

	/**
	 * @param replyTo the message that is answered, or null
	 * @param buttonData null for no button
	 * @return completes with the number of the last message, or fails
	 */
	CompletableFuture<Integer> sendTo(String chat, Integer replyTo, Message message, String buttonText, String buttonData) {
		CompletableFuture<Integer> sent = new CompletableFuture<>();
		run(() -> sendPart(chat, replyTo, markup.render(message), 0, 1, buttonText, buttonData, sent), 0, sent);
		return sent;
	}

	/** @return at most 200 characters, for the answer to a click */
	String toPlain(String text) {
		String plain = markup.toPlain(text);
		return plain.substring(0, Math.min(MAX_POPUP, plain.length()));
	}

	private void run(Runnable work, long seconds, CompletableFuture<?> result) {
		try {
			sender.schedule(() -> {
				try {
					work.run();
				}
				catch (RuntimeException e) {
					result.completeExceptionally(e);
				}
			}, seconds, TimeUnit.SECONDS);
		}
		catch (RejectedExecutionException e) {
			result.completeExceptionally(e);
		}
	}

	private void sendPart(String chat, Integer replyTo, List<String> parts, int index, int tries, String buttonText,
			String buttonData, CompletableFuture<Integer> sent) {
		boolean isLast = index == parts.size() - 1;
		try {
			int id = api.send(chat, replyTo, parts.get(index), isLast ? buttonText : null, isLast ? buttonData : null);
			if(isLast)
				sent.complete(id);
			else
				sendPart(chat, replyTo, parts, index + 1, 1, buttonText, buttonData, sent);
		}
		catch (TelegramApiException e) {
			// it may have arrived, which is fine for a text but not for a button
			long pause = buttonData != null && !isTooFast(e) ? 0 : getPause(e, tries);
			if(pause == 0 || tries == MAX_TRIES)
				sent.completeExceptionally(e);
			else
				run(() -> sendPart(chat, replyTo, parts, index, tries + 1, buttonText, buttonData, sent), pause, sent);
		}
	}

	/**
	 * @param tries how often it was tried already
	 * @return seconds after which it may work, 0 if Telegram refused it or if it arrived
	 */
	static long getPause(TelegramApiException e, int tries) {
		long pause = 1L << tries;
		if(!(e instanceof TelegramApiRequestException))
			// no connection
			return pause;
		TelegramApiRequestException refused = (TelegramApiRequestException) e;
		int code = refused.getErrorCode() == null ? 0 : refused.getErrorCode();
		if(code == TOO_MANY_REQUESTS)
			return refused.getParameters() == null || refused.getParameters().getRetryAfter() == null ? pause
					: Math.max(1, refused.getParameters().getRetryAfter());
		return code >= 500 ? pause : 0;
	}

	private static boolean isTooFast(TelegramApiException e) {
		return e instanceof TelegramApiRequestException
				&& Integer.valueOf(TOO_MANY_REQUESTS).equals(((TelegramApiRequestException) e).getErrorCode());
	}
}
