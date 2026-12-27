package harvey.chain;

import java.util.List;

import signumj.entity.SignumValue;
import harvey.Chain;
import harvey.chain.SignumChain.Token;

public class SignumTokenChain implements Chain {
	
	String ticker, symbol;
	long maxTip;
	long factor;
	
	SignumChain signum;
	Token token;
	
	public SignumTokenChain(SignumChain signum, String ticker, String symbol, String id, long factor) {
		this.ticker = ticker;
		this.symbol = symbol;
		this.signum = signum;
		this.factor = factor;
		
		maxTip = signum.getMaxTip()/factor;
		
		token = signum.addToken(id, ticker, factor);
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
		return signum.getTransactionFee().toUnformattedString() + " (paid in SIGNA, token ID: " + token.id.getID() + ")";
	}

	@Override
	public long getMaxTip() {
		return maxTip;
	}

	@Override
	public void showDepositMessage(String user, String[] args) {
		signum.showDepositMessage(user, ticker, ticker);
	}

	@Override
	public long getBalance(String user) {
		return signum.getBalance(user, ticker);
	}

	@Override
	public List<String> getPending(String user) throws Exception {
		return signum.getPending(user, this);
	}

	@Override
	public long getWalletBalance() {
		return token.balance;
	}

	@Override
	public long getSignaPrice() {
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
		signum.withdrawToken(this, user, userAddress, amount, withdrawFee);
	}

	@Override
	public boolean isTestnet() {
		return signum.isTestnet();
	}
	
	@Override
	public long getHeight() {
	  return signum.getHeight();
	}
}
