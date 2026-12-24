# CLAUDE.md

This file captures only what cannot be inferred from the codebase itself.

## Rules for editing this file

Both developers and AI agents are expected to add entries as they encounter surprises.

- **Add an entry** when you encounter something unexpected: a build quirk, a non-obvious constraint, a dependency gotcha, or any behavior that would surprise the next agent or developer.
- **Add an entry** when a developer flags an anti-pattern produced by AI — describe the anti-pattern and the preferred alternative.
- **Do not** add codebase overviews, directory listings, or anything discoverable by reading the source.
- Keep entries concise: the lesson and its non-obvious *why*, grouped under a heading if a theme emerges.
  Name a symbol or test as a pointer, but don't restate what its source comment already says.

## Conventions

### Markdown authoring

Markdown files use [semantic line breaks](https://sembr.org/):
break a line after a sentence,
and optionally at clause boundaries within a long sentence,
so that diffs stay meaningful and reviewable.

There is no column width limit —
never reflow or hard-wrap a paragraph to fit some character count.
Modern editors soft-wrap Markdown visually,
see [DEVELOPMENT.md](DEVELOPMENT.md#markdown-soft-wrapping-in-the-ide) for how to enable it.

### Kotlin Multiplatform

- Code in `commonMain` ships to JVM, JS, Wasm and Native, so it must never reach for `java.*`, `javax.*` or any other JVM-only type (`java.util.ArrayDeque`, `File`, `Thread`, `System.currentTimeMillis`, …), even when dev runs default to `jvmTest`.
  Use the Kotlin stdlib equivalents (`kotlin.collections.ArrayDeque`, `kotlin.time.TimeSource`, `kotlinx.coroutines`), and isolate a genuinely JVM-only API behind `expect`/`actual`.
- `MutableMap.putIfAbsent` is JVM-only and not in the common stdlib.
  For "put only if the key is absent" use `getOrPutIfMissing(key) { value }` (Kotlin 2.4, `@ExperimentalStdlibApi`), not `getOrPut` — `getOrPut` also recomputes when the stored value is `null`, conflating "missing" with "null" ([KEEP-0457](https://github.com/Kotlin/KEEP/blob/main/proposals/stdlib/KEEP-0457-alternative-behavior-for-map-getOrElse.md)).
- Place `@OptIn(...)` at the narrowest scope — on the statement or expression using the experimental API, not on the enclosing function.
  Annotating the whole function silently opts every other call in its body into the same API, hiding future accidental usages.
- A backtick-quoted identifier (e.g. a test name) must not contain CR, LF, or any of ``` ` \ < > [ ] / . : ; * ? " | , # ( ) & ~ @ $ { } ```.
  The JVM accepts most of them, but Native and JS reject them with `Name contains illegal characters: …`, so the strict rules govern — keep to alphanumerics, `_`, `-`, space and `!`.

- Use `openrndr-math` (`Vector3`, `Matrix44`, …) for vector arithmetic, instead of vector types of our own.
  It is published, as `openrndr-shape` is, for JVM, JS and Wasm/JS only (checked with 0.5.0), so a module depending on it has no native targets,
  which is why `phantasia-api`, shared with the native command line tool, has a plain `Point` with no arithmetic.

### Tests

- **Write the failing test first.**
  For any newly found bug, edge case or use case, add a test that reproduces it *before* touching the implementation, watch it fail, then make it pass.
  Add it at the narrowest level that exercises the behavior — an end-to-end test can pass while the bug hides in an untested combination.
  Scratch tests used to probe behavior are fine, but replace them with a named regression test before finishing.
- Tests keep the `// given`, `// when`, `// then` comment structure — AI agents tend to omit it.
  In a functional-style test where the setup is inlined into the action, `// given` may be omitted, but `// when` and `// then` stay.
- Assert a boolean expression with `assert(expr)` from `com.xemantic.kotlin.test` — it is power-assert-instrumented in `build.gradle.kts`, so a failure prints every subvalue of the expression.
  Do not fall back to `assertEquals` / `assertTrue` / `assertNotNull` from `kotlin.test`, which discard that information.
- Never assert on wall-clock time (a ratio or a bound) in `commonTest`: it runs on every target under whatever CI load there is, and fails with no code change.
  To guard against, say, quadratic backtracking, feed an input large enough that the regression hangs for minutes while the correct code takes milliseconds.

### Working with AI agents

- In Claude Code "auto mode", never commit on your own — leave the changes in the working tree so the developer can review the diff first, and commit only when explicitly asked.
- The copyright year range (e.g. 2025-2026) is applied on autosave — a new file uses only the current year.

## Known gotchas

- After upgrading the Gradle wrapper, `jvmTest` may fail with `NoSuchFileException: build/test-results/jvmTest/binary/in-progress-results-generic.bin`, because the results of the previous Gradle version are stale — delete `build/test-results` (or run `clean`) and retry.
- The `rootPackageJson` and `wasmRootPackageJson` tasks do not track yarn `resolution(...)` entries as inputs,
  so after changing them the lock files stay stale unless these tasks are forced with `--rerun`
  (see the comment above `npmResolutions` in `build.gradle.kts` for the full command).
- Dependabot alerts on `kotlin-js-store/yarn.lock` and `kotlin-js-store/wasm/yarn.lock` concern only the Kotlin/JS test tooling (mocha, karma, webpack),
  none of which ships in the published artifacts —
  dismiss them on GitHub as "vulnerable code is not actually used" instead of forcing versions via yarn resolutions,
  which pins majors the tooling never declared support for.
- The `Reporter option 'alsoWithHtml' has no effect` warning printed by JS/Wasm test tasks
  comes from JetBrains' own `kotlin-web-helpers` npm package ([kotlin-web-helpers#11](https://github.com/Kotlin/kotlin-web-helpers/issues/11)) —
  nothing in this build causes it and there is no knob to suppress it, so leave it alone.
- After a fresh Gradle daemon starts, the first build reports `configuration cache cannot be reused because file '.../caches/jreleaser/jreleaser/<version>/marker.txt' has changed` —
  the JReleaser plugin bumps a banner counter in that file behind Gradle's back on every configuration,
  so the cache is invalidated once per daemon lifetime and reused normally afterwards; it is harmless.
- `versionCatalogUpdate` reports `invocation of 'Task.project' at execution time is unsupported with the configuration cache` and discards the cache entry —
  the version-catalog-update plugin is not configuration-cache compatible yet; the task still updates `libs.versions.toml` correctly, so ignore the warning.
- ABI validation uses the Kotlin Gradle plugin's built-in `abiValidation()`, not the standalone binary-compatibility-validator plugin, so `apiDump` / `apiCheck` do not exist —
  after an intended public API change run `./gradlew updateKotlinAbi`, which rewrites both `api/*.api` (JVM) and `api/*.klib.api` (all non-JVM targets); `check` runs `checkKotlinAbi`.
  Run the two in separate Gradle invocations: in a single one they fail with `Property has implicit dependency`, as neither task declares the other.

- A Kotlin Gradle plugin applied by a module (`kotlin.jvm`, `kotlin.multiplatform`) has to be declared with `apply false` in the root `build.gradle.kts`:
  `build-logic` already puts the Kotlin Gradle plugin on the classpath, so a module requesting it with a version on its own fails with
  `the plugin is already on the classpath with an unknown version`.
- filament-kmp publishes no `macosArm64` target (checked with 0.12.1): Metal on macOS is reached through the JVM target.
- `Renderer.readPixels` gives the rows from the top with Metal, but from the bottom with OpenGL, hence `flipped` in `renderOffscreen`.
- `MaterialBuilder.build()` of `filamat` tells only whether a shader compiled, printing the reason from native code,
  where the JVM cannot read it: hence `explain` compiles a broken one again in a process of its own.
- Filament shortens the names of shader parameters for OpenGL and WebGL by replacing plain text, so a parameter `high` broke the keyword `highp`,
  which only the browser told: hence `generateDebugInfo` in `ShaderSource.build`. That a shader compiles on the JVM does not mean that WebGL takes it.
- A scene goes to the web as Wasm, never as Kotlin/JS: there `3 is Double`, and `"${1.0}"` is `1`, so a script makes other shaders than the ones compiled ahead on the JVM.
- An export runs Binaryen with `--one-caller-inline-max-function-size`: the defaults of the Kotlin Gradle plugin made a simulation in a script 4 times slower,
  by inlining a function called once into code V8 never optimizes. Measure `butterfly-tea-house.kts` in a browser after changing the options.
- `binaryen` in `libs.versions.toml` is excluded from `versionCatalogUpdate`: take the version the Kotlin Gradle plugin downloads to `~/.gradle/binaryen`.
  It is a native program, so a distribution of `phantasia-server` exports only on the platform it was built on.
- `installDist` of `phantasia-server` replaces the jars under a running server, which the `phantasia` command of a developer might have started: test with `distZip` and another `--socket`.
- Every GLSL swizzle is legal, also `.q`, so misspelling a component might compile: check a shader by its picture too.
- `0.0 == -0.0` is `false` between two `Vector3`, being a data class, and so are its `equals` and a `Set` of them:
  compare points by the length of their difference.
- A failed precondition of Filament aborts the process instead of throwing, so a test run ends with exit value 134, and the reason only in its output:
  met with an engine used from another thread than its own, or destroyed before what was made with it.
- A test of `phantasia-filament` creates its engine with `Backend.NOOP`, as the machines of the workflows have no graphics card.
  One asserting on pixels returns early anywhere but on macOS, so it never runs in the workflows: run `jvmTest` on a Mac after a change to what is drawn.
- On macOS a frame rendered right after `NativeSurface(canvas)` aborts the process with `Could not obtain drawable`, depending on timing:
  filament-kmp (0.12.1) attaches the Metal layer asynchronously, see `awaitAttached` in `phantasia-server`.
  A window hidden and shown again keeps its surface, so reuse one instead of opening another.
- The HTTP client of Ktor CIO gives up after 15 seconds by default, which the first script on a busy machine takes: set `requestTimeout = 0`, also in tests.
- The mock engine of Ktor refuses a request with `unixSocket`, hence the optional `socket` of `RemotePhantasia`.
- Linking `phantasia-cli` for release takes about a minute: while working on it, run `macosArm64Test` only.
- Put a new scene in `phantasia-scenes/drafts`, not in the root, where the IDE resolves nothing. Only `phantasia-scenes/examples` is compiled by the build:
  as a plain script, so stricter than the server, which imports the DSL on its own, and accepts a `const val`.
- `skills/phantasia` is all an agent using phantasia knows: change it together with the DSL, the commands, or how they behave, and execute the examples in it.
- The triangulation of `openrndr-shape` gives triangles with all three corners in a line, so a check of what a mesh faces has to skip the ones without an area.
- In the shaders of Filament `getWorldCameraPosition()` is not in the space of `getUserWorldPosition()`: only `getWorldViewVector()` tells where the eye is.
- `ColorRGBa` of OPENRNDR, which `Color` is, made of three fractions is of linear light, while the one of a hexadecimal number, or of three integers, is of sRGB:
  read its components by `linear` or `srgb`, never `r`, `g`, `b` directly.
- `simplex13` of `orx-shader-phrases` (0.5.0) closes its `#ifndef` before its last brace, so having it twice in a shader does not compile.
- `xemantic-kotlin-introspection` (0.1.0) searches classes only, and knows a function outside of a class only by its file, as `SurfaceKt.surface`: hence the index in `Library`.
- What a script can use besides the DSL is the bundle `orx` in `libs.versions.toml`: the server, the export and `phantasia-scenes` have to have the same, or a scene works only in some of them.
- A lambda of a script, like a `Movement`, is called long after the session of the script was closed, for each frame, and can throw: hence the `catch` around rendering in the window.
- `installDist` replaces the jars of a server which is running from there: work with another one, started with `--socket`, as the one of the user loses all its scenes when it is restarted.
- The Gradle configuration cache is enabled (`gradle.properties`), so a task action (`doLast { … }`) must not call a function declared in the build script — the script object is not serializable.
  Inline the logic or move the helper into `buildSrc` / an included build, and register tasks with `tasks.register(...)` rather than the `by tasks.registering` delegate.
- A `Regex` used with `matches()` in `commonMain` must be explicitly anchored (`^(?:a|b)$`) when it contains a top-level alternation:
  Kotlin/JS resolves `matches` through the leftmost match, so the first branch wins on a prefix and the whole-input check fails (`0x1F` matched `[0-9]+|0x[0-9a-fA-F]+` as `0`) — the JVM backtracks across the branches and never shows it,
  so a JVM-only test run is not enough evidence for a regex change.
- A `commonMain` `Regex` applied to untrusted input must not repeat a group (`(?:_?[0-9])*`):
  `java.util.regex` matches each repetition one stack frame deeper, so a few thousand repetitions throw `StackOverflowError` — an `Error` nothing catches.
  Repeat a character class instead (`[0-9_]*`) and check what the group expressed by hand.

## Anti-patterns to avoid

- Do not add content to this file that is already discoverable by reading the source or build scripts — that inflates context without adding signal, reducing AI agent task success rates (see [arxiv 2602.11988](https://arxiv.org/abs/2602.11988)).
