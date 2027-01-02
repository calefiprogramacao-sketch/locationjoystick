# Floating Joystick

A circular overlay on top of all apps. Drag it to move the spoofed location, release it to stop. Only the grip icon at the top left moves the overlay, and only a touch that starts on the ring steers. A touch that starts in a corner outside the ring does nothing: it is a missed button or grip, and steering would pause a running route. A pull that starts on the ring keeps steering when the finger leaves it.

Key files: the joystick overlay service and the joystick view in `:feature:joystick:impl`.

## Requirements

- The overlay permission is required.
- The window must not take focus. A focusable overlay steals the keyboard from the app underneath. It must also not be modal, so touches outside the stick reach the app below.
- Overlay helpers are shared through the overlay module.
- The pad must read on both light and dark apps. A white rim and a dark-edged frosted fill carry it on a white screen without going solid on a dark one. Drawing lives in `JoystickView`.
- The knob glow grows with the pull, so force reads without a number. Locked tints the disc and rim with the accent. An ignored stick fades as a whole, with a plain white knob and no glow, so it reads as disabled and not as an error. The move handle stays at full strength because it still works.
- No shadow layer: hardware-accelerated canvases before API 29 ignore it for shapes, so the glow is a radial gradient.

## Movement

- The stick's displacement sets the direction and the force. Pulling farther gives more speed. A small dead zone at the centre gives zero force.
- Releasing the stick eases it back to the centre and reports zero force.
- The new position is computed as a geographic offset from the current position, then pushed to the mock location service.

### Manual takeover

A new touch past the dead zone pauses automated movement at once. Walk-to, route replay and roaming pause, and keep their destination and progress. A road lookup already in flight may finish, but movement waits for an explicit Resume. Repeated input while paused does not restart anything.

For a follower, the same touch turns Follow leader off. The device stays in the group. See [group-sync.md](group-sync.md).

While paused, the stick can steer without changing the activity's mode. Releasing an unlocked stick leaves the activity paused until the user resumes it. A walk resumes toward its retained target. A route replay, roam or approach walk resumes by walking back to its retained waypoint from where the stick left the position: snapping back would be a teleport that Hide Teleport must prevent.

### Lock

Lock keeps the stick's direction after release.

- A touch in the dead zone stops manual stepping, but lock stays on. Pulling outward resumes locked movement.
- A release within the lock snap radius centres the stick and sends zero force. Without it a small slip past the dead zone keeps moving, and the dead zone is too small to hit by hand. A release farther out keeps the direction. The user's other idea, a stick that rests only at the edge or the centre, lost: it removes speed control.
- The move handle is hit-tested as a circle, at least 48 dp wide, that never reaches onto the stick ring. A square corner zone let a diagonal push near the ring edge pick up the overlay.
- Only the lock button in the widget (or, in Classic compact `JOYSTICK_CENTER` mode, a quick tap on the center knob below touch slop) toggles lock. Dragging the overlay handle does not change lock or pause anything.
- A stick view created while a locked stick moves starts with its knob on that direction. The two sizes of Classic compact each build their own view, and a centred knob would say that nothing moves.
- Lock on start (`JoystickLockOnStart`) is a setting for both overlay styles: off, on, or as the last session left it.
  - Off is the default. A stick that keeps walking after release surprises a user who did not choose it.
  - Only the lock returns, never the direction. A start must not walk by itself.
  - A session is the life of the joystick service, so parking the widget ends it too.
- A retained locked direction is ignored while a route, roam, walk or follower owns the position. It is also ignored while those sessions are paused, so a paused session does not move by itself.

## Cleanup

The overlay view is removed when the service is destroyed. The removal is guarded, because the view may already be gone.

## Edge cases

- Revoking the overlay permission while the stick is showing makes removal throw. Removal must be wrapped.
- Some vendor skins reset the overlay permission on reboot. The app should remind the user at startup.

## Visibility

The service tracks whether the stick is shown from the view's attach and detach callbacks, not from the return value of adding the view. Adding a view can return before the view is attached, so reading the attached state right after adding it gives a stale answer.

## Classic compact mode

When `JoystickStyle.CLASSIC_COMPACT` is active, the standalone joystick window stays hidden and `FloatingWidgetService` embeds `JoystickView` inside the unified compact overlay. When `ClassicCompactLockPosition.JOYSTICK_CENTER` is chosen, `JoystickView` draws a lock icon inside the center knob and distinguishes quick taps below touch slop (which toggle lock without steering jitter) from drags (which steer normally). The host passes `JoystickPadMetrics`, so the ring keeps its size while the grip sits outside it with the other corner buttons. The grip fades with those buttons ([widget.md](widget.md)); the stick does not. Input and release callbacks still route through `JoystickOverlayService`, so stepping, lock, dead zone, and manual takeover share one state machine. Switching to Classic compact mid-session hides the standalone stick immediately so two joysticks never appear at once.
