# FMC Browser - NeoForge 1.21.1

FMC Browser is a fork of MCBrowser adapted for FutureMC. This is an experimental version and may contain bugs.

## Requirements

- Minecraft 1.21.1
- NeoForge 21.1.266
- Java 21
- Rinku NeoForge 3.0.4-1.21.1, installed on the client

Install `fmc-browser-1.0.0-neoforge-1.21.1.jar` and `rinku-neoforge-3.0.4-1.21.1.jar` in each client's `mods` directory. Neither mod should be installed on the server.

## Usage

- `/browser` or `/br` opens the browser.
- `/browser url <address>` opens an address in a new tab.
- `/browser close` closes the tabs held in memory.
- `/wiki` opens the Minecraft Wiki.

Browser windows appear over the game. Drag the title bar to move a window and the handle in the bottom-right corner to resize it. The `+` on the title bar opens another window; the `+` on the tab bar or `Ctrl+T` opens a tab in the active window. `Ctrl+Tab` opens the browser or cycles through open windows; this shortcut can be changed in Minecraft's controls. Use `Ctrl+Page Up/Down` or the mouse wheel over the tab bar to switch tabs. A tab's close button closes only that tab, while the window's close button closes its tabs. `Esc` closes the overlay while keeping the windows in memory.

Click and drag in the address bar to select text, or double-click to select a word. Press Enter or use the button on the right to navigate. The button next to the window's close button maximizes or restores it. When Chromium reports a network error on the main page, an error screen displays the code and offers a retry.

HTTP(S) links clicked in chat open in the last active tab; if there is none, a new window is created. Minecraft's link and confirmation settings are respected. The `External` button opens the current page in the system browser, which can help when a site does not support the embedded Chromium browser.

Client options are stored in `config/fmcbrowser-client.toml`; Cloth Config and Fabric API are not required. Downloads, cookie persistence, and opening external applications are disabled by default. Server messages can use the `open-prompt` insertion on links to display a confirmation.

## Screenshots

Browse the Minecraft Wiki without leaving the game:

![Minecraft Wiki open in FMC Browser](docs/screenshots/minecraft-wiki.png)

Open multiple tabs within the same window:

![Multiple browser tabs](docs/screenshots/browser-tabs.png)

Use the context menu to open or copy links and images:

![Browser context menu](docs/screenshots/context-menu.png)

Keep multiple browser windows open at the same time:

![Two browser windows open in Minecraft](docs/screenshots/multiple-windows.png)

## Building

The project includes its Rinku compilation dependencies. With Java 21 configured, run:

```powershell
./gradlew.bat build
```

The output is `build/libs/fmc-browser-1.0.0-neoforge-1.21.1.jar`. Rinku is not bundled in the final JAR and must be installed separately.

## Acknowledgements

Thanks to the people and projects whose work made FMC Browser possible:

| People or project | Contribution |
| --- | --- |
| MCBrowser contributors | The original browser mod on which this fork is based. |
| [Keksuccino](https://github.com/Keksuccino) and Rinku contributors | Rinku browser integration. |
| [NeoForged team](https://github.com/neoforged) | The NeoForge modding platform. |
| [Chromium contributors](https://www.chromium.org/Home/) | The Chromium browser engine. |
| [Chromium Embedded Framework contributors](https://github.com/chromiumembedded/cef) | The framework for embedding Chromium. |
| [Gerrit Halfmann](https://github.com/halfmage) | [Pixelarticons](https://github.com/halfmage/pixelarticons), used for browser icons. |

The included Pixelarticons license is available in `src/main/resources/assets/mcbrowser/textures/gui/pixelarticons/LICENSE.txt`.
