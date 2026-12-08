# Robo Rankings For FTC

A desktop analytics dashboard for *FIRST*® Tech Challenge (FTC) that computes **schedule- and partner-adjusted ratings** (`eAOC`, `eADC`, and `eANC`) across global leaderboards, regional rankings, and individual events.

---

## Features

* **Global & Regional Leaderboards:** Aggregates played qualification and playoff matches across an entire season and solves ratings globally, with instant filtering by **Country**, **Region** (e.g., `USMN`, `USTX`, `USCA`), **Minimum Matches**, and **Team # / Name**.
* **Event & Team Lookup:** Inspect live team standings at any single event (with optional 15-second auto-refresh during live competitions) or look up a team's full season event history.
* **Automatic Updates:** Checks GitHub Releases on startup and automatically downloads, installs, and relaunches when a new version is published.

---

## How `eAOC`, `eADC`, and `eANC` Are Calculated

Standard OPR splits unexpected match points equally (50/50) between alliance partners and ignores opponent difficulty. **Robo Rankings** uses an iterative sparse least-squares solver (`RatingEngine`) that improves on standard OPR in three ways:

1. **Opponent Strength Adjustment:** Adjusts each alliance's match score based on the opposing alliance's defensive (`eADC`) and offensive (`eAOC`) ratings relative to the event/season average, so teams facing tougher schedules aren't penalized.
2. **Proportional Partner Credit Sharing:** Iteratively weights each robot's share of alliance output based on expected offensive and defensive contribution, preventing weaker partners from inflating or deflating an elite robot's rating on uneven alliances, and giving offensive- focused partners more credit for offense, while giving defense-focused partners more credit for defense.
3. **Full Competition Coverage:** Includes both **Qualification** and **Playoff** matches while automatically excluding surrogates and sitting-out 3rd alliance partners (`NotOnField`).

* **`eAOC` (Estimated Average Offensive Contribution):** Expected non-penalty points contributed per match against an average defense.
* **`eADC` (Estimated Average Defensive Contribution):** Expected non-penalty points allowed per match against an average offense *(lower is stronger)*.
* **`eANC` (Estimated Average Net Contribution):** Net expected point differential per match (`eAOC - eADC`).

---

## Installation (macOS)

1. Go to the [**Releases**](https://github.com/CometTiger/ftc-analytics) page and download **`Robo-Rankings-macOS.zip`** from the latest release.
2. Double-click **`Robo-Rankings-macOS.zip`** to extract **`Robo Rankings.app`**, then move it to your **Applications** or **Downloads** folder.
3. **First-time launch:** Because the app is independently packaged outside the Mac App Store, macOS Gatekeeper may block the first double-click. To open it:
   * **Right-click** (or Control-click) **`Robo Rankings.app`** and select **Open**, then click **Open** in the confirmation dialog *(only required once)*.

---

## Building from Source

### Prerequisites
* **Java 21+** (JDK with `jpackage` included)
* **Apache Maven 3.6+**

### Run in Development Mode
```bash
mvn clean javafx:run
```

### Build Standalone JAR
```bash
mvn clean package -DskipTests
```
The shaded executable JAR will be generated at `target/stats-dashboard-1.0-SNAPSHOT.jar`.

---

## Data Attribution & Disclaimer

* Match, team, and event data is provided via the [**FTCScout API**](https://ftcscout.org), powered by official event data from *FIRST*®.
* **Robo Rankings For FTC** is an independent, non-commercial community analytics tool and is not officially affiliated with *FIRST* or FTCScout.
