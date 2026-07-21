# NIGHTCITY NAV

Concept screen for an **Android Auto** navigation app styled after the **Cyberpunk 2077** menu UI.

A single self-contained page (`index.html`) that mocks up a 16:9 head-unit display:

- Full-bleed procedurally drawn "Night City" street map (SVG) with district labels, POIs, and an animated route line
- Next-maneuver card, speed readout with speed-limit sign, ETA/distance bar, and a media mini-player — all in chamfered-corner panels
- Cyberpunk 2077 visual language: cyber-yellow `#fcee0a` on near-black, cyan HUD accents, scanlines, hazard stripes, mono microtext, and an occasional glitch flicker
- Live touches: real clock and computed ETA, jittering speedometer, counting-down maneuver distance, pulsing position marker

## Viewing

Open `index.html` in any browser. No build step, no dependencies (Google Fonts are loaded if online; system fallbacks otherwise).

## Notes

This is a visual design concept only — a real Android Auto app renders through the car app templates (`androidx.car.app`), which don't allow this level of custom chrome. The mockup is meant as art direction for a phone-screen companion app or a design pitch.
