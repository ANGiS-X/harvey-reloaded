package harvey;

import java.util.Collections;
import java.util.List;

public interface Chain {

    public String getTicker();
  
    public String getTickerDisplay();
  
	public String getSymbol();

	public String getFeeText();

	public long getMaxTip();
	
	public void showDepositMessage(String user, String[] args);

	public long getBalance(String user);
	
	/**
	 * @return a line for each deposit or withdrawal of the user that is still being confirmed
	 */
	public default List<String> getPending(String user) throws Exception {
		return Collections.emptyList();
	}

	public long getWalletBalance();
	
	public long getHeight();

	/**
	 * @return the SIGNA price (if a Signum token) or 0.
	 */
	public long getSignaPrice();
	
	/**
	 * @return the USD price if available or 0.
	 */
	public double getUSDPrice();

	public String format(long amount);

	public long parse(String amount) throws Exception;

	public void withdraw(String user, String userAddress, String amount, int withdrawFee) throws Exception;
	
	public boolean isTestnet();

}