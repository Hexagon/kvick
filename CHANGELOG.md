# Changelog

## Unreleased

- Import and export under *Your rules*: save your rules to a file or share them, and import a file or pasted text, such
  as a copy from another device, a friend's rules or a pack. You see what each part opens and what it would replace,
  and pick what to add; nothing of yours is replaced unless you pick it. No new permissions. Also on Windows.
- Rules and shortcuts open web links, maps, calls, messages and other apps' own links (`spotify:`), and no longer files,
  scripts or paths. An import shows links that are not web links and does not pick them for you.
- A shortcut written in `rules.toml` without `https://` (`hn = "news.ycombinator.com"`) works.
- Android: stricter checks of what other apps may ask of Kvick. A link that the phone refuses shows a message instead of
  closing Kvick.
- The GitHub repository index keeps working when something goes wrong: a misspelled or deleted owner no longer stops the
  others from being updated, an owner that fails keeps the repositories it had, and Kvick waits before it asks again
  (an hour, a day for an owner that does not exist, or until GitHub's request limit resets) in place of asking each time it
  opens. The *github* pack's settings say what is wrong. On Windows the index is also updated while Kvick keeps running,
  not only when it starts.
- Your rules, settings and history are safer. `rules.toml` is replaced in one step, so a crash or a full disk while
  saving leaves the old file whole. Settings or a history that cannot be read are kept as `settings.json.bad` or
  `usage.json.bad`, and the settings say so, in place of silently starting over. One unreadable entry no longer takes
  the whole history with it. A save that fails says so. *Clear history* removes `usage.json.bad` too.
- Kvick works better with a screen reader. The settings button and the buttons that remove a command have names, switches
  are read with their text, and the best result is read out as it changes, with "Enter runs this". On Android the
  order is the input box, then the results from the best. On Windows the app now includes Java Access Bridge, which NVDA
  and JAWS need.

## 0.1.4

- Kvick no longer closes when it is opened with text: from the menu for selected text, the share menu or another app's
  web search. The list was read before the first results were in.

## 0.1.3

- The privacy texts in the settings say exactly what Google's ML Kit, which runs the on-device model, may send Google:
  diagnostics with an installation ID, not "anonymous metrics", and never your commands. Nothing in what Kvick does
  has changed.

## 0.1.2

- With the input box empty, the placeholder is the command you last typed for the preselected row (`gh kvick` over
  hexagon/kvick), so it says what Enter will run. With no history yet, it is still a random command.
- The home screen search bar shows a greyed command, picked like the placeholder in the input box, in place of
  `kvick…`. It changes after you have used Kvick and when you clear the history, with no timer of its own.
- Windows: the input box shows the same placeholder as on Android, a different command each time it opens, in place
  of `gh croner` every time.

## 0.1.1

- A GitHub repository no longer shows twice when the history and the repository index spell it differently
  (`hexagon/croner` and `Hexagon/croner`).

## 0.1.0

The first stable release, and the first on Google Play.

- The input box shows a different command each time it opens, from what you have typed before, your shortcuts or
  the packs' examples, in place of the same `gh croner` every time.
- The home screen search bar is a slim bar of fixed height, centred in its cell, however tall the launcher makes the
  cell.
- `r` for Reddit: `r rust` and `r r/rust` open r/rust, `r u/name` a user, and two words or more search Reddit.
- Version codes grow with every release, as Google Play requires: 0.1.0 is 10099, later betas and releases follow.

## 0.1.0-beta.15

- The rule editor no longer closes the app when it opens. A regex that the JVM accepts was refused on Android, so the
  editor could not load at all. A test now finds such regexes in the source, and a rule that does not parse while
  you type shows what is wrong in the form instead of closing the app.

## 0.1.0-beta.14

- The rule editor is quicker to use and more compact. Paste the link of a search and write the same search to try:
  one tap turns the words in the link into `{q}`, with the right `+` or `%20` between them. What a command does is a
  row of chips, with help for the words each kind reads. The commands to try follow the trigger when you rename it,
  and the form shows what is wrong only once you have changed something. Shortcuts take a bare `example.com` and
  pick apps from chips. Add sits on each list's heading, the search field shows once you have more than six rules,
  and Delete asks once more.
- Spaces instead of `/`: `gh cross-org image` opens cross-org/image, `gh denoland deno` denoland/deno and
  `gh rust lang rust` rust-lang/rust. Each way of splitting the words is in the list. An owner you index or set as
  your GitHub user comes first even when the repository is not in the index yet; otherwise a first word with `-`,
  or one that contains the name, is taken as the owner, and `gh kvick rules` is still hexagon/kvick-rules.

## 0.1.0-beta.13

- Abbreviate the command too: `g h c` finds what you ran as `gh hexagon croner` and `gh honeywell core`, each word
  the start of the one you typed then. The closest match comes first, then the one you use most; `g h cr` shows
  only croner. Only your own history is matched this way.
- A rule editor in the settings. *Your rules* lists your shortcuts and commands, with search; tap one to change or
  delete it in a form, or add a new one. A command's form has its trigger, the words after it, what it does (a link,
  a timer, an alarm or a settings page) and commands to try it with, each showing its result as you type; *Save*
  works only when they match, and they are kept as the rule's examples. Your rules.toml keeps its comments and order,
  and is still there as *Advanced*. *Default commands* lets you take over a pack's trigger to change it.
- Pack settings that are lists (such as the GitHub owners to index) show one entry per row, each changed or removed
  on its own.

## 0.1.0-beta.12

- Edge AI: type it in your own words. When only the web search matches (`väck mig halv sju`, `timer tio minuter`),
  Enter asks the on-device model for the command it means. It goes in the box (`a 6:30`) with its result in the list,
  and Enter runs it. Kvick then remembers your words for it, so next time they find it at once, without the model.
  The model only rewrites; the rules decide what runs, and a request with no matching command is searched as before.

## 0.1.0-beta.11

- Answers right in the list: `23*1.25`, `= 2^10`, `15% of 80`, `200 + 10%`, `sqrt(2)`, and units: `72f c`,
  `5 km to mi`, `100 kmh mph`, `1 fl oz ml`. A number with a unit alone (`38 c`, `3 cups`) shows its usual
  counterpart. Enter copies the answer. Computed on the device; no currencies, since rates need the network.
- `gh h s` finds hexagon/spotweb: a first word that starts your GitHub user is taken as the owner, and the guesses
  `hexagon/h-s` and `h/s` no longer come before the repositories in the index.
- The repositories you use most come first among those that match, and are no longer cut from the list when many
  match as well (`gh s` with a dozen repositories starting with s).
- Without "Owners to index", the index holds your own GitHub user's public repositories.
- Android, the phone's search (Samsung Finder): no "Search the web" row and no apps by name there (Finder has its own), and a quicker first answer.

## 0.1.0-beta.10

- The same as 0.1.0-beta.9, which has no files: its Android build failed.

## 0.1.0-beta.9

- Android, experiment: Kvick's results in the phone's own search. Samsung Finder (and other search apps that read Android's global search suggestions) can list Kvick among the apps it searches; a tapped result runs as Enter would. Only the system's search apps may read them, and nothing leaves the phone. Not yet checked on One UI 8: tell us if Kvick shows up in Finder's list of apps to search.
- Android: Kvick accepts web searches sent by other apps and launchers (`WEB_SEARCH`, `SEARCH`) and opens the box with the text.
- Make a rule: the model now only names the link, and Kvick writes the rule from it, so the rule is valid and its example passes. `crates croner` with `https://crates.io/crates/{q}` gives a working `crates` rule.
- Android: the suggested rule can be selected and copied, and *Edit* opens it in your rules to change before saving.

## 0.1.0-beta.8

- Make a rule: the model sees the apps that match your words first, and an app name it gets slightly wrong ("Google Play Store") is mapped to the phone's ("Play Store"). A command that searches something is no longer read as a shortcut.
- Android: with the keyboard up and many results, the input box and the settings button were pushed off the screen. The list now shrinks and scrolls instead.

## 0.1.0-beta.7

- `sms 0701234567 on my way` opens the messaging app with the text written, `call 0701234567` the phone app with
  the number (you press send or call). New placeholder `{n:phone}` for rules.
- A typed link opens in the default browser (or the app that takes it): `example.com/x`, `https://…`,
  `localhost:8080`. It comes first in the list.
- Windows: the zip and the MSI are in this release. 0.1.0-beta.6 has none: its packaging step failed after the build.

## 0.1.0-beta.6

- **Kvick for Windows (preview).** A tray app with the same commands, packs and rules.toml: press Ctrl+Alt+K
  anywhere (change it in the settings), type, Enter. Apps from the Start menu, `s wifi` and the other settings pages
  open Windows Settings, timers and alarms come as notifications. Get `kvick-<version>-windows.msi` or the portable
  `kvick-<version>-windows.zip`; it is not code-signed yet, so SmartScreen warns once.
- Settings, redone: a main page that shows what is set (how Kvick opens, packs, model) and a setup card until a way
  to open Kvick is chosen, with pages for Opening Kvick, Rule packs, Your rules, On-device model, Privacy and About.
- The input box starts empty every time; the last input no longer has to be deleted.
- On-device model: the download shows its progress and its error if it fails, with *Try again*, and goes on when you
  leave the settings.

## 0.1.0-beta.5

- On-device model: the reason says which step failed and where, and *Copy error details* copies the full error with
  the Kvick and AICore versions and the phone model, for a bug report. Nothing is sent; you paste it yourself.
- The release build keeps all of ML Kit, not only GenAI, and keeps line numbers in stack traces.

## 0.1.0-beta.4

- On-device model: the settings show why it is unavailable (ML Kit's status or AICore's error), with *Check again* and
  a link to AICore. The release build keeps ML Kit GenAI whole, so R8 cannot break it.

## 0.1.0-beta.3

- `s` opens the phone's settings: `s hotspot`, `s bt`, `s wifi`, `s battery` …, and `s juicessh` for an app's info.
  New pack phone, new action `settings`.
- `a` sets an alarm in the phone's clock app: `a 7`, `a 6:45`, `a 0730`, `a 7pm`, `a 6:45 gym`. New placeholder
  `{time}`, new action `alarm`.
- `c` starts a new Claude chat and `cc` a new Claude Code session, with your text filled in for you to send.
- Your own pages on GitHub: `gh feed`, `gh notifications`, `gh settings`, `gh pulls`, `gh issues`, `gh stars`,
  `gh new`. A repository with one of these names is still reachable as `gh <owner> <name>`.
- `w` searches Wikipedia, like `wp`. A trigger alone opens its site: `jsr`, `x`, `npm`, `yt`, `gh` …
- Rule packs in the settings: a list of packs, each with its own page for its settings and commands, and a switch to
  turn it off. Packs declare their settings (`[[setting]]`: text, list or choice, with a default, a placeholder and
  required); the GitHub fields and the Wikipedia language moved there. Existing values are kept.
- A required setting that is not set yet gives a row such as *Set up "gh"*, which opens the pack's settings.

## 0.1.0-beta.2

- Installed apps show up as results (`juice` → JuiceSSH). Only apps with a launcher icon are listed, via the
  manifest's `<queries>`; no `QUERY_ALL_PACKAGES`.
- Shortcuts from the input box: `add juicessh as j` (or `lägg till juicessh som j`) adds `j = "app:…"` to your aliases.
  Links and commands work too: `add news.ycombinator.com as hn`. Default triggers and names in use are refused.
- With the on-device model, "Make a rule" also understands shortcuts in your own words ("make j open my ssh app") and
  rewrites them as `add … as …` for you to confirm.
- Without an on-device model, "Make a rule" opens your rules with a draft rule (or alias) to fill in; nothing is
  saved until you tap Save.
- New default triggers: `sp` (Spotify), `imdb`, `ig` (Instagram) and `x`, in the packs media and social. `ig` and
  `x` open the profile in the app when it is installed, otherwise in the browser.
- A home screen search bar (widget), to use in place of the phone's own; a button in the settings adds it.
- The settings recommend one way to open Kvick: the assistant gesture, or the search bar, or the Samsung side key.

## 0.1.0-beta.1

- First version: the input box (launcher icon, assistant gesture, Quick Settings tile, selected text, share), rules
  from Hexagon/kvick-rules plus the user's rules.toml, `gh` with a GitHub repository index, ranking that learns
  (`gh h c` after `gh hexagon croner`), the on-device model for close calls and suggested rules (play build).
