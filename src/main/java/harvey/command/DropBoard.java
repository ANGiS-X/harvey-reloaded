package harvey.command;

import java.util.concurrent.CompletableFuture;

import harvey.Drop;
import harvey.Message;

/** Shows drops on a platform, with a button to get a share. */
public interface DropBoard {

	/** @return completes with the ID of the message, or fails if it could not be shown */
	CompletableFuture<String> show(Drop drop, Message message);

	/** Shows the new state, without the button if the drop is over. Never throws. */
	void update(Drop drop, Message message);
}
