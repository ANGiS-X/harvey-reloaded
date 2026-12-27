package harvey.chain;

import java.util.Properties;

import signumj.entity.SignumValue;
import harvey.Chain;
import harvey.chain.BinanceChain.Token;

public class BinanceTokenChain implements Chain {
	
	String ticker, symbol;
	long maxtip;
	
	BinanceChain bc;
	Token token;
	
	public BinanceTokenChain(Properties conf, BinanceChain bc, String ticker, String symbol, String id) {
		this.ticker = ticker;
		this.symbol = symbol;
		this.bc = bc;

        maxtip = SignumValue.fromSigna(conf.getProperty(id + ".maxtip", "0.1")).longValue();

		token = bc.addToken(id, ticker);
	}

	@Override
	public String getTicker() {
		return ticker;
	}
	
    @Override
    public String getTickerDisplay() {
        return getTicker();
    }

	@Override
	public String getSymbol() {
		return symbol;
	}

	@Override
	public String getFeeText() {
		return bc.getFeeText() + " (paid in " + bc.getTicker() + ")";
	}

	@Override
	public long getMaxTip() {
		return maxtip;
	}

	@Override
	public void showDepositMessage(String user, String[] args) {
		bc.showDepositMessage(user, ticker);
	}

	@Override
	public long getBalance(String user) {
		return bc.getBalance(user, ticker);
	}

	@Override
	public long getWalletBalance() {
		return token.balance;
	}

	@Override
	public long getBurstPrice() {
		return 0;
	}
	
	@Override
	public double getUSDPrice() {
		return token.price*1.0e-8;
	}

	@Override
	public String format(long amount) {
		return SignumValue.fromNQT(amount).toUnformattedString();
	}

	@Override
	public long parse(String amount) throws Exception {
		return SignumValue.fromSigna(amount).longValue();
	}

	@Override
	public void withdraw(String user, String userAddress, String amount, int withdrawFee) throws Exception {
		bc.withdrawToken(token, user, userAddress, amount, withdrawFee);
	}

	@Override
	public boolean isTestnet() {
		return bc.isTestnet();
	}
	
	@Override
	public long getHeight() {
	  return bc.getHeight();
	}
}
