package harvey.command;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import harvey.Message;

class FakeReply implements Reply {

	final List<Message> here = new ArrayList<>();
	final List<Message> privately = new ArrayList<>();
	final List<Path> files = new ArrayList<>();
	boolean isReachable = true;

	@Override
	public void here(Message message) {
		here.add(message);
	}

	@Override
	public CompletableFuture<Boolean> privately(Message message) {
		if(isReachable)
			privately.add(message);
		return CompletableFuture.completedFuture(isReachable);
	}

	@Override
	public void typing() {
	}

	@Override
	public void file(Path file) {
		files.add(file);
	}

	/** @return the text of the only message in the room */
	String text() {
		if(here.size() != 1)
			throw new AssertionError("not one message: " + here);
		return here.get(0).text();
	}

	/** A request of the user 1 in the room 9 */
	static Request request(String text) {
		return request(text, false, false, List.of(), List.of());
	}

	static Request privateRequest(String text) {
		return request(text, true, false, List.of(), List.of());
	}

	static Request request(String text, boolean isPrivate, boolean isAdmin, List<String> mentioned, List<String> unclear) {
		String[] parts = text.split("\\s+", 2);
		String rest = parts.length > 1 ? parts[1] : "";
		return new Request("1", "8", "9", isPrivate, isAdmin, "77", "discord:9:77", parts[0],
				rest.isEmpty() ? List.of() : List.of(rest.split("\\s+")), rest, mentioned, unclear);
	}
}
