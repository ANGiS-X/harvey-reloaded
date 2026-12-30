package harvey;

import java.io.File;
import java.io.FileInputStream;
import java.security.SecureRandom;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.time.OffsetDateTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import javax.annotation.Nonnull;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import harvey.Markets.Price;
import harvey.chain.BinanceChain;
import harvey.chain.SignumChain;
import harvey.chain.StakingInfo;
import harvey.chain.SwapInfo;
import harvey.chain.SignumTestnetChain;
import harvey.telegram.TelegramBot;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.ChannelType;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.ReadyEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.TextChannel;
import net.dv8tion.jda.api.events.interaction.ButtonClickEvent;
import net.dv8tion.jda.api.interactions.components.Button;
import net.dv8tion.jda.api.requests.restaction.MessageAction;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.MemberCachePolicy;

/**
 * Discord bot code.
 *
 * TODO: rewrite with krobot or something.
 *
 * @author jjos
 *
 */
public class DiscordBot extends ListenerAdapter {

	public static final String DEF_CONF_FILE = "config.properties";

	Properties conf = new Properties();

	private Logger log = LoggerFactory.getLogger(DiscordBot.class);

	private static final String DROP_BUTTON = "drop:";
	private static final int MAX_DROP_SHARES = 50;
	private static final long DROP_MILLIS = 60 * 60_000;

	JDA jda;

	String mainServer;
	long welcomeTip;

	String token;
	String inviteLink;
	String admin;
	String dbpath;
	int withdrawFee;

    private NumberFormat usdFormat = new DecimalFormat("#0.0000");
    private NumberFormat btcFormat = new DecimalFormat("#0.000000000000");
	// private BtcFormat usdFormat = BtcFormat.getInstance(0, 4);
	// private BtcFormat percFormat = BtcFormat.getInstance(0, 2);
	//private BtcFormat btcFormat = BtcFormat.getInstance(0, 12);

	Database db;

	Monitor monitor;

	SignumChain signum;

	LinkedHashMap<String, Chain> chains = new LinkedHashMap<>();

	LinkedHashMap<String, OffsetDateTime> lastRainSet = new LinkedHashMap<>();

	// Markets markets;

	SwapInfo swapInfo;

	StakingInfo stakingInfo;

	Faq faq;
	/** null if it is not configured */
	Clef clef;
	/** null if it is not configured */
	TextModel textModel;
	AskLimit askLimit;
	Jokes jokes;

	public DiscordBot () throws Exception {
		// Make sure we will use EN
		Locale.setDefault(Locale.ENGLISH);

		FileInputStream input = new FileInputStream(DEF_CONF_FILE);
		conf.load(input);

		token = conf.getProperty("token");
		admin = conf.getProperty("admin");
		dbpath = conf.getProperty("dbpath", "db");
		withdrawFee = Integer.parseInt(conf.getProperty("withdrawFee", "5"));

		inviteLink = conf.getProperty("inviteLink");

		mainServer = conf.getProperty("mainServer");
		welcomeTip = Long.parseLong(conf.getProperty("welcomeTip", "0"));

		monitor = Monitor.create(conf);
		db = new Database(dbpath);

		jda = JDABuilder.createDefault(token,
				GatewayIntent.GUILD_MESSAGES,
				GatewayIntent.GUILD_MEMBERS,
				GatewayIntent.DIRECT_MESSAGES)
				.setAutoReconnect(true)
				.setMemberCachePolicy(MemberCachePolicy.ALL)
				.addEventListeners(this)
				.setLargeThreshold(50)
				.build();

		swapInfo = new SwapInfo(conf);
		stakingInfo = new StakingInfo(conf);
		int confirmations = Integer.parseInt(SignumChain.getSetting(conf, "nconfs", "1"));
		faq = Faq.load(conf.getProperty("faq.file"), Map.of(
				"mindeposit", SignumChain.getSetting(conf, "mindeposit", "5"),
				"confirmations", String.valueOf(confirmations),
				// there is a block every 4 minutes
				"minutes", String.valueOf(4 * confirmations),
				"withdrawfee", String.valueOf(withdrawFee / 10f),
				"admin", "<@" + admin + ">"));
		clef = Clef.create(conf);
		textModel = TextModel.create(conf);
		askLimit = new AskLimit(Integer.parseInt(conf.getProperty("ai.maxPerUser", "20").trim()), Instant::now);
		jokes = new Jokes(new SecureRandom());
		// markets = Markets.getInstance();
		TelegramBotInterface tbot = null; // TelegramBot.initBot(conf, db, null);

		signum = new SignumChain(conf, db, jda, tbot, monitor::addNotice);
		chains.put(signum.getTicker(), signum);

		for (Chain token : signum.getTokenChains())
			chains.put(token.getTicker(), token);

//		BitcoinChain litecoin = new LitecoinChain(conf, db, jda, tbot);
//		chains.put(litecoin.getTicker(), litecoin);

//		DogecoinChain doge = new DogecoinChain(conf, db, jda, tbot);
//		chains.put(doge.getTicker(), doge);

//		BinanceChain bc = new BinanceChain(conf, db, jda, tbot);
//		chains.put(bc.getTicker(), bc);

		SignumTestnetChain tsignum = new SignumTestnetChain(signum, conf, db, jda, tbot);
		chains.put(tsignum.getTicker(), tsignum);

//		EthereumChain ethereum = new EthereumChain(conf, db, jda, tbot);
//		chains.put(ethereum.getTicker(), ethereum);
//
//		WEENUSChain weenus = new WEENUSChain(ethereum);
//		chains.put(weenus.getTicker(), weenus);

//		BitcoinChain bitcoin = new BitcoinChain(conf, db, jda, tbot);
//		chains.put(bitcoin.getTicker(), bitcoin);

		log.info("List of coins:");
		for (String key : chains.keySet()) {
			log.info(key);
		}

		if(tbot!=null)
			tbot.setChains(chains);

		List<Chain> signumChains = new ArrayList<>(chains.values());
		signumChains.remove(tsignum);
		HealthChecks.addTo(monitor, conf, db, jda, signum, signumChains);
		monitor.start();

		// also returns the rest of drops that expired while the bot was down
		Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(this::closeExpiredDrops, 1, 1, TimeUnit.MINUTES);
		monitor.reportStart(db);
		// deploy/harvey.sh waits for this line
		log.info("Harvey {} is running", DiscordBot.class.getPackage().getImplementationVersion());
	}

	public static void main(String[] args) throws Exception {
		try {
			new DiscordBot();
		}
		catch (Throwable e) {
			// other threads may already run and would keep a half started bot alive
			e.printStackTrace();
			System.exit(1);
		}
	}

	@Override
	public void onReady(@Nonnull ReadyEvent event) {
//		log.info("List of servers I'm on:");
//		for (Guild guild : event.getJDA().getGuilds()) {
//			log.info("{} with {} members", guild.getName(), guild.getMemberCount());
//			try {
//				Invite invite = guild.getDefaultChannel().createInvite().complete();
//				log.info(invite.getUrl());
//			}
//			catch (Exception e){
//				log.info("Could not get server invite");
//				// log.error("Exception on getting the server invite", e);
//			}
//		}
	}

	@Override
	public void onMessageReceived(MessageReceivedEvent event){

		if (event.isFromType(ChannelType.PRIVATE)) {
			log.debug("[PM] {} ({}): {}", event.getAuthor().getName(), event.getAuthor().getId(),
					event.getMessage().getContentDisplay());
		}
		else {
			log.debug("[{}][{}] ({}): {}", event.getGuild().getName(),
					event.getTextChannel().getName(),
					event.getAuthor().getId(),
					event.getMessage().getContentDisplay());
		}

		if (event.getAuthor().isBot())
			return;

		String content = event.getMessage().getContentDisplay();
		User author = event.getAuthor();

		try {
			if(content.startsWith("!bot")) {
				// !bot prefix for admin commands
				if(!isAdmin(event))
					return;

				author = jda.getSelfUser();
				content = content.substring(5);
			}

			if(content.startsWith("!help")) {
				String[] args = content.split("\\s+");
				boolean sendHere = args.length > 1 && args[1].equals("here");

				EmbedBuilder builder = new EmbedBuilder();
				//			    newEmbed.setAuthor("Harvey Bot", "https://btdex.trade");
				//			    newEmbed.setThumbnail(themeDesc.getAvatar());
				builder.setTitle("How can I help you?");
				builder.setDescription("Available commands:");
				builder.addField("!deposit [TICKER]", "gives you deposit instructions", true);
				builder.addField("!bal[ance] [here]", "shows your balances", true);
				builder.addField("!tip AMOUNT TICKER @user1 [@user2 ...]",
						"tips each mentioned user with the given amount", false);
				builder.addField("!rain AMOUNT TICKER [MESSAGES]",
						"distribute the given amount among active users of a channel in the past 100 messages or the given number of messages", false);
				builder.addField("!drop AMOUNT TICKER USERS",
						"shares the given amount among the first users that click a button, the rest comes back after an hour", false);
				//builder.addField("!soak AMOUNT [TICKER]",
				//		"distribute the given amount among online users in the server", true);
				//builder.addField("!lotto AMOUNT [TICKER]",
				//		"sort the given amount to a lucky winner among online users in the server", true);
				builder.addField("!withdraw ADDRESS AMOUNT [TICKER]",
						"withdraw to the given address,"
								+ " if the amount is zero your entire"
								+ " balance is sent, !fees apply", false);
				// builder.addField("!market [TICKER]", "current market prices", true);
				builder.addField("!ask [QUESTION]", "ask me anything about Signum and Harvey, in your own words", false);
				builder.addField("!joke [LANGUAGE]", "tells a joke about Signum, also in other languages: "
						+ String.join(", ", Jokes.LANGUAGES), false);
				builder.addField("!history", "your latest 10 tips, deposits and withdrawals as a DM", true);
				builder.addField("!swap", "token prices, and where to swap", true);
				builder.addField("!staking [AMOUNT] [TICKER]", "what staking tokens brings", true);

				builder.addField("!fees", "displays the withdraw fees", true);
				builder.addField("!invite", "check how to invite me to your server", true);
				builder.addField("!terms", "my terms and conditions", true);
				builder.addField("!help [here]", "shows this help as a DM or in the present channel if **here**", true);

				if(event.isFromType(ChannelType.PRIVATE) && author.getId().equals(admin)) {
					// extra admin commands
					builder.addField("!shutdown",
							"(admin only) shuts down the bot", true);
					builder.addField("!bot",
							"(admin only) prefix to execute the command as the bot user", true);
					builder.addField("!dump",
							"(admin only) dumps the current database and attach as a message", true);
                    builder.addField("!total",
                            "(admin only) shows the users total balance", true);
                    builder.addField("!userbal ID",
                        "(admin only) shows the balance for the given user id of every chain", true);
                    builder.addField("!topusers TICKER [N]",
                        "(admin only) shows the balance for top 10 (or the given N) accounts of every chain", true);
                    builder.addField("!height",
                        "(admin only) shows the block height for all chains", true);
					builder.addField("!excess",
							"(admin only) shows the bot wallet excess balance", true);
					builder.addField("!excessfix",
							"(admin only) fixes any occasional excess using the bot account", true);
					builder.addField("!give USER DELTA TICKER",
							"(admin only) changes the balance for the given user by the given delta (long format)", true);
				}

				builder.setFooter("Arguments in brackets are optional."
						+ " Valid tickers are SIGNA (default), TRT, etc."
						// + "and BTC (for !tip and !rain"
						// + " you can also use SATOSHIS or SATS for 0.00000001 BTC)."
						);

				if(!event.isFromType(ChannelType.PRIVATE) && !sendHere) {
					event.getChannel().sendMessage(author.getAsMention() + " check the DM I just sent you.").queue();
				}
				if(sendHere)
					event.getChannel().sendMessageEmbeds(builder.build()).queue();
				else
					event.getAuthor().openPrivateChannel().flatMap(channel ->
						channel.sendMessageEmbeds(builder.build())).queue();
			}
			if(content.startsWith("!invite")) {

				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Click or tap here to invite me to your server", inviteLink);
				builder.setDescription("If that doesn't work, please try this instead: " + inviteLink);
				builder.setFooter("You need to be a server administrator to add me.");

				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.startsWith("!deposit")) {
				String[] args = content.split("\\s+");
				String ticker = signum.getTicker();

				if(args.length > 1) {
					ticker = args[1].toUpperCase();
				}
				Chain chain = parseChain(ticker, event);
				if(chain == null)
					return;

				// Send a DM with the deposit details
				chain.showDepositMessage(author.getId(), args);

				if(!event.isFromType(ChannelType.PRIVATE)) {
					event.getChannel().sendMessage(author.getAsMention() + " I've just sent you a DM with instructions.").queue();
				}
			}
			/*
			else if(content.startsWith("!market")) {
				String[] args = content.split("\\s+");
				String ticker = signum.getTickerDisplay();

				if(args.length > 1) {
					ticker = args[1].toUpperCase();
				}
				String market = ticker + "-BTC";
				String description = ticker + " Bittrex market in BTC";
				NumberFormat baseFormat = btcFormat;
				if(ticker.equals("BTC")) {
					market = "BTC-USD";
					description = "BTC Bittrex market in USD";
					baseFormat = usdFormat;
				}

				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Get your Bittrex account here.",
						"https://bittrex.com/Account/Register?referralCode=CTV-QLZ-44E");

				Price p = markets.getPrice(market);
				if(p == null || p.last==0 || p.bid==0 || p.ask==0) {
					builder.setDescription("I'm not sure about prices right now, check again later.");
				}
				else {
					builder.setDescription(description);
					builder.addField("Last", baseFormat.format(p.last), true);
					builder.addField("Bid", baseFormat.format(p.bid), true);
					builder.addField("Ask", baseFormat.format(p.ask), true);
					builder.addField("24h Volume", p.volume, true);

					builder.addField("24h % Change", p.change, true);
				}
				event.getChannel().sendMessageEmbeds(builder.build()).queue();

			}
			*/
			else if(content.equals("!terms")) {
				EmbedBuilder builder = new EmbedBuilder();
				//			    newEmbed.setAuthor("Harvey Bot", "https://btdex.trade");
				//			    newEmbed.setThumbnail(themeDesc.getAvatar());
				builder.setTitle("My terms and conditions");
				builder.setDescription(
						"All operations I provide are **for fun only**."
						+ " Your balance is meant to be actively used for sending and"
						+ " receiving tips and not for long term storage of coins."
						+ " Consider adding Two-Factor authentication for your discord account"
						+ " to be extra safe."
						+ " All operations are final and cannot be reverted."
						+ " Be **extra careful with impersonators asking for a deposit**."
						+ (clef == null ? "" : " Your questions to `!ask` are sent to Cloudflare to find and write the answer, without your name.")
						+ " I never send you a deposit message if you don't ask."
						+ " Always check my nick "
						+ "(" + jda.getSelfUser().getName() + "#" + jda.getSelfUser().getDiscriminator() + ")"
						+ " and my BOT badge.");
				builder.setFooter("Only keep here a balance that will not hurt you in case"
						+ " there is a hack or any other catastrophic event."
						+ " I might not be able to refund you in case something goes terribly wrong.");

				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.startsWith("!bal")) {
				String[] args = content.split("\\s+");
				boolean sendHere = args.length > 1 && args[1].equals("here");

				EmbedBuilder builder = new EmbedBuilder();
				builder.setDescription(author.getAsMention() + " your balance");

				boolean hasAny = false;
				for(Chain chain : chains.values()) {
					long balance = chain.getBalance(author.getId());
					List<String> pending = chain.getPending(author.getId());
					if(balance <= 0L && pending.isEmpty())
						continue;
					String msg = "**" +
						(chain.getSymbol()!=null ? chain.getSymbol() + " " : "") +
						chain.format(balance) + "**";
					double usdPrice = chain.getUSDPrice();
					if(usdPrice <= 0) {
						// usdPrice = markets.getSellPrice("USD-" + chain.getTicker());
					}
					if(usdPrice <= 0){
						// check if this as a SIGNA price
						long signaPrice = chain.getSignaPrice();
						if(signaPrice > 0) {
							// usdPrice = markets.getSellPrice("USD-SIGNA");
							usdPrice *= signaPrice;
						}
					}
					if(usdPrice > 0) {
						double usdAmount = usdPrice*balance;
						msg += " (~" + usdFormat.format(usdAmount) + " USD)";
					}
					for (String line : pending)
						msg += "\n" + line;
					builder.addField(chain.getTickerDisplay(), msg, false);
					hasAny = true;
				}
				if(!hasAny) {
					builder.setDescription(author.getAsMention() + " you don't have any balance right now");
					builder.setFooter("Use !help to get info on how to !deposit coins.");
				}
				else
					builder.setFooter("Use !help to get info on how to tip or withdraw your coins.");

				if(!event.isFromType(ChannelType.PRIVATE) && !sendHere) {
					event.getChannel().sendMessage(author.getAsMention() + " check the DM I just sent you.").queue();
				}
				if(sendHere)
					event.getChannel().sendMessageEmbeds(builder.build()).queue();
				else
					event.getAuthor().openPrivateChannel().flatMap(channel ->
						channel.sendMessageEmbeds(builder.build())).queue();
			}
			else if(content.equals("!fees")) {
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Fees");
				builder.setDescription(author.getAsMention() + " there is a " +
						((float)withdrawFee/10) + "% withdrawal fee plus network (gas) fees as follows");
				for(Chain chain : chains.values()) {
					builder.addField(chain.getTickerDisplay(), chain.getFeeText(), false);
				}
				builder.setFooter("Above fees apply on withdraws, all other operations are feeless.");

				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.startsWith("!swap")) {
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Token prices");
				builder.setDescription(swapInfo.answer(content.split("\\s+")));
				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.equals("!ask") || content.startsWith("!ask ")) {
				String question = Faq.getQuestion(event.getMessage().getContentRaw());
				AskLimit.Result limit = clef != null && faq.isFreeQuestion(question)
						? askLimit.use(event.getAuthor().getId()) : new AskLimit.Result(false, null);
				if(limit.allowed())
					event.getChannel().sendTyping().queue();
				faq.reply(question, limit.allowed() ? clef : null, textModel).thenAccept(reply -> {
					if(!question.isEmpty() && reply.topic() == null)
						log.info("no clear FAQ answer for: {}", question.replaceAll("\\s+", " "));
					EmbedBuilder builder = new EmbedBuilder();
					builder.setTitle("Questions and answers");
					builder.setDescription(reply.text());
					if(limit.note() != null)
						builder.addField("Daily limit", limit.note(), false);
					if(reply.generated())
						builder.setFooter("Written by AI, the original is in !ask " + reply.topic());
					event.getChannel().sendMessageEmbeds(builder.build()).queue();
				}).exceptionally(e -> {
					log.error("!ask failed", e);
					return null;
				});
			}
			else if(content.equals("!joke") || content.startsWith("!joke ")) {
				event.getChannel().sendMessage(jokes.answer(content)).queue();
			}
			else if(content.startsWith("!staking")) {
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Staking");
				builder.setDescription(stakingInfo.answer(content.split("\\s+")));
				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.equals("!history")) {
				List<String> lines = new History(db, this::formatAmount).describe(author.getId(), 10);
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Your latest transactions");
				builder.setDescription(lines.isEmpty() ? "Nothing yet, use !help to get info on how to !deposit coins."
						: String.join("\n", lines));

				if(!event.isFromType(ChannelType.PRIVATE))
					event.getChannel().sendMessage(author.getAsMention() + " check the DM I just sent you.").queue();
				event.getAuthor().openPrivateChannel().flatMap(channel ->
					channel.sendMessageEmbeds(builder.build())).queue();
			}
			else if(content.startsWith("!withdraw")) {
				String[] args = content.split("\\s+");

				String address = null;
				String amount = null;
				String ticker = SignumChain.TICKER_SIGNUM;

				if(args.length < 2) {
					event.getChannel().sendMessage(author.getAsMention() + " incomplete command, try something like:\n"
							+ "`!withdraw S-XXXX-5555-4444 10 SIGNA`").queue();
					return;
				}

				// just the address
				address = args[1];
				if(args.length > 2) {
					amount = args[2];
					if(amount.equals("0"))
						amount = null; // all balance
				}
				if(args.length > 3) {
					ticker = args[3].toUpperCase();
				}

				Chain chain = parseChain(ticker, event);
				if(chain == null)
					return;

				try {
					chain.withdraw(author.getId(), address, amount, withdrawFee);
				} catch (Exception e) {
					event.getChannel().sendMessage(author.getAsMention() + " " + e.getMessage()).queue();
					return;
				}

				if(!event.isFromType(ChannelType.PRIVATE)) {
					String msg = author.getAsMention() + " I'll DM you the withdraw details.";
					event.getChannel().sendMessage(msg).queue();
				}
			}
			else if(content.startsWith("!tip")) {
				if(event.isFromType(ChannelType.PRIVATE)) {
					event.getChannel().sendMessage("You cannot tip with a DM, use an open channel").queue();
					return;
				}
				String sponsor = author.getId();

				// !tip AMOUNT TICKER @mention
				String[] args = content.split("\\s+");
				if(args.length < 4) {
					event.getChannel().sendMessage(author.getAsMention() + " invalid tip command, try something like:\n"
							+ "`!tip 10 SIGNA @shefas @jjos`").queue();
					return;
				}

				String ticker = args[2].toUpperCase();
				long scale = 1L;
//				if(ticker.equals("SATOSHIS") || ticker.equals("SATS")) {
//					scale = 100000000L;
//					ticker = BitcoinChain.BTC_TICKER;
//				}
				Chain chain = parseChain(ticker, event);
				if(chain == null)
					return;

				String amountStr = args[1];
				long amount = parseAmount(amountStr, chain, event);
				if(amount <= 0)
					return;

				amount /= scale;
				if(amount > chain.getMaxTip()) {
					event.getChannel().sendMessage(author.getAsMention() + " you are trying to tip too much " + ticker).queue();
					return;
				}

				List<Member> mentionedMembers = event.getMessage().getMentionedMembers();
				if(mentionedMembers.size()==0) {
					event.getChannel().sendMessage(author.getAsMention() + " you need to mention the members you want to tip").queue();
					return;
				}

				String txid = "discord:" + event.getChannel().getId() + ":" + event.getMessageId() + ":tip";
				List<String> receivers = mentionedMembers.stream().map(Member::getId).collect(Collectors.toList());
				if(!db.transfer(sponsor, chain.getTicker(), txid, amount, receivers)) {
					event.getChannel().sendMessage(author.getAsMention() + " you don't have enough balance").queue();
					return;
				}

				String desc = author.getAsMention() + " has tipped **" + chain.format(amount) + " " + ticker + "**";
				for (Member member : mentionedMembers)
					desc += " " + member.getAsMention();

				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("New tip!");
				builder.setDescription(desc);
				builder.setFooter("Check your !balance or call for !help.");

				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.startsWith("!drop")) {
				startDrop(event, author, content.split("\\s+"));
			}
			else if(content.startsWith("!rain")) {
				if(event.isFromType(ChannelType.PRIVATE)) {
					event.getChannel().sendMessage("You cannot make it rain with a DM, use an open channel").queue();
					return;
				}
				String sponsor = author.getId();

				// !rain AMOUNT TICKER MESSAGES
				String[] args = content.split("\\s+");
				if(args.length < 3) {
					event.getChannel().sendMessage(author.getAsMention() + " invalid rain command, try something like\n"
							+ "`!rain 50 TRT 200`").queue();
					return;
				}
				String amountStr = args[1];
				String userTicker = args[2].toUpperCase();

				long scale = 1L;
//				if(userTicker.equals("SATOSHIS") || userTicker.equals("SATS")) {
//					scale = 100000000L;
//					userTicker = BitcoinChain.BTC_TICKER;
//				}
				String ticker = userTicker;
				Chain chain = parseChain(ticker, event);
				if(chain == null)
					return;

				long amount = parseAmount(amountStr, chain, event);
				if(amount <= 0)
					return;
				amount /= scale;
				if(amount > chain.getMaxTip()) {
					event.getChannel().sendMessage(author.getAsMention() + " you are trying to tip too much " + ticker).queue();
					return;
				}

				int nMessages = 100;
				if(args.length > 3)
				try {
					nMessages = Integer.parseInt(args[3]);
				}
				catch (Exception e) {
				}
				if(nMessages <= 0) {
					event.getChannel().sendMessage(author.getAsMention() + " `" + args[3] + "` is not a valid number").queue();
					return;
				}
				if(nMessages > 1000) {
					event.getChannel().sendMessage(author.getAsMention() + " maximum is 1000 past messages").queue();
					return;
				}

				long requiredAmount = amount;
				long balance = db.getBalance(sponsor, chain.getTicker());
				if(requiredAmount > balance) {
					event.getChannel().sendMessage(author.getAsMention() + " you don't have enough balance").queue();
					return;
				}

				// get the active users for the past days
				Set<String> winners = new LinkedHashSet<>();

				OffsetDateTime timeStart = event.getMessage().getTimeCreated();

				OffsetDateTime lastRain = lastRainSet.get(event.getGuild().getId());
				if(lastRain != null && timeStart.toEpochSecond() - lastRain.toEpochSecond() < 60) {
					// too frequent rains
					event.getChannel().sendMessage(author.getAsMention() + " give me a minute and try again.").queue();
					return;
				}
				lastRainSet.put(event.getGuild().getId(), timeStart);

				event.getChannel().sendMessage(author.getAsMention() + " checking past " + nMessages + " messages...").queue();
			    event.getChannel().sendTyping().queue();

//			    List<Message> messageList = new ArrayList<>();
//			    MessageHistory history = event.getChannel().getHistory();
//			    while(messageList.size() < nMessages) {
//			    	messageList.addAll(history.retrievePast(Math.max(100, nMessages - messageList.size())).complete());
//			    }
				List<Message> messageList = event.getChannel().getIterableHistory().stream().limit(nMessages).collect(Collectors.toList());
				for(Message message : messageList) {
					// User jdaAuthor = jda.retrieveUserById(message.getAuthor().getIdLong()).complete();
					if(!message.getAuthor().isBot()
							// && jdaAuthor!=null && message.getGuild().isMember(jdaAuthor) // to avoid tipping a banned user
							)
						winners.add(message.getAuthor().getId());
					// TODO: add reactions as well, but this isn't working
					//for(MessageReaction react : message.getReactions()) {
					//	for(User u : react.retrieveUsers()) {
					//		if (u != null && !u.isBot())
					//			winners.add(u.getId());
					//	}
					//}
				}

				String txid = "discord:" + event.getChannel().getId() + ":" + event.getMessageId() + ":rain";

				// sponsor do not get it
				winners.remove(sponsor);

				// only users that still exist can receive something
				Map<String, String> receivers = new LinkedHashMap<>();
				for (String w : winners) {
					try {
						receivers.put(w, jda.retrieveUserById(w).complete().getAsMention());
					}
					catch (Exception e) {
						log.error("Cannot get user by id {}", w, e);
					}
				}

				if(receivers.isEmpty()) {
					event.getChannel().sendMessage(event.getAuthor().getAsMention() +
							" no one qualified.").queue();
					return;
				}
				amount = requiredAmount/receivers.size();
				if(amount == 0) {
					event.getChannel().sendMessage(author.getAsMention() + " this is not enough for "
							+ receivers.size() + " users").queue();
					return;
				}
				// what cannot be divided stays with the sponsor
				requiredAmount = amount*receivers.size();

				if(!db.transfer(sponsor, chain.getTicker(), txid, amount, receivers.keySet())) {
					event.getChannel().sendMessage(author.getAsMention() + " you don't have enough balance").queue();
					return;
				}

				String desc = event.getAuthor().getAsMention() + " made rain **" + chain.format(requiredAmount) + " " + chain.getTickerDisplay() + "** "
						+ "distributed among the members listed below (active in the past " + nMessages + " messages) ";
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("It is raining " + chain.getTickerDisplay() + "!");
				builder.setDescription(desc);
				builder.setFooter("Check your !balance or call for !help.");
				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			    event.getChannel().sendTyping().queue();

				String winnerList = "";
				for (String mention : receivers.values()) {
					winnerList += mention + " ";
					if(winnerList.length() > 1800) {
						event.getChannel().sendMessage(winnerList).queue();
						winnerList = "";
					}
				}
				if(winnerList.length() > 0)
					event.getChannel().sendMessage(winnerList).queue();
			}
			/*
			else if(content.startsWith("!soak") || content.startsWith("!lotto")) {
				if(event.isFromType(ChannelType.PRIVATE)) {
					event.getChannel().sendMessage("Invalid command as DM, use an open channel").queue();
					return;
				}
				String sponsor = author.getId();
				boolean isSort = content.startsWith("!lotto");

				// !soak AMOUNT [TICKER]
				String[] args = content.split("\\s+");
				if(args.length < 2) {
					event.getChannel().sendMessage(author.getAsMention() + " incomplete command, try somethig like\n"
							+ "`!" + (isSort ? "lotto" : "soak") + " 100 SIGNA`").queue();
					return;
				}
				String amountStr = args[1];
				String userTicker = args.length > 2 ? args[2].toUpperCase() : signum.getTicker();

				long scale = 1L;
//				if(userTicker.equals("SATOSHIS") || userTicker.equals("SATS")) {
//					scale = 100000000L;
//					userTicker = BitcoinChain.BTC_TICKER;
//				}
				String ticker = userTicker;
				Chain chain = parseChain(ticker, event);
				if(chain == null)
					return;

				long amount = parseAmount(amountStr, chain, event);
				if(amount <= 0)
					return;
				amount /= scale;
				if(amount > chain.getMaxTip()) {
					event.getChannel().sendMessage(author.getAsMention() + " you are trying to give too much " + ticker).queue();
					return;
				}

				long requiredAmount = amount;
				long balance = db.getBalance(sponsor, chain.getTicker());
				if(requiredAmount > balance) {
					event.getChannel().sendMessage(author.getAsMention() + " you don't have enough balance").queue();
					return;
				}

				// get the on-line users right now
				List<Member> members = event.getGuild().getMembers();
				List<Member> winners = new ArrayList<>();
				for(Member m : members) {
					if(!m.getUser().isBot() && m.getOnlineStatus() == OnlineStatus.ONLINE
							&& !m.getId().equals(sponsor))
						winners.add(m);
				}

				if(winners.size()==0) {
					event.getChannel().sendMessage(event.getAuthor().getAsMention() +
							" no one online besides you, that's sad.").queue();
					return;
				}

				String txid = "discord:" + event.getChannel().getId() + ":" + event.getMessageId() +
						(isSort ? ":sort" : ":soak");
				// remove balance from user
				db.changeBalance(sponsor, chain.getTicker(), -requiredAmount);
				db.recordTransaction(sponsor, chain.getTicker(), txid, -requiredAmount);

				long amountPerWinner = requiredAmount;
				if(!isSort)
					amountPerWinner /= winners.size();

				if(isSort) {
					Member winner = winners.get(new Random().nextInt(winners.size()));
					winners.clear();
					winners.add(winner);
				}

				String desc = event.getAuthor().getAsMention() +
						(isSort ? " sorted" : " soaked") +
						" **" + chain.format(requiredAmount) + " " + chain.getTickerDisplay() + "** " +
						(isSort ? " and this is the lucky winner " + winners.get(0).getAsMention() :
								" distributed among online members listed below");

				EmbedBuilder builder = new EmbedBuilder();
				if(isSort) {
					builder.setTitle("Someone got lucky!");
					db.changeBalance(winners.get(0).getId(), chain.getTicker(), amountPerWinner);
					db.recordTransaction(winners.get(0).getId(), chain.getTicker(), txid, amountPerWinner);
				}
				else
					builder.setTitle("It is raining " + chain.getTickerDisplay() + "!");
				builder.setDescription(desc);
				builder.setFooter("Check your !balance or call for !help.");
				event.getChannel().sendMessageEmbeds(builder.build()).queue();

				if(!isSort) {
					// print the soaked members as messages
					String winnerList = "";
					// add balance to receivers
					for (Member w : winners) {
						User user = w.getUser();
						if (user != null) {
							db.changeBalance(w.getId(), chain.getTicker(), amountPerWinner);
							db.recordTransaction(w.getId(), chain.getTicker(), txid, amountPerWinner);
							winnerList += user.getAsMention() + " ";
							if (winnerList.length() > 1800) {
								event.getChannel().sendMessage(winnerList).queue();
								winnerList = "";
							}
						}
					}
					if (winnerList.length() > 0)
						event.getChannel().sendMessage(winnerList).queue();
				}
			} */
			else if(content.startsWith("!give")) {
				if(!isAdmin(event))
					return;

				String[] args = content.split("\\s+");
				if(args.length!=4) {
					return;
				}

				String user = args[1];
				String ticker = args[3].toUpperCase();

				Chain c = parseChain(ticker, event);
				if(c == null)
					return;

				long amount = c.parse(args[2]);

				db.changeBalance(user, c.getTicker(), amount);
				db.recordTransaction(user, c.getTicker(),
						"discord:" + event.getChannel().getId() + ":" + event.getMessageId() + ":give", amount);

				event.getChannel().sendMessage("give request processed").queue();
			}
			else if(content.startsWith("!userbal")) {
			    if(!isAdmin(event))
			        return;

			    String[] args = content.split("\\s+");
			    if(args.length!=2) {
			        return;
			    }

			    String user = args[1];

			    EmbedBuilder builder = new EmbedBuilder();
			    builder.setTitle("Balances for user ID: " + user);
			    for(Chain chain : chains.values()) {
			        long bal = db.getBalance(user, chain.getTicker());
			        long balHistory = db.getBalanceFromHistory(user, chain.getTicker());
			        builder.addField(chain.getTickerDisplay(), chain.format(bal) + "; " + chain.format(balHistory), false);
			    }
			    builder.setFooter("Balance in the database and balance from the transaction history.");

			    event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.startsWith("!topusers")) {
				if(!isAdmin(event))
					return;

				int naccounts = 10;
				String ticker = SignumChain.TICKER_SIGNUM;
			    String[] args = content.split("\\s+");
			    if(args.length>1) {
			        ticker = SignumChain.toTicker(args[1]);
			    }
			    if(args.length>2) {
			        naccounts = Integer.parseInt(args[2]);
			    }

			    event.getChannel().sendTyping().queue();

				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Top balances " + ticker);
				Chain chain = chains.get(ticker);
				List<String> topUsers = db.getTopAccounts(ticker, naccounts);
				for(String user : topUsers) {
					long bal = db.getBalance(user, ticker);
					User jdaUser = null;
					try {
						jdaUser = jda.retrieveUserById(user).complete();
					}
					catch (Exception ignored) {
						// e.g. LP 'dummy' users
					}
					builder.addField(chain != null ? chain.getTickerDisplay() : ticker, user + " "
							+ (jdaUser != null ? jdaUser.getAsTag() : "null-user")
							+ " " + (chain != null ? chain.format(bal) : Long.toString(bal)), false);
				}

				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}

			else if(content.equals("!total")) {
				if(!isAdmin(event))
					return;

				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Total balance of all users");
				for(Chain chain : chains.values()) {
					long total = db.getBalanceTotal(chain.getTicker());
					builder.addField(chain.getTicker(), chain.format(total), false);
				}
				builder.setFooter("Use !excess to check the bot wallet excess balances.");
				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
	        else if(content.equals("!height")) {
               if(!isAdmin(event))
                   return;

               EmbedBuilder builder = new EmbedBuilder();
               builder.setTitle("Block height");
               for(Chain chain : chains.values()) {
                   builder.addField(chain.getTicker(), Long.toString(chain.getHeight()) + ", bal: "
                		   + chain.format(chain.getWalletBalance()), false);
               }
               builder.setFooter("Use !total to check the bot wallet excess balances.");
               event.getChannel().sendMessageEmbeds(builder.build()).queue();
           }
			else if(content.equals("!excess")) {
				if(!isAdmin(event))
					return;

				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("Bot wallet excess (profit) balance");
				for(Chain chain : chains.values()) {
					long total = chain.getWalletBalance();
					long users = db.getBalanceTotal(chain.getTicker());
					builder.addField(chain.getTicker(), chain.format(total-users), false);
				}
				builder.setFooter("Use !total to check the users total balances.");
				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.equals("!excessfix")) {
				if(!isAdmin(event))
					return;

				String botId = jda.getSelfUser().getId();
				EmbedBuilder builder = new EmbedBuilder();
				builder.setTitle("All wallet balances fixed with the following transfer");
				for(Chain chain : chains.values()) {
					long total = chain.getWalletBalance();
					long users = db.getBalanceTotal(chain.getTicker());
					long delta = total-users;
					builder.addField(chain.getTicker(), chain.format(delta), false);

					String txid = "discord:" + event.getChannel().getId() + ":" + event.getMessageId() + ":fix";

					// remove balance from user
					db.changeBalance(botId, chain.getTicker(), delta);
					db.recordTransaction(botId, chain.getTicker(), txid, delta);
				}
				builder.setFooter("Use !bot !balance to check the bot balances.");
				event.getChannel().sendMessageEmbeds(builder.build()).queue();
			}
			else if(content.equals("!shutdown")) {
				if(!isAdmin(event))
					return;

				event.getChannel().sendMessage(event.getAuthor().getAsMention() + " shutting down sir").queue();
				System.exit(0);
			}
			else if(content.equals("!dump")) {
				if(!isAdmin(event))
					return;

				String file = dbpath + "/" + System.currentTimeMillis() + ".sql";
				String fileZip = file + ".zip";
				db.dump(file, fileZip);
                // event.getChannel().sendFile(new File(file), file).queue();
                event.getChannel().sendFile(new File(fileZip), fileZip).queue();
			}
		}catch (Exception e) {
			event.getChannel().sendMessage("```" + e.getMessage() + "```");
			log.error(e.getMessage());
			monitor.reportError("command " + content.split("\\s+")[0], e);

			// Report the stack trace to the admin user
			User user = jda.retrieveUserById(admin).complete();
			if(user != null) {
				String swStr = Monitor.stackTrace(e);
				if(swStr.length() > 1800)
					swStr = swStr.substring(0, 1800);
				String msg = swStr;
				user.openPrivateChannel().flatMap(channel ->
				channel.sendMessage("```" + msg + "```")).queue();
			}
		}
	}

	private boolean isAdmin(MessageReceivedEvent event) {
		if(event.getAuthor().getId().equals(admin)) {
			if (event.isFromType(ChannelType.PRIVATE))
				return true;

			event.getChannel().sendMessage(event.getAuthor().getAsMention() + " ask again on a private channel");
		}

		event.getChannel().sendMessage(event.getAuthor().getAsMention() + " yeah, right").queue();
		return false;
	}

	@Override
	public void onGuildMemberJoin(GuildMemberJoinEvent event) {
		if(event.getMember().getUser().isBot() || welcomeTip <= 0)
			return;

		Guild guild = event.getGuild();
		if(!guild.getId().equals(mainServer))
			return;

		try {
			String sponsor = jda.getSelfUser().getId();
			long balance = db.getBalance(sponsor, signum.getTicker());
			if(balance < welcomeTip) {
				User adminUser = jda.getUserById(admin);
				if(adminUser!=null) {
					adminUser.openPrivateChannel().flatMap(channel ->
					channel.sendMessage("I'm out of balance for welcome tips, fill the bot's account with SIGNA")).queue();
				}
				return;
			}

			if(!db.hasRecord(event.getMember().getId(), signum.getTicker())) {
				String txid = "discord:" + guild.getDefaultChannel().getId() + ":0:welc";
				if(!db.transfer(sponsor, signum.getTicker(), txid, welcomeTip, Arrays.asList(event.getMember().getId())))
					return;

				String msg = "Welcome " + event.getMember().getAsMention() + ", you just got **" +
						signum.format(welcomeTip) + " " + SignumChain.TICKER_SIGNA + "**! Check your balance with the `!bal` command.";
				guild.getDefaultChannel().sendMessage(msg).queue();
			}
			else {
				String msg = "Welcome " + event.getMember().getAsMention() + "! We met once, didn't we?";
				guild.getDefaultChannel().sendMessage(msg).queue();
			}
		} catch (Exception e) {
			log.error("could not send the welcome tip", e);
			monitor.reportError("welcome tip", e);
		}
	}

	private long parseAmount(String amountStr, Chain chain, MessageReceivedEvent event) {
		long amount = 0;
		try {
			amount = chain.parse(amountStr);
		} catch (Exception e) {
			amount = 0;
		}
		if(amount <= 0){
			event.getChannel().sendMessage(event.getAuthor().getAsMention() + " invalid amount\n"
					+ "`" + amountStr + "`").queue();
		}
		return amount;
	}


	private void startDrop(MessageReceivedEvent event, User author, String[] args) throws Exception {
		String mention = author.getAsMention();
		if(event.isFromType(ChannelType.PRIVATE)) {
			event.getChannel().sendMessage("You cannot drop with a DM, use an open channel").queue();
			return;
		}
		int shares = 0;
		try {
			shares = Integer.parseInt(args[3]);
		}
		catch (RuntimeException e) {
			// explained below
		}
		if(args.length != 4 || shares < 1 || shares > MAX_DROP_SHARES) {
			event.getChannel().sendMessage(mention + " invalid drop command, for 5 users try something like\n"
					+ "`!drop 100 TRT 5`\nThe maximum is " + MAX_DROP_SHARES + " users.").queue();
			return;
		}
		Chain chain = parseChain(args[2], event);
		if(chain == null)
			return;
		long amount = parseAmount(args[1], chain, event);
		if(amount <= 0)
			return;
		if(amount > chain.getMaxTip()) {
			event.getChannel().sendMessage(mention + " you are trying to drop too much " + chain.getTickerDisplay()).queue();
			return;
		}
		// what cannot be divided stays with the sender
		long amountEach = amount / shares;
		if(amountEach == 0) {
			event.getChannel().sendMessage(mention + " this is not enough for " + shares + " users").queue();
			return;
		}

		String id = event.getMessageId();
		if(!db.startDrop(id, event.getChannel().getId(), author.getId(), chain.getTicker(), amountEach, shares,
				System.currentTimeMillis() + DROP_MILLIS)) {
			event.getChannel().sendMessage(mention + " you don't have enough balance").queue();
			return;
		}
		try {
			event.getChannel().sendMessageEmbeds(describeDrop(db.getDrop(id)))
					.setActionRow(Button.success(DROP_BUTTON + id, "Get some!"))
					.queue(message -> {
						try {
							db.setDropMessage(id, message.getId());
						}
						catch (Exception e) {
							log.error("could not store the message of drop {}", id, e);
						}
					}, error -> cancelDrop(id, error));
		}
		catch (RuntimeException e) {
			// for example if we may not write in this channel
			cancelDrop(id, e);
		}
	}

	private void cancelDrop(String id, Throwable reason) {
		log.warn("drop {} could not be shown: {}", id, reason.toString());
		try {
			db.closeDrop(id);
		}
		catch (Exception e) {
			// closed later when it expires
			log.error("could not return drop {}", id, e);
		}
	}

	private MessageEmbed describeDrop(Drop drop) {
		EmbedBuilder builder = new EmbedBuilder();
		builder.setTitle("Drop!");
		builder.setDescription(drop.describe(this::formatAmount));
		builder.setFooter("Check your !balance or call for !help.");
		return builder.build();
	}

	/** Updates the message, and removes the button if the drop is over. */
	private void showDrop(Drop drop) {
		TextChannel channel = drop.message() == null ? null : jda.getTextChannelById(drop.channel());
		if(channel == null)
			return;
		try {
			MessageAction edit = channel.editMessageEmbedsById(drop.message(), describeDrop(drop));
			(drop.isOpen() ? edit : edit.setActionRows()).queue(null,
					error -> log.warn("could not update drop {}: {}", drop.id(), error.toString()));
		}
		catch (RuntimeException e) {
			log.warn("could not update drop {}: {}", drop.id(), e.toString());
		}
	}

	@Override
	public void onButtonClick(@Nonnull ButtonClickEvent event) {
		if(!event.getComponentId().startsWith(DROP_BUTTON) || event.getUser().isBot())
			return;
		// Discord wants an answer within 3 seconds
		event.deferEdit().queue(null, error -> log.warn("could not confirm a click: {}", error.toString()));

		String id = event.getComponentId().substring(DROP_BUTTON.length());
		String answer;
		try {
			Drop.Claim claim = db.claimDrop(id, event.getUser().getId(), System.currentTimeMillis());
			Drop drop = db.getDrop(id);
			if(drop != null && drop.message() == null) {
				// clicked before we knew the message
				db.setDropMessage(id, event.getMessageId());
				drop = db.getDrop(id);
			}
			if(drop != null && claim != Drop.Claim.OWN_DROP && claim != Drop.Claim.ALREADY_RECEIVED)
				showDrop(drop);
			switch (claim) {
				case RECEIVED:
					answer = "You got **" + formatAmount(drop.ticker(), drop.amountEach()) + "**! Check it with !bal, or tip someone.";
					break;
				case ALREADY_RECEIVED:
					answer = "You already got your share of this drop.";
					break;
				case OWN_DROP:
					answer = "This is your own drop, leave it for the others.";
					break;
				default:
					answer = "Too late, this drop is over.";
			}
		}
		catch (Exception e) {
			log.error("could not handle a click for drop {}", id, e);
			answer = "Something went wrong, please try again.";
		}
		event.getHook().sendMessage(answer).setEphemeral(true).queue(null,
				error -> log.warn("could not answer a click: {}", error.toString()));
	}

	private void closeExpiredDrops() {
		try {
			for (String id : db.getExpiredDrops(System.currentTimeMillis())) {
				if(db.closeDrop(id))
					showDrop(db.getDrop(id));
			}
		}
		catch (Exception e) {
			log.error("could not close expired drops, trying again in a minute", e);
		}
	}

	private String formatAmount(String ticker, long amount) {
		Chain chain = chains.get(ticker);
		return chain == null ? null : chain.format(amount) + " " + chain.getTickerDisplay();
	}

	private Chain parseChain(String ticker, MessageReceivedEvent event) {
		Chain chain = chains.get(SignumChain.toTicker(ticker));
		if(chain == null){
			event.getChannel().sendMessage(event.getAuthor().getAsMention() + " invalid ticker\n"
					+ "`" + ticker + "`").queue();
		}
		return chain;
	}
}
