# Signals

A Kotlin Multiplatform implementation of [Preact Signals](https://preactjs.com/guide/v10/signals/): lazy, glitch-free reactive primitives that run on any Kotlin target.

## Modules

- `signals-core`: `Signal`, `MutableSignal`, `EffectScope`, `signal`, `computed`, `effect`, `batch`, `untracked`.
- `signals-compose`: Optional bindings bridging `Signal<T>` into Compose `State<T>` via `subscribeAsState`.
- `signals-coroutines`: Optional bindings bridging `Signal<T>` with Kotlin Coroutines `Flow<T>` and `StateFlow<T>` via `asFlow` and `toSignal`.

All Android artifacts ship with bundled ART Baseline Profiles.

## Targets

- Android (`minSdk = 21`)
- JVM (JDK 11)
- iOS (`iosArm64`, `iosSimulatorArm64`)
- macOS (`macosArm64`)
- Web (`js`, `wasmJs`)

## Installation

```kotlin
dependencies {
    // Core Kotlin Multiplatform support
    implementation("dev.marcellogalhardo.signals:signals-core:{Tag}")

    // Compose Multiplatform bindings (Android, iOS, Desktop, Web)
    implementation("dev.marcellogalhardo.signals:signals-compose:{Tag}")

    // Kotlin Coroutines Flow bindings (Android, iOS, Desktop, Web)
    implementation("dev.marcellogalhardo.signals:signals-coroutines:{Tag}")
}
```

(Replace `{Tag}` with the [latest release version](https://github.com/marcellogalhardo/signals/releases))

## Quick Start

```kotlin
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.effect
import dev.marcellogalhardo.signals.core.signal

var count by signal(1)
val doubled by computed { count * 2 }

val handle = effect {
    println("doubled = $doubled")
    onClose { println("cleaning up") }
}
// prints: doubled = 2

count = 3
// prints: cleaning up
// prints: doubled = 6

handle.close()
// prints: cleaning up
```

### Read-Only Signals

```kotlin
class Counter {
    val count: Signal<Int>
        field = signal(0)

    val doubled: Signal<Int> = computed { count.value * 2 }

    fun increment() {
        count.update { it + 1 }
    }
}
```

### Batching & Untracked Reads

```kotlin
import dev.marcellogalhardo.signals.core.batch
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.effect
import dev.marcellogalhardo.signals.core.signal
import dev.marcellogalhardo.signals.core.untracked

var firstName by signal("Ada")
var lastName by signal("Lovelace")
val fullName by computed { "$firstName $lastName" }

val handle = effect { println(fullName) }

batch {
    firstName = "Grace"
    lastName = "Hopper"
}

val snapshot = untracked { fullName }

handle.close()
```

## Compose Bindings

`signals-compose` bridges `Signal<T>` into Compose `State<T>` for Jetpack Compose and Compose Multiplatform:

```kotlin
@Composable
fun CounterView(counter: Counter) {
    val count by counter.count.subscribeAsState()
    val doubled by counter.doubled.subscribeAsState()

    Button(onClick = counter::increment) {
        Text("Count: $count (×2 = $doubled)")
    }
}
```

Select a slice so recomposition skips when unrelated fields change:

```kotlin
val query by filterSignal.subscribeAsState { it.query }
```

## Coroutines Bindings

`signals-coroutines` bridges `Signal<T>` with Kotlin Coroutines `Flow<T>` and `StateFlow<T>`:

```kotlin
import dev.marcellogalhardo.signals.coroutines.asFlow
import dev.marcellogalhardo.signals.coroutines.toSignal

// Signal -> Flow (conflated, auto-closes subscription on cancellation)
querySignal.asFlow()
    .debounce(300)
    .collectLatest { query -> search(query) }

// Flow / StateFlow -> Signal (stops collecting when scope cancels)
val items: Signal<List<Item>> = repository.itemsFlow.toSignal(scope, initialValue = emptyList())
val user: Signal<User> = userStateFlow.toSignal(scope)
```

## Design Highlights

- **Lazy `computed`**: evaluates on read and detaches upstream edges when no active `effect` observes it.
- **Glitch-free**: diamond graphs never expose intermediate inconsistent values.
- **Dynamic dependencies**: conditional branches subscribe and unsubscribe automatically.
- **Cycle detection**: cyclic `computed` graphs fail fast with `IllegalStateException`.
- **Thread-safe**: graph operations synchronize across targets via `kotlinx-atomicfu`.

## Benchmarks

JVM microbenchmarks measured with `kotlinx-benchmark` (JMH 1.37, average time, single-threaded on Apple M4 Pro, OpenJDK 25) on commit [`3b6cd8e`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt):

| Benchmark | Description | Time (ns/op) |
| --- | --- | ---: |
| [`signalRead`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L115-L116) | Read `signal.value` | 3.6 |
| [`signalWriteSameValue`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L125-L129) | Write equal value (no-op fast path) | 3.6 |
| [`signalWrite`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L118-L123) | Write new value (no subscribers) | 4.5 |
| [`effectNotification`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L131-L136) | Write signal and re-run 1 active `effect` | 9.6 |
| [`effectCreateAndClose`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L138-L143) | Create `effect` and `close()` immediately | 11.7 |
| [`dynamicBranchSwitch`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L195-L199) | Flip conditional `computed` branch and rewire edges | 36.8 |
| [`batch10Writes`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L145-L154) | 10 writes inside `batch {}` flushing 1 `effect` | 45.5 |
| [`computedDiamond`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L167-L172) | Write root and read glitch-free diamond leaf (3 `computed`) | 77.9 |
| [`computedDeepChain10`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L181-L186) | Propagate write through 10 chained `computed` | 128.1 |
| [`fanIn100Signals`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L208-L213) | 1 `computed` aggregating 100 upstream signals | 733.1 |
| [`fanOut100Effects`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L201-L206) | 1 signal write notifying 100 active `effect` nodes | 845.9 |
| [`batch100WritesTo10Effects`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L156-L165) | 100 writes inside `batch {}` flushing 10 `effect` nodes once | 903.5 |
| [`computedStackedDiamonds20`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L174-L179) | 20 stacked diamonds (60 `computed`, glitch-free O(N)) | 1,055.1 |
| [`computedDeepChain100`](https://github.com/marcellogalhardo/signals/blob/3b6cd8e9e746fbc351cfeedd5c55e78139983251/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L188-L193) | Propagate write through 100 chained `computed` | 1,146.9 |

Run locally:

```bash
./gradlew :benchmarks:jvmBenchmark
```

## License

MIT License. See [LICENSE](LICENSE).
