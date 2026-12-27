package harvey.chain;

import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;

import org.apache.commons.codec.binary.Hex;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import signumj.crypto.SignumCrypto;
import signumj.entity.SignumAddress;
import signumj.entity.SignumID;
import signumj.entity.SignumValue;
import signumj.entity.response.Account;
import signumj.entity.response.AssetBalance;
import signumj.entity.response.AssetOrder;
import signumj.entity.response.FeeSuggestion;
import signumj.entity.response.Transaction;
import signumj.entity.response.TransactionAppendix;
import signumj.entity.response.TransactionBroadcast;
import signumj.response.appendix.EncryptedMessageAppendix;
import signumj.response.appendix.PlaintextMessageAppendix;
import signumj.response.attachment.AssetTransferAttachment;
import signumj.service.NodeService;
import signumj.util.SignumUtils;
import harvey.Chain;
import harvey.Database;
import harvey.DiscordBot;
import harvey.TelegramBotInterface;
import io.reactivex.Single;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.User;

public class BurstChain extends TimerTask implements Chain {

    public static final String TICKER_BURST = "BURST";
    public static final String TICKER_SIGNA = "SIGNA";
	public static final String SYMBOL = "\uA7A8";
	public static final SignumValue ONE_BURST = SignumValue.fromSigna(1);

	private MessageDigest digest;
	private Logger log = LoggerFactory.getLogger(BurstChain.class);

	private Database db;

	private JDA jda;
	private TelegramBotInterface tbot;

	private String botId;

	private NodeService NS;
	private SignumAddress address;
	private int nconfs;
	private SignumValue maxtip;

	private String passphrase;

	private byte[] pubkey;
	private byte[] privkey;

	private boolean testnet;

	private FeeSuggestion suggestedFee;
	private Account wallet;

	private Set<String> pendingTxs = new HashSet<>();
	private HashMap<String, Token> tokens = new HashMap<>();
  private int blockHeight;

	public static class Token {
		SignumID id;
		String ticker;
		long balance;
		long factor;
		long price;
	}

	public static void main(String[] args) throws Exception {
		FileInputStream input = new FileInputStream(DiscordBot.DEF_CONF_FILE);
		Properties conf = new Properties();
		conf.load(input);

		BurstChain burst = new BurstChain(conf, null, null, null);
		BurstTokenChain TRT = new TRTChain(burst);

		burst.run();
		System.out.println(TRT.getWalletBalance());
	}

	public BurstChain(Properties conf, Database db, JDA jda, TelegramBotInterface tbot) {
		this.db = db;
		this.jda = jda;
		this.tbot = tbot;

		botId = conf.getProperty("botId");

		passphrase = conf.getProperty("BURST.passphrase");
		String node = conf.getProperty("BURST.node");
		nconfs = Integer.parseInt(conf.getProperty("BURST.nconfs", "1"));
		testnet = conf.getProperty("BURST.testnet", "true").equals("true");
		maxtip = SignumValue.fromSigna(conf.getProperty("BURST.maxtip", "10000"));

	    // Address prefix and coin name
        SignumUtils.setAddressPrefix(isTestnet() ? "TS" : "S");
        SignumUtils.addAddressPrefix("BURST");
        SignumUtils.setValueSuffix("SIGNA");

		address = SignumCrypto.getInstance().getAddressFromPassphrase(passphrase);
		pubkey = SignumCrypto.getInstance().getPublicKey(passphrase);
		privkey = SignumCrypto.getInstance().getPrivateKey(passphrase);

		if(node==null || node.length()==0) {
			log.warn("no node set or no db available, not listening");
		}
		else {
		    NS = NodeService.getUseBestInstance(true, "harvey-bot", node.split(";"));

			Timer timer = new Timer("BURST timer");
			timer.scheduleAtFixedRate(this, 0, 30_000);

			log.info("listening for {}", address.getFullAddress());
		}
	}

    @Override
    public String getTicker() {
        return TICKER_BURST;
    }

    @Override
    public String getTickerDisplay() {
        return TICKER_SIGNA;
    }

	@Override
	public String getSymbol() {
		return SYMBOL;
	}

	@Override
	public boolean isTestnet() {
		return testnet;
	}

	@Override
	public void showDepositMessage(String user, String[] args) {
		showDepositMessage(user, getTicker(), TICKER_SIGNA);
	}

	public NodeService getNodeService(){
		return NS;
	}

	public void showDepositMessage(String user, String ticker, String displayTicker) {
		try {
			String depositAddress = db.getAddress(user, ticker);
			int addressSeed = 0;
			while(depositAddress == null) {
				if(digest == null)
					digest = MessageDigest.getInstance("SHA-256");

				// create a new one
				byte[] hash = digest.digest((user+ticker+addressSeed).getBytes(StandardCharsets.UTF_8));
				depositAddress = Hex.encodeHexString(hash).substring(32);

				if(db.getUser(depositAddress, getTicker())!=null) {
					// only if this is not already associated to another user,
					// probably not needed but better safe than sorry
					depositAddress = null;
					addressSeed++;
					continue;
				}
				db.setAddress(user, ticker, depositAddress);
			}
			log.info("show deposit, user: {}, ticker: {}, displayTicker: {}, address: {}", user, ticker, displayTicker, address);

			String title = "Deposit instructions";
			String msg = "Please deposit " + (testnet ? "TESTNET" : "") + " **" + displayTicker + "** to\n`" + address.getFullAddress() + "`"
					+ "\nWith the **following memo message** (either encrypted or plain text)\n`" + depositAddress + "`";
			String footer = "If you forget the message your deposit will not be routed to your account, "
					+ "your deposit will be available after " + nconfs + " confirmations.";

			if(tbot!=null && tbot.validUser(user)) {
				// telegram version
				tbot.sendMessage(user, title, msg, footer);
			}
			else {
				EmbedBuilder builder = new EmbedBuilder();

				builder.setTitle(title);

				builder.setDescription(msg);

				builder.setFooter(footer);

				User jdaUser = jda.retrieveUserById(user).complete();
				if(jdaUser != null)
					jdaUser.openPrivateChannel().flatMap(channel ->
					channel.sendMessageEmbeds(builder.build())).queue();
				else
					log.error("Could not get the jda user for id {}", user);
			}
		}
		catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
	}

	@Override
	public String getFeeText() {
		return suggestedFee.getCheapFee().toUnformattedString() + " (budget fee)";
	}

	public SignumValue getTransactionFee() {
		return suggestedFee.getCheapFee();
	}

	@Override
	public String format(long value) {
		return SignumValue.fromNQT(value).toUnformattedString();
	}

	@Override
	public long parse(String value) {
		return SignumValue.fromSigna(value).longValue();
	}

	@Override
	public long getBalance(String user) {
		return getBalance(user, TICKER_BURST);
	}

	public long getBalance(String user, String ticker) {
		try {
			return db.getBalance(user, ticker);
		}
		catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return 0L;
	}

	@Override
	public long getMaxTip() {
		return maxtip.longValue();
	}

	@Override
	public void withdraw(String user, String userAddress, String amount, int withdrawFee) throws Exception {
		long balance = db.getBalance(user, TICKER_BURST);

		SignumAddress recipient;

		try {
			recipient = SignumAddress.fromRs(userAddress);
		}
		catch (Exception e) {
			throw new Exception("invalid address:\n`" + userAddress + "`");
		}
		if(NS==null) {
			throw new Exception(getTicker() + " under maintenance, try again later");
		}

		SignumValue networkFee = suggestedFee.getCheapFee();
		SignumValue withdrawAmount;
		if(amount!=null) {
			withdrawAmount = SignumValue.fromSigna(amount);
			if(withdrawAmount.longValue() <= 0)
				throw new Exception("invalid amount `" + amount + "`");
		}
		else {
			withdrawAmount = SignumValue.fromNQT(balance);
		}

		SignumValue amountToSend = SignumValue.fromNQT(withdrawAmount.longValue()
				- networkFee.longValue()
				- (withdrawAmount.longValue()*withdrawFee)/1000);
		if(amountToSend.longValue() <= 0)
			throw new Exception("not enough balance to pay the transaction fee");

		if(withdrawAmount.longValue() > balance)
			throw new Exception("not enough balance");

		if(withdrawAmount.longValue() > wallet.getBalance().longValue()) {
			String msg = "not enough SIGNA balance on my hot wallet, try again later";
			log.warn(msg);
			throw new Exception(msg);
		}

		// first adjust balances
		db.changeBalance(user, TICKER_BURST, -withdrawAmount.longValue());
		// fees go to BOT user
		long fees = withdrawAmount.longValue() - networkFee.longValue() - amountToSend.longValue();
		db.changeBalance(botId, TICKER_BURST, fees);

		Single<byte[]> utx = NS.generateTransaction(recipient, pubkey, amountToSend, networkFee, 1440, null);
		TransactionBroadcast tb = signTransaction(utx);

		// Then record the TX (in case there is some problem people are unable to drain the account)
        db.recordTransaction(user, TICKER_BURST, tb.getTransactionId().getID(), -withdrawAmount.longValue());
        db.recordTransaction(botId, TICKER_BURST, tb.getTransactionId().getID(), fees);

		log.info("{} withdraw {} to {}", user, withdrawAmount.longValue(), userAddress);

		String title = "Withdraw has been broadcast!";
		String desc = "Transaction ID of your withdrawal:\n"
				+ "`" + tb.getTransactionId().getID() + "`";
		String footer = "Check your balance with the !bal command.";

		if(tbot!=null && tbot.validUser(user)) {
			// telegram user
			tbot.sendMessage(user, title, desc, footer);
		}
		else {
			User userJDA = jda.retrieveUserById(user).complete();
			if(userJDA != null && !userJDA.getId().equals(botId)) {
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle(title);
				builder.setDescription(desc);
				builder.setFooter(footer);

				userJDA.openPrivateChannel().flatMap(channel ->
				channel.sendMessageEmbeds(builder.build())).queue();
			}
		}
	}

	public void withdrawToken(BurstTokenChain tokenChain, String user, String userAddress, String amount, int withdrawFee) throws Exception {
		String ticker = tokenChain.getTicker();

		long balance = db.getBalance(user, ticker);
		long burstBalance = db.getBalance(user, TICKER_BURST);

		SignumAddress recipient;

		try {
			recipient = SignumAddress.fromRs(userAddress);
		}
		catch (Exception e) {
			throw new Exception("invalid address:\n`" + userAddress + "`");
		}
		if(NS==null) {
			throw new Exception(ticker + " under maintenance, try again later");
		}

		SignumValue networkFee = suggestedFee.getCheapFee();
		long withdrawAmount;
		if(amount!=null) {
			withdrawAmount = tokenChain.parse(amount);
			if(withdrawAmount <= 0)
				throw new Exception("invalid amount `" + amount + "`");
		}
		else {
			withdrawAmount = balance;
		}

		SignumValue amountToSend = SignumValue.fromNQT(withdrawAmount
				- (withdrawAmount*withdrawFee)/1000);
		if(networkFee.longValue() > burstBalance)
			throw new Exception("not enough SIGNA balance to pay the transaction fee");

		if(withdrawAmount > balance)
			throw new Exception("not enough balance");

		if(withdrawAmount > tokenChain.getWalletBalance()) {
			String msg = "not enough " + ticker + " balance on my hot wallet, try again later";
			log.warn(msg);
			throw new Exception(msg);
		}

		// change the balances
		db.changeBalance(user, TICKER_BURST, -networkFee.longValue());
		db.changeBalance(user, ticker, -withdrawAmount);


		Single<byte[]> utx = NS.generateTransferAssetTransaction(pubkey, recipient,
				tokens.get(ticker).id, amountToSend, null, networkFee, 1440);
		TransactionBroadcast tb = signTransaction(utx);

		// and then record it
		db.recordTransaction(user, TICKER_BURST, tb.getTransactionId().getID(), -networkFee.longValue());
		db.recordTransaction(user, ticker, tb.getTransactionId().getID(), -withdrawAmount);

		// fees go to BOT user
		long fees = withdrawAmount - amountToSend.longValue();
		String botId = jda.getSelfUser().getId();
		db.changeBalance(botId, ticker, fees);
		db.recordTransaction(botId, ticker, tb.getTransactionId().getID(), fees);

		log.info("{} withdraw {} to {}", user, withdrawAmount, userAddress);

		String title = "Withdraw has been broadcast!";
		String desc = "Transaction ID of your withdrawal:\n"
				+ "`" + tb.getTransactionId().getID() + "`";
		String footer = "Check your balance with the !bal command.";

		if(tbot!=null && tbot.validUser(user)) {
			// telegram version
			tbot.sendMessage(user, title, desc, footer);
		}
		else {
			User userJDA = jda.retrieveUserById(user).complete();
			if(userJDA != null && !userJDA.getId().equals(botId)) {
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle(title);
				builder.setDescription(desc);
				builder.setFooter(footer);

				userJDA.openPrivateChannel().flatMap(channel ->
				channel.sendMessageEmbeds(builder.build())).queue();
			}
		}
	}

	public TransactionBroadcast signTransaction(Single<byte[]> utx){
		Single<TransactionBroadcast> tx = utx.flatMap(unsignedTransactionBytes -> {

			byte[] signedTransactionBytes = SignumCrypto.getInstance().signTransaction(privkey, unsignedTransactionBytes);

			return NS.broadcastTransaction(signedTransactionBytes);
		});
		return tx.blockingGet();
	}

	@Override
	public void run() {

		try{
			log.debug("checking blockchain");

			suggestedFee = NS.suggestFee().blockingGet();
			wallet = NS.getAccount(address).blockingGet();
			blockHeight = NS.getBlocks(0, 1).blockingGet()[0].getHeight();

			// Update the supported token balances
			for(Token token : tokens.values()) {
				log.debug("Checking balances for token id {}", token.id.getID());

				for(AssetBalance b : wallet.getAssetBalances()) {
					if(b.getAssetId().getSignedLongId() == token.id.getSignedLongId()) {
						token.balance = b.getBalance().longValue();
						log.debug("Token {} balance is {}", token.ticker, token.balance);
					}
				}

				token.price = 0;
				AssetOrder[] bids = NS.getBidOrders(token.id).blockingGet();
				AssetOrder[] asks = NS.getAskOrders(token.id).blockingGet();
				if(bids.length > 0 && asks.length > 0) {
					token.price = (bids[0].getPrice().longValue() + asks[0].getPrice().longValue()) / 2;
				}
			}

			ArrayList<Transaction> txs = new ArrayList<>();

			Transaction utx[] = NS.getUnconfirmedTransactions(address).blockingGet();
			for (int i = 0; i < utx.length; i++) {
				txs.add(utx[i]);
			}
			Transaction ctxs[] = NS.getAccountTransactions(address, 0, 100, false).blockingGet();
			for (int i = 0; i < ctxs.length; i++) {
				txs.add(ctxs[i]);
			}

			int lastBlockRecorded = 0;

			for (Transaction tx : txs) {

				if(tx.getBlockHeight() < lastBlockRecorded)
					break;

				// Needed because some transactions can be at random order inside the same block
				boolean txRecorded = db.isTransactionRecorded(TICKER_BURST, tx.getId().getID());
				for(Token t : tokens.values()) {
					if(!txRecorded)
						txRecorded = db.isTransactionRecorded(t.ticker, tx.getId().getID());
				}
				if(txRecorded) {
					// keep monitoring the more recent blocks only
					lastBlockRecorded = tx.getBlockHeight() - nconfs;
					continue;
				}

				boolean confirmed = tx.getConfirmations() >= nconfs;

				Token token = null;

				if(tx.getAppendages()!=null && tx.getAppendages().length > 0
						&& tx.getRecipient().getSignedLongId()==address.getSignedLongId()) {

					long amount = tx.getAmount().longValue();

					if(tx.getType()==2 && tx.getSubtype()==1) {
						// received a token
						AssetTransferAttachment tokenTransfer = (AssetTransferAttachment) tx.getAttachment();
						amount = SignumValue.fromNQT(tokenTransfer.getQuantityQNT()).longValue();
						for(Token t : tokens.values()) {
							if(t.id.getID().equals(tokenTransfer.getAsset())) {
								token = t;
								break;
							}
						}
						if(token == null) {
							log.info("Received an unsupported token {}", tokenTransfer.getAsset());
							// record it so we don't go for it again later
							db.recordTransaction(botId, TICKER_BURST, tx.getId().getID(), 0);
							continue;
						}
					}

					// zero amount messages are ignored
					if(amount <= 0) {
						log.info("Ignoring zero amount tx {}", tx.getId().getID());
						continue;
					}

					String txid = tx.getId().getID();
					TransactionAppendix append = tx.getAppendages()[0];
					String userAddress = null;

					if(append instanceof PlaintextMessageAppendix) {
						PlaintextMessageAppendix appendMessage = (PlaintextMessageAppendix) append;
						log.debug("plain text message on txid {}", txid);

						userAddress = appendMessage.getMessage();
						if(userAddress.length() > 32)
							continue;
					}
					if(append instanceof EncryptedMessageAppendix) {
						EncryptedMessageAppendix appendMessage = (EncryptedMessageAppendix) append;
						log.debug("encrypted message on txid {}", txid);

						try {
						  byte[] rawMessage = appendMessage.getEncryptedMessage().decrypt(privkey, tx.getSenderPublicKey());
						  userAddress = new String(rawMessage);
						}
						catch (Exception e) {
                          log.error("Cannot decrypt message {}", e.getMessage());
                        }

						if(userAddress==null || userAddress.length() > 32) {
						  // record it so we don't go for it again later
						  db.recordTransaction(botId, TICKER_BURST, tx.getId().getID(), 0);
						  continue;
						}
					}

					String ticker = token == null ? getTicker() : token.ticker;
					String tickerDisplay = token == null ? getTickerDisplay() : token.ticker;
					if(userAddress!=null) {

						String user = db.getUser(userAddress, ticker);
						if(user == null) {
							log.info("transaction {}, address {} has no user associated", txid, userAddress);
							continue;
						}

						if(confirmed && !db.isTransactionRecorded(ticker, txid)) {
							log.info("transaction {} confirmed for address {}", txid, userAddress);

							db.recordTransaction(user, ticker, txid, amount);
							db.changeBalance(user, ticker, amount);
							pendingTxs.remove(txid);
						}

						if(confirmed || !pendingTxs.contains(txid)) {
							// report we got the deposit
							String title = "Deposit " + (confirmed ? "confirmed!" : "detected");
							String desc = "Your deposit of **" + SignumValue.fromNQT(amount * (token==null ? 1 : token.factor)).toUnformattedString()
									+ " " + tickerDisplay + "** " + (confirmed ? "was confirmed." :
											"was detected, it will be available after " + nconfs + " confirmations.");
							String footer = "Txid: " + txid + ". Check your balance with the !bal command.";

							if(tbot!=null && tbot.validUser(user)) {
								tbot.sendMessage(user, title, desc, footer);
							}
							else {
								if(jda!=null) {
									User userJDA = jda.retrieveUserById(user).complete();
									if(userJDA != null && !userJDA.getId().equals(jda.getSelfUser().getId())) {
										EmbedBuilder builder = new EmbedBuilder();
										builder.setTitle(title);
										builder.setDescription(desc);
										builder.setFooter(footer);

										userJDA.openPrivateChannel().flatMap(channel ->
										channel.sendMessageEmbeds(builder.build())).queue();
									}
								}
							}
						}
						if(!confirmed && !pendingTxs.contains(txid)) {
							log.info("transaction {} identified for address {}", txid, userAddress);
							pendingTxs.add(txid);
						}
					}
				}
			}
		}
		catch (Exception e) {
			log.error(e.getMessage());
			e.printStackTrace();
			return;
		}
	}

	@Override
	public long getWalletBalance() {
		return wallet.getBalance().longValue();
	}

	@Override
	public long getBurstPrice() {
		return 0;
	}

	@Override
	public double getUSDPrice() {
		return 0;
	}

	@Override
	public long getHeight() {
	  return blockHeight;
	}

	public Token addToken(String id, String ticker, long factor) {
		Token token = new Token();
		token.id = SignumID.fromLong(id);
		token.ticker = ticker;
		token.factor = factor;
		tokens.put(token.ticker, token);

		return token;
	}
}
