package harvey;

import java.util.ArrayList;
import java.util.List;

import harvey.Database.Transaction;

/** Describes the latest transactions of a user. */
public class History {

	/** Entries to look at, more than shown because some are for coins that are not supported anymore */
	private static final int SEARCHED = 200;
	private static final long DISCORD_EPOCH = 1420070400000L;

	public interface Formatter {
		/** @return the amount with its coin, null if the coin is not supported anymore */
		String format(String ticker, long amount);
	}

	private final Database db;
	private final Formatter formatter;

	public History(Database db, Formatter formatter) {
		this.db = db;
		this.formatter = formatter;
	}

	/** @return a line for each transaction, the latest first */
	public List<String> describe(String user, int limit) throws Exception {
		List<String> lines = new ArrayList<>();
		for (Transaction transaction : db.getTransactions(user, SEARCHED)) {
			if(lines.size() == limit)
				break;
			String amount = formatter.format(transaction.ticker, Math.abs(transaction.amount));
			if(amount != null)
				lines.add("**" + (transaction.amount < 0 ? "-" : "+") + amount + "** " + explain(transaction));
		}
		return lines;
	}

	private String explain(Transaction transaction) throws Exception {
		boolean isReceived = transaction.amount > 0;
		String txid = transaction.txid;
		if(txid.startsWith("refund:"))
			return "withdrawal refunded, `" + txid.substring("refund:".length()) + "`";
		if(txid.equals("swap"))
			return "swap";
		if(!txid.startsWith("discord:") && !txid.startsWith("t:"))
			return (isReceived ? "deposit" : "withdrawal") + ", `" + txid + "`";

		// like discord:CHANNEL:MESSAGE:tip or t:CHAT:SECONDS:tip
		String[] parts = txid.split(":");
		String kind = parts[parts.length - 1];
		switch (kind) {
			case "tip":
			case "rain":
			case "drop":
				return kind + (isReceived ? getSender(txid) : "") + getTime(parts);
			case "dropback":
				return "rest of your drop" + getTime(parts);
			case "welc":
				return "welcome tip" + getTime(parts);
			case "give":
			case "fix":
				return "booked by the admin" + getTime(parts);
			case "buy":
			case "sell":
				return "swap" + getTime(parts);
			default:
				return kind + getTime(parts);
		}
	}

	private String getSender(String txid) throws Exception {
		String sender = db.getSender(txid);
		return sender != null && sender.matches("(t\\.)?\\d+") ? " from <@" + sender + ">" : "";
	}

	/** @return the day, shown by Discord in the language and time zone of the user */
	private static String getTime(String[] parts) {
		try {
			long id = Long.parseLong(parts[2]);
			if(id <= 0)
				return "";
			long seconds = parts[0].equals("t") ? id : ((id >> 22) + DISCORD_EPOCH) / 1000;
			return ", <t:" + seconds + ":d>";
		}
		catch (RuntimeException e) {
			return "";
		}
	}
}
