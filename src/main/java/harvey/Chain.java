package harvey;

public interface Chain {

    public String getTicker();
  
    public String getTickerDisplay();
  
	public String getSymbol();

	public String getFeeText();

	public long getMaxTip();
	
	public void showDepositMessage(String user, String[] args);

	public long getBalance(String user);
	
	public long getWalletBalance();
	
	public long getHeight();

	/**
	 * @return the Burst price (if a Burst token) or 0.
	 */
	public long getBurstPrice();
	
	/**
	 * @return the USD price if available or 0.
	 */
	public double getUSDPrice();

	public String format(long amount);

	public long parse(String amount) throws Exception;

	public void withdraw(String user, String userAddress, String amount, int withdrawFee) throws Exception;
	
	public boolean isTestnet();

}