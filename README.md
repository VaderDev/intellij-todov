# TODO V

![TODO V: list TODO items in priority order](docs/banner.png)

TODO V is an IntelliJ plugin to list TODO items in priority order. It is made for CLion.

```
!!!   crash on empty config              src/app/config.cpp:12    2 days ago
P1    fix overflow in the ring buffer    src/core/ring.hpp:140    3 weeks ago
P2    cache the parsed headers           src/net/http.cpp:301     5 months ago
```

## Requirements

- An IntelliJ-based IDE 2025.1 or newer: CLion, IntelliJ IDEA, PyCharm, Rider and the others.
- For the Last change, Author, Commit and Commit message columns: a VCS with annotation support, such as Git.

## Installation

- From JetBrains Marketplace: open Settings | Plugins | Marketplace and search for "TODO V".
- From a file: download the zip from the [GitHub releases](https://github.com/VaderDev/intellij-todov/releases). Open
  Settings | Plugins, click the gear icon and select Install Plugin from Disk.

Open the list with View | Tool Windows | TODO V.

## How it works

### Markers and the marker order

A marker is one entry of the marker order in Settings | Tools | TODO V. It is a TODO pattern literal, such as
`TODO P1`, or the Git conflict type. The position of a marker in the order is the primary sort key of the list.

The default order is:

| Marker | Label | Finds |
|---|---|---|
| Git conflict | Git | `<<<<<<< HEAD` lines |
| `!!!` | !!! | `// !!! crash on empty config` |
| `???` | ??? | `// ??? why does this work` |
| `<<<` | <<< | `// <<< continue here` |
| `TODO P1` to `TODO P5` | P1 to P5 | `// TODO P1: fix overflow` |

TODO V reads TODO items from the IDE TODO index. So a marker finds items only when a pattern in Settings | Editor |
TODO finds its text. The default pattern `\btodo\b.*` finds `TODO P1` to `TODO P5`. For the other default markers,
add a pattern each: `\!\!\!.*`, `\?\?\?.*` and `<<<.*`. The settings page shows a warning icon next to a marker that no
pattern finds.

Each TODO item gets the marker that its text starts with:

- The longest marker wins: `TODO P1: x` gets `TODO P1`, not `TODO`.
- A marker that ends in a letter or a digit needs a word end after it: `TODO P1` does not match `TODO P10`.
- The case sensitivity of the TODO pattern that found the item applies.
- The list shows the text without the marker: `TODO P1: fix overflow` -> `fix overflow`.
- An item that matches no marker, such as a `FIXME`, comes last with its full text and no label.

In the settings page:

- Add, remove and move markers with the toolbar. Reset to Defaults restores the default markers, colors and Prio
  style.
- Edit a marker in place. The drop-down offers the literals of the TODO patterns.
- Set the Prio label and two colors per marker: one for light themes and one for dark themes. Double-click a color to
  change it.
- The Git conflict marker always exists exactly once. You can move it, but not remove it.

### Git conflict blocks

Each line that starts with `<<<<<<<` is an entry of the Git conflict marker. Its text is the branch label:
`<<<<<<< HEAD` -> `HEAD`. Conflict lines are not comments, so the TODO index does not find them. TODO V keeps its own
index of the text files that contain a conflict line, so the search reads only those files. Unsaved changes in an open
editor count.

### Secondary sort

The drop-down in the title bar sets the order of the entries inside one marker:

- File and line.
- Last change, newest first. This is the default.
- Last change, oldest first.
- Random. Each entry gets a random rank of its own, so a new entry lands at a random position and the other entries
  keep their order. Reshuffle makes a new random order.

The last change sorts put a line with uncommitted changes at the current time. Entries whose last change is still
loading or unavailable come after the other entries of their marker.

### Columns

| Column | Shows |
|---|---|
| Prio | The marker label in the marker color. |
| Text | The TODO text without the marker. |
| Location | The path relative to the project and the line. A long path is cut at the start. |
| Last change | The time of the last VCS change of the line, relative or as a date and time. |
| Author | The author of the last change: name, email, both, or the nickname in square brackets (`Ann Lee [annie]` -> `annie`). |
| Commit | The first 8 characters of the revision. |
| Commit message | The subject of the commit message. |

Prio and Text are always visible. Show or hide the other columns, and choose the time and author formats, in the
Columns menu: in the left bar, in the context menu or with a right-click on the table header. Author, Commit and Commit
message are hidden by default. The tooltip of a blame column shows the full commit.

Settings | Tools | TODO V sets how the Prio column shows the marker color:

- Text: the label has the marker color.
- Badge: a square in the marker color stands before the label.
- Gradient: the cell background fades from the marker color. Opacity sets the start strength, 50% by default. Size
  sets the length of the fade in percent of the column width, 100% by default.

### Last change

TODO V gets the last change of a line from the VCS annotation (blame) of its file. Blame runs in the background, at
most two files at a time, and only when a visible column or the secondary sort needs it.

The list changes only when it has all of its new values, so it does not flicker. When the list first shows, the
cells show `...` until blame ends. After that, an edit keeps the old list and the old values until the new list and
the blame of all its files are ready. Then the list changes once.

The result stays cached until the file, its VCS status or the VCS configuration changes. A line that you changed since
the last commit shows as Uncommitted: TODO V compares the editor text with the annotated text line by line. A new file
that is not committed yet shows as Uncommitted on all lines.

### Count bar and marker filter

The left bar holds the view toggles at the top. Under them, the count bar shows the number of entries per marker in the
marker colors, and the total under a line.

- Click a count to show only its marker. Click it again to show all markers.
- Ctrl+click (Cmd+click on macOS) adds or removes a marker.
- Shift+click shows the range of markers from the last clicked marker. Ctrl+Shift+click adds that range.
- Click the total to show all markers.
- The context menu has Show Only This Marker and Show All Markers.

With two or more filter markers, the Prio column header shows the number of listed entries. When the counts do not fit,
the total covers the last counts, and its tooltip lists them. The filter is not stored.

### Scope

The scope drop-down in the title bar accepts every IDE scope. The default is Project Files. In TODO V, Project Files
skips files under an excluded directory, even when such a file is in a content root of its own. An example is fetched
third-party sources in `cmake-build-debug/_deps`.

### Navigation

- Navigate with Single Click in the left bar opens the entry in the editor on a click or a keyboard selection. It is on
  by default.
- Double-click or Enter opens the entry and moves the focus to the editor.
- Type in the list to search the Text column.
- The context menu has Jump to Source, Copy Text, Copy Location, Copy Revision, Select in Project View, Select In,
  Reveal In and Show History.

### Refresh

The list updates by itself about one second after an edit, and after a change of the marker order, the TODO patterns
or the scope. It also updates when indexing ends. The refresh button collects the list again and blames all files
again. TODO V works only while its tool window is visible. Changes while it is hidden cause one update when it
opens again.

### Stored settings

- The marker order and the Prio style apply to all projects. The IDE stores them in `todov.xml` in its configuration
  directory.
- The scope, the secondary sort, the visible columns, the formats and the navigation mode apply to one project. The IDE
  stores them in the workspace file of the project.

## Build from source

Gradle needs JDK 17 or newer to run. It downloads JDK 21 and the IDE that the plugin compiles against.

```bash
./gradlew buildPlugin
```

The plugin zip is in `build/distributions/`. Other tasks:

- `./gradlew test` runs the tests.
- `./gradlew runIde` starts an IDE with the plugin.
- `./gradlew verifyPlugin` checks the plugin against the recommended IDE versions. It downloads each IDE.

### Release

1. Set `version` in `build.gradle.kts` and the change notes in `src/main/resources/META-INF/plugin.xml`.
2. Commit, and tag the commit as `vX.Y.Z`.
3. Run `./gradlew buildPlugin verifyPlugin`.
4. Upload the zip to JetBrains Marketplace, or run `./gradlew publishPlugin` with a Marketplace token in the
   `PUBLISH_TOKEN` environment variable. The first upload must go through the Marketplace website.

## License

[MIT](LICENSE)
