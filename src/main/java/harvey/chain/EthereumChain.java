package harvey.chain;

import java.io.FileInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.SQLException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.web3j.contracts.eip20.generated.ERC20;
import org.web3j.contracts.eip20.generated.ERC20.TransferEventResponse;
import org.web3j.crypto.Credentials;
import org.web3j.crypto.RawTransaction;
import org.web3j.crypto.TransactionEncoder;
import org.web3j.crypto.WalletUtils;
import org.web3j.protocol.Web3j;
import org.web3j.protocol.core.DefaultBlockParameterName;
import org.web3j.protocol.core.DefaultBlockParameterNumber;
import org.web3j.protocol.core.methods.response.EthBlockNumber;
import org.web3j.protocol.core.methods.response.EthGetBalance;
import org.web3j.protocol.core.methods.response.EthSendTransaction;
import org.web3j.protocol.core.methods.response.Transaction;
import org.web3j.protocol.core.methods.response.TransactionReceipt;
import org.web3j.protocol.websocket.WebSocketService;
import org.web3j.tx.gas.StaticGasProvider;
import org.web3j.utils.Convert;
import org.web3j.utils.Numeric;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import harvey.Chain;
import harvey.Database;
import harvey.TelegramBotInterface;
import io.reactivex.Flowable;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.User;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class EthereumChain extends TimerTask implements Chain {
	
	private static final BigInteger E10 = BigInteger.valueOf(10_000_000_000L);

	public static final String ETH_TICKER = "ETH";

	public static final String ETH_SYMBOL = "\u039e";
	
	public static final String LAST_BLOCK = ".lastBlock";
	
	static final String REGEX = "^0x[0-9a-fA-F]{40}$";

	private Logger log;

	private Database db;

	private JDA jda;
	private TelegramBotInterface tbot;

	private String ticker;
	private String symbol;
	private int nconfs = 10;
	private long gasPriceGWEI;
	
	private String gasstationApiKey;
	private OkHttpClient gasClient;
	
	// Gas required for a standard ether transfer transaction
	private static final BigInteger GAS_LIMIT_ETHER_TRANSFER = BigInteger.valueOf(21000);

	private boolean testnet;

	private Credentials credentials;

	private Web3j web3j;

	private long startBlock;
	
	private Set<String> pendingTxs = new HashSet<>();

	private long maxtip;

	private long networkFees;

	private BigInteger gasPrice;
	
	private HashMap<String, Token> tokens = new HashMap<>();

	public static class Token {
		String contractAddress;
		String ticker;
		
		ERC20 token;
		long gasLimit;
		long factor;
		long price;
	}
	
	public Token addToken(String contractAddress, long gasLimit) {
		Token token = new Token();
		token.contractAddress = contractAddress;
		token.token = ERC20.load(contractAddress, web3j, credentials,
				new StaticGasProvider(gasPrice, BigInteger.valueOf(gasLimit)));
		token.gasLimit = gasLimit;
		
		try {
			token.ticker = token.token.symbol().send().toUpperCase();
			BigInteger decimals = token.token.decimals().send();
			
			token.factor = (long) Math.pow(10, decimals.doubleValue()-18);
			
			tokens.put(token.ticker, token);
			return token;
		} catch (Exception e) {
			e.printStackTrace();
			return null;
		}
	}

	public static void main(String[] args) throws Exception {
		Properties conf = new Properties();
		conf.load(new FileInputStream("config.properties"));
		new EthereumChain(conf, null, null, null);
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
	
	public EthereumChain(Properties conf, Database db, JDA jda, TelegramBotInterface tbot) {
		this(conf, db, jda, tbot, ETH_TICKER, ETH_SYMBOL);
	}

	protected EthereumChain(Properties conf, Database db, JDA jda, TelegramBotInterface tbot, String ticker, String symbol) {
		this.db = db;
		this.jda = jda;
		this.tbot = tbot;
		this.ticker = ticker;
		this.symbol = symbol;
		
		this.gasClient = new OkHttpClient();
		
		log = LoggerFactory.getLogger(this.getClass());
		
		String infuraToken = conf.getProperty(ticker + ".infuraToken");
		String passphrase = conf.getProperty(ticker + ".passphrase");
		
		startBlock = Long.parseLong(conf.getProperty(ticker + ".startBlock"));
		if(db != null) {
			String lastblock;
			try {
				lastblock = db.getMisc(ticker + LAST_BLOCK);
				if(lastblock!=null)
					startBlock = Long.parseLong(lastblock);
			} catch (SQLException e) {
				e.printStackTrace();
				log.error(e.getMessage());
			}
		}
		log.info("Start block {}", startBlock);
		
		nconfs = Integer.parseInt(conf.getProperty(ticker + ".nconfs", "1"));
		testnet = conf.getProperty(ticker + ".testnet", "true").equals("true");
		maxtip = parse(conf.getProperty(ticker + ".maxtip", "0.1"));
		gasPriceGWEI = Long.parseLong(conf.getProperty(ticker + ".gasPriceGWEI", "150"));
		
		// Gas Parameters
		// 1 Gwei = 1,000,000,000 wei
		gasPrice = Convert.toWei(BigDecimal.valueOf(gasPriceGWEI), Convert.Unit.GWEI).toBigInteger();
		networkFees = GAS_LIMIT_ETHER_TRANSFER.multiply(gasPrice).divide(E10).longValue();
		
		gasstationApiKey = conf.getProperty(ticker + ".gasstationkey", "");
		
		String infuraURL = testnet ? "wss://rinkeby.infura.io/ws/v3/" : "\n" + 
				"wss://mainnet.infura.io/ws/v3/";
		
		try {
			WebSocketService service = new WebSocketService(infuraURL + infuraToken, false);
			service.connect();
			web3j = Web3j.build(service);
			
			log.info("Connected to Ethereum client version: "
					+ web3j.web3ClientVersion().send().getWeb3ClientVersion());

			credentials = WalletUtils.loadBip39Credentials(null, passphrase);
			
			log.info("Credentials loaded, address {}", credentials.getAddress());
			
			EthGetBalance balance = web3j.ethGetBalance(credentials.getAddress(), DefaultBlockParameterName.LATEST).send();
			log.info(ticker + " balance {}", format(balance.getBalance().longValue()));
			
			Timer timer = new Timer("Ethereum timer");
			timer.scheduleAtFixedRate(this, 10_000, 60_000);

			log.info("listening for {}", credentials.getAddress());
		} catch (Exception e1) {
			e1.printStackTrace();
			log.error(e1.getMessage());
		}
	}
	
	@Override
	public boolean isTestnet() {
		return testnet;
	}

	@Override
	public void run() {
		try{
			log.debug("checking blockchain");
			
			// all past blocks since the last one stored and with nconfs confirmations
			EthBlockNumber curBlock = web3j.ethBlockNumber().send();
			long lastConf = curBlock.getBlockNumber().longValue() - nconfs;
			
			if(startBlock >= lastConf) {
				// no new block
				return;
			}
			
			// update gas prices 
			if(gasstationApiKey != null && gasstationApiKey.length() > 0) {
				try {
					String url = "https://ethgasstation.info/api/ethgasAPI.json?api-key=" + gasstationApiKey;
				
					Request request = new Request.Builder().url(url).build();
					Response responses = gasClient.newCall(request).execute();
					String jsonData = responses.body().string();
					JsonObject json = JsonParser.parseString(jsonData).getAsJsonObject();
					JsonElement averageJson = json.get("average");
					if(averageJson != null) {
						long averageGWEI = (long)(Double.parseDouble(averageJson.toString())/10);
						gasPrice = Convert.toWei(BigDecimal.valueOf(averageGWEI), Convert.Unit.GWEI).toBigInteger();
						networkFees = GAS_LIMIT_ETHER_TRANSFER.multiply(gasPrice).divide(E10).longValue();
					}
				}
				catch (Exception e) {
					log.error(e.getMessage());
				}
			}
			
			DefaultBlockParameterNumber startBlockParameter = new DefaultBlockParameterNumber(startBlock);
			DefaultBlockParameterNumber endBlockParameter = new DefaultBlockParameterNumber(lastConf);
			
			// Check for token transfers
			for(Token token : tokens.values()) {
				log.debug("Checking balances for token id {}", token.contractAddress);
				
				token.token.setGasProvider(new StaticGasProvider(gasPrice, BigInteger.valueOf(token.gasLimit)));
				
				Flowable<TransferEventResponse> transfers = token.token.transferEventFlowable(startBlockParameter, endBlockParameter);
				transfers.forEach( tx -> {
					log.trace("transfer log {} from {} to {}",
							tx.log.getTransactionHash(), tx._from, tx._to);
					
					// Check if we are the recipient
					if(!credentials.getAddress().equalsIgnoreCase(tx._to))
						return;
					
					if(db!=null && db.isTransactionRecorded(token.ticker, tx.log.getTransactionHash())) {
						// already recorded
						return;
					}
					
					String user = db == null ? null : db.getUser(tx._from.toLowerCase(), token.ticker);
					if(user != null) {
						long amount = tx._value.multiply(BigInteger.valueOf(token.factor)).divide(E10).longValue();
						
						log.info("TX {} {} {} confirmed for address {}", format(amount), token.ticker, tx.log.getTransactionHash(), user);
						db.recordTransaction(user, token.ticker, tx.log.getTransactionHash(), amount);
						db.changeBalance(user, token.ticker, amount);

						String title = "Deposit confirmed!";
						String desc = "Your deposit of **" + format(amount)
							+ " " + token.ticker + "** was confirmed.";
						String footer = "Tx hash: " + tx.log.getTransactionHash() + ". Check your balance with the !bal command.";
						
						if(tbot!=null && tbot.validUser(user)) {
							tbot.sendMessage(user, title, desc, footer);
						}
						else {
							if(jda != null) {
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
					else {
						log.info("TX {} {} {} from an unknown user, from {}", tx.log.getTransactionHash(),
								format(tx._value.longValue()*token.factor), token.ticker, tx._from);
					}
					
				});
			}

			Flowable<Transaction> replayTxs =
					// check only past blocks (no pending information this way)
					web3j.replayPastTransactionsFlowable(startBlockParameter, endBlockParameter);
							// DefaultBlockParameterName.LATEST
			
			replayTxs.forEach( tx-> {
				log.trace("block {} tx {}", tx.getBlockNumber().longValue(), tx.getHash());
				if(credentials.getAddress().equalsIgnoreCase(tx.getTo())) {
					if(db!=null && db.isTransactionRecorded(ticker, tx.getHash())) {
						// already recorded
						return;
					}
					String user = db == null ? null : db.getUser(tx.getFrom().toLowerCase(), ticker);
					if(user != null) {
						boolean confirmed = tx.getBlockNumber().longValue() <= lastConf;
						
						if(confirmed || !pendingTxs.contains(tx.getHash())) {
							String title = "Deposit " + (confirmed ? "confirmed!" : "detected");
							String desc = "Your deposit of **" + format(tx.getValue().divide(E10).longValue())
							+ " " + ticker + "** " + (confirmed ? "was confirmed." :
									"was detected, it will be available after " + nconfs + " confirmations.");
							String footer = "Tx hash: " + tx.getHash() + ". Check your balance with the !bal command.";
							
							// report we got the deposit
							if(tbot!=null && tbot.validUser(user)) {
								if(tbot != null) {
									tbot.sendMessage(user, title, desc, footer);
								}
							}
							else {
								if(jda != null) {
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
							
							pendingTxs.add(tx.getHash());
						}
						if(confirmed) {
							long amount = tx.getValue().divide(E10).longValue();
							log.info("transaction {} confirmed for address {}", tx.getHash(), user);
							db.recordTransaction(user, ticker, tx.getHash(), amount);
							db.changeBalance(user, ticker, amount);
							pendingTxs.remove(tx.getHash());
						}
					}
					else {
						log.info("TX {} {} {} from an unknown user, from {}", tx.getHash(), format(tx.getValue().longValue()), ticker, tx.getFrom());
					}
				}
			});
			
			// update the start block
			startBlock = lastConf+1;
			if(db != null) {
				db.setMisc(ticker + LAST_BLOCK, Long.toString(startBlock));
			}
		}
		catch (Exception e) {
			log.error(e.getMessage());
			e.printStackTrace();
		}
	}
	
	@Override
	public long getHeight() {
	  return startBlock;
	}
	
	@Override
	public void showDepositMessage(String user, String[] args) {
		showDepositMessage(user, ticker, args);
	}

	public void showDepositMessage(String user, String ticker, String[] args) {
		EmbedBuilder builder = new EmbedBuilder();
		
		// for this chain, args must be: !deposit ETH from 0x...
		
		String msg = "";
		builder.setTitle("Deposit instructions");
		try {
			if(args.length < 4 || !"from".equalsIgnoreCase(args[2])) {
				msg = ticker + (isTestnet() ? " TESTNET" : "") + " deposits are identified by the **sending address**, so you need to send it from your own wallet, not from an exchange. "
						+ "If you already have it on your wallet, first identify yourself with the command\n"
						+ "`!deposit " + ticker + " from 0xabc...`\n"
						+ "where `0xabc...` should be your address.";
			}
			else if(!args[3].matches(REGEX)) {
				msg = "`" + args[3] + "` is not a valid Ethereum address";
			}
			else {
				String givenAddress = args[3].toLowerCase();
				String previousUser = db.getUser(givenAddress, ticker);
				if(previousUser!=null && !previousUser.equals(user)) {
					msg = "Address `" + givenAddress + "` already associated with another user. "
							+ "You will need to user another wallet/address to depoist to your account.";
				}
				else {
					String userAddress = db.getAddress(user, ticker);
					if(userAddress == null || !userAddress.equals(givenAddress)) {
						db.setAddress(user, ticker, givenAddress);
					}
					msg = "Please deposit " + (testnet ? "TESTNET" : "") + " **" + ticker + "** to\n`" + credentials.getAddress() + "`";					
				}				
			}
		} catch (SQLException e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}

		builder.setDescription(msg);
		builder.setFooter("Your deposit will be available after " + nconfs + " confirmations.");

		jda.getUserById(user).openPrivateChannel().flatMap(channel ->
		channel.sendMessage(builder.build())).queue();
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
	public long getBalance(String user) {
		return getBalance(user, ticker);
	}
	
	@Override
	public String format(long amount) {
		return Convert.fromWei(BigDecimal.valueOf(amount).multiply(BigDecimal.valueOf(E10.longValue())), Convert.Unit.ETHER) + (testnet ? " TESTNET" : "");
	}

	@Override
	public long parse(String amount) {
		return Convert.toWei(amount, Convert.Unit.ETHER).toBigInteger().divide(E10).longValue();
	}

	@Override
	public String getFeeText() {
		return format(networkFees) + " (updated every minute, may vary)";
	}
	
	public String getFeeText(Token token) {
		long fee = gasPrice.multiply(BigInteger.valueOf(token.gasLimit)).divide(E10).longValue();

		return format(fee) + " (paid in ETH, updated every minute, may vary)";
	}

	public long getMaxTip() {
		return maxtip;
	}

	@Override
	public void withdraw(String user, String userAddress, String amount, int withdrawFee) throws Exception {
		long balance = db.getBalance(user, ticker);

		if(!userAddress.matches(REGEX)) {
			throw new Exception("invalid address:\n`" + userAddress + "`");
		}

		if(web3j==null) {
			throw new Exception(getTicker() + " under maintenance, try again later");
		}

		long withdrawAmount = parse(amount);
		if(withdrawAmount <= 0) {
			throw new Exception("invalid amount `" + amount + "`");
		}
		
		if(withdrawAmount + networkFees > getWalletBalance()) {
			String msg = "not enough " + ticker + " balance on my hot wallet, please try again later";
			log.warn(msg);
			throw new Exception(msg);
		}
		
		long amountToSend = withdrawAmount - networkFees - (withdrawAmount*withdrawFee)/1000;
		
		if(amountToSend <= 0)
			throw new Exception("not enough to pay the transaction fee");

		if(withdrawAmount > balance)
			throw new Exception("not enough balance");

		// Get nonce
		BigInteger nonce = web3j.ethGetTransactionCount(
		        credentials.getAddress(), DefaultBlockParameterName.LATEST).send()
		        .getTransactionCount();
		
		// Prepare the rawTransaction
		RawTransaction rawTransaction  = RawTransaction.createEtherTransaction(
		        nonce,
		        gasPrice,
		        GAS_LIMIT_ETHER_TRANSFER,
		        userAddress,
		        BigInteger.valueOf(amountToSend).multiply(E10));

		// Sign the transaction
		byte[] signedMessage = TransactionEncoder.signMessage(rawTransaction, credentials);
		String hexSignedMessage = Numeric.toHexString(signedMessage);
		EthSendTransaction ethSendTransaction = web3j.ethSendRawTransaction(hexSignedMessage).send();
		String txid = ethSendTransaction.getTransactionHash();
		
		db.changeBalance(user, ticker, -withdrawAmount);
		db.recordTransaction(user, ticker, txid, -withdrawAmount);

		log.info("{} withdraw {} to {} hash {}", user, withdrawAmount, userAddress, txid);
		
		// fees go to BOT user
		long fees = withdrawAmount - networkFees - amountToSend;
		String botId = jda.getSelfUser().getId();
		db.changeBalance(botId, ticker, fees);
		db.recordTransaction(botId, ticker, txid, fees);

		User userJDA = jda.getUserById(user);
		if(userJDA != null && !userJDA.getId().equals(jda.getSelfUser().getId())) {
			EmbedBuilder builder = new EmbedBuilder();
			builder.setTitle(getTicker() + " withdraw has been broadcast!");
			String desc = "Transaction ID of your withdrawal:\n"
					+ "`" + txid + "`";
			builder.setDescription(desc);
			builder.setFooter("Check your balance with the !bal command.");

			userJDA.openPrivateChannel().flatMap(channel ->
			channel.sendMessage(builder.build())).queue();
		}
	}
	
	public void withdrawToken(EthTokenChain token, String user, String userAddress, String amount, int withdrawFee) throws Exception {
		if(!userAddress.matches(REGEX)) {
			throw new Exception("invalid address:\n`" + userAddress + "`");
		}
		if(web3j==null) {
			throw new Exception(getTicker() + " under maintenance, try again later");
		}
		
		long ethBalance = db.getBalance(user, ticker);
		long gasFees = gasPrice.multiply(BigInteger.valueOf(token.token.gasLimit)).divide(E10).longValue();
		
		if(gasFees > ethBalance)
			throw new Exception("not enough " + ticker + " to pay the transaction fee (gas)");

		long withdrawAmount = token.parse(amount);
		if(withdrawAmount <= 0) {
			throw new Exception("invalid amount `" + amount + "`");
		}
		
		if(withdrawAmount > token.getWalletBalance()) {
			String msg = "not enough " + ticker + " balance on my hot wallet, please try again later";
			log.warn(msg);
			throw new Exception(msg);
		}
		
		long amountToSend = withdrawAmount - (withdrawAmount*withdrawFee)/1000;
		long balance = db.getBalance(user, token.getTicker());
		
		if(withdrawAmount > balance)
			throw new Exception("not enough " + token.getTicker() + " balance");
		
		TransactionReceipt receipt = token.token.token.transfer(userAddress, BigInteger.valueOf(amountToSend).multiply(E10)).send();
		String txid = receipt.getTransactionHash();

		// the eth fee
		db.changeBalance(user, ticker, -gasFees);
		db.recordTransaction(user, ticker, txid, -gasFees);
		// the token
		db.changeBalance(user, token.getTicker(), -withdrawAmount);
		db.recordTransaction(user, token.getTicker(), txid, -withdrawAmount);

		log.info("{} withdraw {} {} to {} hash {}", user, withdrawAmount, token.getTicker(), userAddress, txid);
		// TODO: fees be in excess for now
		
		String title = token.getTicker() + " withdraw has been broadcast!";
		String desc = "Transaction hash of your withdrawal:\n" + "`" + txid + "`";
		String footer = "Check your balance with the !bal command.";
		
		if(tbot!=null && tbot.validUser(user)) {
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
	public long getWalletBalance() {
		try {
			return web3j.ethGetBalance(this.credentials.getAddress(), DefaultBlockParameterName.LATEST).send().getBalance().divide(E10).longValue();
		} catch (IOException e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return 0;
	}
	
	public long getWalletBalance(Token token) {
		try {
			BigInteger balance = token.token.balanceOf(credentials.getAddress()).send();
			return balance.divide(E10).longValue();
		} catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return 0;
	}

    @Override
    public long getSignaPrice() {
        return 0;
    }
	@Override
	public double getUSDPrice() {
		return 0;
	}
}
