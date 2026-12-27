package harvey;

import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;

/**
 * Compares the local search with the Clef models, using the ai settings of a config file:
 * ./gradlew compareFaq --args=/path/to/config.properties
 * It sends about 170 short requests to Cloudflare, well within the free allocation of a day.
 */
class FaqComparison {

	private static final int PARALLEL = 5;

	/** Written after the local search was finished. Do not adjust anything to these. */
	private static final String[] FRESH_QUESTIONS = { "build: ich will was programmieren das mit der chain redet", "build: any docs for devs?",
			"build: we want to accept signa in our webshop, how do we integrate it", "binance: wann endlich tier 1 listing?", "binance: y no binance",
			"mining: my old hdds are collecting dust, any use for them here?", "mining: was bringt mir das plotten", "wallets: wo lege ich meine coins sicher ab, nicht hier",
			"wallets: lost my phone, which app do i need to restore my account", "nft: ich bin künstlerin und möchte meine werke auf der blockchain anbieten",
			"exchanges: wie komme ich überhaupt an signa ran", "exchanges: can i cash my signa into dollars somewhere", "swap: i have signa but want trt instead",
			"special: another shitcoin or what is the point of this", "special: warum sollte mich diese blockchain interessieren",
			"staking: lohnt es sich trt liegen zu lassen", "new: kapier hier gar nichts, hilfe für dummies?", "new: who or what is harvey",
			"deposit: wie kriege ich coins zu dir rüber", "waiting: transferred an hour ago but !bal still says zero", "waiting: warum sehe ich mein geld noch nicht",
			"memo: hab beim senden was vergessen reinzuschreiben, ist das geld jetzt weg", "memo: sent signa without the text you gave me",
			"withdraw: i want my coins back in my own hands", "withdraw: wie leere ich mein guthaben hier", "fees: do you take a cut?", "fees: was verlangst du dafür",
			"tip: how do i thank someone with a few signa", "rain: ich will allen im channel was gutes tun", "balance: bin ich reich? wie viel liegt bei dir",
			"oldcoins: hatte hier mal bnb, wo sind die hin", "safe: what stops you from running away with my money", "help: nobody answers me and my money is stuck",
			"none: what will the price of signa be next year", "none: who won the match yesterday", "none: schreib mir ein gedicht", "none: how do i cook pasta",
			"none: bist du dumm?" };

	public static void main(String[] args) throws Exception {
		Properties conf = new Properties();
		try (FileInputStream input = new FileInputStream(args.length > 0 ? args[0] : "config.properties")) {
			conf.load(input);
		}
		// only needed to fill the answers, which are not shown here
		Faq faq = Faq.load(null, Map.of("mindeposit", "", "confirmations", "", "minutes", "", "withdrawfee", "", "admin", ""));
		measure("local", faq, null);
		conf.setProperty("ai.maxPerDay", "1000");
		for (String model : new String[] { "@cf/cloudflare/clef-flash", "@cf/cloudflare/clef-2" }) {
			conf.setProperty("ai.decisionModel", model);
			Clef clef = Clef.create(conf);
			if(clef == null) {
				System.out.println("ai.accountId and ai.apiToken are not set");
				return;
			}
			// shows a wrong token at once, instead of the results of the local search
			clef.rate("test", faq.getTopics()).join();
			measure(model, faq, clef);
		}
	}

	private static void measure(String name, Faq faq, Clef clef) {
		measure(name + ", 48 questions", faq, clef, FaqTest.NEW_QUESTIONS);
		measure(name + ", fresh questions", faq, clef, FRESH_QUESTIONS);
	}

	private static void measure(String name, Faq faq, Clef clef, String[] lines) {
		int right = 0;
		int wrong = 0;
		int suggested = 0;
		int failed = 0;
		long start = System.nanoTime();
		StringBuilder details = new StringBuilder();
		for (int i = 0; i < lines.length; i += PARALLEL) {
			List<CompletableFuture<Faq.Reply>> replies = new ArrayList<>();
			for (int j = i; j < Math.min(lines.length, i + PARALLEL); j++) {
				String question = lines[j].split(": ", 2)[1];
				replies.add(clef == null ? faq.reply(question, null, null)
						: clef.rate(question, faq.getTopics()).thenApply(faq::decide).exceptionally(e -> null));
			}
			for (int j = 0; j < replies.size(); j++) {
				String[] line = lines[i + j].split(": ", 2);
				Faq.Reply reply = replies.get(j).join();
				if(reply == null) {
					failed++;
					continue;
				}
				String topic = reply.topic();
				boolean isSuggested = topic == null && reply.text().startsWith(Faq.UNCLEAR) && reply.text().contains("**" + line[0] + "**: ");
				if(line[0].equals(Faq.NONE) ? topic == null : line[0].equals(topic))
					right++;
				else {
					if(topic != null)
						wrong++;
					else if(isSuggested)
						suggested++;
					details.append("   ").append(line[1]).append(" -> ").append(topic).append(" not ").append(line[0])
							.append(isSuggested ? " (suggested)" : "").append('\n');
				}
			}
		}
		System.out.printf("%n== %s: %d of %d right, %d suggested, %d wrong topic, %d failed, %d ms%n%s", name, right, lines.length, suggested,
				wrong, failed, (System.nanoTime() - start) / 1_000_000, details);
	}
}
