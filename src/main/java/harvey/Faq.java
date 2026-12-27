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
import java.util.stream.Collectors;

/**
 * Answers frequently asked questions. Free text is compared with example questions: rare words
 * count more (IDF), and similar words count too, which covers typos and different endings.
 * All of this runs locally, without any service.
 */
class Faq {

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

	private static class Entry {
		final String topic;
		final String question;
		final String group;
		final List<String> related = new ArrayList<>();
		final StringBuilder answer = new StringBuilder();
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
				if(entries.put(entry.topic, entry) != null)
					throw new IllegalArgumentException("FAQ: the topic " + entry.topic + " is there twice");
			}
			else if(entry != null && line.startsWith("? ")) {
				for (String example : line.substring(2).split(","))
					entry.examples.add(getWords(example));
			}
			else if(entry != null && line.startsWith("+ "))
				entry.related.addAll(Arrays.asList(line.substring(2).trim().split("\\s*,\\s*")));
			else if(entry != null)
				entry.answer.append(fill(line, values)).append('\n');
		}
		if(entries.isEmpty())
			throw new IllegalArgumentException("FAQ: there are no questions");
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

	static Set<String> getWords(String text) {
		String plain = text.toLowerCase(Locale.ENGLISH).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
		plain = Normalizer.normalize(plain, Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace("'", "");
		return Arrays.stream(plain.split("[^\\p{L}\\p{N}]+")).filter(word -> !word.isEmpty() && !STOP_WORDS.contains(word))
				.collect(Collectors.toCollection(LinkedHashSet::new));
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
		if(topic != null) {
			Entry entry = entries.get(topic);
			return "**" + entry.question + "**\n" + entry.answer.toString().trim() + (entry.related.isEmpty() ? ""
					: "\n\nRelated: " + entry.related.stream().map(other -> "`!faq " + other + "`").collect(Collectors.joining(" ")));
		}
		List<Entry> similar = search(input).stream().limit(3).map(Match::entry).toList();
		if(!similar.isEmpty())
			return "I'm not sure what you mean. Is it one of these?\n" + list(similar);
		return "Ask me in your own words, for example `!faq I have an idea for an app, where do I start?`\n" + list(entries.values())
				+ "\nOr choose a topic, like `!faq " + entries.keySet().iterator().next() + "`";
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
