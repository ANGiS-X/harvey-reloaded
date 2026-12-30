package harvey.telegram;

import java.util.ArrayList;
import java.util.List;

import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;
import org.telegram.telegrambots.meta.api.objects.User;

/** Creates what Telegram sends. */
class Updates {

	static User user(long id, String username, boolean isBot) {
		User user = new User();
		user.setId(id);
		user.setUserName(username);
		user.setFirstName("Name" + id);
		user.setIsBot(isBot);
		return user;
	}

	static Message message(long chat, User from, String text) {
		Message message = new Message();
		message.setChat(new Chat(chat, chat > 0 ? "private" : "supergroup"));
		message.setFrom(from);
		message.setMessageId(7);
		message.setDate(1462015105);
		message.setText(text);
		message.setEntities(new ArrayList<>());
		return message;
	}

	/** Marks a part of the text as mention, of a certain user if that is not null */
	static Message withMention(Message message, String part, User user) {
		MessageEntity entity = new MessageEntity();
		entity.setType(user == null ? "mention" : "text_mention");
		entity.setOffset(message.getText().indexOf(part));
		entity.setLength(part.length());
		entity.setUser(user);
		List<MessageEntity> entities = new ArrayList<>(message.getEntities());
		entities.add(entity);
		message.setEntities(entities);
		return message;
	}
}
