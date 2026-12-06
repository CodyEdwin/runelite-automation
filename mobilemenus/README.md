# Mobile Menus

Makes RuneLite's right-click / context menu larger and touch-friendly, in the same spirit as the
mobile client.

The native context menu is drawn by the game client at a fixed 15 px row height and cannot be
resized through the normal RuneLite API. This plugin therefore draws a scaled replacement menu on
top of the native one and maps clicks back to the exact native menu row, so all RuneLite and
Plugin Hub menu entries continue to work.

## Configuration

| Option | Default | Description |
| --- | --- | --- |
| Menu scale (%) | 120 | Overall size of the replacement menu. 100 = native size, 250 = 2.5×. |
| Background opacity | 248 | Opacity of the replacement menu background. |
| Show header | on | Draw the `Choose Option` header. |
| Highlight hovered row | on | Highlight the row under the pointer. |
| Close after selecting | on | Click the corresponding native row after a selection, so the client closes the menu and fires its normal click pipeline. |

## Build

```bash
JAVA_HOME=/opt/temurin-17 PATH=/opt/temurin-17/bin:$PATH \
  ./gradlew --no-daemon :mobilemenus:jar
```

The jar is `mobilemenus/build/libs/mobilemenus.jar`.

## Notes / current limitations

- The plugin covers the native menu and draws the replacement above it (`ALWAYS_ON_TOP`).
- Entries with a submenu (for example some `Use` actions) currently show a `>` marker. Expanding
  those submenus inside the replacement menu is the next step; the root menu itself is complete.
- If a selected entry is outside the native menu's visible rows (very long scrollable menus), the
  plugin falls back to `Client.menuAction` instead of clicking a native row.
- The scaling is purely visual/touch sizing; menu contents, ordering, and plugin callbacks are
  unchanged.
