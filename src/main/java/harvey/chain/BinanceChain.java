package harvey.chain;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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

import com.binance.dex.api.client.BinanceDexApiClientFactory;
import com.binance.dex.api.client.BinanceDexApiRestClient;
import com.binance.dex.api.client.BinanceDexEnvironment;
import com.binance.dex.api.client.Wallet;
import com.binance.dex.api.client.domain.Balance;
import com.binance.dex.api.client.domain.Fees;
import com.binance.dex.api.client.domain.Infos;
import com.binance.dex.api.client.domain.TickerStatistics;
import com.binance.dex.api.client.domain.TransactionV2;
import com.binance.dex.api.client.domain.TransactionMetadata;
import com.binance.dex.api.client.domain.TransactionPageV2;
import com.binance.dex.api.client.domain.broadcast.TransactionOption;
import com.binance.dex.api.client.domain.broadcast.Transfer;
import com.binance.dex.api.client.encoding.Crypto;

import signumj.entity.SignumValue;
import harvey.Chain;
import harvey.Database;
import harvey.TelegramBotInterface;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.User;

public class BinanceChain extends TimerTask implements Chain {

    // A test main function
    public static void main(String[] args) throws Exception {
        Properties conf = new Properties();
        conf.load(new FileInputStream("config.properties"));
        new BinanceChain(conf, null, null, null);
    }

    public static final String TICKER_BNB = "BNB";
    public static final String SYMBOL = "BNB";
    public static final SignumValue ONE_SIGNA = SignumValue.fromSigna(1);

    private MessageDigest digest;
    private Logger log = LoggerFactory.getLogger(BinanceChain.class);

    private Database db;

    private JDA jda;
    private TelegramBotInterface tbot;

    private BinanceDexApiRestClient client;
    private String address;
    private int nconfs;
    private SignumValue maxtip;

    private String passphrase;

    private boolean testnet;

    private Wallet wallet;

    private long networkFee;

    private Set<String> pendingTxs = new HashSet<>();
    private HashMap<String, Token> tokens = new HashMap<>();
    private Token bnbToken;
    private long blockHeight;
    private com.binance.dex.api.client.domain.Account account;

    public static class Token {
        String ticker;
        String id;
        long balance;
        long price;
    }

    public BinanceChain(Properties conf, Database db, JDA jda, TelegramBotInterface tbot) {
        this.db = db;
        this.jda = jda;
        this.tbot = tbot;

        passphrase = conf.getProperty("BINANCE.passphrase");
        nconfs = Integer.parseInt(conf.getProperty("BINANCE.nconfs", "20"));
        testnet = conf.getProperty("BINANCE.testnet", "true").equals("true");
        maxtip = SignumValue.fromSigna(conf.getProperty("BINANCE.maxtip", "0.1"));
        
        // add the native token
        bnbToken = addToken(TICKER_BNB, (testnet ? "T" : "") + TICKER_BNB);

        List<String> passphraseList = Arrays.asList(passphrase.split(" "));

        try {
            wallet = Wallet.createWalletFromMnemonicCode(passphraseList, testnet ?
            		BinanceDexEnvironment.TEST_NET : BinanceDexEnvironment.PROD);
            address = wallet.getAddress();

            client = BinanceDexApiClientFactory.newInstance().newRestClient(
                    testnet ? BinanceDexEnvironment.TEST_NET.getBaseUrl() : BinanceDexEnvironment.PROD.getBaseUrl());

            if(client==null) {
                log.warn("could not create client, not listening");
            }
            else {
                Timer timer = new Timer("Binance chain timer");
                timer.scheduleAtFixedRate(this, 0, 30_000);

                log.info("listening for {}", address);
            }
        } catch (IOException e) {
            e.printStackTrace();
            log.error(e.getMessage());
        }
    }

    @Override
    public String getTicker() {
        return bnbToken.ticker;
    }
    
    @Override
    public String getTickerDisplay() {
        return getTicker();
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
        showDepositMessage(user, getTicker());
    }

    public void showDepositMessage(String user, String ticker) {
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

            String title = "Deposit instructions";
            String msg = "Please deposit " + (testnet ? "TESTNET" : "") + " **" + ticker + "** to\n`" + address + "`"
                    + "\nWith the **following memo message**\n`" + depositAddress + "`";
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

                jda.retrieveUserById(user).complete().openPrivateChannel().flatMap(channel ->
                channel.sendMessageEmbeds(builder.build())).queue();
            }
        }
        catch (Exception e) {
            e.printStackTrace();
            log.error(e.getMessage());
        }
    }

    @Override
    public String getFeeText() {
        return SignumValue.fromNQT(networkFee).toUnformattedString();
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
        return getBalance(user, bnbToken.ticker);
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
        withdrawToken(bnbToken, user, userAddress, amount, withdrawFee);
    }

    public void withdrawToken(Token tokenChain, String user, String userAddress, String amount, int withdrawFee) throws Exception {
        String ticker = tokenChain.ticker;

        long balance = db.getBalance(user, ticker);
        long bnbBalance = db.getBalance(user, bnbToken.ticker);

        try {
        	if(!userAddress.startsWith(isTestnet() ? "tbnb1" : "bnb1"))
        		throw new Exception();
            Crypto.decodeAddress(userAddress);
        }
        catch (Exception e) {
            throw new Exception("invalid address:\n`" + userAddress + "`");
        }

        if(client==null || account==null) {
            throw new Exception(ticker + " wallet under maintenance, try again later");
        }

        long withdrawAmount;
        if(amount!=null) {
            withdrawAmount = parse(amount);
            if(withdrawAmount <= 0)
                throw new Exception("invalid amount `" + amount + "`");
        }
        else {
            withdrawAmount = balance;
        }

        SignumValue amountToSend = SignumValue.fromNQT(withdrawAmount
                - (withdrawAmount*withdrawFee)/1000);
        if(networkFee > bnbBalance)
            throw new Exception("not enough " + bnbToken.ticker + " balance to pay the transaction fee");

        if(withdrawAmount > balance)
            throw new Exception("not enough balance");

        if(withdrawAmount > tokenChain.balance) {
            String msg = "not enough " + ticker + " balance on my hot wallet, try again later";
            log.warn(msg);
            throw new Exception(msg);
        }
        
        Transfer transfer = new Transfer();
        transfer.setAmount(amountToSend.toUnformattedString());
        transfer.setCoin(tokenChain.id);
        transfer.setFromAddress(address);
        transfer.setToAddress(userAddress);
        TransactionOption options = new TransactionOption("", 0L, null);

        List<TransactionMetadata> transferMetadata = client.transfer(transfer, wallet, options, true);
        TransactionMetadata md = transferMetadata.get(0);
        if(transferMetadata.size() < 1) {
            log.error("No transaction metadata");
            return;
        }
        if(md.getCode() != 0) {
            log.error("Error code {} when making a transaction", md.getCode());
            return;
        }
        String txhash = md.getHash();

        db.changeBalance(user, bnbToken.ticker, -networkFee);
        db.changeBalance(user, ticker, -withdrawAmount);
        db.recordTransaction(user, bnbToken.ticker, txhash, -networkFee);
        db.recordTransaction(user, ticker, txhash, -withdrawAmount);

        // fees go to BOT user
        long fees = withdrawAmount - amountToSend.longValue();
        String botId = jda.getSelfUser().getId();
        db.changeBalance(botId, ticker, fees);
        db.recordTransaction(botId, ticker, txhash, fees);		

        log.info("{} withdraw {} to {}", user, withdrawAmount, userAddress);

        String title = "Withdraw has been broadcast!";
        String desc = "Transaction hash of your withdrawal:\n"
                + "`" + txhash + "`";
        String footer = "Check your balance with the !bal command.";

        if(tbot!=null && tbot.validUser(user)) {
            // telegram version
            tbot.sendMessage(user, title, desc, footer);
        }
        else {
            User userJDA = jda.getUserById(user);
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

    @Override
    public void run() {
        try{
            log.debug("checking blockchain");

            if(networkFee == 0) {
                log.info("checking fees");
            	// only at boot to reduce bandwidth
            	List<Fees> fees = client.getFees();
            	for(Fees f : fees) {
            		if(f.getFixedFeeParams()!=null && "send".equals(f.getFixedFeeParams().getMsgType()))
            			networkFee = f.getFixedFeeParams().getFee();
            	}
            }

            Infos info = client.getNodeInfo();
            Long latestBlockHeight = info.getSyncInfo().getLatestBlockHeight();
            
            try {
                account = client.getAccount(address);
                
                // Update the supported token balances
                for(Token token : tokens.values()) {
                    log.debug("Checking balances for token id {}", token.id);
                    for(Balance bal : account.getBalances()) {
                        if(token.id.equals(bal.getSymbol())) {
                            token.balance = SignumValue.fromSigna(bal.getFree()).longValue();
                            log.debug("Token {} balance is {}", token.ticker, token.balance);
                        }
                    }
                    try {
                    	List<TickerStatistics> priceStats = client.get24HrPriceStatistics(token.id +
                    			(testnet ? "_BUSD-BAF" : "_BUSD-BD1"));
                    	if(priceStats.size() > 0)
                    		token.price = SignumValue.fromSigna(priceStats.get(0).getLastPrice()).longValue();
                    }
                    catch (Exception e) {
                    	token.price = 0;
						log.error(e.getMessage());
					}
                }
            }
            catch (Exception e) {
                // e.g., account not found
                log.error(e.getMessage());
            }
            
            // transactions in the last 24h
            TransactionPageV2 transactionPage = client.getTransactions(address);
            
            for (TransactionV2 tx : transactionPage.getTxs()) {
                boolean txRecorded = false;
                for(Token t : tokens.values()) {
                    if(!txRecorded && db!=null)
                        txRecorded = db.isTransactionRecorded(t.ticker, tx.getHash());
                }
                if(txRecorded) {
                    // keep monitoring the more recent blocks only
                    // lastBlockRecorded = tx.getBlockHeight() - nconfs;
                    continue;
                }

                boolean confirmed = latestBlockHeight - tx.getBlockHeight() >= nconfs;

                Token token = null;

                if(tx.getType().equals("TRANSFER") && tx.getToAddr().equals(address)) {

                    long amount = tx.getAmount();

                    for(Token t : tokens.values()) {
                        if(t.id.equals(tx.getAsset())) {
                            token = t;
                            break;
                        }
                    }
                    if(token == null) {
                        log.info("Received an unsupported token {}", tx.getAsset());
                        continue;
                    }

                    // zero amount messages are ignored
                    if(amount <= 0) {
                        log.info("Ignoring zero amount tx {}", tx.getHash());
                        continue;
                    }

                    String txid = tx.getHash();
                    String userAddress = tx.getMemo();

                    String ticker = token.ticker;
                    if(userAddress!=null) {

                        String user = db!=null ? db.getUser(userAddress, ticker) : null;
                        if(user == null) {
                            log.info("transaction {}, address {} has no user associated", txid, userAddress);								
                            continue;
                        }

                        if(confirmed) {
                            log.info("transaction {} confirmed for address {}", txid, userAddress);
                            
                            db.recordTransaction(user, ticker, txid, amount);
                            db.changeBalance(user, ticker, amount);
                            pendingTxs.remove(txid);
                        }

                        if(confirmed || !pendingTxs.contains(txid)) {
                            // report we got the deposit
                            String title = "Deposit " + (confirmed ? "confirmed!" : "detected");
                            String desc = "Your deposit of **" + SignumValue.fromNQT(amount).toUnformattedString()
                                    + " " + ticker + "** " + (confirmed ? "was confirmed." :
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
        return bnbToken.balance;
    }

    @Override
    public long getSignaPrice() {
        return 0;
    }
    
    @Override
    public double getUSDPrice() {
        return bnbToken.price*1.0e-16;
    }

    @Override
    public long getHeight() {
        return blockHeight;
    }

    public Token addToken(String id, String ticker) {
        Token token = new Token();
        token.id = id;
        token.ticker = ticker;
        tokens.put(token.ticker, token);

        return token;
    }
}
