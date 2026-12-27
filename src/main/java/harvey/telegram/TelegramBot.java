package harvey.telegram;

import java.io.FileInputStream;
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Properties;

import org.bitcoinj.core.Coin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.telegram.telegrambots.bots.TelegramLongPollingBot;
import org.telegram.telegrambots.meta.TelegramBotsApi;
import org.telegram.telegrambots.meta.api.methods.ParseMode;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.MessageEntity;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.updatesreceivers.DefaultBotSession;

import harvey.Chain;
import harvey.Database;
import harvey.Markets;
import harvey.Markets.Price;
import harvey.SwapManager;
import harvey.SwapManager.LiquidityPool;
import harvey.TelegramBotInterface;
import harvey.chain.SignumChain;
import harvey.chain.SignumTokenChain;
import harvey.chain.TRTChain;

/* Command list to be given to @bot_father:

help - Shows the help message
start - Start interacting with the bot
bal - Shows all your balances in a DM
deposit - Gives you deposit instructions for a given coin, syntax: /deposit TICKER
swap - Swap your coins using liquidity pools
withdraw - Withdraw to the given address, if the amount is zero your entire balance is sent, syntax: /withdraw ADDRESS AMOUNT TICKER
fees - Displays the withdraw fees
market - Displays Bittrex market information, syntax: /market TICKER
terms - Shows my terms and conditions

to enable later
tip - Tips each mentioned user with the given amount, syntax: /tip TICKER @user1 @user2 ...

 */


public class TelegramBot extends TelegramLongPollingBot implements TelegramBotInterface {

	private Logger log = LoggerFactory.getLogger(TelegramBot.class);
	
	public static final String USER_PREFIX = "t.";

	private String username;
	private String token;
	private Database db;
	
    private NumberFormat usdFormat = new DecimalFormat("#0.0000");
    private NumberFormat btcFormat = new DecimalFormat("#0.000000000000");
//	private BtcFormat usdFormat = BtcFormat.getInstance(0, 4);
//	private BtcFormat percFormat = BtcFormat.getInstance(0, 2);
//	private BtcFormat btcFormat = BtcFormat.getInstance(0, 10);
	
	private Chain signum;

	private LinkedHashMap<String, Chain> chains;
	
	private Markets markets;
	
	private SwapManager swapManager;

	private int withdrawFee;

	// For testing purposes only
	public static void main(String[] args) {
		try {			
			Properties conf = new Properties();
			conf.load(new FileInputStream("config.properties"));
			
			String dbpath = conf.getProperty("dbpath", "db");
			Database db = new Database(dbpath);
			
			TelegramBot tbot = initBot(conf, db, null, null);
			LinkedHashMap<String, Chain> chains = new LinkedHashMap<>();
			
			SignumChain signum = new SignumChain(conf, db, null, tbot);
			chains.put(signum.getTicker(), signum);
			SignumTokenChain TRT = new TRTChain(signum);
			chains.put(TRT.getTicker(), TRT);
			
			tbot.setChains(chains);
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
	
	public static TelegramBot initBot(Properties conf, Database db, Markets markets, SwapManager swapManager) {
		TelegramBotsApi telegramBotsApi;
		try {
			telegramBotsApi = new TelegramBotsApi(DefaultBotSession.class);
			TelegramBot tbot = new TelegramBot(conf, db, markets, swapManager);		
			telegramBotsApi.registerBot(tbot);
			
			return tbot;
		} catch (Exception e) {
			e.printStackTrace();
		}
		return null;
	}

	private TelegramBot(Properties conf, Database db, Markets markets, SwapManager swapManager) {
		username = conf.getProperty("t.username");
		token = conf.getProperty("t.token");
		
		log.info("Initializing for {}", username);
		
		withdrawFee = Integer.parseInt(conf.getProperty("withdrawFee", "5"));
		this.markets = markets;
		this.swapManager = swapManager;

		this.db = db;
	}
	
	public boolean validUser(String user) {
		return user!=null && user.startsWith(USER_PREFIX);
	}
	
	public void setChains(LinkedHashMap<String, Chain> chains) {
		this.chains = chains;
		this.signum = chains.get(SignumChain.TICKER_SIGNUM);
	}

	@Override
	public void onUpdateReceived(Update update) {
		//check if the update has a message
		if(update.hasMessage()){
			Message message = update.getMessage();
			
			if(message.getFrom().getIsBot())
				return; // we ignore bots
			
			//check if the message has text. it could also  contain for example a location ( message.hasLocation() )
			if(message.hasText()){
				try {
					handle(message);
				} catch (Exception e) {
					e.printStackTrace();
					log.error(e.getMessage());
				}
			}
		}
	}

	public void sendMessage(String chatId, String txt) throws Exception {
		sendMessage(chatId, null, txt, null);
	}
	
	public void sendMessage(String chatId, String title, String txt, String footer) throws Exception {
		StringBuilder builder = new StringBuilder();
		if(title!=null) {
			title.replace("**", "");
			builder.append("*" + title.toUpperCase() + "*\n\n");
		}
		builder.append(txt.replace("**", "*").replace("!", "/"));
		if(footer != null)
			builder.append("\n\n_" + footer.replace("!", "/") + "_");
		
		if(chatId.startsWith(USER_PREFIX))
			chatId = chatId.replace(USER_PREFIX, "");

		SendMessage msg = new SendMessage();
		msg.setChatId(chatId);
		msg.setParseMode(ParseMode.MARKDOWN);
		msg.setText(builder.toString());
		execute(msg);
	}
	
	private Chain parseChain(String ticker, String chatId, User user) throws Exception {
		Chain chain = chains.get(ticker);
		if(chain == null){
			sendMessage(chatId, getAsMention(user) + " invalid ticker `" + ticker + "`");
		}
		return chain;
	}
	
	private long parseAmount(String amountStr, Chain chain, String chatId, User user) throws Exception {
		long amount = 0;
		try {
			amount = chain.parse(amountStr);
		} catch (Exception e) {
			amount = 0;
		}
		if(amount <= 0){
			sendMessage(chatId, getAsMention(user) + " invalid amount" +
					"\n`" + amountStr + "`");
		}
		return amount;
	}
	
	private String getAsMention(User user) {
		return "[@" + user.getUserName() + "](tg://user?id=" + user.getId() + ")";
	}
	
	private void handle(Message message) throws Exception {
		
		String content = message.getText();
		String chatId = message.getChatId().toString();
		User user = message.getFrom();
		String userID = user.getId().toString();
		
		// store the userID for a given username
		String dbUser = USER_PREFIX + user.getUserName();
		if(!userID.equals(db.getMisc(dbUser)))
			db.setMisc(dbUser, userID);
		
		ArrayList<String> mentions = new ArrayList<>();
		List<MessageEntity> entities = message.getEntities();
		if(entities!=null) {
			for(MessageEntity e : entities) {
				if(e.getType().equals("mention")) {
					// Here we get the mention @user, so we need to remove the @
					String mentionID = db.getMisc(USER_PREFIX + e.getText().substring(1));
					
					if(mentionID == null) {
						sendMessage(chatId, "I still don't know " + e.getText() + ", ask me something like `/bal` so I can pay you the tips.");
					}
					else
						mentions.add(e.getText());
				}
			}
		}
	
		if(content.startsWith("/help") || content.startsWith("/start")) {
			String title = "How can I help you?";
			String txt =
					"/help - Shows this help message\n" + 
					"/tip - Tips each mentioned user with the given amount, syntax: /tip AMOUNT TICKER @user1 @user2 ...\n" + 
					"/bal - Shows all your balances in a DM\n" + 
					"/deposit - Gives you deposit instructions for a given coin, syntax: /deposit TICKER\n" + 
					"/withdraw - Withdraw to the given address, if the amount is zero your entire balance is sent, syntax: /withdraw ADDRESS AMOUNT TICKER\n" +
					"/swap - Swap your coins using liquidity pools\n" +
					"/market - Displays market information, syntax: /market TICKER\n" +
					"/fees - Displays the withdraw fees\n" + 
					"/terms - Shows my terms and conditions";
			String footer = "Valid tickers are SIGNA (default), TRT, and BNB.";
			sendMessage(chatId, title, txt, footer);
		}
		else if(content.startsWith("/deposit")) {
			String[] args = content.split("\\s+");
			String ticker = signum.getTicker();

			if(args.length > 1) {
				ticker = SignumChain.toTicker(args[1]);
			}
			Chain chain = parseChain(ticker, chatId, user);
			if(chain == null)
				return;

			// Send a DM with the deposit details
			chain.showDepositMessage(USER_PREFIX + userID, args);
			if(!chatId.equals(userID)) {
				sendMessage(chatId, getAsMention(user) +  " I've just sent you a private message with instructions. "
						+ "If that didn't work, please send me a private message.");
			}
		}
		else if(content.startsWith("/market")) {
			String[] args = content.split("\\s+");
			String ticker = signum.getTickerDisplay();

			if(args.length > 1) {
				ticker = args[1].toUpperCase();
			}
			String market = "BTC-" + ticker;
			String bittrex = "[Bittrex](https://bittrex.com/Account/Register?referralCode=CTV-QLZ-44E)";
			String description = ticker + " " + bittrex + " market in BTC";
			NumberFormat baseFormat = btcFormat;
			if(ticker.equals("BTC")) {
				market = "USD-BTC";
				description = "BTC " + bittrex + " market in USD";
				baseFormat = usdFormat;
			}
			
			StringBuilder builder = new StringBuilder();
			Price p = markets.getPrice(market);
			if(p == null || p.last==0 || p.bid==0 || p.ask==0) {
				builder.append("I'm not sure about prices right now, check again later.");
			}
			else {
				builder.append(description);
				builder.append("\nLast: " + baseFormat.format(p.last));
				builder.append("\nBid: " + baseFormat.format(p.bid));
				builder.append("\nAsk: " + baseFormat.format(p.ask));
				builder.append("\n24h Volume: " + baseFormat.format(p.volume));
				
				builder.append("\n24h % Change: " + p.change);
			}
			sendMessage(chatId, null, builder.toString(), "Updated every minute.");
			
		}
		else if(content.startsWith("/terms")) {				
			String title = "My terms and conditions";
			String txt =
					"All operations I provide are **for fun only**."
					+ " Your balance is meant to be actively used for sending and"
					+ " receiving tips and not for long term storage of coins."
					+ " Consider adding Two-Factor authentication for your account"
					+ " to be extra safe."
					+ " All operations are final and cannot be reverted."
					+ " Be **extra careful with impersonators asking for a deposit**."
					+ " I never send you a deposit message if you don't ask."
					+ " Always check my username "
					+ "(`" + this.username + "`)"
					+ " and my BOT badge.";
			String footer = "Only keep here a balance that will not hurt you in case"
					+ " there is a hack or any other catastrophic event."
					+ " I might not be able to refund you in case something goes terribly wrong.";
			sendMessage(chatId, title, txt, footer);
		}
		else if(content.startsWith("/bal")) {
			String[] args = content.split("\\s+");
			boolean sendHere = args.length > 1 && args[1].equals("here");

			StringBuilder builder = new StringBuilder();
			builder.append(getAsMention(user) + " your balance:");

			boolean hasAny = false;
			if(chains != null) {
				for(Chain chain : chains.values()) {
					long balance = chain.getBalance(USER_PREFIX + userID);
					if(balance <= 0L)
						continue;
					String msg = "\n**" +
							chain.getTicker() + " " +
							chain.format(balance) + "**";
					double usdPrice = markets.getSellPrice("USD-" + chain.getTicker());
					if(usdPrice <= 0){
						// check if this as a SIGNA price
						long signaPrice = chain.getSignaPrice();
						if(signaPrice > 0) {
							usdPrice = markets.getSellPrice("USD-SIGNA");
							usdPrice *= signaPrice;
						}
					}
					if(usdPrice > 0) {
						long usdAmount = (long)(((float)usdPrice)*balance/Coin.COIN.value);
						msg += " (~" + usdFormat.format(usdAmount) + " USD)";
					}
					builder.append(msg);
					hasAny = true;
				}
			}
			if(!hasAny) {
				builder.append("\nSorry, you don't have any balance right now.");
				builder.append("\nAsk your friends for a /tip or make a /deposit.");
			}
			else
				builder.append("\nIf you want to move out your coins, /withdraw.");

			if(!userID.equals(chatId) && !sendHere) {
				sendMessage(chatId, getAsMention(user) +  " I've just sent you a private message with your balances. "
						+ "If that didn't work, please send me a private message.");

			}
			sendMessage(sendHere ? chatId : userID, builder.toString());
		}
		else if(content.startsWith("/fees")) {
			String title = "Withdrawal fees";
			StringBuilder builder = new StringBuilder();
			builder.append(getAsMention(user) + " there is a " + 
					((float)withdrawFee/10) + "% withdrawal fee plus network (gas) fees as follows");
			for(Chain chain : chains.values()) {
				builder.append("\n*" + chain.getTicker() + "* " + chain.getFeeText());
			}
			String footer = "Fees apply only on withdrawals, all other operations are feeless.";
			sendMessage(chatId, title, builder.toString(), footer);
		}
		else if(content.startsWith("/swap")) {
			// !swap AMOUNT SIGNA for TRT
			String[] args = content.split("\\s+");
			if(args.length!=5) {
				boolean hasAny = false;
				
				if(args.length < 2) {
					sendMessage(chatId, getAsMention(user) +  " tell me the coin you want to swap to check on prices, for example:\n"
							+ "`!swap SIGNA`");
					return;
				}
				Chain xChain = chains.get(SignumChain.toTicker(args[1]));
				if(xChain == null) {
					sendMessage(chatId, getAsMention(user) + " `" + args[1] + "` is not a valid ticker.");
					return;
				}
				
				// show what we have
				StringBuilder builder = new StringBuilder();
				builder.append(getAsMention(user) + " so you want to swap your **" + xChain.getTicker() + "**, check these options:");
				
				for(Chain yChain : chains.values()) {
					if(yChain == xChain)
						continue;

					boolean inverted = false;
					LiquidityPool pool = swapManager.findPool(xChain.getTicker(), yChain.getTicker());
					if(pool == null) {
						inverted = true;
						pool = swapManager.findPool(yChain.getTicker(), xChain.getTicker());
					}
					if(pool != null) {
						if(pool.getYBalance() == 0 || pool.getXBalance() == 0)
							continue;
						long price = (long)(pool.getYBalance() * (double)xChain.parse("1") / pool.getXBalance());
						if(inverted)
							price = (long)(pool.getXBalance() * (double)xChain.parse("1") / pool.getYBalance());
						if(price <= 0)
							continue;

						long xin = inverted ? pool.getYBalance() : pool.getXBalance();
						xin /= 100;

						hasAny = true;									
						String priceMsg = "**" + yChain.format(price) + " " + yChain.getTicker() + "** per " + xChain.getTicker() + ", just hit me:";
						String cmd = "`/swap " + xChain.format(xin) + " " + xChain.getTicker()
						+ " for " + yChain.getTicker() + "`";
						
						// cmd += " x0 " + pool.getXBalance() + " y0 " + pool.getYBalance();

						builder.append("\n" + priceMsg + "\n" + cmd);
					}
				}
				String desc = builder.toString();
				String footer = null;
				
				if(!hasAny)
					desc = getAsMention(user) + " I don't have a liquidity pool available for **" + xChain.getTicker() + "** right now , please ask again later.";
				else {
					footer = "You can swap smaller amounts."
						+ " Prices are defined from the liquidity pool balances and can suffer price slippage."
						+ " There is a 0.25 % trading fee.";
				}
				sendMessage(chatId, null, desc, footer);
			}
			else {
				// !swap AMOUNT SIGNA for BTC
				String amountStr = args[1];
				String xTicker = SignumChain.toTicker(args[2]);
				String forStr = args[3];
				String yTicker = SignumChain.toTicker(args[4]);
				
				Chain xChain = chains.get(xTicker);
				Chain yChain = chains.get(yTicker);
				
				long amount = 0;
				if(xChain != null)
					amount = parseAmount(amountStr, xChain, chatId, user);
				if(amount <= 0 || xChain == null || yChain == null || xChain == yChain || !"for".equals(forStr)) {
					sendMessage(chatId, getAsMention(user) + " invalid command, a valid example would be\n"
							+ "`!swap 10 SIGNA for TRT`");
					return;
				}
				
				LiquidityPool pool = swapManager.findPool(xTicker, yTicker);
				if(pool == null)
					pool = swapManager.findPool(yTicker, xTicker);
				if(pool == null) {
					sendMessage(chatId, getAsMention(user) + " I don't have a liquidity pool for swaping " +
							"`" + xTicker + "` and `" + yTicker + "`");
					return;
				}

				try {
					long yAmount = swapManager.makeSwap(USER_PREFIX + userID, xTicker, yTicker, amount);
					String title = "Swapped!";
					String desc = getAsMention(user) +
							" you just swapped **" + xChain.format(amount) + " " + xChain.getTicker() + "** "
							+ " for **" + yChain.format(yAmount) + " " + yChain.getTicker() + "**.";
					String footer = "Check your /balance or call for /help.";
					sendMessage(chatId, title, desc, footer);
				}
				catch (Exception e) {
					sendMessage(chatId, getAsMention(user) + " " + e.getMessage());
					return;
				}					
			}
		}
		else if(content.startsWith("/withdraw")) {
			String[] args = content.split("\\s+");

			String address = null;
			String amount = null;
			String ticker = SignumChain.TICKER_SIGNUM;

			if(args.length < 2) {
				sendMessage(chatId, getAsMention(user) + " inconmplete withdraw command. "
						+ "A valid example would be\n`/withdraw S-JJQS-MMA4-GHB4-4ZNZU 10 SIGNA`");
				return;
			}

			// just the address
			address = args[1];
			if(args.length > 2) {
				amount = args[2];
				if(amount.equals("0"))
					amount = null; // all balance
			}
			if(args.length > 3) {
				ticker = SignumChain.toTicker(args[3]);
			}

			Chain chain = parseChain(ticker, chatId, user);
			if(chain == null)
				return;

			try {
				chain.withdraw(USER_PREFIX + userID, address, amount, withdrawFee);
			} catch (Exception e) {
				sendMessage(userID, e.getMessage());
				return;
			}
			if(!chatId.equals(userID)) {
				sendMessage(chatId, getAsMention(user) + " I'll DM you the withdraw details.");
			}
		}
		else if(content.startsWith("/tip")) {
			if(chatId.equals(userID)) {
				sendMessage(chatId, "You cannot tip with a DM, only in a group");
				return;
			}
			String sponsor = USER_PREFIX + userID;

			// !tip AMOUNT TICKER @mention
			String[] args = content.split("\\s+");
			if(args.length < 4) {
				sendMessage(chatId, getAsMention(user) + " this is an invalid tip command\n"
						+ "```" + content + "```a valid example would be `/tip 10 TRT @user`");
				return;
			}

			String ticker = SignumChain.toTicker(args[2]);
			long scale = 1L;
//			if(ticker.equals("SATOSHIS") || ticker.equals("SATS")) {
//				scale = 100000000L;
//				ticker = BitcoinChain.BTC_TICKER;
//			}
			Chain chain = parseChain(ticker, chatId, user);
			if(chain == null)
				return;

			String amountStr = args[1];
			long amount = parseAmount(amountStr, chain, chatId, user);
			if(amount <= 0)
				return;
			
			amount /= scale;
			if(amount > chain.getMaxTip()) {
				sendMessage(chatId, getAsMention(user) + " you are trying to tip too much " + ticker);
				return;			
			}

			if(mentions.size()==0) {
				sendMessage(chatId, getAsMention(user) + " no valid users mentioned for me to tip.");
				return;
			}

			long requiredAmount = amount*mentions.size();
			long balance = db.getBalance(sponsor, ticker);
			if(requiredAmount > balance) {
				sendMessage(chatId, getAsMention(user) + " you don't have enough balance");
				return;
			}

			String txid = "t:" + chatId + ":" + message.getDate() + ":tip";

			// remove balance from user
			db.changeBalance(sponsor, ticker, -requiredAmount);
			db.recordTransaction(sponsor, ticker, txid, -requiredAmount);

			String desc = getAsMention(user) + " has tipped *" + chain.format(amount) + " " + ticker + "*";
			// add balance to receivers
			for (int i = 0; i < mentions.size(); i++) {
				String memberID = db.getMisc(USER_PREFIX + mentions.get(i));

				db.changeBalance(USER_PREFIX + memberID, ticker, amount);
				db.recordTransaction(USER_PREFIX + memberID, ticker, txid, amount);

				desc += " " + mentions.get(i);
			}

			String title = "New tip!";
			String footer = "Check your balance with the /bal command.";

			sendMessage(chatId, title, desc, footer);
		}
	}

	@Override
	public String getBotUsername() {
		return username;
	}

	@Override
	public String getBotToken() {
		return token;
	}

}
