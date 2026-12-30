package harvey;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Limits how many questions a user can ask the AI models in a day, so that one user cannot use up all of them. */
public class AskLimit {

	/** @param note tells the user about the limit, null if there is nothing to say yet */
	public record Result(boolean allowed, String note) {
	}

	private static final double WARN_AT = 0.8;

	private final int maxPerUser;
	private final Supplier<Instant> clock;
	private final Map<String, Integer> used = new HashMap<>();
	private LocalDate day;

	public AskLimit(int maxPerUser, Supplier<Instant> clock) {
		this.maxPerUser = maxPerUser;
		this.clock = clock;
	}

	/** Counts a question */
	public synchronized Result use(String userId) {
		// the same time as the free allocation of Cloudflare
		LocalDate today = LocalDate.ofInstant(clock.get(), ZoneOffset.UTC);
		if(!today.equals(day)) {
			day = today;
			used.clear();
		}
		int count = used.merge(userId, 1, Integer::sum);
		// Discord shows this as "in 3 hours"
		String reset = "<t:" + today.plusDays(1).atStartOfDay(ZoneOffset.UTC).toEpochSecond() + ":R>";
		if(count > maxPerUser)
			return new Result(false, "You have used all " + maxPerUser + " AI questions of today, so this is from a simpler search. New ones " + reset + ".");
		if(count == maxPerUser)
			return new Result(true, "This was your last of " + maxPerUser + " AI questions today. I still answer, but with a simpler search. New ones "
					+ reset + ".");
		if(count >= WARN_AT * maxPerUser)
			return new Result(true, "You have used " + count + " of " + maxPerUser + " AI questions today. New ones " + reset + ".");
		return new Result(true, null);
	}
}
