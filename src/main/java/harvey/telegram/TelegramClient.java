package harvey.telegram;

import java.util.List;
import java.util.function.Consumer;

import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.api.methods.ActionType;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.GetMe;
import org.telegram.telegrambots.meta.api.methods.ParseMode;
import org.telegram.telegrambots.meta.api.methods.groupadministration.GetChatMember;
import org.telegram.telegrambots.meta.api.methods.send.SendChatAction;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.ChatMember;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.exceptions.TelegramApiException;

/** The connection to Telegram. */
class TelegramClient extends TelegramLongPollingBot implements TelegramApi {

	private final String username;
	private final String token;
	private volatile Consumer<Update> listener;

	TelegramClient(String username, String token) {
		this.username = username;
		this.token = token;
	}

	void setListener(Consumer<Update> listener) {
		this.listener = listener;
	}

	@Override
	public String getBotUsername() {
		return username;
	}

	@Override
	public String getBotToken() {
		return token;
	}

	@Override
	public void onUpdateReceived(Update update) {
		listener.accept(update);
	}

	private static InlineKeyboardMarkup createButton(String text, String data) {
		if(data == null)
			return null;
		InlineKeyboardButton button = new InlineKeyboardButton(text);
		button.setCallbackData(data);
		return new InlineKeyboardMarkup(List.of(List.of(button)));
	}

	@Override
	public int send(String chat, Integer replyTo, String html, String buttonText, String buttonData) throws TelegramApiException {
		SendMessage message = new SendMessage(chat, html);
		message.setParseMode(ParseMode.HTML);
		message.setDisableWebPagePreview(true);
		message.setReplyToMessageId(replyTo);
		if(replyTo != null)
			message.setAllowSendingWithoutReply(true);
		message.setReplyMarkup(createButton(buttonText, buttonData));
		return execute(message).getMessageId();
	}

	@Override
	public void edit(String chat, int message, String html, String buttonText, String buttonData) throws TelegramApiException {
		EditMessageText edit = new EditMessageText(html);
		edit.setChatId(chat);
		edit.setMessageId(message);
		edit.setParseMode(ParseMode.HTML);
		edit.setDisableWebPagePreview(true);
		edit.setReplyMarkup(createButton(buttonText, buttonData));
		execute(edit);
	}

	@Override
	public void answerClick(String clickId, String text) throws TelegramApiException {
		AnswerCallbackQuery answer = new AnswerCallbackQuery(clickId);
		answer.setText(text);
		execute(answer);
	}

	@Override
	public void typing(String chat) throws TelegramApiException {
		SendChatAction action = new SendChatAction();
		action.setChatId(chat);
		action.setAction(ActionType.TYPING);
		execute(action);
	}

	@Override
	public String getUsername(long chat, long user) throws TelegramApiException {
		ChatMember member = execute(new GetChatMember(String.valueOf(chat), user));
		if(member.getStatus().equals("left") || member.getStatus().equals("kicked"))
			return null;
		String name = member.getUser().getUserName();
		return name == null ? "" : name;
	}

	@Override
	public void ping() throws TelegramApiException {
		execute(new GetMe());
	}
}
