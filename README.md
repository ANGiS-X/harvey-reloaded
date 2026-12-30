# Harvey

A tipping bot for the Signum community on Discord and Telegram. It holds the coins of its users in a hot wallet.

## Run it locally

Needs Java 21.

```bash
cp config-sample.properties config.properties   # and fill it in
./gradlew shadowJar
java -jar build/libs/harvey.jar
```

`config.properties` and the database `db/` are read from the current folder. `./gradlew test` runs the tests.

### Try a branch with the staging bot

`deploy/staging.sh` runs any branch in a worktree of its own, next to this folder in `harvey-reloaded-staging/`:

```bash
deploy/staging.sh feat/joke              # create or update the worktree, build and start it
deploy/staging.sh --fresh-db feat/joke   # with a new copy of the database
deploy/staging.sh rm feat/joke           # remove the worktree and its database
```

It uses your `config.properties`, which must have the token of a test bot and testnet nodes, and copies the database from `db/`. It uses the last commit of the branch, not your uncommitted changes. It refuses to start with a mainnet node.

## Telegram

Harvey can also run on Telegram, next to Discord and with the same wallet. Users have separate balances on both.

1. Write to [@BotFather](https://t.me/BotFather), send `/newbot` and choose a name.
2. Set `t.username` and `t.token` in `config.properties`, optionally `t.admin`, and restart Harvey.
3. Send `/setcommands` to @BotFather and paste this list:

```
help - what I can do
bal - your balances
deposit - how to deposit, like /deposit TRT
withdraw - to your own wallet, like /withdraw ADDRESS 10 SIGNA
tip - reply to a message with /tip 10 TRT
drop - for the first who click, like /drop 100 TRT 5
history - your latest transactions
ask - questions about Signum and Harvey
joke - a joke about Signum
joke - a joke about Signum, like /joke de
swap - token prices
staking - what staking brings
fees - withdrawal fees
terms - my terms and conditions
```

Leave the privacy mode of the bot on, then it only sees commands and answers to its own messages. If there are several bots in a group, Telegram may deliver only commands like `/tip@YourHarveyBot`, which is what the command menu inserts. `!rain`, welcome tips and the admin commands are only on Discord.

Admins with the right **Remain Anonymous** can only use commands like `/ask` or `/joke` in the group, because Telegram does not tell who they are.

Users have to press **Start** in the private chat once, before Harvey can write to them. To tip, reply to a message of the user. `/tip 10 TRT @name` works if Harvey has seen this user before.

## Make a release

On GitHub: **Actions > Release > Run workflow**, and enter a version like `v1.0.0`. Or push a tag:

```bash
git tag v1.0.0 && git push origin v1.0.0
```

The workflow runs the tests, builds `harvey.jar` and publishes it as a GitHub release.

## Install it on a server

For a Linux server with systemd. An installed Java 21 or newer is used, otherwise it is installed on Ubuntu 22.04 or newer and Debian 13 or newer.

**1. Only while this repository is private: create a token.** On GitHub: Settings > Developer settings > Personal access tokens > Fine-grained tokens. Choose only this repository, and only the permission **Contents: Read-only**. It expires, so note the date: updates stop working then, but Harvey keeps running.

**2. Copy the script to the server and install Harvey**. It asks for the token if one is needed:

```bash
scp deploy/harvey.sh you@server:
ssh -t you@server sudo bash harvey.sh install
```

**3. Stop every other Harvey that uses the same wallet or bot token.** Two of them would credit each deposit twice.

**4. Copy the settings and the database**, if you are moving. Stop Harvey before copying, otherwise the database can be damaged:

```bash
ssh you@server mkdir -m 700 harvey-move
scp -r config.properties db you@server:harvey-move/
ssh -t you@server 'sudo cp -r harvey-move/* /var/lib/harvey/ && rm -r harvey-move'
```

For a new bot, edit `/var/lib/harvey/config.properties` on the server instead.

**5. Start it:** `sudo harvey start`

If a Signum node runs on the same server, use it with `SIGNUM.node=http://localhost:8125`. After changing the Java of the server, stop Harvey and run `sudo harvey install` again.

## Run it on the server

| Command | What it does |
|---|---|
| `sudo harvey update` | installs the latest release. Goes back to the old version if the new one does not start |
| `sudo harvey update v1.2.3` | installs a certain version |
| `sudo harvey rollback` | goes back to the version before the last update |
| `sudo harvey status` / `logs` | version and state / follows the log |
| `sudo harvey start` / `stop` / `restart` | controls the service |
| `sudo harvey backup` | backs up the database, Harvey stops for a moment |

Harvey starts with the server, and again 30 seconds after a crash. After `!shutdown` on Discord it stays off until `sudo harvey start`.

Each update backs up the database first. The last 10 backups are in `/var/backups/harvey`, on the same server, so copy them somewhere else regularly. Going back to an old version never restores the database, because coins may have been sent since the backup.

| Path | Content |
|---|---|
| `/var/lib/harvey` | `config.properties` and `db/`, only readable for Harvey and root |
| `/opt/harvey` | the installed versions |
| `/etc/harvey/github-token` | the GitHub token, if one is needed. Replace its content when the token has expired |
| `/etc/harvey/harvey.env` | optional, for example `JAVA_TOOL_OPTIONS=-Xmx512m` |

## License

[Apache License 2.0](LICENSE). Harvey was created by [jjos2372](https://github.com/jjos2372) and is maintained by [ohager](https://github.com/ohager).

Harvey holds the coins of other people. If you run your own, you are responsible for them.
