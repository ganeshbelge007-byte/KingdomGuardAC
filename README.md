# KingdomGuardAC

A lightweight Paper anti-cheat starter plugin. It uses conservative heuristic checks and temporary name bans (72 hours by default).

## Requirements
- Paper 1.21.5+
- Java 21
- Maven 3.9+ (GitHub Actions builds it automatically)

## Included checks
- Speed: horizontal movement threshold.
- Flight: prolonged near-stationary airborne movement and unusually large upward movement.
- Reach: rough attacker-eye to target-center distance.
- Combat rate: unusually high hit rate combined with repeated multi-target hits (KillAura suspicion).

## Important limitations
No server-side heuristic can instantly and reliably detect every client cheat. Lag, knockback, vehicles, custom movement, combat plugins, and game modes can cause false positives. Test on a private server first. Keep thresholds conservative and review alerts/logs before enabling automatic bans on a public server. This is not a packet-level or machine-learning anti-cheat.

## Install
1. Put `KingdomGuardAC-1.0.0.jar` in the server's `plugins` folder.
2. Restart the Paper server.
3. Edit `plugins/KingdomGuardAC/config.yml` if needed, then run `/kgac reload`.

Operators and players with `kingdomguardac.bypass` are exempt. Alerts go to players with `kingdomguardac.notify`.

## GitHub Actions
The workflow at `.github/workflows/build.yml` builds on every push to `main`/`master`, and also supports manual runs. Open the repository's **Actions** tab, open the latest successful run, and download the `KingdomGuardAC-1.0.0` artifact. The downloaded artifact is a ZIP containing the plugin JAR.
