package harvey;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MonitorTest {

	private static final long MINUTE = 60_000;
	private static final long HOUR = 60 * MINUTE;

	private final List<String> mails = new ArrayList<>();
	private boolean mailWorks = true;
	private long now = 1_000_000_000_000L;
	private String problem;

	private final Monitor monitor = new Monitor((subject, text) -> {
		if(!mailWorks)
			throw new Exception("no network");
		mails.add(subject);
	}, () -> now, null);

	private void after(long time) {
		now += time;
		monitor.runChecks();
	}

	@Test
	void mailsOnceAfterTheGraceTimeAndWhenSolved() {
		monitor.addCheck("Node", 10, () -> problem);
		after(0);
		problem = "down";
		after(MINUTE);
		after(9 * MINUTE);
		assertTrue(mails.isEmpty());
		assertFalse(monitor.isHealthy());
		after(MINUTE);
		after(HOUR);
		assertEquals(Arrays.asList("[Harvey] Problem: Node"), mails);

		problem = null;
		after(MINUTE);
		after(MINUTE);
		assertEquals(Arrays.asList("[Harvey] Problem: Node", "[Harvey] Solved: Node"), mails);
		assertTrue(monitor.isHealthy());
	}

	@Test
	void ignoresShortInterruptions() {
		monitor.addCheck("Node", 10, () -> problem);
		for (int i = 0; i < 5; i++) {
			problem = "down";
			after(6 * MINUTE);
			problem = null;
			after(6 * MINUTE);
		}
		assertTrue(mails.isEmpty());
	}

	@Test
	void remindsEveryDay() {
		monitor.addCheck("Node", 0, () -> "down");
		after(0);
		after(23 * HOUR);
		assertEquals(1, mails.size());
		after(HOUR);
		assertEquals(2, mails.size());
	}

	@Test
	void triesAgainIfTheMailCannotBeSent() {
		monitor.addCheck("Node", 0, () -> "down");
		mailWorks = false;
		after(0);
		mailWorks = true;
		after(MINUTE);
		assertEquals(1, mails.size());
	}

	@Test
	void aFailingCheckIsAProblemAndDoesNotStopTheOthers() {
		monitor.addCheck("Broken", 0, () -> { throw new Exception("oops"); });
		monitor.addCheck("Node", 0, () -> "down");
		after(0);
		assertEquals(2, mails.size());
	}

	@Test
	void limitsEqualErrors() {
		monitor.sendError("command !tip", new NullPointerException());
		monitor.sendError("command !tip", new NullPointerException());
		monitor.sendError("command !swap", new NullPointerException());
		assertEquals(2, mails.size());
		now += HOUR;
		monitor.sendError("command !tip", new NullPointerException());
		assertEquals(3, mails.size());
	}

	@Test
	void aCrashLoopSendsOnlyOneStartMailPerHour(@TempDir Path dir) throws Exception {
		Database db = new Database(dir.toString());
		monitor.sendStart(db);
		now += 2 * MINUTE;
		monitor.sendStart(db);
		assertEquals(Arrays.asList("[Harvey] Started"), mails);
		now += HOUR;
		monitor.sendStart(db);
		assertEquals(2, mails.size());
	}

	@Test
	void needsACompleteConfiguration() {
		Properties conf = new Properties();
		Monitor.create(conf);
		conf.setProperty("resend.apiKey", "re_test");
		assertThrows(IllegalArgumentException.class, () -> Monitor.create(conf));
	}

	@Test
	void collectsNoticesInOneMailPerHour() {
		monitor.addNotice("first");
		monitor.addNotice("second");
		after(MINUTE);
		assertEquals(1, mails.size());
		monitor.addNotice("third");
		after(MINUTE);
		assertEquals(1, mails.size());
		after(HOUR);
		after(HOUR);
		assertEquals(2, mails.size());
	}

	@Test
	void keepsNoticesIfTheMailCannotBeSent() {
		monitor.addNotice("first");
		mailWorks = false;
		after(MINUTE);
		mailWorks = true;
		after(MINUTE);
		assertEquals(1, mails.size());
	}
}
