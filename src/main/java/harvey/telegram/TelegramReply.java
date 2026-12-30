package harvey.telegram;

import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import harvey.Message;
import harvey.command.Reply;

/** Answers a message on Telegram. */
class TelegramReply implements Reply {

	private static final Logger log = LoggerFactory.getLogger(TelegramReply.class);

	private final TelegramApi api;
	private final TelegramMessenger messenger;
	private final String chat;
	private final Integer replyTo;
	private final String user;

	/** @param replyTo keeps the answer in the topic of the question, null in a private chat */
	TelegramReply(TelegramApi api, TelegramMessenger messenger, String chat, Integer replyTo, String user) {
		this.api = api;
		this.messenger = messenger;
		this.chat = chat;
		this.replyTo = replyTo;
		this.user = user;
	}

	@Override
	public void here(Message message) {
		messenger.sendTo(chat, replyTo, message, null, null).exceptionally(e -> {
			log.warn("could not answer in chat {}: {}", chat, e.getMessage());
			return null;
		});
	}

	@Override
	public CompletableFuture<Boolean> privately(Message message) {
		return messenger.send(user, message);
	}

	@Override
	public void typing() {
		try {
			api.typing(chat);
		}
		catch (TelegramApiException e) {
			log.debug("could not show typing in chat {}: {}", chat, e.getMessage());
		}
	}
}
