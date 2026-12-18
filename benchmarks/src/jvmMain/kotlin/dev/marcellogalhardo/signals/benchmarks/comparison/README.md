# JVM Reference Benchmarks

Internal JVM JMH benchmarks for exploring design trade-offs and identifying optimization opportunities in `signals`, using [Compose Runtime](https://github.com/JetBrains/compose-multiplatform) (`1.13.0`, Snapshot State) and [Kotlinx Coroutines](https://github.com/Kotlin/kotlinx.coroutines) (`1.11.0`, `StateFlow` with `Dispatchers.Unconfined`) as reference baselines.

Each library optimizes for different guarantees (for example, Compose Snapshot State provides full MVCC snapshot isolation across threads and frames, and `StateFlow` integrates with structured concurrency and async stream operators). These numbers are strictly exploratory and help guide internal improvements in `signals`.

Measured on Apple Silicon, JDK 25 (`avgt`, lower is faster). Excluded from the default `:benchmarks:jvmBenchmark` task; run explicitly with:

```bash
./gradlew :benchmarks:jvmComparisonBenchmark
```

## Primitives (`PrimitivesComparisonBenchmark`)

| Operation | `signals` | Compose Snapshot State | `StateFlow` (Unconfined) |
|---|---:|---:|---:|
| `read` | 3.33 ns | 2.13 ns | 0.68 ns |
| `writeSameValue` | 3.60 ns | 2.37 ns | 3.63 ns |
| `write` | 4.21 ns | 9.94 ns | 6.35 ns |
| `effectNotification` | 11.2 ns | 219 ns | 28.1 ns |
| `diamond` | 66.3 ns | 454 ns | 445 ns |
| `dynamicBranchSwitch` | 36.3 ns | 433 ns | 760 ns |

## Scaling (1 to 1,000, `ScalingComparisonBenchmark`)

| Operation | Library | 1 | 10 | 100 | 1,000 |
|---|---|---:|---:|---:|---:|
| `fanOut` | `signals` | 10.2 ns | 70.0 ns | 832 ns | 7.99 us |
| `fanOut` | Compose Snapshot State | 171 ns | 761 ns | 6.60 us | 80.3 us |
| `fanOut` | `StateFlow` | 28.8 ns | 224 ns | 2.25 us | 29.0 us |
| `fanIn` | `signals` | 12.7 ns | 71.1 ns | 617 ns | 8.59 us |
| `fanIn` | Compose Snapshot State | 143 ns | 394 ns | 3.07 us | 56.4 us |
| `fanIn` | `StateFlow` | 175 ns | 201 ns | 267 ns | 1.29 us |
| `batchWrites` | `signals` | 14.4 ns | 45.3 ns | 344 ns | 3.36 us |
| `batchWrites` | Compose Snapshot State | 266 ns | 342 ns | 1.31 us | 10.7 us |

## Graph Depth (1 to 100, `DepthComparisonBenchmark`)

| Operation | Library | 1 | 10 | 50 | 100 |
|---|---|---:|---:|---:|---:|
| `deepChain` | `signals` | 12.0 ns | 178 ns | 593 ns | 1.15 us |
| `deepChain` | Compose Snapshot State | 104 ns | 2.42 us | 49.6 us | 189 us |
| `deepChain` | `StateFlow` | 33.9 ns | 358 ns | 1.52 us | 3.35 us |
| `stackedDiamonds` | `signals` | 67.6 ns | 566 ns | 1.98 us | 2.98 us |
| `stackedDiamonds` | Compose Snapshot State | 402 ns | 41.2 us | 2.94 ms | 21.0 ms |

## Design Notes

- **Raw reads**: `StateFlow.value` is a plain volatile read with no dependency tracking (`0.68 ns`), while `signals` and Compose Snapshot State check active tracking context on read (`2.13–3.33 ns`).
- **Snapshot isolation vs lightweight graph**: Compose Snapshot State provides full MVCC snapshot isolation across concurrent threads and frames; `signals` trades MVCC for a lightweight versioned dependency graph optimized for synchronous lazy evaluation.
- **Wide fan-in (`fanIn` at 1,000)**: `combine` updates one array slot and sums a flat array directly (`1.29 us`), while `signals` re-reads 1,000 dynamic dependency links (`8.59 us`).
- **Stacked diamonds**: `StateFlow` `combine` is omitted from `stackedDiamonds` at depth 50–100 because non-glitch-free `combine` emits `O(2^depth)` intermediate updates per root write.
