---
hide:
  - navigation
  - toc
---

<div class="mimos-hero" markdown>

<p class="mimos-eyebrow">Documentation</p>

# Mimos

<p class="mimos-lede">A recipe companion for people who cook: a library of free recipes, your
own recipes, and a straight line from "what am I cooking this week?" to
plans, shopping lists, and a picture of what you eat.</p>

[Get started](guide/index.md){ .md-button .md-button--primary }
[Self-host Mimos](self-hosting.md){ .md-button }

</div>

Mimos works the same on someone else's server or your own. This guide
covers both.

## Where to start

<div class="grid cards" markdown>

-   :material-silverware-fork-knife: **[Using Mimos](guide/index.md)**

    ---

    Create an account and plan your first week.

-   :material-book-open-variant: **[Recipes](guide/recipes.md)**

    ---

    Cook from the library, or write your own recipes.

-   :material-calendar-week: **[Planning a week](guide/planning.md)**

    ---

    Fill the week's meals.

-   :material-cart-outline: **[Shopping list](guide/shopping-list.md)**

    ---

    Turn the plan into one list, grouped by aisle.

-   :material-server-outline: **[Self-hosting](self-hosting.md)**

    ---

    Run Mimos on your own server, behind your HTTPS proxy.

-   :material-puzzle-outline: **[Writing a plugin](plugins/index.md)**

    ---

    Build an add-on that suggests meals, like Country of the Week.

</div>

## Try it on your machine

With Docker, this starts a complete Mimos with a demo account:

```bash
git clone https://github.com/noahhhx/mimos.git
cd mimos/deploy/docker
docker compose up -d --wait
```

Open <http://localhost:3000> and sign in as `test` with the password
`mimos-test`. This is for trying Mimos; to run it for real, see
[Self-hosting](self-hosting.md).

## Free software

Mimos is free software under the GNU GPL v3. Source and issues are on
[GitHub](https://github.com/noahhhx/mimos).
