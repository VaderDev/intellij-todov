# TODO V

TODO V is an IntelliJ Platform plugin in Kotlin for CLion 2025.1 and newer. Its tool window lists TODO items and Git
conflict blocks in one flat list. The list sorts by a configurable marker order, then by a secondary sort.

## Terms

- **Marker**: one entry of the marker order (`MarkerSpec`). It is a TODO pattern literal such as `TODO P1`, or the
  Git conflict type.
- **Marker order**: the list in Settings > Tools > TODO V. The position of a marker is the primary sort key.
- **Entry**: one row of the list (`TodoEntry`). Its text has the marker stripped: `TODO P1: fix x` -> `fix x`.
- **Secondary sort**: the order of the entries inside one marker (`SecondarySort`).
- **Conflict block**: a Git conflict, found by its `<<<<<<<` line.
- **Last change**: the last VCS change of a line, from blame (`LineChange`): time, author, revision and message.
- **Count bar**: the lower part of the left bar, under the view toggles: the number of entries per marker and the total (`MarkerCountBar`).
- **Marker filter**: the markers that the list shows (`MarkerFilter`), all when it is empty. A click on a count shows
  only its marker. Ctrl+click adds or removes it. Shift+click shows the range from the last clicked marker,
  Ctrl+Shift+click adds it. The context menu also sets it. It is not stored. With two or more markers, the Prio column
  header shows the number of listed entries.

## Layout

All code is under `src/main/kotlin/todov/`.

| Package | Contents |
|---|---|
| `model` | Shared data types. |
| `core` | `TodoCollector` (TODO index and conflict search), `TodoSorter`, `ConflictFileIndex`, marker matching. |
| `settings` | `TodoVSettings` (application-level marker order) and the settings page. |
| `ui` | Tool window, table columns, toolbar actions, `TodoListService` (refresh and sort). |
| `vcs` | `LineChangeService`: blame per file, cached, with line mapping for uncommitted edits. |

## Build

The user builds on the Windows host in the same checkout, with the default directories: `build/`, `.gradle/`,
`.kotlin/` and `.intellijPlatform/`. A second OS that shares them breaks the host build, because of absolute paths,
locks and the configuration cache.

- In the Linux container, MUST build with `scripts/sandbox-gradlew.sh`. MUST NOT run `./gradlew` directly. The script
  keeps all build state in `$TMPDIR/todov-build` (default `/tmp/todov-build`).
- Build and test: `scripts/sandbox-gradlew.sh buildPlugin test --console=plain`.
- The plugin zip is in `/tmp/todov-build/build/distributions/`.
- MUST NOT create or delete the default directories in the checkout. They belong to the host build.

## Platform constraints

- The build compiles against IntelliJ IDEA Community 2025.1 (`sinceBuild` 251). The plugin depends only on the
  platform and VCS modules, so it runs in CLion.
- Kotlin `apiVersion` and `languageVersion` are 2.1, because 2025.1 bundles Kotlin 2.1. Do not use newer standard
  library API. The warning "Language version 2.1 is deprecated" is expected.
- Use public platform API. Check new calls for `@ApiStatus.Internal` and `@ApiStatus.Experimental`.
- `buildSearchableOptions` is off. It starts a full IDE, which fails in the container.

## Tests

- The container has no fonts. Do not open an editor (`myFixture.configureByText`) or create a `JTable` in a test.
  Use `myFixture.addFileToProject`.
- Because of this, the tool window and the settings page are not tested by any test. Check UI changes in a real CLion.
- Run `TodoCollector.collect` on a pooled thread in tests, as the tool window does.

## Design rules

- `TodoSorter` calls `lineChange` only for the last change sorts, because a call can start a VCS blame.
- The settings always hold exactly one CONFLICT marker. `TodoVSettings.normalize` enforces it.
- Increment `ConflictFileIndex.getVersion` when its indexer changes, so the IDE rebuilds the index.

## Git

- MUST NOT add `Co-Authored-By` or any other attribution line to commit messages.
