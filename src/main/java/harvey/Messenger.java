package harvey;

import java.util.concurrent.CompletableFuture;

/** Sends private messages to users. */
public interface Messenger {

	/**
	 * Never throws: a message that cannot be delivered must not look like a failed payment.
	 *
	 * @return completes with false if the user could not be reached
	 */
	CompletableFuture<Boolean> send(String user, Message message);
}
