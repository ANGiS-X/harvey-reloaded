package harvey.discord;

import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.Message;
import harvey.Messenger;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.MessageChannel;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.requests.restaction.MessageAction;

/** Sends direct messages on Discord. */
public class DiscordMessenger implements Messenger {

	private static final Logger log = LoggerFactory.getLogger(DiscordMessenger.class);

	private final JDA jda;

	public DiscordMessenger(JDA jda) {
		this.jda = jda;
	}

	@Override
	public CompletableFuture<Boolean> send(String user, Message message) {
		CompletableFuture<Boolean> sent = new CompletableFuture<>();
		try {
			if(user.equals(jda.getSelfUser().getId())) {
				sent.complete(false);
				return sent;
			}
			jda.retrieveUserById(user)
					.flatMap(found -> found.openPrivateChannel())
					.flatMap(channel -> prepare(channel, message))
					.queue(done -> sent.complete(true), e -> fail(user, e, sent));
		}
		catch (RuntimeException e) {
			fail(user, e, sent);
		}
		return sent;
	}

	private static void fail(String user, Throwable e, CompletableFuture<Boolean> sent) {
		log.warn("could not message user {}: {}", user, e.getMessage());
		sent.complete(false);
	}

	static MessageAction prepare(MessageChannel channel, Message message) {
		return message.isPlain() ? channel.sendMessage(message.text()) : channel.sendMessageEmbeds(toEmbed(message));
	}

	public static MessageEmbed toEmbed(Message message) {
		EmbedBuilder builder = new EmbedBuilder();
		builder.setTitle(message.title());
		builder.setDescription(message.text());
		for (Message.Field field : message.fields())
			builder.addField(field.name(), field.text(), field.inline());
		builder.setFooter(message.footer());
		return builder.build();
	}
}
