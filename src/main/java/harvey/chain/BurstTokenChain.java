package harvey.chain;

import signumj.entity.SignumValue;
import harvey.Chain;
import harvey.chain.BurstChain.Token;

public class BurstTokenChain implements Chain {
	
	String ticker, symbol;
	long maxTip;
	long factor;
	
	BurstChain burst;
	Token token;
	
	public BurstTokenChain(BurstChain burst, String ticker, String symbol, String id, long factor) {
		this.ticker = ticker;
		this.symbol = symbol;
		this.burst = burst;
		this.factor = factor;
		
		maxTip = burst.getMaxTip()/factor;
		
		token = burst.addToken(id, ticker, factor);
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
		return burst.getTransactionFee().toUnformattedString() + " (paid in SIGNA, token ID: " + token.id.getID() + ")";
	}

	@Override
	public long getMaxTip() {
		return maxTip;
	}

	@Override
	public void showDepositMessage(String user, String[] args) {
		burst.showDepositMessage(user, ticker, ticker);
	}

	@Override
	public long getBalance(String user) {
		return burst.getBalance(user, ticker);
	}

	@Override
	public long getWalletBalance() {
		return token.balance;
	}

	@Override
	public long getBurstPrice() {
		return token.price;
	}
	@Override
	public double getUSDPrice() {
		return 0;
	}

	@Override
	public String format(long amount) {
		return SignumValue.fromNQT(amount*factor).toUnformattedString();
	}

	@Override
	public long parse(String amount) throws Exception {
		return SignumValue.fromSigna(amount).longValue()/factor;
	}

	@Override
	public void withdraw(String user, String userAddress, String amount, int withdrawFee) throws Exception {
		burst.withdrawToken(this, user, userAddress, amount, withdrawFee);
	}

	@Override
	public boolean isTestnet() {
		return burst.isTestnet();
	}
	
	@Override
	public long getHeight() {
	  return burst.getHeight();
	}
}
