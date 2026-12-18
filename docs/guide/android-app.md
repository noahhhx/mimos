# The Android app

Mimos has an app for Android 8.0 or later. It uses the same server and
account as the web, so you see the same recipes and plans. It isn't in an
app store and needs no Google services.

## Install it

1. On your phone, open the
   [latest release](https://github.com/noahhhx/mimos/releases/latest) and
   download `mimos-<version>.apk`.
2. Open the file. Allow installs from your browser if Android asks, then
   choose **Install**.
3. Open Mimos, type the address you use in a browser, and choose
   **Connect**. Then sign in.

![The app's Connect to Mimos screen, with mimos.example.com typed as the web address](../assets/screenshots/android-connect.png){ width="300" }

To check the download, run `sha256sum -c mimos-<version>.apk.sha256` on a
computer, with the release's `.sha256` file.

## Find your way around

The app does what the web does and opens on your Kitchen. The tabs at the
bottom are **Kitchen**, **Recipes**, **Plan**, **Shopping**, and **Log**.
The person button opens **Household**, **Plugins**, **Fuel**, **Your
data**, **Settings**, and **Sign out**. The rest of this guide describes
them as the web shows them.

![The app's Kitchen tab, with Greek Salad tonight and the week's shopping still to buy](../assets/screenshots/android-kitchen.png){ width="300" }

Three tabs are laid out for one-handed use:

- **Shopping** lists what's left by aisle. A ticked item moves to **In the
  basket**; choose **Show** to untick it. **Add an item** and
  **Regenerate** are below the list.
- **Log** shows one day, today first. **‹** and **›** step a day;
  **Week totals** shows the week. **Log something else** and **Scan** stay
  at the bottom.
- A recipe shows **Ingredients** or **Method**, one at a time.

![The app's Shopping tab, with what is left by aisle and a cucumber in the basket](../assets/screenshots/android-shopping.png){ width="300" }
![The app's Log tab on today, with two entries and the Log something else and Scan buttons along the bottom](../assets/screenshots/android-log.png){ width="300" }
![A recipe in the app, showing its ingredients with the feta ticked](../assets/screenshots/android-recipe.png){ width="300" }

If your server's admin collects error reports, the app sends them to
their tracker when it crashes. It sends no usage data, and no details
about you.

**Settings** has no web match. It holds light or dark, your server and
its version, **Change server**, and the app's version and licences.

The app needs a connection to your server, except to tick off the
shopping list.

## Shop with no signal

The app keeps the shopping lists you open, for the last four weeks. With
no signal you can still tick items: the list says **Offline** and how many
ticks are waiting, and each says **Not sent**. Ticks survive closing the
app and send when the phone has a network. If they haven't, choose **Send
now**.

If Mimos can't reach your server when you open the app, it says **No
answer**. Choose **Shopping list** to tick the list as last loaded. Ticks
send once you're signed in again.

Only ticking works offline. Adding, removing, and generating need a
connection. If someone in your household regenerates the list before your
ticks arrive, those ticks are dropped. Signing out forgets stored lists
and unsent ticks.

## Keep it up to date

The app and server share a version number and release together. When the
server is newer, the app says **A newer app is available**. Choose **Get
the new app** and install it over the old one; you stay signed in. **Not
now** hides the notice until the app restarts.

If the server changed in a way an older app can't follow, the app shows
**Update the app** and nothing else.

To update automatically, use an updater that follows GitHub releases, such
as [Obtainium](https://obtainium.imranr.dev/). Add
`https://github.com/noahhhx/mimos`. Obtainium skips prereleases unless
you turn on **Include prereleases**.
