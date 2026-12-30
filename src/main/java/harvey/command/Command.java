package harvey.command;

import java.util.List;

/** Something users can ask for. */
public interface Command {

	/** @param syntax arguments in brackets are optional */
	record Help(String syntax, String text, boolean inline) {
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

	void execute(Request request, Reply reply) throws Exception;

	static Command of(Help help, Action action, String... names) {
		return new SimpleCommand(List.of(names), help, false, action);
	}

	static Command forAdmin(Help help, Action action, String... names) {
		return new SimpleCommand(List.of(names), help, true, action);
	}
}
