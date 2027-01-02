# Floating Widget

A small floating button overlay. Tap it to expand a panel of quick-access controls. The user chooses which controls appear.

Key files: the widget module's service and panel presenter, and the settings screen.

## Mechanism

- Same overlay mechanism as the joystick ([joystick.md](joystick.md)). It is a separate service, toggled independently of the joystick.
- It starts automatically when spoofing starts, provided the overlay permission is granted. There is no separate start button.
- Enabled features are a set. Display order is a separate list. See "Configurability".

### Pause

The widget panel can carry a Pause button (Start while parked). It is off by default; Settings → Menus turns it on.

**Pause** parks mock location: spoofing stops, and the joystick and any route, walk or roam stop with it. The widget stays on screen and its controls fade until Start. Start resumes at the last location. A teleport also resumes it unless "Resume spoofing on teleport" is off; see [click-to-move.md](click-to-move.md).

The widget has no Stop button. Stopping spoofing from the app or the notification removes the widget.

Pause is not the same as the paused state of a route. A paused route keeps pushing a frozen fix. A parked widget removes the mock provider altogether, so the app does not look like it is still spoofing.

Why the service stays alive while parked: the foreground notification requires the service to keep running, and a restart must not resume spoofing unasked. A stored flag keeps a restart parked. Full stop always clears that flag, even if the service is already parked, because the state would not emit again.

## Hiding the overlay

A setting hides the widget entirely. The joystick and the accessibility-based features are unaffected. The setting takes effect immediately during a session. Turning it on removes the overlay, and turning it off restores it, without waiting for the next start. While `JoystickStyle.CLASSIC_COMPACT` is active, the widget hosts the joystick itself, so the toggle is disabled in settings and the service keeps the overlay visible to avoid stranding the user with no joystick.

## Configurability

The widget panel and the map's button column show the same set of features. Each feature declares which surfaces it can appear on, widget or map or both.

- One shared display order keeps the two surfaces consistent. The user can enable features differently per surface, but not reorder them differently.
- New features are added to existing installs once, through a merge against the defaults each version saw. Turning a default off in settings sticks; the merge never turns it back on.

Speed cycle writes the global active speed profile. Starting a route or a roam first switches to that session's profile. Later changes win for the rest of the session and are not written back into the route's pin or the roaming defaults.

## Share and picker

- The map's share action copies coordinates or shares a link. The link path closes the overlay first, so the system share sheet is not covered.
- The favorites and routes pickers have a search field. It is hidden until the user opens it, and it clears when the picker closes, so each reopen starts unfiltered.
- Overlay panels that take text input must be focusable, or the keyboard never appears. The compact icon column must not be focusable, or it steals focus from the app underneath.
- Sharing from a picker closes the overlay first, for the same reason as the map share action.

## Paste overlay

The paste sheet is a bottom sheet, not a full-screen dimmer, so taps above it reach the app underneath. The user can copy from Maps while the sheet is open.

- It can shrink to a bar, so the user can switch apps and copy. Shrinking makes the window non-focusable so the other app can take focus. The form stays alive while shrunk, so typed text is kept.
- Clipboard paste appends a line, as on the other paste surfaces.
- Capture is its own opt-in widget button that opens the Capture screen. A long-press on the paste button once did this; nobody could discover it.

Teleporting from the paste sheet is a plain position jump and does not call the routing service. Walking via roads does, and can fall back to a straight walk when routing is unavailable. A teleport during spoofing aborts any road-following start that is still pending, so a late result cannot undo the jump.

## Appearance

Overlay panels follow the app's theme setting. Their icons are tinted for legibility over other apps, because the icon column is drawn on top of whatever app is running. Colour states follow one rule across the app: grey when idle, green when moving, orange when paused. Green also marks an "on" state. Disabled controls fade, so they stay visible without looking active.

## Route controls across surfaces

Pause, resume and stop for a route are implemented on three surfaces: the main map, the widget panel and the floating map. Each keeps its own expanded or collapsed state. A change on one surface does not affect the others.

- The widget's route icon is active only for route replay and walk-to. The roaming icon is active only for roaming. Roaming never lights the route icon.
- The route icon is grey when idle, green while moving, and orange while paused.
- A `current / total` progress chip sits at the bottom of the icon column while a route plays. It uses the same progress source as the main map ([routes.md](routes.md)).

## Expanded controls and touch

The compact overlay is sized to its content. A transparent area around the icon column still takes touches, which would block the app underneath. Extra controls that open beside an icon are drawn in a separate child window attached to the overlay, sized to the buttons. This keeps the taps around them passing through.

The side popups stay attached to the parent when the widget is dragged. They flip to the left when the widget is near the right edge of the screen.

## Floating map

The floating map is a map view inside an overlay window ([map.md](map.md), [map-tiles.md](map-tiles.md)). Rules that cannot be changed without breaking it:

- It renders in texture mode. The default surface view punches a transparent hole, so the map shows no streets over the game.
- It opens compact by default, so taps outside its window reach the game. A Menus switch opens it in full screen instead, for users who come to the map to look around and not to keep playing. Expand switches the same window to a larger layout without recreating the map.
- North lock starts on: bearing is held at zero and rotation gestures are disabled, while panning still works. Unlocking restores the normal gestures and does not force a saved bearing. Hiding the north lock button therefore leaves the map locked north.
- The share and north lock buttons have their own Menus switches, not `AppFeature` entries: the main map has neither button, so a map checkbox would be wrong there.
- A drag on the resize button beside the close button resizes the compact window at once. The window's left and bottom edges stay fixed and the top-right corner follows the finger. The gesture reads raw screen coordinates (`floatingMapResizeGesture`): the button sits on the moving corner, so local deltas would under-count. The expand button is a plain button that toggles expanded.
- Size and position persist in DataStore (`FloatingMapRect`) and are clamped on every read and after rotation. Leaving a fullscreen that the user asked for resets the window to the app default and clears the stored value. When the switch opened the map in fullscreen, the first shrink keeps the stored value (`FloatingMapSize`), or the user would lose their window size on every use. The rect is device-specific pixels, so it is not part of export or import.
- The icon column scrolls when the window is too short. The move, expand and close controls sit outside the scroll area so they stay reachable at the minimum size.
- Draw line mode works here too, through the same layer as the main map ([draw-line.md](draw-line.md)). Its state is local to the composable, so closing the window ends it.
- Its centre button follows the spoofed position while spoofing. When idle, it falls back to the last point the map camera was moved to.

### Route controls on the floating map

The floating map's button column shows a route button when the routes feature is enabled on the map, or when a route is playing. Favorites, roaming, search, paste, draw line and Group Sync follow the same map toggles, so one setting governs both maps. Roaming stays shown while a roam runs, so it can be stopped.

- Tapping it while a route plays expands Pause/Resume and Stop beside it.
- Tapping it while idle opens the routes picker.
- Its expanded state lives in the presenter, not in the map's composable. The map view is recreated on every open, so composable state would reset, leaving the controls unreachable mid-route.

### Feature gates

Paste coordinates is off by default and must be enabled in settings. Roaming is on by default on the widget. Capture is on by default on the map. Each has its own merge rule for existing installs, so a feature is added once and never silently re-enabled.

Group Sync is off by default on both surfaces, because most users are in no group. It opens the app's Group Sync screen, not a panel over the game: joining needs the camera for the QR code and the keyboard for the group code.

Roaming on the widget: a tap while idle opens the roaming panel. A tap while roaming expands pause and stop. A playing route blocks a roam start, and the roam icon fades when that is the case. Generate in the panel shows the path on a read-only map, and Start walks that path.

The joystick toggle shows or hides the stick on its own. It does not need the stick to be locked. The lock button toggles locking. Moving the stick pauses the walk, route or roam, and releasing it leaves that paused until the user resumes.

## Altitude override button

An optional button in the widget panel opens an inline numeric field with the current altitude. Confirming it sets a base altitude that overrides the default and any real-elevation lookup. The override applies at once. Setting it suspends the periodic elevation lookup until the user resets it in settings ([mock-location.md](mock-location.md)).

The panel's overlay window is non-focusable by design, so it never takes focus from the app underneath. The altitude field is the one exception: while it is open, the window becomes focusable, so the keyboard can appear. It goes back to non-focusable when the field closes.

## Pause button

It is a panel section, not an `AppFeature`, because the shared feature list also feeds the floating map's button column and the button must not show there.

It is the only control that stays enabled while parked. The others fade. Pause becomes Start, the way back, so a faded button would strand the user. For the same reason Start stays shown while parked even if the setting is turned off.

A long-press popup on the round button once offered the same park. It was removed because a hidden gesture and a setting duplicated one path.

## Debug stats

An optional block in the expanded panel shows live position, speed, altitude, accuracy, bearing and tick rate. It is for diagnosis, so it reads the same tick as the mock location loop.

- Tick rate is measured from the time between ticks, not assumed, so a stalled loop shows up.
- Bearing shows a dash until the first movement. A made-up zero would look like a real heading.
- It also carries the last reconnect check result, in memory only. See [bluetooth-reconnect-tap.md](bluetooth-reconnect-tap.md).
- The readout is drawn in its own child window. Drawn inline, it widened the overlay's touch area and blocked taps on the map beside the icons.

## Completion badge

A red dot on the widget button marks a route, walk or roam that ended on its own. It is cleared when the user expands the panel. It does not appear when the user stopped the session.

## Anti-patterns to avoid

- Do not keep panel state that must survive a reopen in composable `remember`. Each open builds a fresh composable tree, so the state resets. Hold it in the presenter or service as a flow.
- Do not make the compact overlay focusable. It would steal keyboard focus from the game.
- Do not draw an extra control in the same window as the icon column. The window's touch area grows to cover the whole row, and taps on the game beside it are lost.

## Edge cases

- No features enabled: show a placeholder, not an empty panel.
- The panel is clamped inside the safe area (excluding status bar, display cutout, and navigation bar insets), and re-clamped on rotation and whenever the overlay resizes (for example when the active route strip appears, the scale changes, or Classic compact minimizes/restores).

## Remembered size and position

The widget starts the way it was left: compact, minimized or bubble, and at the same spot (`WidgetPlacement`). The position applies to both overlay styles, because both use the same window.

- The overlay draws nothing until the stored placement is read. Drawing the defaults first would flash the full overlay, with a live stick, over the game.
- The stored position is where the user wants the overlay. A position the app clamped, after a rotation or a size change, is not stored, so the overlay returns to its place when the cause goes away.
- An open menu is stored as the compact overlay.
- Switching to the standard style resets the size to compact. A user who picks Classic compact in settings expects to see the joystick.
- Positions are pixels of this device, so they are not part of export or import.

## Resizing without a jump

Minimizing, expanding and the route strip all resize the window. The user must see one step, not a resize and then a move.

- Classic compact is anchored to the joystick, not to the window corner (`WidgetWindowState`). Bars of different widths and the strip on top would otherwise push the stick away from the thumb. The stored position is the joystick's too, so a restart while a strip shows does not shift it.
- Near a screen edge the larger overlay does not fit around the joystick, so the window moves inward. It moves back when the overlay shrinks.
- Android slides a moved window to its new place by default. `OverlayService` turns that off for every overlay.
- The new size and the new place must reach the window manager in one request. In two requests a frame shows one without the other. The size is normally known only inside the layout pass, which is too late, so the widget measures itself right after recomposition (`settleWindow`).

## Classic compact overlay

When `JoystickStyle.CLASSIC_COMPACT` is selected in Settings → Menus, `FloatingWidgetService` replaces the side icon column with a transparent compact overlay (`ClassicCompactOverlay`) and suppresses the standalone joystick window:

- The top bar holds 3 centered shortcuts (Map, Routes, Favorites). Group Sync joins them when it is enabled, not the overflow, because the point of the shortcut is one tap. An overflow button appears beside them only when other opt-in extras (Paste, Capture, Tap to Walk, Altitude override, or Pause spoofing) are enabled, tracked by `ClassicCompactMode`.
- While a route, walk-to, or roam is active, the strip above the top bar shows Stop, the progress pill, and Pause/Resume. When `showRouteJumpButtons` is on and `hideTeleportFeatures` is off during route replay, the strip stacks Previous/Next waypoint buttons beside the counter above Stop and Pause/Resume so the card does not widen. While walking to a route's first stop before the replay engine starts emitting ticks, the stop counter falls back to `1/total` from the active route or trace so the counter is visible right away.
- The center embeds `JoystickView` with its native 6-dot corner drag grip (`onDragHandleDown`/`onDragHandleMoved` read raw screen coordinates so dragging tracks the finger 1:1) and a matching bottom-right minimize button. The grip and the corner buttons are as large as the bar buttons and sit fully outside the ring, in both modes. Smaller buttons on the rim were rejected: a tap that slipped onto the ring steered the stick and paused the route. The cost is a taller overlay. While parked, a Resume control sits at the center of the faded pad so the user is never stranded.
- Lock placement is configurable (`ClassicCompactLockPosition`): on the bottom bar (`BOTTOM_BAR`, default), at the top right of the joystick circle (`JOYSTICK_CORNER`), or integrated into the center knob (`JOYSTICK_CENTER`, where a quick tap below touch slop toggles lock while dragging steers). Moving Lock off the bottom bar shows the active speed readout (`km/h` or `mph`) centered between the Walk/Slow Walk and Bike/Drive dual buttons.
- Tapping the minimize button switches `ClassicCompactMode` to `MINIMIZED`, keeping the transparent circular joystick (with its 6-dot move grip, Lock control, and Restore corner button) and hiding the bottom bar and extra shortcuts so only Map, a Walk/Bike speed toggle, and (when a route or roam is active) Pause/Play remain above the circle.
- The minimized overlay has a button that shrinks it to a bubble: the round app button alone (`WidgetBubble`, shared with the standard widget). It is for a user who only receives a position, such as a follower. No stick is on screen, so no stray touch can steer.
  - The button sits in the top row. All four corners of the pad are taken, and the row keeps it off the ring.
  - It has the same icon as the minimize button: both make the overlay one step smaller, and only one of them shows at a time.
  - The bubble opens back into the minimized overlay. It is one step below it, not a separate branch.
  - It carries a ring in the activity colour. A locked stick keeps walking behind the bubble, and nothing else on screen would show it.
  - It appears where the button was tapped. Opening puts the overlay back where it was. Dragging the bubble takes the overlay along, so it opens near the bubble (`WidgetWindowState`).
- One transparency setting fades every Classic compact button and readout, the move grip, the bubble and the closed standard widget. It multiplies the built-in see-through look, so zero changes nothing. It stops short of invisible, or the user could not find the buttons again. The stick does not fade: the user must see where it points. Alerts and open menus stay solid because they must be readable: a button that waits for its second tap, the completion dot, the overflow popup and the open panel.
- A Go back button at the bottom left of the pad, in both modes, jumps to the spot the last jump left from (`SpoofHistoryPreferences.getJumpOrigin`).
  - It takes two taps, like the route Stop. It sits next to the stick, and a stray jump costs a teleport wait.
  - The spoof history cannot serve it: that list holds where jumps landed, and a user who walked after landing wants the spot they left.
  - Going back is a jump too, so a second use returns to where the user was. Only one spot is kept. A longer trail is the History list in Favorites.
  - Hops between route waypoints and follower snaps do not count as jumps here. They would replace the spot the user chose to leave.
  - It fades until there is a spot to go back to, and it is removed while Hide teleport is on.
  - For a follower away from its leader the button jumps to the leader instead, in one tap. The old spot is rarely where the group is now. See [group-sync.md](group-sync.md), "Follower catch-up".
- An Overlay size percentage setting scales the joystick, buttons, icons, progress pill, and spacing proportionally.
- The optional overflow popup and debug stats each live in sibling `WidgetSidePopup` windows on the root overlay so no sub-panel is ever nested inside another sub-panel.
