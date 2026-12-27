package harvey;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * All balances and records of the bot.
 *
 * Values are always bound as statement parameters, never concatenated into the
 * SQL: deposit memos and user names are chosen by strangers. Methods are
 * synchronized because Discord, Telegram, and the chain timers share this object.
 */
public class Database {

	private Connection conn;
	
	private Logger log = LoggerFactory.getLogger(Database.class);

	public Database(String path) throws Exception {
		conn = DriverManager.getConnection("jdbc:h2:" + path + "/db", "bot", "");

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

		try (Statement stmt = conn.createStatement()) {
			stmt.execute(createBalances);
			stmt.execute(createTransactions);
			stmt.execute(alterTransactions);
			stmt.execute(createAddresses);
			stmt.execute(createMisc);
		}
		
//		String maintenance = "DELETE FROM addresses WHERE ticker='BTC'";
//		String maintenance = "DELETE FROM balances WHERE ticker='ETH'";
//		stmt.execute(maintenance);
//		maintenance = "DELETE FROM balances WHERE ticker='WEENUS'";
//		stmt.execute(maintenance);
				
		log.info("initialized");
	}
	
	private interface RowReader<T> {
		T read(ResultSet res) throws SQLException;
	}

	private PreparedStatement prepare(String sql, Object... params) throws SQLException {
		PreparedStatement ps = conn.prepareStatement(sql);
		for (int i = 0; i < params.length; i++) {
			ps.setObject(i + 1, params[i]);
		}
		return ps;
	}

	private <T> List<T> query(RowReader<T> reader, String sql, Object... params) throws SQLException {
		try (PreparedStatement ps = prepare(sql, params); ResultSet res = ps.executeQuery()) {
			List<T> rows = new ArrayList<>();
			while(res.next()) {
				rows.add(reader.read(res));
			}
			return rows;
		}
	}

	/** @return the first row or the given default if there are no rows */
	private <T> T queryFirst(T defaultValue, RowReader<T> reader, String sql, Object... params) throws SQLException {
		List<T> rows = query(reader, sql, params);
		return rows.isEmpty() ? defaultValue : rows.get(0);
	}

	private int update(String sql, Object... params) throws SQLException {
		try (PreparedStatement ps = prepare(sql, params)) {
			return ps.executeUpdate();
		}
	}

	public synchronized long getBalanceTotal(String ticker) throws SQLException {
		return queryFirst(0L, res -> res.getLong(1),
				"SELECT SUM(balance) FROM balances WHERE ticker=?", ticker);
	}

	public synchronized boolean hasRecord(String user, String ticker) throws SQLException {
		return queryFirst(false, res -> true,
					"SELECT balance FROM balances WHERE user=? AND ticker=?", user, ticker)
				|| queryFirst(false, res -> true,
					"SELECT address FROM addresses WHERE user=? AND ticker=?", user, ticker);
	}

	public synchronized String getMisc(String name) throws SQLException {
		return queryFirst(null, res -> res.getString(1),
				"SELECT value FROM misc WHERE name=?", name);
	}

	public synchronized void setMisc(String name, String value) throws SQLException {
		String previousValue = getMisc(name);
		if(previousValue!=null && previousValue.equals(value)) {
			// no need to update
			return;
		}

		if(update("UPDATE misc SET value=? WHERE name=?", value, name) == 0)
			update("INSERT INTO misc (name, value) VALUES(?, ?)", name, value);

		log.info("set misc {} {}", name, value);
	}

	public synchronized long getBalance(String user, String ticker) throws SQLException {
		Long balance = queryFirst(null, res -> res.getLong(1),
				"SELECT balance FROM balances WHERE user=? AND ticker=?", user, ticker);
		if(balance == null) {
			// add the user to the database, so that we can UPDATE the balance later
			update("INSERT INTO balances (user, ticker, balance) VALUES(?, ?, 0)", user, ticker);
			return 0;
		}
		return balance;
	}

	public synchronized List<String> getTopAccounts(String ticker, int naccounts) throws SQLException {
		return query(res -> res.getString(1),
				"SELECT user FROM balances WHERE ticker=? ORDER BY balance DESC LIMIT ?", ticker, naccounts);
	}

	public synchronized long getBalanceFromHistory(String user, String ticker) throws SQLException {
		return queryFirst(0L, res -> res.getLong(1),
				"SELECT SUM(amount) FROM transactions WHERE user=? AND ticker=?", user, ticker);
	}

	public synchronized String getAddress(String user, String ticker) throws SQLException {
		return queryFirst(null, res -> res.getString(1),
				"SELECT address FROM addresses WHERE user=? AND ticker=?", user, ticker);
	}

	public synchronized String getUser(String address, String ticker) {
		try {
			return queryFirst(null, res -> res.getString(1),
					"SELECT user FROM addresses WHERE address=? AND ticker=?", address, ticker);
		}
		catch (Exception e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return null;
	}

	public synchronized void setAddress(String user, String ticker, String address) throws SQLException {
		update("INSERT INTO addresses (user, ticker, address) VALUES(?, ?, ?)", user, ticker, address);

		log.info("new deposit address {} {} to user {}", address, ticker, user);
	}

	public synchronized List<String> getAddresses(String ticker){
		try {
			return query(res -> res.getString(1), "SELECT address FROM addresses WHERE ticker=?", ticker);
		} catch (SQLException e) {
			e.printStackTrace();
			log.error(e.getMessage());
		}
		return new ArrayList<>();
	}

	/**
	 * Update the balance of the given user by the given delta
	 * 
	 * @param user
	 * @param ticker
	 * @param delta amount to update the balance (can be negative)
	 * @return false if the balance could not be changed
	 */
	public synchronized boolean changeBalance(String user, String ticker, long delta) {
		try {
			// makes sure there is a row to update
			getBalance(user, ticker);
			update("UPDATE balances SET balance=balance+? WHERE user=? AND ticker=?", delta, user, ticker);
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
	 * @return false if the transaction could not be recorded
	 */
	public synchronized boolean recordTransaction(String user, String ticker, String txid, long amount) {
		try {
			update("INSERT INTO transactions (user, ticker, txid, amount) VALUES(?, ?, ?, ?)",
					user, ticker, txid, amount);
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
	 * @return true if the given txid was already recorded on the database, or if
	 * we could not read from the database
	 */
	public synchronized boolean isTransactionRecorded(String ticker, String txid) {
		try {
			return queryFirst(false, res -> true,
					"SELECT txid FROM transactions WHERE ticker=? AND txid=?", ticker, txid);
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
	public synchronized void dump(String file, String fileZip) throws SQLException {
		try (Statement stmt = conn.createStatement()) {
			stmt.execute("SCRIPT TO " + quote(file));
			stmt.execute("BACKUP TO " + quote(fileZip));
		}
	}

	private static String quote(String text) {
		return "'" + text.replace("'", "''") + "'";
	}
}
