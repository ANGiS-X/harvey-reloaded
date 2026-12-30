package harvey.telegram;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

import harvey.Drop;
import harvey.Message;
import harvey.command.DropBoard;
import harvey.command.Drops;

/** Shows drops on Telegram. Many clicks are shown together, because edits are limited. */
class TelegramDropBoard implements DropBoard {

	/** Between two edits of a drop, Telegram accepts about 20 messages a minute in a group */
	static final long PAUSE_MILLIS = 4000;
	private static final int MAX_TRIES = 5;

	private static final Logger log = LoggerFactory.getLogger(TelegramDropBoard.class);

	private static class State {
		Drop drop;
		Message message;
		boolean isScheduled;
		long lastEdit;
		int problems;
	}

	private final TelegramMessenger messenger;
	private final TelegramApi api;
	private final TelegramMarkup markup;
	private final ScheduledExecutorService sender;
	private final Map<String, State> states = new HashMap<>();

	TelegramDropBoard(TelegramMessenger messenger, TelegramApi api, TelegramMarkup markup, ScheduledExecutorService sender) {
		this.messenger = messenger;
		this.api = api;
		this.markup = markup;
		this.sender = sender;
	}

	@Override
	public CompletableFuture<String> show(Drop drop, Message message) {
		// the ID is t:CHAT:MESSAGE
		Integer command = Integer.valueOf(drop.id().substring(drop.id().lastIndexOf(':') + 1));
		return messenger.sendTo(drop.channel(), command, message, Drops.BUTTON_TEXT, Drops.BUTTON + drop.id())
				.thenApply(String::valueOf);
	}

	@Override
	public synchronized void update(Drop drop, Message message) {
		State state = states.computeIfAbsent(drop.id(), id -> new State());
		// clicks and the end can arrive in another order
		if(state.drop != null && (!state.drop.isOpen() || state.drop.receivers().size() > drop.receivers().size() && drop.isOpen()))
			return;
		state.drop = drop;
		state.message = message;
		schedule(state, state.lastEdit + PAUSE_MILLIS - now());
	}

	private static long now() {
		return System.nanoTime() / 1_000_000;
	}

	private synchronized void schedule(State state, long millis) {
		if(state.isScheduled)
			return;
		state.isScheduled = true;
		sender.schedule(() -> edit(state), state.lastEdit == 0 ? 0 : Math.max(0, millis), TimeUnit.MILLISECONDS);
	}

	private void edit(State state) {
		Drop drop;
		Message message;
		synchronized(this) {
			drop = state.drop;
			message = state.message;
		}
		long pause = 0;
		try {
			api.edit(drop.channel(), Integer.parseInt(drop.message()), markup.render(message).get(0),
					drop.isOpen() ? Drops.BUTTON_TEXT : null, drop.isOpen() ? Drops.BUTTON + drop.id() : null);
		}
		catch (TelegramApiException e) {
			if(++state.problems < MAX_TRIES)
				pause = TelegramMessenger.getPause(e, state.problems);
			if(pause == 0)
				log.warn("could not update drop {}: {}", drop.id(), e.getMessage());
		}
		catch (RuntimeException e) {
			log.warn("could not update drop {}: {}", drop.id(), e.toString());
		}
		finish(state, drop, pause);
	}

	/** @param retrySeconds 0 if the edit does not have to be repeated */
	private synchronized void finish(State state, Drop shown, long retrySeconds) {
		// the pause starts now, because an edit can take a while
		state.isScheduled = false;
		state.lastEdit = now();
		if(retrySeconds > 0) {
			schedule(state, TimeUnit.SECONDS.toMillis(retrySeconds));
			return;
		}
		state.problems = 0;
		if(state.drop != shown)
			// changed in the meantime
			schedule(state, PAUSE_MILLIS);
		else if(!shown.isOpen())
			states.remove(shown.id());
	}
}
