package harvey.command;

import java.util.List;

/** Something users can ask for. */
public interface Command {

	/** @param syntax arguments in brackets are optional */
	record Help(String syntax, String text) {
	}

	interface Action {
		void execute(Request request, Reply reply) throws Exception;
	}

	/** @return the names without prefix, the main one first */
	List<String> names();

	/** @return null to hide it */
	Help help();

	default boolean isAdminOnly() {
		return false;
	}

	/** @return false if it works without knowing who asks */
	default boolean needsAccount() {
		return true;
	}

	void execute(Request request, Reply reply) throws Exception;

	static Command of(Help help, Action action, String... names) {
		return new SimpleCommand(List.of(names), help, false, true, action);
	}

	/** For commands that have nothing to do with the coins of the user */
	static Command forEveryone(Help help, Action action, String... names) {
		return new SimpleCommand(List.of(names), help, false, false, action);
	}

	static Command forAdmin(Help help, Action action, String... names) {
		return new SimpleCommand(List.of(names), help, true, true, action);
	}
}
