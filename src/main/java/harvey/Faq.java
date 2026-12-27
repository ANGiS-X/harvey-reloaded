package harvey;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Answers frequently asked questions. Free text is compared with example questions: rare words
 * count more (IDF), and similar words count too, which covers typos and different endings.
 * All of this runs locally, without any service. A {@link Rater} can be used instead of it.
 */
class Faq {

	interface Rater {
		/**
		 * @param topics what each topic is about
		 * @return failed if there is no rating
		 */
		CompletableFuture<Rating> rate(String question, Map<String, String> topics);
	}

	interface Writer {
		/** @return an answer to the question that is based on the facts, in the language of the question */
		CompletableFuture<String> write(String question, String facts);
	}

	/**
	 * @param topics the probability of each topic, and of {@link Faq#NONE}
	 * @param language of the question, like "de"
	 */
	record Rating(Map<String, Double> topics, String language) {
	}

	/**
	 * @param topic null if there is no clear one
	 * @param generated true if a {@link Writer} has written the text
	 */
	record Reply(String topic, String text, boolean generated) {
		Reply(String topic, String text) {
			this(topic, text, false);
		}
	}

	static final String NONE = "none";
	static final String UNCLEAR = "I'm not sure what you mean. Is it one of these?\n";

	private static final Logger log = LoggerFactory.getLogger(Faq.class);

	/** The same for the probabilities of a rater */
	private static final double SURE_RATING = 0.6;
	private static final double MAYBE_RATING = 0.1;
	private static final int MAX_SUGGESTIONS = 3;
	/** A rater can take a short question like "wann binance" for English. These words are in only one of the languages */
	private static final Set<String> GERMAN_WORDS = Set.of("wann", "wo", "wie", "wer", "warum", "wieso", "welche", "ist", "sind", "ich", "mein", "meine",
			"kann", "gibt", "der", "das", "und", "nicht", "ein", "eine", "fuer");
	private static final Set<String> ENGLISH_WORDS = Set.of("when", "where", "how", "who", "why", "what", "which", "is", "are", "i", "my", "can", "does",
			"the", "and", "not", "a", "for", "to");

	/** Enough for an answer, or less if no other topic comes close */
	private static final double SURE = 0.5;
	/** Two topics that are closer than this are both shown */
	private static final double CLEAR = 1.05;
	private static final double LIKELY = 0.3;
	private static final double LEAD = 1.3;
	private static final double MAYBE = 0.2;
	/** These are in many questions, but say little about the topic */
	private static final Set<String> COMMON_WORDS = Set.of("signum", "signa", "coins", "coin", "work", "working", "works", "funktioniert",
			"new", "good", "best", "gut", "way", "own", "machen", "mache", "macht", "bot", "account", "konto", "see", "sehen");
	private static final double COMMON_WEIGHT = 0.3;
	private static final double SIMILAR_WORD = 0.55;
	private static final double SIMILAR_SHORT_WORD = 0.72;
	private static final int MAX_INPUT = 200;
	private static final Set<String> STOP_WORDS = new HashSet<>(Arrays.asList(("a an the i you he it we they me my your is are am was be been do does did"
			+ " can could will would should to of in on at for from with and or if this that there here how what when why who which"
			+ " please hello hi hey harvey bot have has had get got so just some any tell know about want need like something as its am when wen"
			+ " ich du er sie es wir ihr mich mir mein meine meinen meiner dein deine ist sind bin war sein der die das den dem des ein eine einen einem"
			+ " kann kannst koennen man will wird werden zu von im in an geht wieder ganz eigentlich am auf fuer mit und oder wenn dies hier da wie was wann warum wer"
			+ " welche bitte hallo habe hab hat haben denn mal so nur noch auch etwas was gibt es damit am besten wen moechte muss tun").split(" ")));

	private record Translation(String question, StringBuilder answer) {
	}

	private static class Entry {
		final String topic;
		final String question;
		final String group;
		String description = "";
		final List<String> related = new ArrayList<>();
		final StringBuilder answer = new StringBuilder();
		/** For each language. With any of them, the topic is never given to a {@link Writer} */
		final Map<String, Translation> translations = new HashMap<>();
		final List<Set<String>> examples = new ArrayList<>();
		final Set<String> words = new HashSet<>();

		Entry(String group, String topic, String question) {
			this.group = group;
			this.topic = topic;
			this.question = question;
			examples.add(getWords(topic));
			examples.add(getWords(question));
		}
	}

	private record Match(Entry entry, double score) {
	}

	private final Map<String, Entry> entries = new LinkedHashMap<>();
	private final Map<String, Double> weights = new HashMap<>();
	private final double unknownWeight;

	/** @param file null for the included questions */
	static Faq load(String file, Map<String, String> values) throws IOException {
		if(file != null)
			return new Faq(Files.readString(Path.of(file)), values);
		try (InputStream input = Faq.class.getResourceAsStream("/faq.md")) {
			return new Faq(new String(input.readAllBytes(), StandardCharsets.UTF_8), values);
		}
	}

	/** @param values for the placeholders, without the braces */
	Faq(String text, Map<String, String> values) {
		Entry entry = null;
		StringBuilder answer = null;
		String group = null;
		for (String line : text.split("\r?\n")) {
			// everything before the first group is a comment
			if(line.startsWith("# ")) {
				group = line.substring(2).trim();
				entry = null;
			}
			else if(group != null && line.startsWith("## ")) {
				String[] parts = line.substring(3).split(":", 2);
				if(parts.length != 2)
					throw new IllegalArgumentException("FAQ: '" + line + "' is not like '## topic: Question'");
				entry = new Entry(group, parts[0].trim().toLowerCase(Locale.ENGLISH), parts[1].trim());
				answer = entry.answer;
				if(entries.put(entry.topic, entry) != null)
					throw new IllegalArgumentException("FAQ: the topic " + entry.topic + " is there twice");
			}
			else if(entry != null && line.startsWith("### ")) {
				String[] parts = line.substring(4).split(":", 2);
				if(parts.length != 2)
					throw new IllegalArgumentException("FAQ: '" + line + "' is not like '### de: Question'");
				answer = new StringBuilder();
				entry.translations.put(parts[0].trim(), new Translation(parts[1].trim(), answer));
			}
			else if(entry != null && line.startsWith("? ")) {
				for (String example : line.substring(2).split(","))
					entry.examples.add(getWords(example));
			}
			else if(entry != null && line.startsWith("= "))
				entry.description = line.substring(2).trim();
			else if(entry != null && line.startsWith("+ "))
				entry.related.addAll(Arrays.asList(line.substring(2).trim().split("\\s*,\\s*")));
			else if(entry != null)
				answer.append(fill(line, values)).append('\n');
		}
		if(entries.isEmpty())
			throw new IllegalArgumentException("FAQ: there are no questions");
		if(entries.containsKey(NONE))
			throw new IllegalArgumentException("FAQ: " + NONE + " cannot be a topic");
		for (Entry one : entries.values()) {
			if(!entries.keySet().containsAll(one.related))
				throw new IllegalArgumentException("FAQ: unknown topic in " + one.related + " of " + one.topic);
		}

		Map<String, Integer> counts = new HashMap<>();
		for (Entry one : entries.values()) {
			one.examples.removeIf(Set::isEmpty);
			one.examples.forEach(one.words::addAll);
			one.words.forEach(word -> counts.merge(word, 1, Integer::sum));
		}
		counts.forEach((word, count) -> weights.put(word, COMMON_WORDS.contains(word) ? COMMON_WEIGHT : getWeight(count)));
		unknownWeight = getWeight(1);
	}

	private double getWeight(int topicsWithWord) {
		return Math.log(1 + (double) entries.size() / topicsWithWord);
	}

	private static String fill(String line, Map<String, String> values) {
		for (Map.Entry<String, String> value : values.entrySet())
			line = line.replace("{" + value.getKey() + "}", value.getValue());
		if(line.matches(".*\\{\\w+\\}.*"))
			throw new IllegalArgumentException("FAQ: unknown setting in '" + line + "'");
		return line;
	}

	private static List<String> splitWords(String text) {
		String plain = text.toLowerCase(Locale.ENGLISH).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
		plain = Normalizer.normalize(plain, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace("'", "");
		return Arrays.stream(plain.split("[^\\p{L}\\p{N}]+")).filter(word -> !word.isEmpty()).toList();
	}

	static Set<String> getWords(String text) {
		return splitWords(text).stream().filter(word -> !STOP_WORDS.contains(word)).collect(Collectors.toCollection(LinkedHashSet::new));
	}

	/** @return 1 for the same word, 0 for different ones */
	private static double compare(String one, String other) {
		if(one.equals(other))
			return 1;
		if(one.length() < 4 || other.length() < 4)
			return 0;
		Set<String> parts = getParts(one);
		Set<String> otherParts = getParts(other);
		long common = parts.stream().filter(otherParts::contains).count();
		double similarity = 2.0 * common / (parts.size() + otherParts.size());
		// one letter makes a big difference in a short word
		double needed = Math.min(one.length(), other.length()) < 6 ? SIMILAR_SHORT_WORD : SIMILAR_WORD;
		return similarity >= needed ? similarity : 0;
	}

	/** @return pairs of letters, with a mark for the start because it matters most */
	private static Set<String> getParts(String word) {
		Set<String> parts = new HashSet<>();
		String marked = "^" + word;
		for (int i = 0; i + 2 <= marked.length(); i++)
			parts.add(marked.substring(i, i + 2));
		return parts;
	}

	private double getSize(Set<String> words) {
		return Math.sqrt(words.stream().mapToDouble(word -> Math.pow(weights.getOrDefault(word, unknownWeight), 2)).sum());
	}

	private double compare(Set<String> input, Set<String> example) {
		double sum = 0;
		for (String word : input) {
			double best = 0;
			for (String other : example)
				best = Math.max(best, compare(word, other) * weights.get(other));
			sum += best * weights.getOrDefault(word, unknownWeight);
		}
		return sum / (getSize(input) * getSize(example));
	}

	/** @return the part of the input that occurs anywhere in the examples, from 0 to 1 */
	private double cover(Set<String> input, Entry entry) {
		double found = 0;
		double all = 0;
		for (String word : input) {
			double weight = weights.getOrDefault(word, unknownWeight);
			found += weight * entry.words.stream().mapToDouble(other -> compare(word, other)).max().orElse(0);
			all += weight;
		}
		return found / all;
	}

	private double rate(Set<String> input, Entry entry) {
		double best = entry.examples.stream().mapToDouble(example -> compare(input, example)).max().orElse(0);
		return 0.6 * best + 0.4 * cover(input, entry);
	}

	private List<Match> search(String input) {
		Set<String> words = getWords(input.substring(0, Math.min(MAX_INPUT, input.length())));
		if(words.isEmpty())
			return new ArrayList<>();
		if(!COMMON_WORDS.containsAll(words))
			words.removeAll(COMMON_WORDS);
		return entries.values().stream()
				.map(entry -> new Match(entry, rate(words, entry)))
				.filter(match -> match.score >= MAYBE)
				.sorted(Comparator.comparingDouble(Match::score).reversed())
				.toList();
	}

	/** @return the topic that is shown for the input, null if there is no clear one */
	String findTopic(String input) {
		String topic = input.trim().toLowerCase(Locale.ENGLISH);
		if(entries.containsKey(topic))
			return topic;
		List<Match> matches = search(input);
		if(matches.isEmpty())
			return null;
		double best = matches.get(0).score;
		double second = matches.size() > 1 ? matches.get(1).score : 0;
		return (best >= SURE && best >= CLEAR * second) || (best >= LIKELY && best >= LEAD * second) ? matches.get(0).entry.topic : null;
	}

	/** @param input a topic or question, empty for the list of topics */
	String answer(String input) {
		String topic = findTopic(input);
		if(topic != null)
			return describe(topic, "en");
		return suggest(search(input).stream().map(Match::entry).toList());
	}

	/**
	 * @param message the raw content, because the displayed one contains the names of mentioned users
	 * @return the question without the command, and without names and IDs
	 */
	static String getQuestion(String message) {
		return withoutMentions(message.trim().replaceFirst("^(!bot\\s+)?!ask", "")).trim();
	}

	static String withoutMentions(String text) {
		return text.replaceAll("<[@#][^>]*>", "someone");
	}

	/** @return false for a topic or the list of topics, which need no rating */
	boolean isFreeQuestion(String input) {
		String question = input.trim().toLowerCase(Locale.ENGLISH);
		return !question.isEmpty() && !entries.containsKey(question);
	}

	/** @return what each topic is about */
	Map<String, String> getTopics() {
		Map<String, String> topics = new LinkedHashMap<>();
		entries.values().forEach(entry -> topics.put(entry.topic, (entry.question + " " + entry.description).trim()));
		return topics;
	}

	/**
	 * @param rater finds the topic of a free question, null for the local search. That is also used if the rater fails
	 * @param writer writes the answer to a free question, null for the text of the file. That is also used if the writer
	 *               fails, or if its answer contains something that is not in the file
	 */
	CompletableFuture<Reply> reply(String input, Rater rater, Writer writer) {
		Reply local = new Reply(findTopic(input), answer(input));
		String question = input.trim();
		if(rater == null || !isFreeQuestion(input))
			return CompletableFuture.completedFuture(local);
		CompletableFuture<Rating> rating;
		try {
			rating = rater.rate(shorten(question), getTopics());
		}
		catch (RuntimeException e) {
			rating = CompletableFuture.failedFuture(e);
		}
		return rating.thenCompose(result -> write(shorten(question), new Rating(result.topics, checkLanguage(question, result.language)), writer)).exceptionally(e -> {
			log.warn("using the local search for !ask: {}", e.getMessage());
			return local;
		});
	}

	private static String checkLanguage(String question, String language) {
		List<String> words = splitWords(question);
		return language.equals("en") && words.stream().anyMatch(GERMAN_WORDS::contains) && words.stream().noneMatch(ENGLISH_WORDS::contains)
				? "de" : language;
	}

	private static String shorten(String question) {
		return question.substring(0, Math.min(MAX_INPUT, question.length()));
	}

	private CompletableFuture<Reply> write(String question, Rating result, Writer writer) {
		Reply original = decide(result);
		Entry entry = original.topic == null ? null : entries.get(original.topic);
		if(entry == null || writer == null || !entry.translations.isEmpty())
			return CompletableFuture.completedFuture(original);
		String facts = entry.question + "\n" + entry.answer.toString().trim();
		CompletableFuture<String> text;
		try {
			text = writer.write(question, facts);
		}
		catch (RuntimeException e) {
			text = CompletableFuture.failedFuture(e);
		}
		return text.thenApply(answer -> {
			String problem = AnswerCheck.findProblem(answer, facts);
			if(problem != null)
				throw new IllegalStateException("the answer was refused, " + problem);
			return new Reply(entry.topic, answer + listRelated(entry, result.language), true);
		}).exceptionally(e -> {
			log.warn("using the original text for !ask {}: {}", entry.topic, e.getMessage());
			return original;
		});
	}

	Reply decide(Rating result) {
		Map<String, Double> rating = result.topics;
		List<Entry> likely = entries.values().stream()
				.filter(entry -> rating.getOrDefault(entry.topic, 0.0) >= MAYBE_RATING)
				.sorted(Comparator.comparingDouble((Entry entry) -> rating.get(entry.topic)).reversed())
				.toList();
		if(!likely.isEmpty() && rating.get(likely.get(0).topic) >= SURE_RATING)
			return new Reply(likely.get(0).topic, describe(likely.get(0).topic, result.language));
		return new Reply(null, suggest(rating.getOrDefault(NONE, 0.0) >= SURE_RATING ? List.of() : likely));
	}

	/** @param language English is used if there is no translation */
	private String describe(String topic, String language) {
		Entry entry = entries.get(topic);
		Translation text = entry.translations.getOrDefault(language, new Translation(entry.question, entry.answer));
		return "**" + text.question + "**\n" + text.answer.toString().trim() + listRelated(entry, language);
	}

	private static String listRelated(Entry entry, String language) {
		if(entry.related.isEmpty())
			return "";
		return "\n\n" + (language.equals("de") ? "Mehr dazu" : "Related") + ": "
				+ entry.related.stream().map(other -> "`!ask " + other + "`").collect(Collectors.joining(" "));
	}

	/** @param similar the best ones first, the list of all topics is shown if it is empty */
	private String suggest(List<Entry> similar) {
		if(!similar.isEmpty())
			return UNCLEAR + list(similar.subList(0, Math.min(MAX_SUGGESTIONS, similar.size())));
		return "Ask me in your own words, for example `!ask I have an idea for an app, where do I start?`\n" + list(entries.values())
				+ "\nOr choose a topic, like `!ask " + entries.keySet().iterator().next() + "`";
	}

	private static String list(Iterable<Entry> entries) {
		StringBuilder text = new StringBuilder();
		String group = null;
		for (Entry entry : entries) {
			if(!entry.group.equals(group))
				text.append("\n__").append(entry.group).append("__\n");
			group = entry.group;
			text.append("**").append(entry.topic).append("**: ").append(entry.question).append('\n');
		}
		return text.toString();
	}
}
