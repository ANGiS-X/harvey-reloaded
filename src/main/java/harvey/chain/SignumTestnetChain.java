package harvey.chain;

import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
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
import signumj.entity.response.Block;
import signumj.entity.response.FeeSuggestion;
import signumj.entity.response.Transaction;
import signumj.entity.response.TransactionAppendix;
import signumj.entity.response.TransactionBroadcast;
import signumj.response.appendix.EncryptedMessageAppendix;
import signumj.response.appendix.PlaintextMessageAppendix;
import signumj.response.attachment.AssetTransferAttachment;
import signumj.service.NodeService;
import harvey.Chain;
import harvey.Database;
import harvey.Database.Booking;
import harvey.DiscordBot;
import harvey.Notifier;
import harvey.TelegramBotInterface;
import io.reactivex.Single;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.User;

public class SignumTestnetChain extends TimerTask implements Chain {

    public static final String TICKER_TSIGNA = "TSIGNA";
	public static final SignumValue ONE_SIGNA = SignumValue.fromSigna(1);

	private MessageDigest digest;
	private Logger log = LoggerFactory.getLogger(SignumTestnetChain.class);

	private Database db;
	private SignumWithdrawals withdrawals;
	private PendingPayments pendingPayments;

	private JDA jda;
	private TelegramBotInterface tbot;

	private String botId;

	SignumChain mainnet;
	private NodeService NS;
	private SignumAddress address;
	private int nconfs;
	private SignumValue maxtip;

	private String passphrase;

	private byte[] pubkey;
	private byte[] privkey;

	private FeeSuggestion suggestedFee;
	private Account wallet;

	private Set<String> pendingTxs = new HashSet<>();
	private Set<String> loggedTxs = new HashSet<>();
	private HashMap<String, Token> tokens = new HashMap<>();
  	private int blockHeight;

	private String addressPrefix = "TS";

	private long rewardTimer = 0;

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

		SignumChain mainnet = new SignumChain(conf, null, null, null);

		SignumTestnetChain signum = new SignumTestnetChain(mainnet, conf, null, null, null);

		signum.run();
	}

	public SignumTestnetChain(SignumChain mainnet, Properties conf, Database db, JDA jda, TelegramBotInterface tbot) {
		this.db = db;
		this.jda = jda;
		this.tbot = tbot;
		this.mainnet = mainnet;

		botId = conf.getProperty("botId");
		if((botId == null || botId.isEmpty()) && jda != null)
			botId = jda.getSelfUser().getId();

		passphrase = conf.getProperty("SIGNUM_TESTNET.passphrase");
		String node = conf.getProperty("SIGNUM_TESTNET.node");
		nconfs = Integer.parseInt(conf.getProperty("SIGNUM_TESTNET.nconfs", "1"));
		pendingPayments = new PendingPayments(db, nconfs);
		maxtip = SignumValue.fromSigna(conf.getProperty("SIGNUM_TESTNET.maxtip", "10000"));

		address = SignumCrypto.getInstance().getAddressFromPassphrase(passphrase);
		pubkey = SignumCrypto.getInstance().getPublicKey(passphrase);
		privkey = SignumCrypto.getInstance().getPrivateKey(passphrase);

		if(node==null || node.length()==0) {
			log.warn("no node set or no db available, not listening");
		}
		else {
		    NS = NodeService.getUseBestInstance(true, "harvey-bot", node.split(";"));
			if(db != null) {
				withdrawals = new SignumWithdrawals(db, getTicker(), SignumWithdrawals.connect(node.split(";")),
						new Notifier(jda, tbot)::send);
			}

			Timer timer = new Timer("Signum testnet timer");
			timer.scheduleAtFixedRate(this, 0, 30_000);

			log.info("listening for {}", address.getFullAddress());
		}
	}

    @Override
    public String getTicker() {
        return "TSIGNA";
    }

    @Override
    public String getTickerDisplay() {
        return "TSIGNA";
    }

	@Override
	public String getSymbol() {
		return getTicker();
	}

	@Override
	public boolean isTestnet() {
		return false;
	}

	@Override
	public void showDepositMessage(String user, String[] args) {
		showDepositMessage(user, getTicker(), getTicker());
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
			String msg = "Please deposit TESTNET **" + displayTicker + "** to\n`TS-" + address.getRawAddress() + "`"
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
	public List<String> getPending(String user) throws Exception {
		return pendingPayments.describe(user, getTicker(), this::format);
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
		return getBalance(user, getTicker());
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
		long balance = db.getBalance(user, getTicker());

		SignumAddress recipient;

		try {
			String RS = userAddress;
			if (!RS.startsWith(addressPrefix+"-")) {
				throw new Exception();
			}
			RS = RS.substring(addressPrefix.length() + 1);
			// Remove the public key if present
			String shortRS = RS.substring(0, 20);
			recipient = SignumAddress.fromId(SignumCrypto.getInstance().rsDecode(shortRS));

			if(RS.length() > 21) {
				// check if there is a public key
				String publicKeyBase36 = RS.substring(21);
				byte []publicKey = SignumCrypto.getInstance().parseBase36String(publicKeyBase36);

				SignumAddress addressCheck = SignumCrypto.getInstance().getAddressFromPublic(publicKey);
				if(addressCheck.getSignumID().getSignedLongId() != recipient.getSignumID().getSignedLongId()) {
					throw new IllegalArgumentException("Reed-Solomon address and public key mismatch");
				}
				recipient.setPublicKey(publicKey);
			}
		}
		catch (Exception e) {
			throw new Exception("invalid address:\n`" + userAddress + "`");
		}
		if(NS==null || withdrawals==null) {
			throw new Exception(getTicker() + " under maintenance, try again later");
		}

		if(suggestedFee == null || wallet == null) {
			throw new Exception(getTicker() + " is still starting up, try again in a minute");
		}
		if(recipient.getSignedLongId() == address.getSignedLongId()) {
			throw new Exception("this is my own address, please withdraw to your own wallet");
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
			String msg = "not enough TESTNET SIGNA balance on my hot wallet, try again later";
			log.warn(msg);
			throw new Exception(msg);
		}

		// fees go to BOT user
		long fees = withdrawAmount.longValue() - networkFee.longValue() - amountToSend.longValue();

		byte[] signedTx = sign(NS.generateTransaction(recipient, pubkey, amountToSend, networkFee,
				SignumWithdrawals.DEADLINE_MINUTES, null));
		withdrawals.start(user, signedTx, Arrays.asList(
				new Booking(user, getTicker(), -withdrawAmount.longValue()),
				new Booking(botId, getTicker(), fees)));

		log.info("{} withdraw {} to {}", user, withdrawAmount.longValue(), userAddress);
	}

	private byte[] sign(Single<byte[]> utx) {
		return SignumCrypto.getInstance().signTransaction(privkey, utx.blockingGet());
	}

	@Override
	public void run() {

		try{
			log.debug("checking blockchain");

			if(withdrawals != null)
				withdrawals.process();

			suggestedFee = NS.suggestFee().blockingGet();
			wallet = NS.getAccount(address).blockingGet();
			blockHeight = NS.getBlocks(0, 1).blockingGet()[0].getHeight();

			if(System.currentTimeMillis() - rewardTimer > 60 * 60 * 1000){
				// check for this every hour, minimum
				rewardTimer = System.currentTimeMillis();

				NodeService mainNS = mainnet.getNodeService();
				try {
					Account rewardAccount = mainNS.getAccount(address).blockingGet();
					if(rewardAccount.getBalance().longValue() > 10L * ONE_SIGNA.longValue()){
						int firstIndex = 0;
						HashSet<SignumAddress> miners = new HashSet<>();
						for (int i = 0; i < 8; i++) {
							Block[] blocks = NS.getBlocks(firstIndex, firstIndex + 90).blockingGet();
							firstIndex += blocks.length;
							for(Block block : blocks){
								SignumAddress miner = block.getGenerator();
								if(!miners.contains(miner)){
									try{
										Account mainAccount = mainNS.getAccount(miner).blockingGet();
										if(mainAccount.getPublicKey() != null){
											miners.add(miner);
											SignumAddress pool = NS.getRewardRecipient(miner).blockingGet();
											if(!miners.contains(pool)){
												Account poolMainAccount = mainNS.getAccount(pool).blockingGet();
												if(poolMainAccount.getPublicKey() != null){
													miners.add(pool);
												}
											}
										}
									}
									catch (Exception e){
										log.error(e.getMessage());
									}
								}
							}
						}
						log.info("number of miners {}", miners.size());
						if(miners.size() > 1){
							SignumValue amount = rewardAccount.getBalance().subtract(ONE_SIGNA).divide(miners.size());
							SignumValue fee = suggestedFee.getCheapFee().multiply(miners.size()/8 + 1);
							Single<byte[]> utx = mainNS.generateMultiOutSameTransaction(pubkey, amount, fee, 20, miners);

							Single<TransactionBroadcast> tx = utx.flatMap(unsignedTransactionBytes -> {
								byte[] signedTransactionBytes = SignumCrypto.getInstance().signTransaction(privkey, unsignedTransactionBytes);
								return mainNS.broadcastTransaction(signedTransactionBytes);
							});
							TransactionBroadcast tb = tx.blockingGet();
							log.info("testnet rewards paid with TXID {}", tb.getTransactionId().getID());
						}
					}
				}
				catch(Exception e){
					log.error(e.getMessage());
				}
			}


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
			List<PendingPayments.Deposit> pendingDeposits = new ArrayList<>();

			for (Transaction tx : txs) {

				if(tx.getBlockHeight() < lastBlockRecorded)
					break;

				// Needed because some transactions can be at random order inside the same block
				boolean txRecorded = db.isTransactionRecorded(getTicker(), tx.getId().getID());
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
							db.recordTransaction(botId, getTicker(), tx.getId().getID(), 0);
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
						  db.recordTransaction(botId, getTicker(), tx.getId().getID(), 0);
						  continue;
						}
					}

					String ticker = token == null ? getTicker() : token.ticker;
					String tickerDisplay = token == null ? getTickerDisplay() : token.ticker;
					if(userAddress!=null) {

						String user = db.getUser(userAddress, ticker);
						if(user == null) {
							if(loggedTxs.add(txid))
								log.info("transaction {}, address {} has no user associated", txid, userAddress);
							continue;
						}

						if(confirmed && !db.isTransactionRecorded(ticker, txid)) {
							log.info("transaction {} confirmed for address {}", txid, userAddress);

							db.book(txid, new Booking(user, ticker, amount));
							pendingTxs.remove(txid);
							pendingPayments.removeDeposit(txid);
						}

						if(!confirmed)
							pendingDeposits.add(new PendingPayments.Deposit(txid, user, ticker, amount, tx.getConfirmations()));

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
			pendingPayments.setDeposits(pendingDeposits);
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
	public long getSignaPrice() {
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
