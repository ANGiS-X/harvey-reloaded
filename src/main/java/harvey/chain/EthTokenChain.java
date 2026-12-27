package harvey.chain;

import signumj.entity.SignumValue;
import harvey.Chain;
import harvey.chain.EthereumChain.Token;

public class EthTokenChain implements Chain {
	
	String ticker, symbol;
	long maxTip;
	long factor;
	
	EthereumChain ethereum;
	Token token;
	
	public EthTokenChain(EthereumChain ethereum, String contractAddress, long maxTip, long gasLimit) {
		this.ethereum = ethereum;
		
		token = ethereum.addToken(contractAddress, gasLimit);
		this.ticker = token.ticker;
		this.symbol = "";
		this.factor = token.factor;
		
		this.maxTip = maxTip*this.factor;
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
		return ethereum.getFeeText(token);
	}

	@Override
	public long getMaxTip() {
		return maxTip;
	}

	@Override
	public void showDepositMessage(String user, String[] args) {
		ethereum.showDepositMessage(user, ticker, args);
	}

	@Override
	public long getBalance(String user) {
		return ethereum.getBalance(user, ticker);
	}

	@Override
	public long getWalletBalance() {
		return ethereum.getWalletBalance(this.token);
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
		ethereum.withdrawToken(this, user, userAddress, amount, withdrawFee);
	}

	@Override
	public boolean isTestnet() {
		return ethereum.isTestnet();
	}
	
	@Override
	public long getHeight() {
	  return ethereum.getHeight();
	}
}
