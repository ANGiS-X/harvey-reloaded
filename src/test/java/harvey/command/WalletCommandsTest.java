package harvey.command;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import harvey.Message;
import harvey.service.WalletService;

class WalletCommandsTest {

	@TempDir
	Path dir;

	private final FakeReply reply = new FakeReply();
	private FakeChain signum;
	private WalletService wallet;
	private Commands commands;

	@BeforeEach
	void open() throws Exception {
		Database db = new Database(dir.toString());
		db.book("55", new Booking("1", "TRT", 4711));
		signum = new FakeChain(db, "SIGNUM");
		Map<String, Chain> chains = new LinkedHashMap<>();
		chains.put("SIGNUM", signum);
		chains.put("TRT", new FakeChain(db, "TRT"));
		wallet = new WalletService(db, chains, 5);
		commands = create(false);
	}

	private Commands create(boolean needsStart) {
		return new Commands(WalletCommands.create(new PlatformInfo("X", "Harvey", null, needsStart, "Please press Start."), wallet));
	}

	private void handle(String text) throws Exception {
		assertTrue(commands.handle(FakeReply.request(text), reply), text);
	}

	@Test
	void keepsPrivateThingsOutOfTheRoom() throws Exception {
		for (String text : new String[] { "bal", "history", "deposit" }) {
			reply.here.clear();
			reply.privately.clear();
			handle(text);
			String secret = text.equals("deposit") ? "memo" : "4711";
			assertTrue(reply.privately.get(0).toString().contains(secret), text);
			assertTrue(reply.text().startsWith("<@1> ") && !reply.here.toString().contains(secret), text);
		}
	}

	@Test
	void explainsWhatToDoIfThePrivateMessageFails() throws Exception {
		reply.isReachable = false;
		for (String text : new String[] { "bal", "history", "deposit" }) {
			reply.here.clear();
			handle(text);
			assertEquals("<@1> I could not send you a private message. Please press Start.", reply.text());
		}
	}

	@Test
	void showsTheBalanceInTheRoomIfAsked() throws Exception {
		handle("balance here");
		assertEquals(Message.of("💰 Your balance", "<@1>\n**TRT:** 4711").withFooter("Use !help to see how to tip or withdraw."), reply.here.get(0));
		assertEquals(List.of(), reply.privately);
	}

	@Test
	void answersOnceInAPrivateChat() throws Exception {
		commands.handle(FakeReply.privateRequest("bal"), reply);
		assertEquals(1, reply.here.size());
		assertEquals(List.of(), reply.privately);
	}

	@Test
	void needAnAccount() {
		for (String name : new String[] { "bal", "balance", "deposit", "withdraw", "history" })
			assertTrue(commands.needsAccount(name), name);
	}

	@Test
	void explainsAnEmptyBalance() throws Exception {
		commands.handle(new Request("2", "8", "9", true, false, "1", "x", "bal", List.of(), "", List.of(), List.of()), reply);
		assertEquals("<@2> you don't have any balance right now", reply.text());
	}

	@Test
	void withdraws() throws Exception {
		handle("withdraw S-1 10 signa");
		assertEquals(List.of("1 S-1 10 5"), signum.withdrawals);
		assertEquals("<@1> I'll DM you the withdraw details.", reply.text());
	}

	@Test
	void tellsHowToGetTheWithdrawDetails() throws Exception {
		commands = create(true);
		handle("withdraw S-1");
		assertEquals("<@1> I'll DM you the withdraw details. If nothing arrives: Please press Start.", reply.text());
	}

	@Test
	void explainsWrongWithdrawals() throws Exception {
		handle("withdraw");
		assertTrue(reply.text().contains("`!withdraw S-XXXX-5555-4444 10 SIGNA`"));
		reply.here.clear();
		handle("withdraw S-1 10 NOPE");
		assertEquals("<@1> invalid ticker\n`NOPE`", reply.text());
		reply.here.clear();
		signum.withdrawError = "not enough balance";
		handle("withdraw S-1 10");
		assertEquals("<@1> not enough balance", reply.text());
		assertFalse(reply.text().contains("DM"));
	}
}
