# Florium Filter
Filter your proxy from annoying bots by passing parkour 🦅

## Commands & Permissions
/floriumfilterreload - reloads configuration
> floriumfilter.reload

/sendfilter <player> - starts a fresh check for an online player
> floriumfilter.send

## Parkour and load limits

The generated `plugins/floriumfilter/config.yml` contains these defaults.

```yaml
limits:
  attempts: 3
  timeout-seconds: 120
  idle-seconds: 30
  courses: 16
  max-active: 3500
  max-active-per-ip: 4
  starts-per-second: 120
  starts-per-ip-per-second: 3
  movement-packets-per-second: 120
  verified-minutes: 60
  verified-capacity: 20000
```

Falling below Y=50 spends one attempt and resets checkpoint progress.
The total timer starts when the check is admitted and continues across retries.
Looking around or moving less than 0.05 blocks from the last recorded position
does not reset idle time. A shared task checks deadlines every 500 ms.

The filter prepares 1–64 courses on startup and reload. Existing runs keep
their course until disconnect. Reload clears the UUID and IP verification cache.
Set `verified-minutes` to 0 to require a fresh run on every login.
Generation accepts X offsets from -3 to 3, Y from -3 to 1 and Z from 1 to 4.
Use full solid blocks for checkpoints.

Limits apply to new parkour checks after Velocity login processing. At 100
idle arrivals per second, about 3,000 sessions overlap. Moving clients can
occupy all 3,500 slots until timeout. Size this cap for your proxy and check
the per-IP limits if many players share an address.

`mvn test` simulates 6,000 arrivals with a virtual clock. It exercises admission
and movement logic only. To build without copying the JAR to the configured
local plugin directory, run `mvn package -Dmaven.antrun.skip=true`.

Social links:
telegram channel - https://t.me/alow3d_dev <br/>
discord - https://dsc.gg/florium
