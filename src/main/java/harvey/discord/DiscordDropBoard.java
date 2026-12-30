package harvey.discord;

import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.Drop;
import harvey.Message;
import harvey.command.DropBoard;
import harvey.command.Drops;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.TextChannel;
import net.dv8tion.jda.api.interactions.components.Button;
import net.dv8tion.jda.api.requests.restaction.MessageAction;

/** Shows drops on Discord. */
public class DiscordDropBoard implements DropBoard {

	private static final Logger log = LoggerFactory.getLogger(DiscordDropBoard.class);

	private final JDA jda;

	public DiscordDropBoard(JDA jda) {
		this.jda = jda;
	}

	@Override
	public CompletableFuture<String> show(Drop drop, Message message) {
		TextChannel channel = jda.getTextChannelById(drop.channel());
		if(channel == null)
			throw new IllegalStateException("cannot write in channel " + drop.channel());
		return channel.sendMessageEmbeds(DiscordMessenger.toEmbed(message))
				.setActionRow(Button.success(Drops.BUTTON + drop.id(), Drops.BUTTON_TEXT))
				.submit().thenApply(sent -> sent.getId());
	}

	@Override
	public void update(Drop drop, Message message) {
		TextChannel channel = jda.getTextChannelById(drop.channel());
		if(channel == null)
			return;
		MessageAction edit = channel.editMessageEmbedsById(drop.message(), DiscordMessenger.toEmbed(message));
		(drop.isOpen() ? edit : edit.setActionRows()).queue(null,
				error -> log.warn("could not update drop {}: {}", drop.id(), error.toString()));
	}
}
