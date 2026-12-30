package harvey.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import harvey.Chain;
import harvey.Database;
import harvey.Database.Booking;
import harvey.FakeChain;
import harvey.service.WalletService.Balance;

class WalletServiceTest {

	@TempDir
	Path dir;

	private Database db;
	private FakeChain signum;
	private FakeChain trt;
	private WalletService wallet;

	@BeforeEach
	void open() throws Exception {
		db = new Database(dir.toString());
		signum = new FakeChain(db, "SIGNUM");
		trt = new FakeChain(db, "TRT");
		Map<String, Chain> chains = new LinkedHashMap<>();
		chains.put("SIGNUM", signum);
		chains.put("TRT", trt);
		wallet = new WalletService(db, chains, 5);
	}

	@Test
	void findsCoinsByAnyName() {
		assertEquals(signum, wallet.findChain("signa"));
		assertEquals(signum, wallet.findChain("BURST"));
		assertEquals(trt, wallet.findChain("trt"));
		assertNull(wallet.findChain("nope"));
	}

	@Test
	void acceptsOnlyPositiveAmounts() {
		assertEquals(5, wallet.parseAmount(trt, "5"));
		for (String wrong : new String[] { "abc", "-1", "0", "" })
			assertEquals(0, wallet.parseAmount(trt, wrong), wrong);
	}

	@Test
	void showsBalancesAndPendingPayments() throws Exception {
		assertEquals(List.of(), wallet.getBalances("1"));
		db.changeBalance("1", "TRT", 7);
		assertEquals(List.of(new Balance(trt, 7, List.of())), wallet.getBalances("1"));
		signum.pending.add("+5 soon");
		assertEquals(List.of(new Balance(signum, 0, List.of("+5 soon")), new Balance(trt, 7, List.of())),
				wallet.getBalances("1"));
	}

	@Test
	void withdrawsWithTheFee() throws Exception {
		wallet.withdraw("1", trt, "S-1", "10");
		wallet.withdraw("1", trt, "S-1", "0");
		wallet.withdraw("1", trt, "S-1", null);
		assertEquals(List.of("1 S-1 10 5", "1 S-1 null 5", "1 S-1 null 5"), trt.withdrawals);
		assertEquals(0.5f, wallet.getWithdrawFeePercent());
	}

	@Test
	void showsTheHistoryOfKnownCoins() throws Exception {
		db.book("55", new Booking("1", "TRT", 5));
		db.book("66", new Booking("1", "DOGE", 5));
		assertEquals(List.of("**+5 TRT** deposit, `55`"), wallet.getHistory("1", 10));
		assertNull(wallet.formatAmount("DOGE", 5));
	}
}
