package harvey.discord;

import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.Message;
import harvey.command.Reply;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;

/** Answers a message on Discord. */
class DiscordReply implements Reply {

	private static final Logger log = LoggerFactory.getLogger(DiscordReply.class);

	private final MessageReceivedEvent event;

	DiscordReply(MessageReceivedEvent event) {
		this.event = event;
	}

	@Override
	public void here(Message message) {
		try {
			DiscordMessenger.prepare(event.getChannel(), message).queue(null, this::warn);
		}
		catch (RuntimeException e) {
			// for example if we may not write in this channel
			warn(e);
		}
	}

	@Override
	public CompletableFuture<Boolean> privately(Message message) {
		return new DiscordMessenger(event.getJDA()).send(event.getAuthor().getId(), message);
	}

	@Override
	public void typing() {
		event.getChannel().sendTyping().queue(null, this::warn);
	}

	@Override
	public void file(Path file) {
		event.getChannel().sendFile(file.toFile(), file.getFileName().toString()).queue(null, this::warn);
	}

	private void warn(Throwable e) {
		log.warn("could not answer in channel {}: {}", event.getChannel().getId(), e.getMessage());
	}
}
