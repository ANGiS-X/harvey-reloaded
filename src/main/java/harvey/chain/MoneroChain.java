package harvey.chain;

import java.math.BigInteger;
import java.util.HashSet;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.TimerTask;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import signumj.entity.SignumAddress;
import signumj.entity.SignumValue;
import signumj.entity.response.FeeSuggestion;
import harvey.Chain;
import harvey.Database;
import monero.daemon.MoneroDaemon;
import monero.daemon.MoneroDaemonRpc;
import monero.wallet.MoneroWalletRpc;
import monero.wallet.model.MoneroSubaddress;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.MessageEmbed;

/**
 * NOT WORKING, HAVE TO SETUP NODE, WALLET, ETC...
 * 
 * Tried to do this:
 * monero-wallet-rpc --daemon-address http://uwillrunanodesoon.moneroworld.com:18089
 *    --rpc-bind-port 38083 --disable-rpc-login --wallet-dir ./
 * 
 * But apparently the daemon node is giving me a lot of errors.
 * 
 * @author jjos
 *
 */
@SuppressWarnings("unused") // TODO: until it is finished
public class MoneroChain extends TimerTask implements Chain {

	public static final String TICKER = "XMR";
	public static final SignumValue ONE_BURST = SignumValue.fromSigna(1);

	private Logger log = LoggerFactory.getLogger(MoneroChain.class);

	private Database db;

	private JDA jda;

	private MoneroWalletRpc wallet;
	private SignumAddress address;
	private int nconfs;
	private SignumValue maxtip;

	private String passphrase;

	private byte[] pubkey;
	private byte[] privkey;

	private boolean testnet;

	private FeeSuggestion suggestedFee;
	
	private Set<String> pendingTxs = new HashSet<>();
	
	public static void main(String[] args) {
		Locale.setDefault(Locale.ENGLISH);
		
		Properties conf = new Properties();
		conf.setProperty("XMR.node", "http://localhost:38083");
		conf.setProperty("XMR.passphrase", "supersecure");
		
		new MoneroChain(conf, null, null); 
	}
	
	@Override
		public boolean isTestnet() {
			return testnet;
		}

	public MoneroChain(Properties conf, Database db, JDA jda) {
		this.db = db;
		this.jda = jda;

		passphrase = conf.getProperty("XMR.passphrase");
		String node = conf.getProperty("XMR.node");
		nconfs = Integer.parseInt(conf.getProperty("XMR.nconfs", "1"));
		testnet = conf.getProperty("XMR.testnet", "true").equals("true");
		maxtip = SignumValue.fromSigna(conf.getProperty("XMR.maxtip", "10000"));
		
		MoneroDaemon daemon = new MoneroDaemonRpc("http://opennode.xmr-tw.org:18089");
		long height = daemon.getHeight();                 // 1523651
		BigInteger feeEstimate = daemon.getFeeEstimate(); // 1014313512
		System.out.println(height);
		System.out.println(feeEstimate.longValue());
		
		wallet = new MoneroWalletRpc(node, null, null);
//		long height = walletRpc.getHeight();
		
		// open a wallet on the server
//		wallet.createWalletFromMnemonic("harvey", "pass", passphrase, height);	
		
//		wallet.createWalletRandom("harvey", "pass");
//		System.out.println(wallet.getMnemonic());
//		wallet.createAccount();
		
		wallet.openWallet("harvey", "pass");		
		
		String primaryAddress = wallet.getPrimaryAddress(); // 59aZULsUF3YNSKGiHz4J...
		BigInteger balance = wallet.getBalance();           // 533648366742
		MoneroSubaddress subaddress = wallet.getSubaddress(1, 0);

		System.out.println(primaryAddress);
		System.out.println(balance);
		System.out.println(subaddress.getAddress());

//		address = BurstCrypto.getInstance().getSignumAddressFromPassphrase(passphrase);
//		pubkey = BurstCrypto.getInstance().getPublicKey(passphrase);
//		privkey = BurstCrypto.getInstance().getPrivateKey(passphrase);
//
//		if(node==null || node.length()==0) {
//			log.warn("no node set, not listening");
//		}
//		else {
//			NS = BurstNodeService.getInstance(node);
//
//			Timer timer = new Timer("BURST timer");
//			timer.scheduleAtFixedRate(this, 0, 30_000);
//
//			log.info("listening for {}", address.getFullAddress());
//		}
	}

	@Override
	public String getTicker() {
		return TICKER;
	}
	
    @Override
    public String getTickerDisplay() {
        return getTicker();
    }
	
	@Override
	public String getSymbol() {
		return null;
	}

	@Override
	public void showDepositMessage(String user, String[] args) {
		EmbedBuilder builder = new EmbedBuilder();

		builder.setTitle("Deposit instructions");
		//	"burst:\\/\\/requestBurst?receiver=" + address.getFullAddress());

		String msg = "Please deposit " + (testnet ? "TESTNET" : "") + " **BURST** to\n`" + address.getFullAddress() + "`"
				+ "\nWith the **following message** (either encrypted or plain text)\n`" + user + "`";	    
		builder.setDescription(msg);

		builder.setFooter("If you forget the message your deposit will not be routed to your account, "
				+ "your deposit will be available after " + nconfs + " confirmations.");

		jda.getUserById(user).openPrivateChannel().flatMap(channel ->
		channel.sendMessage(builder.build())).queue();
	}
	
	@Override
	public String getFeeText() {
		return suggestedFee.getPriorityFee().toUnformattedString() + " (priority fee, may vary)";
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
		try {
			return db.getBalance(user, TICKER);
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
		/*
		long balance = db.getBalance(user, TICKER);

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
		
		SignumValue networkFee = suggestedFee.getPriorityFee();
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

		if(withdrawAmount.longValue() > wallet.getBalance().longValue()) {
			String msg = "not enough BURST balance on my hot wallet, try again later";
			log.warn(msg);
			throw new Exception(msg);
		}

		if(withdrawAmount.longValue() > balance)
			throw new Exception("not enough balance");

		Single<byte[]> utx = NS.generateTransaction(recipient, pubkey, amountToSend, networkFee, 1440);

		Single<TransactionBroadcast> tx = utx.flatMap(unsignedTransactionBytes -> {

			byte[] signedTransactionBytes = BurstCrypto.getInstance().signTransaction(privkey, unsignedTransactionBytes);

			return NS.broadcastTransaction(signedTransactionBytes);
		});
		TransactionBroadcast tb = tx.blockingGet();

		db.changeBalance(user, TICKER, -withdrawAmount.longValue());
		db.recordTransaction(user, TICKER, tb.getTransactionId().getID(), -withdrawAmount.longValue());
		
		// fees go to BOT user
		long fees = withdrawAmount.longValue() - networkFee.longValue() - amountToSend.longValue();
		String botId = jda.getSelfUser().getId();
		db.changeBalance(botId, TICKER, fees);
		db.recordTransaction(botId, TICKER, tb.getTransactionId().getID(), fees);		

		log.info("{} withdraw {} to {}", user, withdrawAmount.longValue(), userAddress);

		User userJDA = jda.getUserById(user);
		if(userJDA != null && !userJDA.getId().equals(botId)) {
			EmbedBuilder builder = new EmbedBuilder();
			builder.setTitle("Withdraw has been broadcast!");
			String desc = "Transaction ID of your withdrawal:\n"
					+ "`" + tb.getTransactionId().getID() + "`";
			builder.setDescription(desc);
			builder.setFooter("Check your balance with the !bal command.");

			userJDA.openPrivateChannel().flatMap(channel ->
			channel.sendMessage(builder.build())).queue();
		}
		*/
	}

	@Override
	public void run() {

		try{
			log.debug("checking blockchain");
			
			/*
			suggestedFee = NS.suggestFee().blockingGet();
			wallet = NS.getAccount(address).blockingGet();
			
			ArrayList<Transaction> txs = new ArrayList<>();
			
			Transaction utx[] = NS.getUnconfirmedTransactions(address).blockingGet();
			for (int i = 0; i < utx.length; i++) {
				txs.add(utx[i]);
			}
			Transaction ctxs[] = NS.getAccountTransactions(address).blockingGet();
			for (int i = 0; i < ctxs.length; i++) {
				txs.add(ctxs[i]);
			}
			
			int lastBlockRecorded = 0;

			for (Transaction tx : txs) {
				
				if(tx.getBlockHeight() < lastBlockRecorded)
					break;

				// Needed because some transactions can be at random order inside the same block
				if(db.isTransactionRecorded(TICKER, tx.getId().getID())) {
					lastBlockRecorded = tx.getBlockHeight();
					continue;
				}

				boolean confirmed = tx.getConfirmations() >= nconfs;
				
				if(tx.getAppendages()!=null && tx.getAppendages().length > 0
						&& tx.getRecipient().getSignedLongId()==address.getSignedLongId()) {

					// zero amount messages are ignored
					if(tx.getAmount().longValue() <= 0)
						continue;

					String txid = tx.getId().getID();
					TransactionAppendix append = tx.getAppendages()[0];
					String user = null;
					
					if(append instanceof PlaintextMessageAppendix) {
						PlaintextMessageAppendix appendMessage = (PlaintextMessageAppendix) append;
						log.debug("plain text message on txid {}", txid);

						user = appendMessage.getMessage();
						if(user.length() > 32)
							continue;
					}
					if(append instanceof EncryptedMessageAppendix) {
						EncryptedMessageAppendix appendMessage = (EncryptedMessageAppendix) append;
						log.debug("encrypted message on txid {}", txid);

						byte[] rawMessage = appendMessage.getEncryptedMessage().decrypt(privkey, tx.getSenderPublicKey());
						
						user = new String(rawMessage);
						if(user.length() > 32)
							continue;
					}

					if(user!=null) {

						if(confirmed) {
							log.info("transaction {} confirmed for user {}", txid, user);
							db.recordTransaction(user, TICKER, txid, tx.getAmount().longValue());
							db.changeBalance(user, TICKER, tx.getAmount().longValue());
							pendingTxs.remove(txid);
						}

						if(confirmed || !pendingTxs.contains(tx.getId().getID())) {
							// report we got the deposit
							User userJDA = jda.getUserById(user);
							if(userJDA != null && !userJDA.getId().equals(jda.getSelfUser().getId())) {
								EmbedBuilder builder = new EmbedBuilder();
								builder.setTitle("Deposit " + (confirmed ? "confirmed!" : "detected"));
								String desc = "Your deposit of **" + tx.getAmount().toUnformattedString() + " " + TICKER + "** " +
										(confirmed ? "was confirmed." :
											"was detected, it will be available after " + nconfs + " confirmations.");

								builder.setDescription(desc);
								builder.setFooter("Txid: " + txid + ". Check your balance with the !bal command.");

								userJDA.openPrivateChannel().flatMap(channel ->
								channel.sendMessage(builder.build())).queue();
							}
						}
						if(!confirmed && !pendingTxs.contains(txid)) {
							log.info("transaction {} identified for user {}", txid, user);
							pendingTxs.add(txid);
						}
					}
				}
			}
			*/
		}
		catch (Exception e) {
			log.error(e.getMessage());
			e.printStackTrace();
			return;
		}
	}

	@Override
	public long getWalletBalance() {
		return 0;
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
      return wallet.getHeight();
    }
}
