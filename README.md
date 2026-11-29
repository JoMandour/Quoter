# Quoter

a local desktop commonplace book built with **JavaFX** and **SQLite**. Return to one quote a day, jot a private reflection, search and edit your library, and press shareable typography cards in diffrent type of interfaces.

## Features

- **Today**:
  - Surfaces one stable quote per day across restarts
  - Private reflection box with debounced autosave and earlier-note recall when a quote returns
  - **Keep** / **Rest** resurfacing decisions with an invisible spaced-return ladder and a gentle, non-punitive day streak
  - Honest empty state with an explicit **Load starter quotes** button (no silent seeding)
- **Library**:
  - Live search and category filtering across quotes, books, authors, and categories
  - Edit or delete quotes, or send any quote straight to the Card Press
- **Card Press**:
  - 5 presets (*Paper & Ink*, *Broadsheet*, *Midnight*, *Typewriter*, *Modern*), 3 layouts (*Centered*, *Editorial*, *Big mark*), and 4 aspect ratios (`1080×1350`, `1080×1080`, `1080×1920`, `1600×900`)
  - 1× and 2× high-resolution PNG export using bundled OFL fonts (`IBM Plex Serif`, `Old Standard TT`, `Courier Prime`, `Lato`) so cards render identically across machines
  - Remembers your last preset, layout, size, scale, and export folder; cards include only the quote and attribution, never private reflections
- **Tools**:
  - Optional daily system-tray reminder
  - Print quote sheet (kept quotes or full library)
  - Markdown export (grouped by category, including private reflections)
  - Full JSON backup and atomic restore

## Requirements

- **JDK 27** (the project targets Java 27)
- **Maven 3.9+**

Check your setup:

```powershell
mvn -v
```

`mvn -v` should report Java 27.

## Run the app

```powershell
mvn javafx:run
```

## Build and test

```powershell
mvn clean package   # compile, run tests, build the JAR
mvn test            # run the unit tests only
```

The executable JAR is written to `target/quotes-library-1.0-SNAPSHOT.jar`.

## Project structure

```
src/
├── main/
│   ├── java/com/quoter/
│   │   ├── Launcher.java          # JVM entry point (non-JavaFX launcher)
│   │   ├── QuoterApp.java         # JavaFX application, fonts, tray, window setup
│   │   ├── AppContext.java        # shared DAOs and services for FXML controllers
│   │   ├── card/                  # CardSpec, presets, layouts, sizes, CardRenderer, PngWriter
│   │   ├── dao/                   # SQLite DAOs (quotes, review_state, daily_log, settings, backup)
│   │   ├── db/                    # Database connections, transactions, SchemaMigrator (user_version)
│   │   ├── fonts/                 # BundledFonts loader for embedded OFL TTFs
│   │   ├── model/                 # immutable records (Quote, ReviewState, DailyEntry, LibrarySnapshot)
│   │   ├── service/               # ReviewService, Ladder, TodayPicker, Streaks, BackupService, MarkdownExporter
│   │   ├── ui/                    # FXML controllers, TrayReminder, PrintSheet, Dialogs
│   │   └── util/                  # minimal Json reader/writer
│   └── resources/                 # FXML views, styles.css, fonts/, starter_quotes.tsv, icons
└── test/java/com/quoter/          # JUnit 5 tests (DAO, migrations, ReviewService, backup/export, cards/shell)
```

## Database & Migrations

The app stores quotes, review state, daily reflections, and preferences in:

```
%USERPROFILE%\.quoter\Quotes.db
```

Schema upgrades are managed via SQLite `PRAGMA user_version` (`SchemaMigrator`). Before upgrading an existing database, Quoter writes a `.v<N>.bak` copy alongside the database file so older data is preserved. Legacy `Bookshelf` tables are also migrated automatically into `quotes`.

## Build a Windows installer

`jpackage` ships with the JDK, not the Java runtime, so a full JDK is required.

```powershell
$env:JAVA_HOME = 'C:\Path\To\jdk-27'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
jpackage --version
```

Rebuild the JAR, copy it and its dependencies into the jpackage input folder,
then create the installer:

```powershell
mvn clean package
New-Item -ItemType Directory -Force target\jpackage-input\libs | Out-Null
Copy-Item -Force target\quotes-library-1.0-SNAPSHOT.jar target\jpackage-input\
Copy-Item -Force target\libs\*.jar target\jpackage-input\libs\
jpackage --type exe --name Quoter --app-version 1.0.2 --vendor "JoMandour" `
  --icon src\main\resources\icon.ico --input target\jpackage-input `
  --main-jar quotes-library-1.0-SNAPSHOT.jar --main-class com.quoter.Launcher `
  --java-options "--enable-native-access=ALL-UNNAMED,javafx.graphics" `
  --dest target\dist --win-dir-chooser --win-menu --win-shortcut
```

`Quoter-1.1.2.exe` is the installer. After installing, launch **Quoter** from the
Start menu or desktop shortcut.

The app window uses `src\main\resources\icon.png`; the installer and Windows app
launcher use `src\main\resources\icon.ico`.
