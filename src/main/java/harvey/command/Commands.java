package harvey.command;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import harvey.Message;

/** The commands of one platform. */
public class Commands {

	/** The order in the help, all others follow */
	private static final List<String> ORDER = List.of("deposit", "bal", "tip", "rain", "drop", "withdraw", "ask", "joke", "history",
			"swap", "staking", "fees", "invite", "terms", "help");

	private final List<Command> commands;
	private final Map<String, Command> byName = new LinkedHashMap<>();

	/** The command help is added here. */
	public Commands(List<Command> commands) {
		this.commands = new ArrayList<>(commands);
		this.commands.add(Command.of(new Command.Help("!help [here]",
				"shows this help as a DM or in the present channel if **here**", true), this::showHelp, "help"));
		this.commands.sort(Comparator.comparingInt(command -> {
			int place = ORDER.indexOf(command.names().get(0));
			return place < 0 ? ORDER.size() : place;
		}));
		for (Command command : this.commands) {
			for (String name : command.names()) {
				if(byName.put(name, command) != null)
					throw new IllegalArgumentException("there are two commands with the name " + name);
			}
		}
	}

	public Set<String> getNames() {
		return Collections.unmodifiableSet(byName.keySet());
	}

	/** @return false if there is no such command */
	public boolean handle(Request request, Reply reply) throws Exception {
		Command command = byName.get(request.command().toLowerCase(Locale.ENGLISH));
		if(command == null)
			return false;
		if(command.isAdminOnly() && !(request.isAdmin() && request.isPrivate()))
			reply.here(Message.text(request.mention() + " yeah, right"));
		else
			command.execute(request, reply);
		return true;
	}

	private void showHelp(Request request, Reply reply) {
		Message message = Message.of("How can I help you?", "Available commands:");
		for (Command command : commands) {
			if(command.help() != null && (!command.isAdminOnly() || request.isAdmin() && request.isPrivate()))
				message = message.withField(command.help().syntax(), command.help().text(), command.help().inline());
		}
		message = message.withFooter("Arguments in brackets are optional. Valid tickers are SIGNA (default), TRT, etc.");
		if(request.isPrivate() || isHere(request)) {
			reply.here(message);
			return;
		}
		reply.privately(message).thenAccept(sent -> reply.here(Message.text(request.mention()
				+ (sent ? " check the DM I just sent you." : " I could not send you a private message, try `!help here`."))));
	}

	static boolean isHere(Request request) {
		return !request.args().isEmpty() && request.args().get(0).equals("here");
	}
}
