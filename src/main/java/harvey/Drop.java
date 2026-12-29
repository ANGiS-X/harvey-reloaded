package harvey;

import java.util.List;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

/**
 * Coins for the first users that click a button.
 *
 * @param id the Discord message with the command
 * @param message the message with the button, null if not sent yet
 * @param expires time in milliseconds after which the rest goes back to the sender
 * @param receivers users that got a share, in the order of their clicks
 */
public record Drop(String id, String channel, String message, String sender, String ticker, long amountEach, int shares,
		long expires, boolean isOpen, List<String> receivers) {

	public enum Claim {
		RECEIVED, ALREADY_RECEIVED, OWN_DROP, OVER
	}

	/** @param formatter makes a text from a ticker and an amount */
	public String describe(BiFunction<String, Long, String> formatter) {
		int left = shares - receivers.size();
		String text = "<@" + sender + "> drops **" + formatter.apply(ticker, amountEach * shares) + "**!\n"
				+ "The first " + shares + " who click get **" + formatter.apply(ticker, amountEach) + "** each.\n\n";
		if(isOpen)
			text += left + " of " + shares + " left, ends <t:" + expires / 1000 + ":R>";
		else
			text += "This drop is over." + (left > 0 ? " " + formatter.apply(ticker, amountEach * left) + " went back." : "");
		if(!receivers.isEmpty())
			text += "\nReceived by " + receivers.stream().map(user -> "<@" + user + ">").collect(Collectors.joining(" "));
		return text;
	}
}
