package harvey.command;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

import harvey.Message;

/** Answers a {@link Request}. */
public interface Reply {

	/** To the room of the request */
	void here(Message message);

	/** @return completes with false if the user could not be reached, never fails */
	CompletableFuture<Boolean> privately(Message message);

	/** Shows that the answer takes a moment */
	void typing();

	default void file(Path file) {
		throw new UnsupportedOperationException();
	}
}
