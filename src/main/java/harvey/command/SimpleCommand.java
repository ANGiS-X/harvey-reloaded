package harvey.command;

import java.util.List;

record SimpleCommand(List<String> names, Help help, boolean isAdminOnly, Action action) implements Command {

	@Override
	public void execute(Request request, Reply reply) throws Exception {
		action.execute(request, reply);
	}
}
