package harvey.chain;

import java.io.File;
import java.io.FileInputStream;
import java.util.List;
import java.util.Properties;

import org.bitcoinj.core.Address;
import org.bitcoinj.core.Coin;
import org.bitcoinj.core.Context;
import org.bitcoinj.core.InsufficientMoneyException;
import org.bitcoinj.core.NetworkParameters;
import org.bitcoinj.core.Transaction;
import org.bitcoinj.core.TransactionConfidence;
import org.bitcoinj.core.TransactionOutput;
import org.bitcoinj.kits.WalletAppKit;
import org.bitcoinj.params.MainNetParams;
import org.bitcoinj.params.TestNet3Params;
import org.bitcoinj.script.Script;
import org.bitcoinj.utils.BtcFormat;
import org.bitcoinj.utils.Threading;
import org.bitcoinj.wallet.DeterministicSeed;
import org.bitcoinj.wallet.SendRequest;
import org.bitcoinj.wallet.UnreadableWalletException;
import org.bitcoinj.wallet.Wallet;
import org.bitcoinj.wallet.Wallet.SendResult;
import org.bitcoinj.wallet.WalletTransaction;
import org.bitcoinj.wallet.listeners.WalletCoinsReceivedEventListener;
import org.libdohj.params.DogecoinMainNetParams;
import org.libdohj.params.DogecoinTestNet3Params;
import org.libdohj.params.LitecoinMainNetParams;
import org.libdohj.params.LitecoinTestNet3Params;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.common.util.concurrent.FutureCallback;
import com.google.common.util.concurrent.Futures;

import harvey.Chain;
import harvey.Database;
import harvey.TelegramBotInterface;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.User;

public class BitcoinChain implements WalletCoinsReceivedEventListener, Chain {

	public static final String BTC_TICKER = "BTC";
	public static final String LTC_TICKER = "LTC";
	public static final String DOGE_TICKER = "DOGE";

	public static final String BTC_SYMBOL = "\u20bf";
	public static final String LTC_SYMBOL = "\u023d";
	public static final String DOGE_SYMBOL = "\u0110";

	private Logger log;

	private Database db;

	private JDA jda;
	private TelegramBotInterface tbot;

	protected NetworkParameters params;
	private Context context;
	protected WalletAppKit kit;
	private String folder;

	private String ticker;
	private String symbol;
	private BtcFormat format = BtcFormat.getInstance(0, 8);
	private int nconfs = 1;
	private Coin maxtip = Coin.COIN.divide(100);
	private long networkFee;
	private long satPerByte;

	private String seed;
	private long creation;

	private boolean testnet;
	private String botId;

	public static void main(String[] args) throws Exception {
		Properties conf = new Properties();
		conf.load(new FileInputStream("config.properties"));
		BitcoinChain btc = new BitcoinChain(conf, null, null, null);
		
		Address ad = btc.kit.wallet().freshReceiveAddress();
		System.out.println(ad.toString());
	}
	
	@Override
	public String getTicker() {
		return ticker;
	}
	
    @Override
    public String getTickerDisplay() {
        return getTicker();
    }
	
	public String getSymbol() {
		return symbol;
	}
	
	public BitcoinChain(Properties conf, Database db, JDA jda, TelegramBotInterface tbot) {
		this(conf, db, jda, tbot, BTC_TICKER, BTC_SYMBOL);
	}

	protected BitcoinChain(Properties conf, Database db, JDA jda, TelegramBotInterface tbot, String ticker, String symbol) {
		this.db = db;
		this.jda = jda;
		this.tbot = tbot;
		this.ticker = ticker;
		this.symbol = symbol;
		
		log = LoggerFactory.getLogger(this.getClass());
		
		botId = conf.getProperty("botId");

		seed = conf.getProperty(ticker + ".seed");
		creation = Long.parseLong(conf.getProperty(ticker + ".creation"));
		folder = conf.getProperty(ticker + ".folder", ".");
		nconfs = Integer.parseInt(conf.getProperty(ticker + ".nconfs", "1"));
		testnet = conf.getProperty(ticker + ".testnet", "true").equals("true");
		maxtip = Coin.parseCoin(conf.getProperty(ticker + ".maxtip", "0.01"));
		satPerByte = Long.parseLong(conf.getProperty(ticker + ".satPerByte", "20"));
		networkFee = satPerByte*400;

		String filePrefix = ticker.toLowerCase();
		if(testnet) {
			if(ticker.equals(DOGE_TICKER))
				params = DogecoinTestNet3Params.get();
			else if(ticker.equals(LTC_TICKER))
				params = LitecoinTestNet3Params.get();
			else
				params = TestNet3Params.get();
			filePrefix += "-test";
		}
		else {
			if(ticker.equals(DOGE_TICKER))
				params = DogecoinMainNetParams.get();
			else if(ticker.equals(LTC_TICKER))
				params = LitecoinMainNetParams.get();
			else
				params = MainNetParams.get();
		}

		File folderFile = new File(folder);
		File walletFile = new File(folderFile, filePrefix + ".wallet");
		boolean shouldImport = !walletFile.exists();
		
		context = new Context(params);
		
		kit = new WalletAppKit(context, Script.ScriptType.P2PKH, null, folderFile, filePrefix) {
			@Override
			protected void onSetupCompleted() {
				log.info("kit setup complete");
			}
		};
		if (shouldImport) {
			try {
				DeterministicSeed dseed = new DeterministicSeed(seed, null, "", creation);
				kit.restoreWalletFromSeed(dseed);
			} catch (UnreadableWalletException e) {
				e.printStackTrace();
			}
		}

		// Download the block chain and wait until it's done.
		kit.startAsync();
		kit.awaitRunning();
		
		// watch for all addresses
		if(db != null) {
			List<String> addresses = db.getAddresses(ticker);
			for(String a : addresses) {
				try {
					kit.wallet().addWatchedAddress(Address.fromString(params, a));
				}
				catch (Exception e) {
					log.error(e.getMessage());
				}
			}
		}
		kit.wallet().addCoinsReceivedEventListener(this);

		// check for missed transactions (in case we were not listening)
		try {
			Iterable<WalletTransaction> walletTransactions = kit.wallet().getWalletTransactions();
			
			for (WalletTransaction wt : walletTransactions) {
				checkTransaction(wt.getTransaction());
			}
		}
		catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
	}
	
	@Override
	public boolean isTestnet() {
		return testnet;
	}
	
	public Wallet getWallet() {
		if(kit != null)
			return kit.wallet();
		return null;
	}
	
	private synchronized void checkTransaction(Transaction tx) {
		try {
			String txid = tx.getTxId().toString();
			if(db.isTransactionRecorded(ticker, txid))
				return;
			for(TransactionOutput o : tx.getOutputs()) {
				Address address = o.getScriptPubKey().getToAddress(params);
				Coin value = o.getValue();

				String user = db.getUser(address.toString(), getTicker());
				if(user == null) {
					log.debug("address {} {} not registered for any user", address.toString(), getTicker());
					continue;
				}

				boolean confirmed = tx.getConfidence().getDepthInBlocks() >= nconfs;

				if(confirmed) {
					if(db.recordTransaction(user, ticker, txid, value.value))
						db.changeBalance(user, ticker, value.value);				
				}
				else {
					// Wait until it's made it into the block chain (may run immediately if it's already there).
					Futures.addCallback(tx.getConfidence().getDepthFuture(nconfs), new FutureCallback<TransactionConfidence>() {
						@Override
						public void onSuccess(TransactionConfidence result) {
							checkTransaction(tx);
						}

						@Override
						public void onFailure(Throwable t) {}
					}, Threading.USER_THREAD);
				}

				// report we got the deposit
				String title = "Deposit " + (confirmed ? "confirmed!" : "detected");
				String desc = "Your deposit of **" + format.format(value) + " " + ticker +
						(testnet ? " TESTNET" : "") + "** " +
						(confirmed ? "was confirmed." :
							"was detected, it will be available after " + nconfs + " confirmations.");
				String footer = "Check your balance with the !bal command.";

				if(tbot!=null && tbot.validUser(user)) {
					// telegram version
					tbot.sendMessage(user, title, desc, footer);
				}
				else {
					User userJDA = jda.getUserById(user);
					if(userJDA != null && !userJDA.getId().equals(jda.getSelfUser().getId())) {
						EmbedBuilder builder = new EmbedBuilder();
						builder.setTitle(title);
						builder.setDescription(desc);
						builder.setFooter(footer);

						userJDA.openPrivateChannel().flatMap(channel ->
						channel.sendMessage(builder.build())).queue();
					}
				}
			}
		}
		catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
	}

	@Override
	public void showDepositMessage(String user, String[] args) {
		
		String title = "Deposit instructions";

		String msg = "";

		try {
			String depositAddress = db.getAddress(user, ticker);
			while(depositAddress == null) {
				Context.propagate(context);
				Address ad = kit.wallet().freshReceiveAddress();
				depositAddress = ad.toString();
				
				if(db.getUser(depositAddress, ticker)!=null) {
					// only if this is not already associated to another user,
					// probably not needed but better safe than sorry
					depositAddress = null;
					continue;
				}
				db.setAddress(user, ticker, depositAddress);
				kit.wallet().addWatchedAddress(ad);
			}	    
			msg = "Please deposit " + (testnet ? "TESTNET" : "") + " **" + ticker + "** to\n`" + depositAddress + "`";
			String footer = "Your deposit will be available after " + nconfs + " confirmations.";

			if(tbot!=null && tbot.validUser(user)) {
				// telegram version
				tbot.sendMessage(user, title, msg, footer);
			}
			else {
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle(title);

				builder.setDescription(msg);

				builder.setFooter(footer);

				jda.getUserById(user).openPrivateChannel().flatMap(channel ->
				channel.sendMessage(builder.build())).queue();
			}
		} catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
			msg = e.getMessage();
		}
	}
	
	@Override
	public long getBalance(String user) {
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
	public String format(long amount) {
		return format.format(amount) + (testnet ? " TESTNET" : "");
	}

	@Override
	public long parse(String amount) {
		return Coin.parseCoin(amount).value;
	}

	@Override
	public String getFeeText() {
		return format(networkFee);
	}

	public long getMaxTip() {
		return maxtip.value;
	}

	public void withdraw(String user, String userAddress, String amount, int withdrawFee) throws Exception {
		long balance = db.getBalance(user, ticker);

		Address targetAddress;
		try {
			targetAddress = Address.fromString(params, userAddress);
		}
		catch (Exception e) {
			throw new Exception("invalid address:\n`" + userAddress + "`");
		}

		Context.propagate(context);
		if(kit==null || !kit.isRunning()) {
			throw new Exception(getTicker() + " under maintenance, try again later");
		}

		Coin withdrawAmount = null;
		if(amount!=null) {
			try {
				withdrawAmount = Coin.parseCoin(amount);
			}
			catch (Exception e) {
				throw new Exception("invalid amount `" + amount + "`");
			}
		}
		else {
			withdrawAmount = Coin.SATOSHI.multiply(balance);
		}

		Coin withdrawFees = Coin.SATOSHI.multiply(networkFee)
				.add(withdrawAmount.multiply(withdrawFee).div(1000));
		Coin amountToSend = withdrawAmount.subtract(withdrawFees);
		if(amountToSend.value <= 0)
			throw new Exception("not enough to pay the transaction fee");

		if(withdrawAmount.value > balance)
			throw new Exception("not enough balance");
		
		// Do the send in the background. This could throw InsufficientMoneyException.
		String txid = null;
		long networkFees = 0;
		try {
			SendRequest request = SendRequest.to(targetAddress, amountToSend);
			request.feePerKb = Coin.SATOSHI.multiply(satPerByte*1000);
			SendResult result = kit.wallet().sendCoins(request);
			txid = result.tx.getTxId().toString();
			networkFees = result.tx.getFee().value;
		}
		catch (InsufficientMoneyException e) {
			String msg = "not enough " + ticker + " balance on my hot wallet, please try again later";
			log.warn(msg);
			throw new Exception(msg);
		}
		
		db.changeBalance(user, ticker, -withdrawAmount.value);
		db.recordTransaction(user, ticker, txid, -withdrawAmount.value);

		log.info("{} withdraw {} to {}", user, withdrawAmount.value, userAddress);
		
		// fees go to BOT user
		long fees = withdrawAmount.value - networkFees - amountToSend.value;
		db.changeBalance(botId, ticker, fees);
		db.recordTransaction(botId, ticker, txid, fees);		

		String title = getTicker() + " withdraw has been broadcast!";
		String desc = "Transaction ID of your withdrawal:\n"
				+ "`" + txid + "`";
		String footer = "Check your balance with the !bal command.";
		
		if(tbot!=null && tbot.validUser(user)) {
			// telegram version
			tbot.sendMessage(user, title, desc, footer);
		}
		else {
			User userJDA = jda.getUserById(user);
			if(userJDA != null && !userJDA.getId().equals(jda.getSelfUser().getId())) {
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle(title);
				builder.setDescription(desc);
				builder.setFooter(footer);

				userJDA.openPrivateChannel().flatMap(channel ->
				channel.sendMessage(builder.build())).queue();
			}
		}
	}
	
	@Override
	public void onCoinsReceived(Wallet wallet, Transaction tx, Coin prevBalance, Coin newBalance) {
		// Runs in the dedicated "user thread".
		//
		// The transaction "tx" can either be pending, or included into a block
		Coin total = tx.getValueSentToMe(wallet);

		log.info("Received tx for {} : {}", total.toFriendlyString(), tx);
		log.info("Transaction will be acounted after it confirms");
		checkTransaction(tx);
	}

	@Override
	public long getWalletBalance() {
		Context.propagate(context);
		return kit.wallet().getBalance().value;
	}

	@Override
	public long getHeight() {
	  Context.propagate(context);
	  return kit.wallet().getLastBlockSeenHeight();
	}

	@Override
    public long getBurstPrice() {
        return 0;
    }
	
	@Override
    public double getUSDPrice() {
        return 0;
    }
}
