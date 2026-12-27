package harvey;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares a generated answer with the text it is based on. Users can try to make the model say
 * something else, and people trust what a bot says that holds their coins. So links, addresses,
 * numbers, commands and mentions are only allowed if they are in the original.
 */
class AnswerCheck {

	private static final int MAX_LENGTH = 1800;
	private static final Pattern LINK = Pattern.compile("(?i)(?:https?://)?(?:[\\p{L}\\p{N}_-]+\\.)+\\p{L}{2,}(?::\\d+)?(?:[/?#][^\\s)>\\]]*)?");
	private static final Pattern HIDDEN_LINK = Pattern.compile("(?i)hxxp|\\[\\.\\]|\\(dot\\)|://(?!\\w)");
	private static final Pattern ADDRESS = Pattern.compile("(?i)(?<![\\w-])(?:S|TS|BURST)-\\w{4}-|\\b(?=\\w*\\d)\\w{21,}|\\w{30,}");
	private static final Pattern NUMBER = Pattern.compile("\\p{Nd}+(?:[.,]\\p{Nd}+)*");
	private static final Pattern LIST_NUMBER = Pattern.compile("(?m)^\\s*\\d{1,2}[.)]\\s");
	private static final Pattern COMMAND = Pattern.compile("(?<![\\p{L}\\p{N}!])!\\p{L}+");
	private static final Pattern CODE = Pattern.compile("`+([^`]+)`+");
	private static final Pattern MENTION = Pattern.compile("<[@#][^>]*>|@\\w+");
	private static final Pattern SECRET = Pattern.compile(
			"(?i)pass ?phrase|passwor[dt]|\\bseed|mnemonic|private[nrs]? (?:key|schl)|recovery|geheime[nrs]? (?:w|schl)");

	private AnswerCheck() {
	}

	/** @return what is wrong, or null if the answer can be shown */
	static String findProblem(String answer, String source) {
		if(answer.isBlank())
			return "it is empty";
		if(answer.length() > MAX_LENGTH)
			return "it is too long";
		if(HIDDEN_LINK.matcher(answer).find())
			return "hidden link";
		if(SECRET.matcher(answer).find() && !SECRET.matcher(source).find())
			return "it is about secrets";

		Set<String> links = new HashSet<>();
		for (String link : findAll(LINK, source)) {
			links.add(simplify(link));
			links.add(simplify(link).split("[/?#]")[0]);
		}
		for (String link : findAll(LINK, answer)) {
			if(!links.contains(simplify(link)))
				return "other link " + link;
		}
		// what follows is not about parts of links
		String text = LINK.matcher(answer).replaceAll(" ");
		String sourceText = LINK.matcher(source).replaceAll(" ");

		for (Pattern pattern : new Pattern[] { ADDRESS, COMMAND, MENTION }) {
			Set<String> allowed = findAll(pattern, sourceText);
			for (String part : findAll(pattern, text)) {
				if(!allowed.contains(part))
					return "not in the original: " + part;
			}
		}
		Matcher code = CODE.matcher(answer);
		while (code.find()) {
			if(!source.contains(code.group(1).trim()))
				return "not in the original: " + code.group(1);
		}
		Set<String> numbers = new HashSet<>();
		findAll(NUMBER, sourceText).forEach(number -> numbers.add(number.replace(',', '.')));
		for (String number : findAll(NUMBER, LIST_NUMBER.matcher(text).replaceAll(" "))) {
			if(!numbers.contains(number.replace(',', '.')))
				return "other number " + number;
		}
		return null;
	}

	private static Set<String> findAll(Pattern pattern, String text) {
		Set<String> found = new HashSet<>();
		Matcher matcher = pattern.matcher(text);
		while (matcher.find())
			found.add(matcher.group());
		return found;
	}

	private static String simplify(String link) {
		// only the host does not depend on upper and lower case
		String plain = link.replaceFirst("(?i)^https?://", "").replaceFirst("[.,;:!?*_]+$", "").replaceFirst("/$", "");
		String host = plain.split("[/?#]", 2)[0];
		return host.toLowerCase(Locale.ENGLISH).replaceFirst("^www\\.", "") + plain.substring(host.length());
	}
}
