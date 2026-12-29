package harvey.telegram;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.groupadministration.GetChatMember;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updates.GetUpdates;
import org.telegram.telegrambots.meta.api.objects.Update;

/** The library is older than many fields that Telegram sends today. */
class TelegramLibraryTest {

	private static final String USER = "{\"id\":7000000001,\"is_bot\":false,\"first_name\":\"Ann\",\"username\":\"ann_a\",\"is_premium\":true,\"added_to_attachment_menu\":true}";
	private static final String MESSAGE = "{\"message_id\":7,\"message_thread_id\":3,\"is_topic_message\":true,\"from\":" + USER
			+ ",\"chat\":{\"id\":-1001234567890,\"title\":\"G\",\"is_forum\":true,\"type\":\"supergroup\"},\"date\":1767000000,"
			+ "\"reply_to_message\":{\"message_id\":3,\"from\":" + USER + ",\"chat\":{\"id\":-1001234567890,\"type\":\"supergroup\"},\"date\":1766000000,"
			+ "\"forum_topic_created\":{\"name\":\"T\",\"icon_color\":1}},"
			+ "\"link_preview_options\":{\"is_disabled\":true},\"text\":\"/bal\",\"entities\":[{\"offset\":0,\"length\":4,\"type\":\"bot_command\"}]}";

	private static String ok(String result) {
		return "{\"ok\":true,\"result\":" + result + "}";
	}

	@Test
	void readsUpdatesOfToday() throws Exception {
		Update update = new GetUpdates().deserializeResponse(ok("[{\"update_id\":800000000,\"message\":" + MESSAGE + "}]")).get(0);
		assertEquals("/bal", update.getMessage().getText());
		assertEquals(7000000001L, update.getMessage().getFrom().getId());
		assertEquals(-1001234567890L, update.getMessage().getChatId());

		update = new GetUpdates().deserializeResponse(ok("[{\"update_id\":1,\"callback_query\":{\"id\":\"99\",\"from\":" + USER
				+ ",\"message\":" + MESSAGE + ",\"chat_instance\":\"5\",\"data\":\"drop:1\"}},{\"update_id\":2,\"message_reaction\":{\"x\":1}}]")).get(0);
		assertEquals("drop:1", update.getCallbackQuery().getData());
	}

	@Test
	void readsAnswersOfToday() throws Exception {
		assertEquals(7, new SendMessage().deserializeResponse(ok(MESSAGE)).getMessageId());
		assertEquals("ann_a", new GetChatMember().deserializeResponse(ok("{\"status\":\"member\",\"until_date\":0,\"tag\":\"x\",\"user\":" + USER + "}"))
				.getUser().getUserName());
	}
}
