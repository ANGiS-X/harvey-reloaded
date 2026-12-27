package harvey;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Database {

	private Connection conn;
	private Statement stmt;
	
	private Logger log = LoggerFactory.getLogger(Database.class);

	public Database(String path) throws Exception {
		conn = DriverManager.getConnection("jdbc:h2:" + path + "/db", "bot", "");
		stmt = conn.createStatement();

		String createBalances = "CREATE TABLE IF NOT EXISTS balances " 
				+ "  (user            VARCHAR(64),"
				+ "   ticker          VARCHAR(6),"
				+ "   balance         LONG)";

		String createTransactions = "CREATE TABLE IF NOT EXISTS transactions " 
				+ "  (user            VARCHAR(64),"
				+ "   ticker          VARCHAR(6),"
				+ "   amount          LONG,"
				+ "   txid            VARCHAR(64))";
		String alterTransactions = "ALTER TABLE transactions ALTER COLUMN txid VARCHAR(256)";

		String createAddresses = "CREATE TABLE IF NOT EXISTS addresses " 
				+ "  (user            VARCHAR(64),"
				+ "   ticker          VARCHAR(6),"
				+ "   address         VARCHAR(128))";
		
		String createMisc = "CREATE TABLE IF NOT EXISTS misc " 
				+ "  (name            VARCHAR(64),"
				+ "   value         VARCHAR(128))";

		stmt.execute(createBalances);
		stmt.execute(createTransactions);
		stmt.execute(alterTransactions);
		stmt.execute(createAddresses);
		stmt.execute(createMisc);
		
//		String maintenance = "DELETE FROM addresses WHERE ticker='BTC'";
//		String maintenance = "DELETE FROM balances WHERE ticker='ETH'";
//		stmt.execute(maintenance);
//		maintenance = "DELETE FROM balances WHERE ticker='WEENUS'";
//		stmt.execute(maintenance);
				
		log.info("initialized");
	}
	
	public long getBalanceTotal(String ticker) throws SQLException {
		ResultSet res;
		long balance = 0;
		res = stmt.executeQuery("SELECT SUM(balance) FROM balances WHERE ticker='" + ticker + "'");
		if(res.next()) {
			balance = res.getLong(1);
		}
		return balance;
	}

	public boolean hasRecord(String user, String ticker) throws SQLException {
		ResultSet res;
		res = stmt.executeQuery("SELECT balance FROM balances WHERE user='" + user + "' AND ticker='" + ticker + "'");
		if(res.next()) {
			return true;
		}
		res = stmt.executeQuery("SELECT address FROM addresses WHERE user='" + user + "' AND ticker='" + ticker + "'");
		if(res.next()) {
			return true;
		}
		return false;		
	}
	
	public String getMisc(String name) throws SQLException {
		ResultSet res;
		res = stmt.executeQuery("SELECT value FROM misc WHERE name='" + name + "'");
		if(res.next()) {
			return res.getString(1);
		}
		return null;
	}
	
	public void setMisc(String name, String value) throws SQLException {
		String previousValue = getMisc(name);
		if(previousValue!=null && previousValue.equals(value)) {
		    // no need to update
		    return;
		}
		
        String sql = "UPDATE misc SET name='" + name + "',value='" + value + "'";
		if(previousValue == null)
			sql = "INSERT INTO misc (name, value) VALUES('" + name + "','" + value + "')";
		stmt.execute(sql);
		
		log.info("set misc {} {}", name, value);
	}

	public long getBalance(String user, String ticker) throws SQLException {
		ResultSet res;
		long balance = 0;
		res = stmt.executeQuery("SELECT balance FROM balances WHERE user='" + user + "' AND ticker='" + ticker + "'");
		if(res.next()) {
			balance = res.getLong(1);
		}
		else {
			// add the user to the database, so that we can UPDATE the balance later
			String sql = "INSERT INTO balances (user, ticker, balance) "
					+ "VALUES('" + user + "','" + ticker + "', 0)";
			stmt.execute(sql);
		}
		return balance;		
	}

	public List<String> getTopAccounts(String ticker, int naccounts) throws SQLException {
		ArrayList<String> ret = new ArrayList<>();
		ResultSet res;
		res = stmt.executeQuery("SELECT TOP(" + naccounts + ") user FROM balances where ticker='" + ticker + "' ORDER BY balance DESC");
		while(res.next()) {
			ret.add(res.getString(1));
		}
		return ret;     
	}

    public long getBalanceFromHistory(String user, String ticker) throws SQLException {
        ResultSet res;
        long balance = 0;
        res = stmt.executeQuery("SELECT sum(amount) FROM transactions WHERE user='" + user + "' AND ticker='" + ticker + "'");
        if(res.next()) {
            balance = res.getLong(1);
        }
        return balance;
    }

	public String getAddress(String user, String ticker) throws SQLException {
		ResultSet res;
		String address = null;
		res = stmt.executeQuery("SELECT address FROM addresses WHERE user='" + user + "' AND ticker='" + ticker + "'");
		if(res.next()) {
			address = res.getString(1);
		}
		return address;
	}
	
	public String getUser(String address, String ticker) {
		try {
			ResultSet res = stmt.executeQuery("SELECT user FROM addresses WHERE address='" + address + "' AND ticker='" + ticker + "'");
			if(res.next()) {
				return res.getString(1);
			}
		}
		catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return null;
	}
	
	public void setAddress(String user, String ticker, String address) throws SQLException {
		String sql = "INSERT INTO addresses (user, ticker, address) "
				+ "VALUES('" + user + "','" + ticker + "','" + address + "')";
		stmt.execute(sql);
		
		log.info("new deposit address {} {} to user {}", address, ticker, user);
	}
	
	public List<String> getAddresses(String ticker){
		ArrayList<String> ads = new ArrayList<>();
		
		ResultSet res;
		try {
			res = stmt.executeQuery("SELECT address FROM addresses WHERE ticker='" + ticker + "'");
			while(res.next()) {
				ads.add(res.getString(1));
			}
		} catch (SQLException e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return ads;
	}

	/**
	 * Update the balance of the given user by the given delta
	 * 
	 * @param user
	 * @param ticker
	 * @param delta amount to update the balance (can be negative)
	 * @throws SQLException 
	 */
	public boolean changeBalance(String user, String ticker, long delta) {
		try {
			long balance = getBalance(user, ticker);

			balance += delta;

			String sql = "UPDATE BALANCES SET balance=" + balance
					+ " WHERE user='" + user + "' AND ticker='" + ticker + "'";

			stmt.execute(sql);
			log.info("{} {} balance changed by {}", user, ticker, delta);
			return true;
		}
		catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return false;
	}

	/**
	 * Record in the database a deposit (negative amount is withdraw)
	 * 
	 * @param ticker
	 * @param txid
	 * @param amount
	 * @throws SQLException 
	 */
	public boolean recordTransaction(String user, String ticker, String txid, long amount) {
		String sql = "INSERT INTO transactions (user, ticker, txid, amount) "
				+ "VALUES('" + user + "','" + ticker + "','" + txid + "'," + amount + ")";
		try {
			stmt.execute(sql);
			return true;
		} catch (SQLException e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return false;
	}
	
	/**
	 * @param ticker
	 * @param txid
	 * @return true if the given txid was already recorded on the database
	 * 
	 * @throws Exception if we could not read from the database
	 */
	public boolean isTransactionRecorded(String ticker, String txid) {
		try {
			ResultSet res = stmt.executeQuery("SELECT txid FROM transactions WHERE ticker='" + ticker + "' AND txid='" + txid + "'");
			return res != null && res.next();
		}
		catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		// by default return true so we don't allow a double spend
		return true;
	}

	/**
	 * Dumps the current database contents to the given file
	 * @param file
	 * @throws SQLException
	 */
	public void dump(String file, String fileZip) throws SQLException {
		stmt.execute("SCRIPT TO '" + file + "'");
		
		stmt.execute("BACKUP TO '" + fileZip + "'");
	}
}
