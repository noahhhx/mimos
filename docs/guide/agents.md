# Use Mimos from an AI agent

Connect an AI agent, such as Claude Code or Claude on claude.ai, and ask
it for things in plain words. It signs in as you and works with your
recipes, plans, shopping lists, and food log, as you do in the app.

Agents connect over the Model Context Protocol (MCP). You need one
address: your API's address plus `/mcp`, such as
`https://api.mimos.example.home/mcp`, or `http://localhost:8080/mcp` on
the local development stack. Ask your server's admin if you're not
sure.

## Connect Claude Code

1. Add Mimos as an MCP server. Replace the address with yours:

    ```bash
    claude mcp add --transport http --client-id mimos-agent --callback-port 8976 mimos https://api.mimos.example.home/mcp
    ```

    Any free port works for `--callback-port`.

2. In Claude Code, run `/mcp`, choose **mimos**, and sign in.

Your browser opens the sign-in page. After you sign in, Claude Code lists
the Mimos tools.

## Connect Claude on claude.ai

1. In claude.ai, open **Settings**, then **Connectors**, and add a custom
   connector.
2. Enter your address ending in `/mcp`.
3. Under the advanced settings, set the OAuth client ID to `mimos-agent`
   and leave the client secret empty.
4. Choose **Connect** and sign in to Mimos.

claude.ai connects from the internet, so the API and the sign-in page
need public HTTPS addresses. A server reachable only from your home
network works with Claude Code, not claude.ai.

## Ask for things

Try:

- "Create my meal plan for next week: dinners only, mostly from the
  library."
- "What recipes including beef do I have?"
- "What is still left on my shopping list?"
- "Create a new recipe for me: my grandmother's lentil soup, four
  servings." The agent asks for anything it needs, or you can paste the
  recipe.
- "Log yesterday's lunch: the chili from the library, two servings."
- "Turn on Country of the Week and plan Thursday from its suggestions."

## What an agent can and cannot do

An agent can do what you can do in the app:

- Read, search, write, change, and delete your household's recipes.
- Read and search the library.
- Plan meals, change servings and who eats them, and remove planned meals.
- Generate your shopping list, add, change, remove, and put back items, and tick items off.
- Log meals, including your share of a meal you shared, and read your daily totals.
- Turn plugins on or off and read their suggestions.
- See who is in your household and create an invite link.

It can't:

- See or change another household's recipes, plans, or shopping lists, or
  anyone else's log.
- Join or leave a household for you. You do that yourself in the app.
- Change library recipes.
- Export or import your whole account. Use [Your data](your-data.md) for
  that.

The agent acts as you, and its changes are yours. Read what it plans
before you let it delete things.

## Stop an agent

Run `claude mcp remove mimos` in Claude Code, or remove the connector in
claude.ai's settings.

Signing out of Mimos does not end an agent's access. To end it, open your
account page (your sign-in address plus `/realms/mimos/account`), go to
**Applications**, and remove access for **Mimos Agent**.
