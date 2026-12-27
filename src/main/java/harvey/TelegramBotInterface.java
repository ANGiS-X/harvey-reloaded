package harvey;

import java.util.LinkedHashMap;

public interface TelegramBotInterface {
	public boolean validUser(String user);

	public void sendMessage(String user, String title, String msg, String footer) throws Exception;

	public void setChains(LinkedHashMap<String, Chain> chains);
}
