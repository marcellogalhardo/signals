import kotlinx.benchmark.gradle.JvmBenchmarkTarget
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinAllopen)
    alias(libs.plugins.kotlinxBenchmark)
}

allOpen {
    annotation("org.openjdk.jmh.annotations.State")
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(projects.signalsCore)
            implementation(libs.kotlinx.benchmark.runtime)
        }
    }
}

benchmark {
    configurations {
        named("main") {
            warmups = 3
            iterations = 5
            iterationTime = 500
            iterationTimeUnit = "ms"
            outputTimeUnit = "ns"
            mode = "avgt"
        }
        register("fast") {
            warmups = 1
            iterations = 2
            iterationTime = 200
            iterationTimeUnit = "ms"
            outputTimeUnit = "ns"
            mode = "avgt"
        }
    }
    targets {
        register("jvm") {
            this as JvmBenchmarkTarget
            jmhVersion = "1.37"
        }
        register("macosArm64")
    }
}
