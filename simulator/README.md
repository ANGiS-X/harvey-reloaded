# Harvey chat simulator

Try Harvey's joke, roast and help commands in a local browser. The simulator uses the same Java command handlers and joke files as Harvey. It does not read `config.properties`, connect to Discord or Telegram, open a wallet or access the database.

## Start

Use Java 21 and run the Gradle wrapper from the repository root.

| Platform | Command |
| --- | --- |
| Windows PowerShell | `.\gradlew.bat simulate` |
| Linux or macOS | `./gradlew simulate` |

Open [the local chat](http://127.0.0.1:8787/) on the same computer. Keep the terminal open and press Ctrl+C to stop the server. Restart it after editing the code, keywords, jokes or HTML.

## Try a conversation

1. Choose Telegram for slash commands or Discord for commands starting with `!`.
2. Click **Antworten** below Luca's message about hard drives.
3. Click the auto command above the input. The reply shows the detected topic, `mining`. **Zufall** means no keyword matched.
4. Switch the sender to Alex and try `/roastme de` or `!roastme de`. The roast addresses Alex.

The language selector controls the shortcuts. Typed commands default to English. See [Jokes](../README.md#jokes) for topics and language codes.

All simulated users share one room. Reloading clears the visible conversation. Restarting clears the server's recent joke history. Use a staging bot to check real delivery, permissions or platform formatting.

## Tests

Run `./gradlew :simulator:test` or `.\gradlew.bat :simulator:test` from the repository root. The report is in `simulator/build/reports/tests/test/index.html`. Use `:test` to select only the main project's tests.

The simulator depends on the root project. Its classes, HTML and tests are excluded from the production bot JAR.
