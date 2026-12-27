package harvey;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.User;

/**
 * Sends private messages to Discord or Telegram users. Never throws: a message
 * that cannot be delivered must not look like a failed payment.
 */
public class Notifier {

	private static final Logger log = LoggerFactory.getLogger(Notifier.class);

	private final JDA jda;
	private final TelegramBotInterface tbot;

	public Notifier(JDA jda, TelegramBotInterface tbot) {
		this.jda = jda;
		this.tbot = tbot;
	}

	public void send(String user, String title, String msg, String footer) {
		try {
			if(tbot != null && tbot.validUser(user)) {
				tbot.sendMessage(user, title, msg, footer);
				return;
			}
			if(jda == null || user.equals(jda.getSelfUser().getId()))
				return;

			User discordUser = jda.retrieveUserById(user).complete();
			EmbedBuilder builder = new EmbedBuilder();
			builder.setTitle(title);
			builder.setDescription(msg);
			builder.setFooter(footer);
			discordUser.openPrivateChannel().flatMap(channel ->
				channel.sendMessageEmbeds(builder.build())).queue(null,
					e -> log.warn("could not message user {}: {}", user, e.getMessage()));
		}
		catch (Exception e) {
			log.warn("could not message user {}: {}", user, e.getMessage());
		}
	}
}
