package harvey.command;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;

import harvey.Chain;
import harvey.Message;
import harvey.chain.SignumChain;
import harvey.command.Command.Help;
import harvey.service.WalletService;
import harvey.service.WalletService.Balance;

/** What users do with their own coins. Nothing of it is shown to others, unless they ask for it. */
public class WalletCommands {

	private final PlatformInfo platform;
	private final WalletService wallet;

	private WalletCommands(PlatformInfo platform, WalletService wallet) {
		this.platform = platform;
		this.wallet = wallet;
	}

	public static List<Command> create(PlatformInfo platform, WalletService wallet) {
		WalletCommands commands = new WalletCommands(platform, wallet);
		return List.of(
				Command.of(new Help("!deposit [TICKER]", "gives you deposit instructions", true), commands::deposit, "deposit"),
				Command.of(new Help("!bal[ance] [here]", "shows your balances", true), commands::showBalance, "bal", "balance"),
				Command.of(new Help("!withdraw ADDRESS AMOUNT [TICKER]", "withdraw to the given address,"
						+ " if the amount is zero your entire balance is sent, !fees apply", false), commands::withdraw, "withdraw"),
				Command.of(new Help("!history", "your latest 10 tips, deposits and withdrawals as a DM", true),
						commands::showHistory, "history"));
	}

	/** @return null if there is no such coin, the user knows that then */
	static Chain findChain(String ticker, WalletService wallet, Request request, Reply reply) {
		Chain chain = wallet.findChain(ticker);
		if(chain == null)
			reply.here(Message.text(request.mention() + " invalid ticker\n`" + ticker.toUpperCase(Locale.ENGLISH) + "`"));
		return chain;
	}

	private void sendPrivately(Request request, Reply reply, Message message, String notice) {
		if(request.isPrivate()) {
			reply.here(message);
			return;
		}
		reply.privately(message).thenAccept(sent -> reply.here(Message.text(request.mention()
				+ (sent ? notice : " I could not send you a private message. " + platform.privateHint()))));
	}

	private void deposit(Request request, Reply reply) throws Exception {
		Chain chain = findChain(request.args().isEmpty() ? SignumChain.TICKER_SIGNUM : request.args().get(0), wallet, request, reply);
		if(chain != null)
			sendPrivately(request, reply, chain.getDepositMessage(request.user()), " I've just sent you a DM with instructions.");
	}

	private void showBalance(Request request, Reply reply) throws Exception {
		List<Balance> balances = wallet.getBalances(request.user());
		Message message = balances.isEmpty()
				? Message.text(request.mention() + " you don't have any balance right now")
						.withFooter("Use !help to get info on how to !deposit coins.")
				: Message.text(request.mention() + " your balance")
						.withFooter("Use !help to get info on how to tip or withdraw your coins.");
		for (Balance balance : balances)
			message = message.withField(balance.chain().getTickerDisplay(), describe(balance), false);

		if(Commands.isHere(request))
			reply.here(message);
		else
			sendPrivately(request, reply, message, " check the DM I just sent you.");
	}

	private static String describe(Balance balance) {
		Chain chain = balance.chain();
		String text = "**" + (chain.getSymbol() != null ? chain.getSymbol() + " " : "") + chain.format(balance.amount()) + "**";
		if(chain.getUSDPrice() > 0)
			text += " (~" + new DecimalFormat("#0.0000", DecimalFormatSymbols.getInstance(Locale.ENGLISH))
					.format(chain.getUSDPrice() * balance.amount()) + " USD)";
		for (String line : balance.pending())
			text += "\n" + line;
		return text;
	}

	private void showHistory(Request request, Reply reply) throws Exception {
		List<String> lines = wallet.getHistory(request.user(), 10);
		sendPrivately(request, reply, Message.of("Your latest transactions",
				lines.isEmpty() ? "Nothing yet, use !help to get info on how to !deposit coins." : String.join("\n", lines)),
				" check the DM I just sent you.");
	}

	private void withdraw(Request request, Reply reply) {
		List<String> args = request.args();
		if(args.isEmpty()) {
			reply.here(Message.text(request.mention() + " incomplete command, try something like:\n"
					+ "`!withdraw S-XXXX-5555-4444 10 SIGNA`"));
			return;
		}
		Chain chain = findChain(args.size() > 2 ? args.get(2) : SignumChain.TICKER_SIGNUM, wallet, request, reply);
		if(chain == null)
			return;
		try {
			wallet.withdraw(request.user(), chain, args.get(0), args.size() > 1 ? args.get(1) : null);
		}
		catch (Exception e) {
			reply.here(Message.text(request.mention() + " " + e.getMessage()));
			return;
		}
		if(!request.isPrivate())
			reply.here(Message.text(request.mention() + " I'll DM you the withdraw details."
					+ (platform.needsStart() ? " If nothing arrives: " + platform.privateHint() : "")));
	}
}
