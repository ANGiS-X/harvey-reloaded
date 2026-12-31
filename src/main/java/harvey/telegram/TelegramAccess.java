package harvey.telegram;

import harvey.command.Commands;

/** Sender checks shared by the Telegram update handler and local command previews. */
public final class TelegramAccess {
	private TelegramAccess() {}

	public static boolean ignoreSender(boolean bot, boolean anonymous) {
		return bot && !anonymous;
	}

	public static String rejection(Commands commands, String name, boolean anonymous) {
		if(anonymous && commands.needsAccount(name))
			return "🎭 You are writing as an anonymous admin, so I can't see whose balance to use."
					+ " Turn off **Remain Anonymous** in your admin rights, or write to me in our private chat.";
		return null;
	}
}
