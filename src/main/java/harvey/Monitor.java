package harvey;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Tells the operator by email about problems.
 *
 * Checks run every minute. A problem is mailed once when it lasts longer than its
 * grace time, again every day, and once more when it is solved.
 */
public class Monitor {

	private static final Logger log = LoggerFactory.getLogger(Monitor.class);

	private static final long MINUTE = 60_000;
	private static final long HOUR = 60 * MINUTE;
	private static final long DAY = 24 * HOUR;
	private static final long HEARTBEAT_MINUTES = 5;
	private static final String LAST_START_MAIL = "monitor.start";

	public interface Mailer {
		void send(String subject, String text) throws Exception;
	}

	public interface Check {
		/** @return a description of the problem or null if all is fine */
		String findProblem() throws Exception;
	}

	private static class CheckState {
		final String name;
		final long grace;
		final Check check;
		long since;
		long lastMail;
		boolean active;
		boolean mailed;

		CheckState(String name, long grace, Check check) {
			this.name = name;
			this.grace = grace;
			this.check = check;
		}
	}

	private final Mailer mailer;
	private final LongSupplier clock;
	private final String heartbeatUrl;
	private final List<CheckState> checks = new ArrayList<>();
	private final Map<String, Long> lastReports = new HashMap<>();
	private final List<String> notices = new ArrayList<>();
	private long lastNoticeMail;
	private final ScheduledExecutorService executor = Executors.newSingleThreadScheduledExecutor(task -> {
		Thread thread = new Thread(task, "Monitor");
		thread.setDaemon(true);
		return thread;
	});

	Monitor(Mailer mailer, LongSupplier clock, String heartbeatUrl) {
		this.mailer = mailer;
		this.clock = clock;
		this.heartbeatUrl = heartbeatUrl;
	}

	/** Without a Resend key, problems are only logged. */
	public static Monitor create(Properties conf) {
		String key = setting(conf, "resend.apiKey");
		String from = setting(conf, "monitor.from");
		String to = setting(conf, "monitor.to");

		Mailer mailer = (subject, text) -> log.warn("{}: {}", subject, text);
		if(key != null) {
			if(from == null || to == null)
				throw new IllegalArgumentException("resend.apiKey also needs monitor.from and monitor.to");
			mailer = new ResendMailer(ResendMailer.API_URL, key, from, to);
		}
		else
			log.warn("resend.apiKey is not set, problems are only logged");
		return new Monitor(mailer, System::currentTimeMillis, setting(conf, "monitor.heartbeatUrl"));
	}

	private static String setting(Properties conf, String name) {
		String value = conf.getProperty(name, "").trim();
		return value.isEmpty() ? null : value;
	}

	public synchronized void addCheck(String name, long graceMinutes, Check check) {
		checks.add(new CheckState(name, graceMinutes * MINUTE, check));
	}

	public void start() {
		executor.scheduleWithFixedDelay(this::runChecks, 1, 1, TimeUnit.MINUTES);
		if(heartbeatUrl != null)
			executor.scheduleWithFixedDelay(this::sendHeartbeat, 1, HEARTBEAT_MINUTES, TimeUnit.MINUTES);
	}

	synchronized void runChecks() {
		for (CheckState state : checks) {
			String problem;
			try {
				problem = state.check.findProblem();
			}
			catch (Exception e) {
				problem = "The check itself failed: " + e;
			}
			update(state, problem);
		}
		sendNotices();
	}

	private void update(CheckState state, String problem) {
		long now = clock.getAsLong();
		if(problem == null) {
			state.active = false;
			// if this mail fails it is sent again with the next check
			if(state.mailed && send("Solved: " + state.name, "This problem is gone."))
				state.mailed = false;
			return;
		}
		if(!state.active) {
			state.active = true;
			state.since = now;
		}
		boolean due = state.mailed ? now - state.lastMail >= DAY : now - state.since >= state.grace;
		if(due && send("Problem: " + state.name, problem)) {
			state.mailed = true;
			state.lastMail = now;
		}
	}

	/** Mails something worth knowing. Notices are collected, there is at most one mail per hour. */
	public void addNotice(String text) {
		synchronized (notices) {
			notices.add(text);
		}
	}

	private void sendNotices() {
		long now = clock.getAsLong();
		synchronized (notices) {
			if(notices.isEmpty() || now - lastNoticeMail < HOUR)
				return;
			if(send("Notice", String.join("\n\n", notices))) {
				notices.clear();
				lastNoticeMail = now;
			}
		}
	}

	/** Mails an unexpected error, the same kind at most once per hour. */
	public void reportError(String where, Throwable error) {
		executor.execute(() -> sendError(where, error));
	}

	synchronized void sendError(String where, Throwable error) {
		String kind = where + ": " + error.getClass().getSimpleName();
		Long last = lastReports.get(kind);
		long now = clock.getAsLong();
		if(last != null && now - last < HOUR)
			return;
		if(send("Error in " + kind, stackTrace(error)))
			lastReports.put(kind, now);
	}

	/** Mails that the bot started, at most once per hour in case it keeps crashing. */
	public void reportStart(Database db) {
		executor.execute(() -> sendStart(db));
	}

	synchronized void sendStart(Database db) {
		try {
			String last = db.getMisc(LAST_START_MAIL);
			long now = clock.getAsLong();
			if(last != null && now - Long.parseLong(last) < HOUR)
				return;
			if(send("Started", "Harvey has started. If you did not restart it, please check why it stopped."
					+ " Further restarts within an hour are not mailed."))
				db.setMisc(LAST_START_MAIL, Long.toString(now));
		}
		catch (Exception e) {
			log.error("could not report the start", e);
		}
	}

	synchronized boolean isHealthy() {
		return checks.stream().noneMatch(state -> state.active);
	}

	/** Silence makes the heartbeat service raise the alarm, also if the whole server is down. */
	private void sendHeartbeat() {
		if(!isHealthy())
			return;
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(heartbeatUrl)).timeout(Duration.ofSeconds(15)).build();
			HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding());
		}
		catch (Exception e) {
			log.warn("could not send the heartbeat: {}", e.toString());
		}
	}

	private boolean send(String subject, String text) {
		try {
			mailer.send("[Harvey] " + subject, text);
			return true;
		}
		catch (Exception e) {
			log.error("could not mail '{}': {}", subject, e.toString());
			return false;
		}
	}

	static String stackTrace(Throwable error) {
		StringWriter writer = new StringWriter();
		error.printStackTrace(new PrintWriter(writer, true));
		return writer.toString();
	}
}
