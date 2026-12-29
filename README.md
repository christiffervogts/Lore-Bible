# Lore Bible

> **This project is AI-generated.** The code was written by Claude (Sonnet 5.6, Medium), an AI made by Anthropic. I did the general design work, but I did not write any of the main code. I maintain it from here, so any bugs introduced in future changes are mine.
>
> I used AI to make this (even had it make this readme), so I'm not going to tell anyone else they can't/shouldn't use AI in their own projects if they only wish to have a final product.

Lore Bible is a local wiki for planning a game world. Your ideas, characters, monsters, timeline and maps live in one desktop app, and sync through a Git repo so two people can work on the same world.

This is the first released version. Expect rough edges, and keep a backup of anything you care about.

## Features

**Ideas**
- Ideas with a title, description, status, tags and two approval checkboxes
- Search, sort by tag or approval
- A draggable, zoomable timeline: tag an idea `story point` and give it a start and/or end date, a color and a subtitle

**Compendium**
- Pages for characters, monsters, towns and buildings, plus your own custom tabs
- Pictures, a stats table and long-form text on every page
- `@Name` links between pages and ideas, including inside tables
- Searchable "View all" list and a side-by-side view

**Maps**
- A world map that wraps left to right, with zoom and pan
- Towns, ports, railroads and stations, with your choice of colors
- Layers for drawing political borders
- A separate map for each town, with roads and buildings

**Everything else**
- Syncs on startup, saves to your repo with one button and asks before closing with unsaved work
- Dark mode (default) and a parchment light mode

## Requirements

- JDK 17 or newer
- Git, with `user.name` and `user.email` set
- A repo for your lore that you can push to without typing a password (an SSH key is the easiest way)
- Add a ico and png for the tool to have a favicon. must be called 'icon.ico' and 'icon.png'

## Build and run

**Windows:** create the java class files in a seprate subfolder useing ```javac -d classes *.java``` then ```jar --create --file LoreBible.jar --main-class -C classes .``` then double-click `build.bat`. It creates `LoreBible.zip`, which contains `LoreBible.exe` with Java bundled. The person you send it to still needs Git.

**Linux:**

```bash
javac *.java
java LoreBible
```

## Releasing an update

On GitHub, open **Releases**, draft a new release with a new tag such as `v1.1`, and publish it. The Windows zip and the jar are built and attached automatically, which takes a few minutes. Apps installed from a release then offer the download when opened.

## Setting up your lore repo

1. Create a **private** repo, separate from this one.
2. Add your collaborators to it.
3. Start the app and paste the repo's SSH URL when asked. **Change repo** switches it later.

**Save** is what sends your work to others. The app keeps its local copy in the `LoreBible` folder in your home directory.

## Known limitations

- Put your team in `PEOPLE.csv` at the top of the lore repo, such as `bob, jo, jane, hans`. Each person gets an approval checkbox and a todo list.
- Renaming a page does not update `@` links or map markers that use the old name.
- Deleting a town does not delete its buildings' pages.
- Custom tabs can't be removed from inside the app.
- If two people edit the same thing before syncing, you may get duplicate lines or a Git conflict to fix by hand.
- Desktop only, with no phone or tablet version.
