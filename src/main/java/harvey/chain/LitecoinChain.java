package harvey.chain;

import java.io.FileInputStream;
import java.util.Properties;

import org.bitcoinj.core.Address;
import org.bitcoinj.core.Coin;
import org.bitcoinj.wallet.SendRequest;
import org.bitcoinj.wallet.Wallet.SendResult;

import harvey.Database;
import harvey.TelegramBotInterface;
import net.dv8tion.jda.api.JDA;

public class LitecoinChain extends BitcoinChain {

  public LitecoinChain(Properties conf, Database db, JDA jda, TelegramBotInterface tbot) {
    super(conf, db, jda, tbot, LTC_TICKER, LTC_SYMBOL);
  }

  public static void main(String[] args) throws Exception {
    Properties conf = new Properties();
    conf.load(new FileInputStream("config.properties"));
    LitecoinChain btc = new LitecoinChain(conf, null, null, null);

    // SET THE ADDRESS TO SEND ALL BALANCE
    String userAddress = "";

    long balance = btc.getWalletBalance();
    System.out.println(balance);

    Coin amountToSend = Coin.SATOSHI.multiply(balance);

    Address targetAddress = Address.fromString(btc.params, userAddress);

    SendRequest request = SendRequest.to(targetAddress, amountToSend);
    request.recipientsPayFees = true;
    request.feePerKb = Coin.SATOSHI.multiply(50*1000);
    SendResult result = btc.kit.wallet().sendCoins(request);
    String txid = result.tx.getTxId().toString();
    System.out.println(txid);

    while(true) {
      Thread.sleep(10000);
      balance = btc.getWalletBalance();
      System.out.println(balance);
    }
  }

}
