# Signals

A Kotlin Multiplatform implementation of [Preact Signals](https://preactjs.com/guide/v10/signals/): lazy, glitch-free reactive primitives that run on any Kotlin target without Compose runtime machinery.

## Modules

- **`signals-core`**: `Signal`, `MutableSignal`, `signal`, `computed`, `effect`, `batch`, `untracked`, `Disposable`.
- **`signals-compose`**: Optional bindings to bridge signals with Compose `State` (`subscribeAsState`, `rememberSignal`, `rememberComputed`, `retainSignal`, `retainComputed`, `SignalEffect`).

Both Android artifacts ship with bundled **ART Baseline Profiles** (`baseline-prof.txt`).

## Targets

- **Android** (`minSdk = 21`)
- **JVM** (JDK 11)
- **iOS** (`iosArm64`, `iosSimulatorArm64`)
- **macOS** (`macosArm64`)
- **Web** (`js`, `wasmJs`)

## Installation

```kotlin
dependencies {
    // Core Kotlin Multiplatform support
    implementation("dev.marcellogalhardo.signals:signals-core:{Tag}")

    // Compose Multiplatform bindings (Android, iOS, Desktop, Web)
    implementation("dev.marcellogalhardo.signals:signals-compose:{Tag}")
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
    onDispose { println("cleaning up") }
}
// prints: doubled = 2

count = 3
// prints: cleaning up
// prints: doubled = 6

handle.dispose()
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

handle.dispose()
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

Local signals (use `retainSignal` / `retainComputed` to survive configuration changes) and lifecycle-tied effects:

```kotlin
@Composable
fun SearchBar(onSearch: (String) -> Unit) {
    var query by rememberSignal { "" }
    val trimmed by rememberComputed { query.trim() }

    SignalEffect(onSearch) {
        if (trimmed.isNotEmpty()) onSearch(trimmed)
    }

    TextField(value = query, onValueChange = { query = it })
}
```

## Design Highlights

- **Lazy `computed`**: evaluates on read and detaches upstream edges when no active `effect` observes it.
- **Glitch-free**: diamond graphs never expose intermediate inconsistent values.
- **Dynamic dependencies**: conditional branches subscribe and unsubscribe automatically.
- **Cycle detection**: cyclic `computed` graphs fail fast with `IllegalStateException`.
- **Thread-safe**: graph operations synchronize across targets via `kotlinx-atomicfu`.

## License

MIT License. See [LICENSE](LICENSE).
