# Advanced NUC Runs

Client-side Fabric mod for Minecraft **26.2**. It marks Nucleus run waypoints as red boxes that show through walls, times your runs, and shows your run time, PB and average on screen.

Needs Fabric Loader, Fabric API and Java 25.

## Commands

Upper and lower case do not matter. Tab completion works.

| Command | What it does |
| --- | --- |
| `/anc` or `/anc Menu` | Opens the menu: turn the mod, the tracker and the GUI on or off, choose where they show, open the tracker and the GUI mover, and see the session history |
| `/anc Jungle Temple` or `/anc JT` | Sets 3 waypoints, offset from the block you stand in |
| `/anc Waypoints` or `/anc WP` | Sets 1 waypoint on the block you stand in |
| `/anc Clear all` | Removes every waypoint |
| `/anc Clear waypoint <number>` or `/anc Clear <number>` | Removes one waypoint by its number |
| `/anc Timer start` | Starts the clock by hand, or restarts the current run |
| `/anc Timer reset` | Stops and clears the clock. The next finish starts it again |
| `/anc GUI` | Opens a screen where you move, resize and hide the on-screen boxes. `/anc Timer move` opens the same screen |
| `/anc Tracker` | Opens the profit tracker screen: every drop and the run count (editable) plus the tracker settings |
| `/anc Session reset` | Saves the session tracker to the history and starts it again from zero (same as its Reset button) |
| `/anc Goal 10000 3300` | Sets a goal of 10000 runs and tells the mod you have 3300 runs now. `/anc Goal 20000` adds another goal, `/anc Goal clear` removes them (`/anc Goal clear 10000` removes one) |
| `/anc Goal 10000 3300` | Sets a goal of 10000 runs and tells the mod you have 3300 runs now. `/anc Goal 20000` adds another goal, `/anc Goal clear` removes them (`/anc Goal clear 10000` removes one) |
| `/anc Goal 10000 3300` | Sets a goal of 10000 runs and tells the mod you have 3300 runs now. `/anc Goal 20000` adds another goal, `/anc Goal clear` removes them (`/anc Goal clear 10000` removes one) |
| `/anc Goal 10000 3300` | Sets a goal of 10000 runs and tells the mod you have 3300 runs now. `/anc Goal 20000` adds another goal, `/anc Goal clear` removes them (`/anc Goal clear 10000` removes one) |
| `/anc Run <time>` | Test command: acts as if you just finished a run of that length. Example: `/anc Run 2 min` or `/anc Run 1 min 30 sec` |
| `/anc Stats reset` | Clears your saved PB and this session's average |

### Jungle Temple offsets

From the block you are standing in (X, Y, Z):

| Waypoint | X | Y | Z |
| --- | --- | --- | --- |
| 1 | +4 | +10 | +65 |
| 2 | +29 | -32 | +65 |
| 3 | +29 | -32 | +48 |

Standing at `100 0 200` gives `104 10 265`, `129 -32 265` and `129 -32 248`.

### Run timer

- Runs are timed back to back: each run is measured from the last finish to the next finish.
- A finish is the **CRYSTAL NUCLEUS LOOT BUNDLE** message in chat. The mod prints `Run finished in 3:42.18` and starts timing the next run at that same moment.
- The very first finish has nothing before it to measure from, so it only starts the clock (`Timer started...`). You can also start the clock by hand with `/anc Timer start`.

### On-screen boxes

Times on screen are shown as minutes and seconds, like `1min 22sec`.

| Box | What it shows |
| --- | --- |
| Timer | The current run counting up. `Timer --` while the clock is not running |
| Run Time | Pops up for 5 seconds after each run with how long it took. If the run is a new PB it says `PB` instead of `Run Time` |
| PB | Your fastest run. `PB --` until you have one |
| Average | The average of all runs finished this session. `Average --` until you finish one |

- A run is a new PB if it is your first run, or strictly faster than your PB. Equal does not count.
- The PB is saved when you close the game. The average starts again every session.
- `/anc GUI` opens the move screen: drag a box with the left mouse button, scroll the mouse wheel over a box to make it bigger (scroll up) or smaller (scroll down), right-click a box to hide or show it, and press Esc to save. Each box has its own size. Hidden boxes are grey with a red frame on that screen. The Run Time box shows a sample on that screen so you can place it.
- The Run Time / PB popup is centered on its spot, so the text stays lined up in the middle when it changes between `Run Time` and `PB` or the time gets longer or shorter.
- Positions, sizes, hidden boxes and the PB are saved in `config/advanced_nuc_runs.properties`.
- To try it without doing a run, use `/anc Run 2 min`. Test runs count as real runs for the PB and average, so use `/anc Stats reset` to clear them afterwards. A test run does not touch the Timer box.

### Crystal Nucleus Profit Tracker

A panel (box `Tracker` in `/anc GUI`) that counts every drop from the loot bundle in chat, including drops the mod has never seen before.

- Shows the best drops by value as `1X Name value` (3 by default, 3 to 20 in the tracker screen), then `Cost`, `Profit`, `Profit Per Run`, `Runs` and `Timer`.
- Item names are blue, Jaderald is purple and Jade Dye is green.
- Profit = value of all drops - runs x (Precursor Apparatus + Goblin Egg + Jungle Key).
- Prices come from the game: the Bazaar (sell offer by default, or instant sell) and the lowest BIN for everything else. They refresh every 5 minutes, and with `Refresh prices` in the tracker screen.
- The last row has two buttons you can click, also while the chat is open: `Total` / `Session` switches between everything ever tracked and this game session, and `Pause` / `Resume` stops the timer. The timer also pauses by itself after 5 minutes without a run.
- `/anc Tracker` opens the tracker screen. Scroll the list of drops. Click a number to type a new one, or use `+` and `-` (Shift = 10, Ctrl = 100). Settings: Pity, price mode, rows on screen, view, timer pause, refresh prices, reset session, reset everything.
- Saved in `config/advanced_nuc_runs_tracker.properties`.

- Prices that were found once are kept: if a list is down, or one Auction House scan misses an item (Divan's Alloy and Quick Claw are only priced from the Auction House), the last price stays on screen instead of turning into `?`. They are saved, so they are also there right after the game starts.

### Session tracker

A second panel (box `Session` in `/anc GUI`) that looks like the Crystal Nucleus Profit Tracker, but its last row says `Session` and has a `Reset` button next to `Pause`. It counts the same drops and runs, but only since you last reset it, and it keeps its numbers between game starts. Use it for "how much did I make today" or "in these 100 runs".

- Click `Reset` (also works while the chat is open) or use `/anc Session reset`. The numbers are saved to the history first, then the panel starts again from zero. An empty session is not saved.
- The history is in the menu, tab `History`: every reset with its date and runs. Click one to see `In these 225 runs you got:` with every drop, the cost, profit, profit per run, runs and timer, valued with the prices at the moment of the reset. `Delete this entry` removes one.
- It uses the same price mode and rows setting as the normal tracker.
- Saved in `config/advanced_nuc_runs_session.properties` and `config/advanced_nuc_runs_history.properties`.

### Last Alloy, Quick Claw and Jade Dye

When Divan's Alloy, a Quick Claw or a Jade Dye drops, the chat says how many runs ago the one before it dropped, for example `Last Alloy: 552 runs ago`. The first one the mod sees says `Alloy: first one tracked`. The mod has its own run counter for this, so editing the run count in the tracker screen does not change it.

### Tools Tracker (Scavenged tools + chest finder)

Off by default. Turn it on in `/anc` > `Tracker` > `Tools Tracker`. No commands needed.

- **Box:** total Chests and Sets, Chests/h, Sets/h and a timer. A set is counted the moment all four Scavenged tools (Lapis Sword, Golden Hammer, Diamond Axe, Emerald Hammer) are in your inventory at once.
- **Timer:** starts when you open your first chest in the Crystal Hollows. Click `Pause` / `Resume` or `Reset` on the box (works with chat open). It stops by itself after 15 minutes without a chest or find, and that break is not counted.
- **Chest finder:** hold the Metal Detector. The mod reads the `TREASURE: 7.3m` distance and works out the chest after every reading (no standing still), then draws a gold box, a label and a line to it, through walls. Walk up to a Keeper once per game so it knows where the Mines are. If several spots still fit, the best gets the line and the others are outlined as `maybe`. Opening the chest clears it for the next one.


### Etherwarp route

Plans a staircase of etherwarps (61 blocks along, then a pillar 3 blocks tall including the block you land on, so the top is 2 higher; the top is where the next warp starts) and draws a red box on every block you stand on.

- `/anc Etherwarp Start`: the start is where you stand. `/anc Etherwarp Start 72` changes only its height.
- `/anc Etherwarp End`: the end is where you stand, or `/anc Etherwarp End <x> <y> <z>` for coordinates (the start is then where you stand, if you set none). The route goes straight, or with one 90 degree turn when X and Z both differ.
- End Y must be Start Y + 2 per warp. If the route is short for that height, the warps are made shorter (for example 40 blocks each) so it fits. Every warp is also checked for gemstones in the way (glass, you cannot warp through it, and cannot mine it out like stone): they get an orange box. The mod then plans the route around them by itself (bending and shortening the warps, same number of warps). If that is not possible with that many warps, a window tells you how many more warps it needs and offers the Start Y for it. Stone and other blocks are ignored, you mine them out. A warp needs a clear line from your eyes to the landing block, 2 free blocks above the landing block and 2 free blocks above where you stand, and all of that is checked. For blocks that grow back, look at one and use `/anc Etherwarp Avoid` (or `/anc` > Etherwarp > Add looked-at): all blocks of that type are then avoided like glass. Only loaded blocks can be checked, so far away warps are checked again as you get closer. If it cannot fit, a window opens that says why, and one click on **Change Start Y to ...** fixes it.
- `/anc Etherwarp Clear` removes it. The Jungle Temple waypoints are unchanged.

### Goals

Type `/anc Goal 10000 3300` (goal, then your runs right now). The mod adds every run you finish and shows a box (`Goals` in the menu):

```
Goal 10k
Left: 6700 runs
Time: 223h 30min
```

The time is the runs left times your average run time this session (`--` until you finished a run). Add more goals with `/anc Goal 20000`; `/anc Goal clear` removes all, `/anc Goal clear 10000` one. `10k` also works.

### Menu

`/anc` opens the menu. Tabs on the left, the settings of the open tab on the right.

| Tab | Settings |
| --- | --- |
| General | `Mod` on/off (off turns off the boxes, the tracker, waypoints and the timer; only `/anc` still works). `Show tracker and GUI`: `Always` or `Crystal Hollows only` (read from the `Area:` line of the tab list) |
| Tracker | `Tracker` on/off (off: nothing is counted and the panels and the RNG meter are hidden). Show or hide the Total panel and the Session panel. `Open Tracker` |
| GUI | `GUI` on/off (the Timer, Run Time, PB and Average boxes). `Change GUI` opens the screen where you move, resize and hide the boxes |
| Goals | Shows or hides the goals box |
| History | The reset sessions, see above. `Reset session now` |

The switches are saved in `config/advanced_nuc_runs.properties`.

### RNG meter

A box (`Meter` in `/anc GUI`) showing the selected drop's icon and its progress, for example `320.3k/1m`.

- Open the in-game `Crystal Nucleus RNG Meter` menu once: the mod copies your stored XP and the selected drop from it. The icon is copied from the menu too, so open it once after each game start.
- After that every run adds 1,000 XP (1,100 with Pity on in the tracker screen), and the XP goes back to 0 when the selected drop drops.
- Nothing is shown until the menu has been opened once.

### Notes

- Coordinates are rounded down to the block you are in (100.7 counts as 100).
- Each waypoint shows its number and distance. Numbers are the lowest free one, and clearing one waypoint does not renumber the rest.
- Running `/anc JT` again replaces the earlier Jungle Temple waypoints. It does not touch the timer. Waypoints made with `/anc WP` stay.
- Waypoints are not saved. They are gone when you close the game.

## Building

```
./gradlew build
```

The mod jar is in `build/libs/`. GitHub Actions builds it on every push (see the Actions tab).
