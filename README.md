# Axiom Truss

A PICO Spatial SDK app built around one 3D truss bridge: change the load, sever a member, see the
forces move, then ask Claude to reinforce what is left. Every number comes from the solver in this
repository, and every AI suggestion is checked by that same solver before it is applied.

> **The user interface is untested.** The APK builds, but it has never been run on a PICO headset or
> on the PICO Emulator. See [What is untested](#what-is-untested).

> **This is a demonstration, not a structural design tool.** Do not use its results to design or
> assess a real structure.

## Modules

| Module | What it is |
|---|---|
| `core` | Kotlin/JVM. Truss model, 3D Direct Stiffness solver (EJML), sever, demo bridge |
| `reinforce` | Kotlin/JVM. Patch format, validation, verify-and-retry loop |
| `reinforce-api` | Anthropic API provider (official Java SDK) |
| `cli` | Desktop run of the reinforce flow, with the `claude` CLI fallback |
| `proxy` | Small loopback HTTP server the app calls, so the API key stays off the device |
| `app` | PICO Spatial SDK volume: bridge, heat map, load slider, tap to sever, reinforce |

## Model

- Pin joints, linear elastic steel: E = 200 GPa, yield 250 MPa. Self weight, joints, fatigue and
  dynamics are ignored.
- Tension capacity is area x yield. Compression capacity is the lower of yield and Euler buckling of
  a round tube with D/t = 20.
- A singular stiffness matrix (a mechanism) is reported as collapse.
- The bridge spans 8 m, with 16 nodes and 54 members. At the default 400 kN the safety factor is
  2.18; cutting end post 9 lowers it to 1.13. No single cut collapses it.

## Build and test

Needs JDK 21 and an Android SDK with platform 35. Point Gradle at the SDK with `ANDROID_HOME` or
`sdk.dir` in `local.properties`. Built on Linux.

```sh
./gradlew test                 # solver, reinforce, providers, proxy, app logic
./gradlew :app:assembleDebug   # app/build/outputs/apk/debug/app-debug.apk
```

## AI reinforce

A patch may only add members between existing nodes or enlarge existing ones. It is accepted when
the safety factor is at least 1.5 and it adds at most 15% weight (relative to the damaged
structure). A rejected patch is sent back with the reason, at most twice; after that the failure is
shown as it is. Putting a severed member back is an allowed answer.

The model is `claude-sonnet-5-6`. API requests are billed to your key.

### Desktop CLI

```sh
./gradlew :cli:installDist
cli/build/install/cli/bin/cli                 # cuts member 9 at 400 kN
cli/build/install/cli/bin/cli --load 500 --cut 6 --cut 8 --retries 1
```

The output names the provider that answered:

1. With `ANTHROPIC_API_KEY` set, the Anthropic API.
2. Without it, or when the API refuses on authentication, billing or rate limit, the official,
   unmodified `claude` binary on your `PATH`, run once per attempt as `claude -p` with JSON output
   and no tools. It uses the login you signed in with, such as your own subscription.

The fallback follows [Claude Code's legal and compliance terms](https://code.claude.com/docs/en/legal-and-compliance):
this project never reads, copies, stores or forwards OAuth tokens or credential files, has no
Claude.ai login of its own, and never calls the API with a subscription token. `ANTHROPIC_*` and
`CLAUDE_CODE_USE_*` variables are removed from the child process so that a bad key is not inherited.
It is only for a local run by the person who is signed in. It is not in the APK or the proxy, and
must not be used to serve other people.

### Proxy for the app

```sh
./gradlew :proxy:installDist
ANTHROPIC_API_KEY=... proxy/build/install/proxy/bin/proxy    # 127.0.0.1:8787
adb reverse tcp:8787 tcp:8787                                # device -> your machine
```

The proxy uses the API key only. It binds to loopback and has no user authentication, so do not
expose it to a network. Nothing here is deployed. To point the app elsewhere, build with
`-PaxiomProxyUrl=https://...` (plain HTTP is allowed only to loopback).

## What is tested

- Unit tests: solver results against hand calculations, the demo bridge, patch validation and retry,
  the API provider against a local fake server, the CLI fallback against a fake `claude` script, the
  proxy over a real loopback socket, and the app's geometry and state logic.
- One real call through the `claude` CLI fallback (2026-12-29): accepted on the first attempt,
  safety factor 1.13 to 1.58 for 0.6% more weight.

## What is untested

- **Everything visual and interactive in the app**: rendering, scale and placement in the volume,
  colours, load arrows, panels, slider, tap-to-sever and hit boxes, failed-member labels.
- The app talking to the proxy from a device.
- A real Anthropic API call. No API key was available, so the API path has only met a fake server.

## Credits and licence

Apache-2.0, see [LICENSE](LICENSE) and [NOTICE](NOTICE). The app scaffold comes from
`pico-cli project create`. Design and plan are in [docs/superpowers](docs/superpowers).
