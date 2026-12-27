Questions and answers for !ask. Copy this file and set faq.file in the config to use your own.

    # Group               starts a group in the overview
    ## topic: Question    starts an entry, "!ask topic" shows it directly
    = description         what the topic is about, in English. It is not shown, only used for Clef (see the config)
    ? other questions     separated by commas, in any language. They are not shown, more of them make the search better
    ### de: Question      starts a translation. With any translation, the entry is shown as it is and never rewritten by AI.
                          Use that for everything about money and safety
    + topic, topic        related entries
    {name}                is replaced with the current setting

# Start

## new: New here?
= what Harvey is and can do, first steps for beginners
? what is this, who are you, what can harvey do, how does this bot work, i am new here, how to begin, getting started, first steps, beginner, newbie, explain harvey
? neu hier, ich bin neu, was ist das, was kann harvey, was macht der bot, wie funktioniert harvey, wie fange ich an, erste schritte, anleitung, erklärung, harvey erklären, anfänger, was kann ich hier tun
Welcome! **Signum** is a green blockchain that has been running since 2014, and SIGNA is its coin. **I'm Harvey**, I keep a small balance for you so that you can tip others right here on Discord.
1. Get a wallet for your own coins: `!ask wallets`
2. Get some SIGNA: `!ask exchanges`, or be nice and wait for a tip
3. Send me a little with `!deposit` and tip someone: `!tip 10 SIGNA @user`
+ special, wallets, tip, safe

# Signum

## special: What makes Signum special?
= what the Signum blockchain is, its advantages, technology and history, comparison with other coins
? what is signum, why signum, tell me about signa, advantages, difference to bitcoin or ethereum, green sustainable blockchain, history, burst burstcoin, technology, instead of other coins, since when does it exist
? was ist signum, warum signum, was macht signum besonders, vorteile, unterschied zu bitcoin oder ethereum, nachhaltig, umweltfreundlich, geschichte, technologie, speziell, seit wann, statt anderer coins
**Signum is not just a coin, it is a complete blockchain platform** for payments, tokens and apps. And it is secured by disk space instead of huge amounts of electricity.
- **Really green:** mining only reads a tiny part of the hard disks every few minutes. The project says that the network needs less than 0.002 % of Bitcoin's energy
- **Everybody can mine:** a normal PC or a Raspberry Pi is enough, no expensive special hardware. Committing SIGNA increases your chances (Proof of Commitment, PoC+)
- **Cheap and predictable:** a payment costs from 0.01 SIGNA, and there are no gas prices that go through the roof
- **A lot is built in**, without any smart contract: your own tokens, public or encrypted messages, aliases (named data packets that you own, can update and sell) and recurring payments. From tracing coffee beans to games, see `!ask ideas`
- **Smart contracts that wake up by themselves:** they can start at a certain block, nobody has to trigger them. By its own account, Signum was the first public blockchain with Turing-complete smart contracts
- **One transaction, many receivers:** up to 1.2 million token holders can be paid in a single block
- **Long history:** running since 2014, first as Burstcoin
- **Community:** nobody owns it, and there is no company with deep pockets behind it
**To be honest:** that also means we are small, not well known, and only on a few exchanges. If you like technology more than hype, you are right here.
More: <https://signum.network> and <https://docs.signum.network/signum>
+ ideas, tokenomics, aliases, mining

## ideas: What can I use Signum for?
= use cases, fields of application and inspiration: tracking, tracing, supply chains, certificates, gaming, loyalty programs, tickets, shops, machines. Not how to develop them
? use cases of signum, real world applications, tracking, tracing, supply chain, proof of origin, certificates, notarize a document, gaming, loyalty points, tickets, membership, inspiration, more than a coin, platform
? anwendungsfälle von signum, einsatzgebiete, rückverfolgung, lieferkette, herkunftsnachweis, zertifikate, dokumente beglaubigen, spiele, treuepunkte, eintrittskarten, mitgliedschaft, inspiration, mehr als eine coin, plattform
**More than you think, because Signum is a platform and not just a coin.** Tokens, messages, aliases and recurring payments are part of the blockchain itself, so many ideas work without a single smart contract.
- **Tracking and tracing:** every step of a product, from the harvest to the shop, becomes a message on the blockchain. Customers scan a QR code and see the whole journey, and nobody can change it afterwards
- **Proof:** store the fingerprint of a contract, diploma, photo or measurement. It proves that the file existed and was not changed, without showing it to anybody
- **Gaming:** items and in-game money that really belong to the players, and tournaments or lotteries that start each round by themselves. With a block every 4 minutes it fits turn-based games, rewards and trading better than fast action
- **Clubs, shops and events:** memberships, tickets and loyalty points as tokens, subscriptions as recurring payments. A small smart contract can hold the money in deals between strangers until both sides are happy
- **Machines and AI agents:** sensors that sign their data, and programs that pay each other tiny amounts
- **Names and living data:** aliases work like NFTs that you can update: a domain, a profile, or a game character that levels up and can be sold. See `!ask aliases`
- **Token economies:** pay thousands of holders with one transaction, see `!ask tokenomics`
**Now combine them:** a coffee roaster puts a QR code on every bag that shows where the beans come from. Buyers collect loyalty tokens, and once a month all holders get a little thank-you in SIGNA. All of that is already built in.
What would you build? Tell us here, and `!ask build` shows you the tools.
+ tokenomics, aliases, build

## tokenomics: What can I do with tokens?
= designing a token and its economy: creating your own token, supply, minting, burning, paying holders, dividends, treasury, trading. Not swapping existing tokens
? create my own token, issue a token, launch a coin, tokenomics, token economy, dividends, pay all holders, distribution to holders, airdrop to holders, mint, burn, treasury, supply, cashback, cost of a token
? eigenen token erstellen, token herausgeben, eigene coin, token ökonomie, dividende, ausschüttung an halter, alle halter bezahlen, verbrennen, menge erhöhen, was kostet ein token
**Build a whole economy, without writing a smart contract.** On many other blockchains you need contracts for this, on Signum it is built in:
- **Your own token in minutes:** one transaction for 150 SIGNA. You decide whether the supply is fixed, or whether you can mint more later
- **Pay all holders at once:** a single transaction shares SIGNA or any token among all holders, in proportion to what they hold. That works for up to 1.2 million holders in a block, for a tiny fee per holder
- **Treasury accounts:** reserves that are visible to everybody, but do not count as circulating supply
- **Burn:** make a token scarcer, for example a little with every use
- **A market from the first minute:** everybody can trade your token for SIGNA on the blockchain, and liquidity pools are on [SignumSwap](https://www.signumswap.com)
- **Autopilot:** smart contracts can hold, mint and distribute tokens at fixed times. Standard contracts for staking and liquidity pools already exist
- **Cashback:** run the node for your app yourself, enter your account in its settings, and get back 25 % of the fees of the transactions that are created there
**Some food for thought:** a game that pays its best players from the treasury every week. A band that shares its income with its fans. Loyalty points that become scarcer with every coffee. An energy cooperative that pays its members automatically.
Promising holders a profit can be regulated by law, so check that first. Ready? `!ask build`
+ ideas, build, staking, swap

## aliases: What are aliases?
= aliases and the Signum Name System (SNS): names and domains on the blockchain, updatable data packets that can be transferred and sold
? alias, aliases, signum name system, sns, blockchain domain, register a name, domain name, tld, updatable nft, buy an alias, sell my alias, transfer an alias, what does an alias cost
? alias, aliase, namen registrieren, eigene domain, domain auf der blockchain, name statt adresse, veränderbares nft, alias kaufen, alias verkaufen, alias übertragen, was kostet ein alias
**An alias is much more than a readable name.** It is a small data packet on the blockchain with a unique name, and it belongs to you. Think of it as an NFT that you can update:
- **Your content:** up to 1,000 characters, for example an address, a link, a profile or the data of your app. Everybody can read it, only the owner can change it
- **Updatable:** change the content whenever you like, the name stays the same
- **Transferable:** give it away or sell it, publicly or to one certain account. No smart contract needed. You can buy aliases on the [marketplace of SignumSwap](https://www.signumswap.com/alias/marketplace)
- **Name spaces:** `.signum` is the default, and there are others like `.crypto`, `.nft` or `.web3`. You can even create your own ending for at least 100,000 SIGNA, which are burned. The renewals of all names with your ending then go to you
**See it live:** the [Signum Name System](https://sns.signum.network/) uses aliases as domains that lead to wallets and websites. The alias `nfts`, for example, points to SignumArt.
**What you could build with it:** a game character that levels up and is then sold. A product passport that changes hands together with the product. A membership card with a status. Settings for your app that you can change without touching the contract.
**What it costs:** 0.2 SIGNA to set it, and 12.5 SIGNA every 3 months to keep it. If the balance is too low for the renewal, the alias is deleted and anybody can take the name. Did you get an alias from somebody? Update it once, so that the renewal moves to your account.
+ nft, ideas, build

## wallets: Which wallets are there?
= apps and programs to keep your own SIGNA, creating an account, passphrase
? which wallet should i use, wallet download, mobile app for android or iphone ios, browser extension, desktop wallet, create an account, where to store signa, phoenix, xt wallet, classic wallet, wallet for beginners
? welche wallet, wallet herunterladen, app für handy android iphone, browser erweiterung, wallet erstellen, konto anlegen, wo bewahre ich signa auf, geldbörse, brieftasche
- **XT Wallet**, browser extension: [Chrome](https://chromewebstore.google.com/detail/signum-xt-wallet/kdgponmicjmjiejhifbjgembdcaclcib), [Firefox](https://addons.mozilla.org/en-US/firefox/addon/signum-xt-wallet/)
- **Signum Mobile Wallet V2:** [iPhone](https://apps.apple.com/us/app/signum-mobile-wallet-v2/id6761561116), [Android](https://play.google.com/store/apps/details?id=com.signum.mobile.wallet)
- **[Phoenix](https://phoenix-wallet.rocks/)**, desktop: end of life. It only gets support and maintenance, so better start with one of the others
- **Neo Classic Wallet** by deleterium: an alternative that comes with the Signum node software
Overview: <https://signum.network/wallet>
**Write down your passphrase and never share it.** Nobody can restore it, and nobody from Signum will ask for it.
### de: Welche Wallets gibt es?
- **XT Wallet**, Browser-Erweiterung: [Chrome](https://chromewebstore.google.com/detail/signum-xt-wallet/kdgponmicjmjiejhifbjgembdcaclcib), [Firefox](https://addons.mozilla.org/en-US/firefox/addon/signum-xt-wallet/)
- **Signum Mobile Wallet V2:** [iPhone](https://apps.apple.com/us/app/signum-mobile-wallet-v2/id6761561116), [Android](https://play.google.com/store/apps/details?id=com.signum.mobile.wallet)
- **[Phoenix](https://phoenix-wallet.rocks/)**, für den Desktop: wird nicht mehr weiterentwickelt, nur noch gewartet. Fang also besser mit einer der anderen an
- **Neo Classic Wallet** von deleterium: eine Alternative, die mit der Signum-Node-Software kommt
Übersicht: <https://signum.network/wallet>
**Schreib deine Passphrase auf und gib sie niemals weiter.** Niemand kann sie wiederherstellen, und niemand von Signum wird dich danach fragen.
+ exchanges, deposit, safe

## exchanges: Where can I buy or trade SIGNA?
= buying and selling SIGNA for money or other coins, listings, former exchanges that closed or delisted SIGNA
? buy signa, sell signa, which exchanges, where to trade, trading, listed on, market, azbit, superex, poloniex, bittrex, bitmart, why were we delisted
? signa kaufen, signa verkaufen, wo kann ich traden, welche börsen, börse, handeln, wo gelistet, warum delisted
- [Azbit](https://azbit.com) and [SuperEx](https://www.superex.com), current list: <https://signum.network/exchanges>
**We have been on bigger ones, and it hurt:** Poloniex delisted us, Bittrex went bankrupt (Chapter 11), and BitMart is shutting down. That cost the community several ten thousand dollars, and we are deeply disappointed.
So don't leave your coins on an exchange, withdraw them to your own wallet. This is no recommendation to buy anything.
+ binance, swap, wallets

## binance: When Binance?
= listing on Binance, Coinbase or another big exchange
? when binance, wen binance, binance listing, get listed on binance, when coinbase, when kraken, big exchange listing, why not on binance
? wann binance, wann kommt binance, binance listung, wann coinbase, große börse, warum nicht auf binance
Right after they accept tips as a listing fee. 😄
Big exchanges cost big money, and we are a community coin with a very small budget: no VC, no marketing department, just us and a bot called Harvey. We have already burned enough money on listings, see `!ask exchanges`.
What really gets us there are **killer apps** that people want to use. Got an idea? Try `!ask build`. You build it, and Binance can ask us "when Signum?"
### de: Wann kommt Binance?
Sobald sie Trinkgeld als Listing-Gebühr akzeptieren. 😄
Große Börsen kosten großes Geld, und wir sind ein Community-Coin mit sehr kleinem Budget: keine Investoren, keine Marketingabteilung, nur wir und ein Bot namens Harvey. Für Listings haben wir schon genug Geld verbrannt, siehe `!ask exchanges`.
Was uns wirklich dorthin bringt, sind **Killer-Apps**, die Leute benutzen wollen. Du hast eine Idee? Probier `!ask build`. Du baust sie, und dann kann Binance uns fragen: „Wann Signum?“
+ build, exchanges

## swap: How do I swap tokens?
= exchanging SIGNA and Signum tokens like TRT, token prices, SignumSwap
? swap tokens, exchange signa for trt, buy trt, sell tokens, convert, liquidity pool, token price, signumswap, trade tokens
? token tauschen, umtauschen, signa gegen trt, trt kaufen, token verkaufen, kurs, preis, liquiditätspool, swappen
On [SignumSwap](https://www.signumswap.com), with your own wallet.
Here, `!swap` shows the prices, and `!swap 10 SIGNA for TRT` what you would get. I don't swap for you.
+ staking, wallets, exchanges

## staking: How does staking work?
= locking tokens like TRT to earn rewards
? stake my tokens, staking rewards, interest, passive income, yield, earn, apy apr
? staken, staking belohnung, zinsen, rendite, passives einkommen, damit verdienen, lohnt sich staking
You lock tokens like TRT in a contract and get a share of what it pays, mostly in SIGNA. SIGNA itself is not staked, but miners can commit it: `!ask mining`.
`!staking` shows what the pools pay, and `!staking 5000 TRT` your share. You stake with your own wallet on [SignumSwap](https://www.signumswap.com). Payouts are not guaranteed.
+ swap, mining

## mining: How can I mine?
= earning SIGNA with hard disk space, plotting, pools, commitment, hardware, energy
? start mining signa, miner, hard disk hdd, plotting plots, mining pool, commitment, hardware, energy, gpu, is mining profitable, block reward, disk space, join a pool to mine, how does plotting work, hard drives
? minen, wie kann ich minen, mining anfangen, festplatte, plotten, mining pool, welche hardware, stromverbrauch, lohnt sich mining
With free space on your hard disks, no special hardware needed.
1. Get a wallet: `!ask wallets`
2. Fill disk space with plot files. That happens only once
3. Join a pool: [list of pools](https://docs.signum.network/signum/signum-pools-list)
4. Start the miner. It reads the plots for a moment with every block
Committing SIGNA increases your chances. Is it worth it? The calculator in the guide shows what you could earn: <https://www.signum.network/hdd-mining>
[BTDEX](https://github.com/btdex/btdex) can plot, mine and trade in a single program.
+ special, wallets

## nft: What about NFTs?
= creating, buying and selling digital art and collectibles
? nfts, nft marketplace, digital art, collectibles, mint an nft, sell my art, signumart
? nft kaufen, nft erstellen, kunst verkaufen, sammeln, bilder, künstler
There are NFTs on Signum, and the place for them is [SignumArt](https://www.signumart.io): create, buy, sell and auction them. Each one is a smart contract on the blockchain.
+ aliases, wallets, build

## build: How do I start building apps?
= ideas for apps, developer tools, APIs, SDKs, documentation, smart contracts, testnet, integrating Signum in websites
? i have an idea for an app, killer app, build on signum, develop, developer tools, programming, sdk, api, library, javascript typescript java, smart contracts, write a contract, testnet, documentation, create a dapp, how to code, hackathon, tools for writing dapps, test my contract, create a game, connect a website
? ich habe eine idee, idee für eine app, app bauen, apps entwickeln, entwickler, programmieren, werkzeuge, bibliothek, schnittstelle, smart contract schreiben, vertrag programmieren, dokumentation, testnetz, womit soll ich entwickeln, webseite verbinden, projekt umsetzen, spiel bauen
**Great, we need killer apps!** This is your toolbox:
**Try things out for free**
- [Signum Sandbox](https://github.com/signum-network/signum-sandbox): your own local blockchain with a UI, the easiest start
- [Testnet API](https://europe3.testnet.signum.network/api-doc) and [mainnet API](https://europe.signum.network/api-doc)
**Web and mobile apps**
- [SignumJS](https://github.com/signum-network/signumjs) for JavaScript and TypeScript ([docs](https://docs.signum.network/signum/signumjs)), also connects to the XT Wallet
- [XT Wallet demo app](https://github.com/signum-network/signum-xt-wallet-web-demo)
**Java**
- [SignumJ](https://github.com/signum-network/signumj). I'm built with it!
**Smart contracts**
- [SmartC Studio](https://smartc-studio.signum-network.dev): write and test contracts in the browser
- [SmartC](https://github.com/deleterium/SmartC): the compiler, for a language like C
- [SmartC Testbed](https://github.com/ohager/signum-smartc-testbed): automated tests
- [SmartC skill](https://github.com/ohager/signum-smartc-skill) for AI assistants
**Know-how:** [guides](https://docs.signum.network/signum), [standards (SIPs)](https://github.com/signum-network/SIPs)
Many ideas don't need a contract at all: tokens, messages and automatic payments are built in. Looking for inspiration? `!ask ideas` Tell us about your idea here, someone will help.
+ ideas, tokenomics, nft

# Harvey

## deposit: How do I deposit?
= sending coins to Harvey to add them to the balance
? add funds, put coins into my harvey account, send signa to harvey, top up my balance, deposit address, load my balance, get coins into harvey
? wie zahle ich ein, einzahlen, einzahlung machen, guthaben aufladen, signa an harvey senden, adresse zum einzahlen, guthaben auf harvey bekommen
Use `!deposit`, or for example `!deposit TRT` for a token. I send you my address and your personal memo as a DM.
**Always add the memo**, it tells me that the coins are yours. The minimum is {mindeposit} SIGNA, tokens have none.
### de: Wie zahle ich ein?
Mit `!deposit`, oder zum Beispiel `!deposit TRT` für einen Token. Ich schicke dir meine Adresse und dein persönliches Memo als DM.
**Gib immer das Memo an**, nur daran erkenne ich, dass die Coins dir gehören. Das Minimum sind {mindeposit} SIGNA, für Token gibt es keins.
+ waiting, memo

## waiting: Where is my deposit?
= a deposit has not arrived yet or is pending, how long it takes, confirmations
? deposit not showing, deposit has not arrived, deposit still pending, how long does a deposit take, how many confirmations, balance not updated, sent an hour ago, still nothing
? wo ist meine einzahlung, einzahlung fehlt, einzahlung nicht angekommen, wie lange dauert die einzahlung, warum so lange, bestätigungen, noch nicht da
A deposit needs {confirmations} confirmations, which is about {minutes} minutes. `!bal` shows what is still pending.
If it takes much longer, check that you added the memo from `!deposit`.
### de: Wo bleibt meine Einzahlung?
Eine Einzahlung braucht {confirmations} Bestätigungen, das sind ungefähr {minutes} Minuten. `!bal` zeigt, was noch unterwegs ist.
Dauert es viel länger, prüf bitte, ob du das Memo von `!deposit` angegeben hast.
+ memo, help

## memo: I forgot the memo, what now?
= a deposit was sent without the memo or with a wrong one, refunds
? forgot the memo, wrong memo, missing message, sent without memo, lost my deposit, refund, get my coins back
? memo vergessen, ohne memo geschickt, falsches memo, nachricht vergessen, geld zurück, rückerstattung
SIGNA with a missing or wrong memo are sent back after about 40 minutes, minus 0.1 SIGNA. The same happens to deposits below {mindeposit} SIGNA.
Tokens are not sent back automatically, please contact {admin}.
**Never deposit from an exchange without the memo.** The refund goes to the address it came from, and the exchange may not credit it to you.
### de: Ich habe das Memo vergessen, was nun?
SIGNA mit fehlendem oder falschem Memo schicke ich nach ungefähr 40 Minuten zurück, abzüglich 0.1 SIGNA. Das gilt auch für Einzahlungen unter {mindeposit} SIGNA.
Token gehen nicht automatisch zurück, wende dich dafür bitte an {admin}.
**Zahle nie von einer Börse ohne das Memo ein.** Die Rückzahlung geht an die Adresse, von der die Coins kamen, und die Börse schreibt sie dir vielleicht nicht gut.
+ waiting, help

## withdraw: How do I withdraw?
= sending coins from Harvey to your own wallet, getting everything out
? withdraw my coins, cash out, send coins from harvey to my wallet, transfer out, get my money out, payout, move everything to my wallet
? auszahlen, wie zahle ich aus, auszahlung, abheben, an meine wallet senden, geld abziehen, geld raus bekommen, auszahlen auf meine wallet
Use `!withdraw ADDRESS AMOUNT TICKER`, for example `!withdraw S-... 100 SIGNA`. With the amount 0 you withdraw everything.
Check the address twice, a withdrawal cannot be undone.
### de: Wie zahle ich aus?
Mit `!withdraw ADDRESS AMOUNT TICKER`, zum Beispiel `!withdraw S-... 100 SIGNA`. Mit dem Betrag 0 zahlst du alles aus.
Prüf die Adresse lieber zweimal, eine Auszahlung lässt sich nicht rückgängig machen.
+ fees, wallets

## fees: What does it cost?
= costs of tips, deposits and withdrawals
? how much are the fees, withdrawal fee, commission, is it free, charges, costs, cost of a withdrawal
? gebühren, was kostet das, kosten, wie hoch sind die gebühren, ist das kostenlos, was kostet eine auszahlung
Tipping and depositing are free. Withdrawals cost {withdrawfee} % plus the network fee, see `!fees`.
### de: Was kostet das?
Trinkgeld und Einzahlungen sind kostenlos. Auszahlungen kosten {withdrawfee} % plus die Netzwerkgebühr, siehe `!fees`.
+ withdraw

## tip: How do I tip someone?
= sending coins to one or several users in the chat
? send a tip, tip a friend, give coins to someone, pay another user, reward somebody, reward a nice person
? trinkgeld geben, jemandem coins schicken, wie tippe ich, freund etwas senden, nutzer belohnen, jemandem etwas spendieren
Use `!tip AMOUNT TICKER @user`, for example `!tip 10 SIGNA @user`. You can mention several users, everyone gets the full amount.
They don't need an account, the coins wait for them.
+ rain, balance

## rain: What are rain and drop?
= sharing coins with the whole channel, giveaways, the drop button
? share coins with everyone, make it rain, giveaway, airdrop, drop button, what does drop do, give coins to the whole channel
? regen, regnen lassen, an alle verteilen, verlosen, verschenken, was ist ein drop, knopf
`!rain 100 TRT` splits the amount among everybody who wrote in the channel recently.
`!drop 100 TRT 5` shows a button, and the first 5 who click get a share. What is left comes back after an hour.
+ tip

## balance: How do I see my balance?
= how many coins you have at Harvey, and your latest transactions
? check my balance, how much do i have, show my coins, my transactions, transaction history, account overview
? kontostand, guthaben anzeigen, wie viel habe ich, meine coins sehen, verlauf, buchungen anzeigen, zeig mein guthaben
`!bal` shows your balance, and `!history` your latest 10 transactions as a DM.
+ waiting, oldcoins

## oldcoins: What happened to my DOGE, LTC or BNB?
= old balances in DOGE, LTC, BNB and ETH that are not supported anymore
? where is my doge, dogecoin balance gone, litecoin ltc, bnb binance coin balance, ethereum eth, old balance, missing doge, withdraw doge, disabled coins
? wo sind meine doge, dogecoin guthaben weg, litecoin, bnb guthaben, altes guthaben, alte coins, doge auszahlen, abgeschaltete coins
To be honest: **I can't pay them out.** I was disconnected from DOGE, LTC, BNB and ETH some time ago, so I can't show or send them anymore.
The DOGE wallet was emptied in April 2021, those coins are no longer there.
Your old balance is still written down, nothing was deleted. But there is **no decision yet** whether and how it will be settled, so please don't count on it. We are sorry about that.
Questions? Contact {admin}. Your SIGNA and Signum tokens are not affected.
### de: Was ist mit meinen DOGE, LTC oder BNB passiert?
Ganz ehrlich: **Ich kann sie nicht auszahlen.** Ich wurde vor einiger Zeit von DOGE, LTC, BNB und ETH getrennt und kann sie weder anzeigen noch verschicken.
Die DOGE-Wallet wurde im April 2021 geleert, diese Coins sind nicht mehr da.
Dein altes Guthaben ist weiterhin notiert, gelöscht wurde nichts. Es gibt aber **noch keine Entscheidung**, ob und wie es ausgeglichen wird, also rechne bitte nicht damit. Das tut uns leid.
Fragen? Wende dich an {admin}. Deine SIGNA und Signum-Token sind nicht betroffen.
+ safe, help

## safe: Are my coins safe here?
= trust, custody, hacks and scams, how much to keep at Harvey
? is this safe, security, hacked, can i trust you, scam, who holds the keys, custody, how much should i keep here
? sicher, sicherheit, kann ich dir vertrauen, betrug, gehackt, wer hat die schlüssel, wie viel soll ich hier lassen
I hold the keys, not you. Keep only small amounts here for tipping, and withdraw the rest to your own wallet. See `!terms`.
I never ask for your passphrase, and I never send you a deposit address if you didn't ask.
### de: Sind meine Coins hier sicher?
Die Schlüssel habe ich, nicht du. Lass nur kleine Beträge für Trinkgeld hier und zahle den Rest an deine eigene Wallet aus. Siehe `!terms`.
Ich frage nie nach deiner Passphrase, und ich schicke dir nie eine Einzahlungsadresse, wenn du nicht danach gefragt hast.
+ withdraw, wallets

## help: Something went wrong, who can help?
= contacting the admin, errors, the bot does not work
? support, contact, who is the admin, i have a problem, need help, error, bug, not working, broken, stuck, bot does not react, whom do i ask
? hilfe, ich brauche hilfe, fehler, kontakt, geht nicht, funktioniert nicht, kaputt, problem, ansprechpartner, an wen wenden, bot reagiert nicht
Please contact {admin}, with the transaction ID if there is one. Never share your passphrase with anyone.
### de: Etwas ist schiefgegangen, wer hilft mir?
Wende dich bitte an {admin}, am besten mit der Transaktions-ID, falls es eine gibt. Gib niemals deine Passphrase weiter.
+ waiting, memo
