# Signals

A Kotlin Multiplatform implementation of [Preact Signals](https://preactjs.com/guide/v10/signals/): lazy, glitch-free reactive primitives that run on any Kotlin target.

## Modules

- `signals-core`: `Signal`, `MutableSignal`, `EffectScope`, `SignalScope`, `SignalModel`, `signal`, `computed`, `effect`, `batch`, `untracked`, `action`.
- `signals-compose`: Optional bindings bridging `Signal<T>` into Compose `State<T>` via `subscribeAsState`.
- `signals-coroutines`: Optional bindings bridging `Signal<T>` with Kotlin Coroutines `Flow<T>` and `StateFlow<T>` via `asFlow`, `signalFlow`, and `toSignal`.

## Targets

- Android (`minSdk = 21`)
- JVM (JDK 11)
- iOS (`iosArm64`, `iosSimulatorArm64`)
- macOS (`macosArm64`)
- Linux (`linuxX64`, `linuxArm64`, `signals-core` and `signals-coroutines` only)
- Web (`js`, `wasmJs`)

## Installation

```kotlin
dependencies {
    // Core Kotlin Multiplatform support
    implementation("dev.marcellogalhardo.signals:signals-core:{Tag}")

    // Compose Multiplatform bindings
    implementation("dev.marcellogalhardo.signals:signals-compose:{Tag}")

    // Kotlin Coroutines Flow bindings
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

### Batching, Untracked Reads & Actions

```kotlin
import dev.marcellogalhardo.signals.core.action
import dev.marcellogalhardo.signals.core.batch
import dev.marcellogalhardo.signals.core.computed
import dev.marcellogalhardo.signals.core.effect
import dev.marcellogalhardo.signals.core.signal
import dev.marcellogalhardo.signals.core.untracked

var firstName by signal("Ada")
var lastName by signal("Lovelace")
val fullName by computed { "$firstName $lastName" }

val handle = effect { println(fullName) }

// Batch multiple writes into one notification wave
batch {
    firstName = "Grace"
    lastName = "Hopper"
}

// Read without subscribing an active effect or computed
val snapshot = untracked { fullName }

// Combine batch + untracked
action {
    firstName = "Katherine"
    lastName = "Johnson"
}

handle.close()
```

### Active / Inactive Lifecycle Callbacks

`signal` and `computed` accept optional `onActive` (`0 -> 1` subscribers) and `onInactive` (`1 -> 0` subscribers) callbacks. Callbacks run untracked, outside graph locks, and serialize across threads:

```kotlin
var job: Job? = null
val ticks by signal(
    initialValue = 0,
    onActive = {
        job = scope.launch {
            while (isActive) {
                delay(1_000)
                value += 1
            }
        }
    },
    onInactive = {
        job?.cancel()
        job = null
    },
)
```

### Scoped Disposal

#### `SignalScope`

Group `effect`s and child `AutoCloseable` resources under one `SignalScope` (closes in reverse registration order, LIFO):

```kotlin
class CounterStore : AutoCloseable {
    private val scope = SignalScope()

    var count by signal(0)
        private set
    val doubled by computed { count * 2 }

    init {
        scope.effect { println("doubled = $doubled") }
    }

    fun increment() = action { count += 1 }

    override fun close() = scope.close()
}

// Link child scopes or closeables explicitly
val parentScope = SignalScope()
parentScope.addCloseable(storeA)
parentScope.addCloseable(storeB)
```

#### `SignalModel`

Optional convenience base class over `SignalScope` with `final close()` and `protected` `addCloseable` / `effect`:

```kotlin
class CounterModel : SignalModel() {
    var count by signal(0)
        private set
    val doubled by computed { count * 2 }

    init {
        effect { println("doubled = $doubled") }
    }

    fun increment() = action { count += 1 }
}

// Link child models explicitly; closes in reverse order (LIFO)
class ParentModel(counter: CounterModel) : SignalModel() {
    val counter = addCloseable(counter)
}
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

Or read delegated `by signal(...)` / `by computed { ... }` properties directly inside a tracking block:

```kotlin
val label by subscribeAsState(store) { "${store.count} (×2 = ${store.doubled})" }
```

## Coroutines Bindings

`signals-coroutines` bridges `Signal<T>` with Kotlin Coroutines `Flow<T>` and `StateFlow<T>`:

```kotlin
import dev.marcellogalhardo.signals.coroutines.asFlow
import dev.marcellogalhardo.signals.coroutines.signalFlow
import dev.marcellogalhardo.signals.coroutines.toSignal

// Signal -> Flow (conflated, auto-closes subscription on cancellation)
querySignal.asFlow()
    .debounce(300)
    .collectLatest { query -> search(query) }

// Delegated `by signal(...)` / `by computed { ... }` -> Flow (like Compose snapshotFlow)
signalFlow { store.query }
    .debounce(300)
    .collectLatest { query -> search(query) }

// Flow / StateFlow -> Signal (lazy: collects while observed via onActive/onInactive)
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

JVM benchmarks measured with `kotlinx-benchmark` (JMH 1.37, average time, single-threaded on Apple M4 Pro, OpenJDK 25) on commit [`885120d`](https://github.com/marcellogalhardo/signals/tree/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks):

### Core Primitives

| Benchmark | Description | Time |
| --- | --- | ---: |
| [`signalRead`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L58-L59) | Read `signal.value` | 3.7 ns |
| [`signalWriteSameValue`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L61-L65) | Write equal value (no-op fast path) | 3.6 ns |
| [`signalWrite`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L67-L72) | Write new value (no subscribers) | 4.5 ns |
| [`effectNotification`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L74-L79) | Write signal and re-run 1 active `effect` | 11.0 ns |
| [`effectCreateAndClose`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L81-L86) | Create `effect` and `close()` immediately | 11.8 ns |
| [`dynamicBranchSwitch`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L88-L92) | Flip conditional `computed` branch and rewire edges | 34.4 ns |
| [`computedDiamond`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsBenchmark.kt#L94-L99) | Write root and read glitch-free diamond leaf (3 `computed`) | 54.5 ns |

### Wide Scaling (`N = 1 -> 100,000`)

| Benchmark | Description | 1 | 10 | 100 | 1,000 | 10,000 | 100,000 |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| [`batchWrites`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsScalingBenchmark.kt#L72-L81) | `N` writes inside `batch {}` flushing 1 `effect` | 14.1 ns | 46.1 ns | 355.9 ns | 3.5 µs | 34.9 µs | 356.1 µs |
| [`fanOutEffects`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsScalingBenchmark.kt#L58-L63) | 1 signal write notifying `N` active `effect` nodes | 10.9 ns | 70.1 ns | 832.4 ns | 8.2 µs | 84.5 µs | 889.8 µs |
| [`fanInSignals`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsScalingBenchmark.kt#L65-L70) | 1 `computed` aggregating `N` upstream signals | 13.0 ns | 56.7 ns | 714.0 ns | 8.7 µs | 91.7 µs | 905.8 µs |

### Graph Depth (`depth = 1 -> 500`)

| Benchmark | Description | 1 | 10 | 100 | 500 |
| --- | --- | ---: | ---: | ---: | ---: |
| [`computedDeepChain`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsDepthBenchmark.kt#L47-L52) | Propagate write through `depth` chained `computed` nodes | 12.0 ns | 135.9 ns | 1.2 µs | 7.9 µs |
| [`computedStackedDiamonds`](https://github.com/marcellogalhardo/signals/blob/885120d005cc5bf21161225a76de3cfa9c480d9d/benchmarks/src/commonMain/kotlin/dev/marcellogalhardo/signals/benchmarks/SignalsDepthBenchmark.kt#L54-L59) | `depth` stacked glitch-free diamonds (`3 × depth` nodes) | 53.5 ns | 532.7 ns | 3.0 µs | 13.6 µs |

Run locally:

```bash
./gradlew :benchmarks:jvmBenchmark
```

## License

MIT License. See [LICENSE](LICENSE).
