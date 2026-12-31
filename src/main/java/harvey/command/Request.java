package harvey.command;

import java.util.List;

/**
 * A command that a user sent.
 *
 * @param community the server on Discord, the group on Telegram
 * @param room where the command was sent
 * @param isAdmin true if the operator sent it
 * @param operationPrefix unique for each message, starts the ID of what is booked
 * @param command the name without prefix
 * @param rawText everything after the command, mentions as &lt;@id>
 * @param mentioned IDs of the mentioned users
 * @param unclear mentions that could not be assigned to a user
 */
public record Request(String user, String community, String room, boolean isPrivate, boolean isAdmin, String messageId,
		String operationPrefix, String command, List<String> args, String rawText, List<String> mentioned,
		List<String> unclear, String replyText) {

	public Request(String user, String community, String room, boolean isPrivate, boolean isAdmin, String messageId,
			String operationPrefix, String command, List<String> args, String rawText, List<String> mentioned, List<String> unclear) {
		this(user, community, room, isPrivate, isAdmin, messageId, operationPrefix, command, args, rawText, mentioned, unclear, "");
	}

	public String operationId(String kind) {
		return operationPrefix + ":" + kind;
	}

	public String mention() {
		return "<@" + user + ">";
	}

	public Request withArgs(List<String> args) {
		return new Request(user, community, room, isPrivate, isAdmin, messageId, operationPrefix, command, args, rawText, mentioned, unclear, replyText);
	}
}
