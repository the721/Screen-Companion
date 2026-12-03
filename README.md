# Screen Companions v3 (Illustrated Android Overlay Cast)

High-FPS offline Android passthrough screen companion engine (`minSdk 29`, `compileSdk 35`) featuring:

- **Hand-Inked Comic-Book Illustration Graphics**: Seamless cubic-Bezier character silhouettes, warm cel-shaded fur & leather, reflective twin brass goggles, expressive faces, glossy cherry-red vintage roadster, scarlet biplane with 360° prop blur & cumulus smoke, wood-grained ladder, bark-log campfire, pleated brass lamp, red cruiser bike, and tall pole-mounted basketball hoop.
- **6-Act "Build & Fly Plane" Story (~4m 42s)**:
  1. Walks to drafting desk, turns on architect lamp, reads blueprints & tinkers twice, then walks off-screen.
  2. Hauls 3 heavy wooden crates full of plane parts onto the screen floor.
  3. Pulls parts out of the crates and builds the plane part-by-part until a strut jams — throws his chrome wrench so it bounces off the side edge of the screen onto the floor, then storms off.
  4. Returns to his desk to study plans & tinker until a glowing Eureka lightbulb pops above his head, scoops up the fallen wrench, and hurries back.
  5. Completes the upper wing, cowling & propeller, performs a nose-to-tail preflight walk-around, and drags a fuel hose & nozzle from off-screen to fuel up.
  6. Hops into the cockpit, takes off, and flies all around the screen for a full minute+ before flying off-screen.
- **90-Second to 30-Minute Scheduler & Strict Non-Repeating Rule**: Every major animation runs 64+ seconds and never plays twice in a row.
- **Watchdog Wake Recovery & Instant Home-Launch Test Buttons**: Hardware display listener + frame-heartbeat watchdog prevent screen-off freezes, and every Flight Deck button launches straight to your Home Screen to start that scene immediately.
- **Permanent Signing Keystore Ready**: Uses `SIGNING_KEY_BASE64` in GitHub Secrets so updates install directly over your existing app without resetting Accessibility.
