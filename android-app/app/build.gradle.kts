import java.io.File
import java.util.Properties
import javax.inject.Inject
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val gradleRootDir: File = rootProject.projectDir
val repoDir: File = gradleRootDir.parentFile
val cargoWorkspaceDir = File(repoDir, "engine")
val rustNdkVersion = "27.2.12479018"
val skipRust: Boolean = providers.gradleProperty("cloudshelf.skipRust").orNull == "true" ||
    !File(cargoWorkspaceDir, "mobile/Cargo.toml").isFile
val rustAbis: List<String> = providers.gradleProperty("cloudshelf.abis").orNull
    ?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
    ?: listOf("arm64-v8a", "x86_64")

val cargoExecutable: String = run {
    val exe = if (System.getProperty("os.name").lowercase().startsWith("windows")) "cargo.exe" else "cargo"
    val rustup = File(System.getProperty("user.home"), ".cargo/bin/$exe")
    providers.environmentVariable("CARGO").orNull ?: if (rustup.isFile) rustup.absolutePath else exe
}

fun resolveNdkDir(rootDir: File, pinnedVersion: String): String {
    val localProps = Properties().apply {
        val propsFile = File(rootDir, "local.properties")
        if (propsFile.isFile) {
            propsFile.inputStream().use { load(it) }
        }
    }
    listOfNotNull(
        System.getenv("ANDROID_NDK_HOME"),
        System.getenv("ANDROID_NDK_ROOT"),
        localProps.getProperty("ndk.dir"),
    )
        .map { File(it.trim()) }
        .firstOrNull { it.isDirectory }
        ?.let { return it.absolutePath }

    val sdkDir = listOfNotNull(
        System.getenv("ANDROID_HOME"),
        System.getenv("ANDROID_SDK_ROOT"),
        localProps.getProperty("sdk.dir"),
    )
        .map { File(it.trim()) }
        .firstOrNull { it.isDirectory }

    if (sdkDir != null) {
        val pinned = File(sdkDir, "ndk/$pinnedVersion")
        if (pinned.isDirectory) return pinned.absolutePath
        val sideBySide = File(sdkDir, "ndk")
            .listFiles { f -> f.isDirectory && File(f, "toolchains").isDirectory }
            ?.sortedByDescending { it.name }
            ?.firstOrNull()
        if (sideBySide != null) return sideBySide.absolutePath
        val legacy = File(sdkDir, "ndk-bundle")
        if (legacy.isDirectory) return legacy.absolutePath
    }

    throw GradleException(
        "Android NDK ($pinnedVersion) not found. Set ANDROID_NDK_HOME or install ndk;$pinnedVersion in your Android SDK."
    )
}

abstract class CargoNdkBuild : DefaultTask() {
    @get:Inject abstract val execOperations: ExecOperations
    @get:Input abstract val cargo: Property<String>
    @get:Input abstract val workspaceDir: Property<String>
    @get:Input abstract val ndkDir: Property<String>
    @get:Input abstract val abis: ListProperty<String>
    @get:Input abstract val apiLevel: Property<Int>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun build() {
        val requestedAbis = abis.get()
        val targets = requestedAbis.flatMap { listOf("-t", it) }
        val outDir = outputDir.get().asFile
        outDir.mkdirs()
        val out = outDir.absolutePath
        val resolvedNdk = ndkDir.get()
        val cargoHome = System.getenv("CARGO_HOME")?.takeIf { it.isNotBlank() }
            ?: File(System.getProperty("user.home"), ".cargo").absolutePath
        val remap = listOf(
            "--remap-path-prefix=${File(workspaceDir.get()).absolutePath}=/artefact",
            "--remap-path-prefix=$cargoHome=/cargo"
        )
        execOperations.exec {
            workingDir(workspaceDir.get())
            environment("ANDROID_NDK_HOME", resolvedNdk)
            environment("ANDROID_NDK_ROOT", resolvedNdk)
            environment("CARGO_ENCODED_RUSTFLAGS", remap.joinToString("\u001f"))
            commandLine(
                listOf(cargo.get(), "ndk") + targets + listOf(
                    "--platform", apiLevel.get().toString(),
                    "-o", out,
                    "build", "--release", "--locked", "-p", "artefact-mobile", "--lib"
                )
            )
        }
        outDir.walk().filter { it.isFile && it.name != "libartefact.so" }.forEach { it.delete() }
        for (abi in requestedAbis) {
            val so = File(outDir, "$abi/libartefact.so")
            if (!so.isFile) {
                throw GradleException("cargo-ndk did not produce expected library: ${so.absolutePath}")
            }
        }
    }
}

abstract class UniffiBindgen : DefaultTask() {
    @get:Inject abstract val execOperations: ExecOperations
    @get:Input abstract val cargo: Property<String>
    @get:Input abstract val workspaceDir: Property<String>
    @get:InputFile @get:PathSensitive(PathSensitivity.NONE) abstract val library: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        val uniffiConfig = File(workspaceDir.get(), "mobile/uniffi.toml")
        val args = mutableListOf(
            cargo.get(), "run", "--quiet", "--locked", "-p", "artefact-mobile-bindgen", "--",
            "generate", library.get().asFile.absolutePath,
            "--language", "kotlin",
            "--out-dir", out.absolutePath,
            "--no-format"
        )
        if (uniffiConfig.isFile) {
            args.addAll(listOf("--config", uniffiConfig.absolutePath))
        }
        execOperations.exec {
            workingDir(workspaceDir.get())
            commandLine(args)
        }
    }
}

abstract class EngineAssets : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val files: ConfigurableFileCollection
    @get:Input abstract val targets: MapProperty<String, String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        for (file in files) {
            if (!file.isFile) continue
            val target = targets.get()[file.name] ?: continue
            file.copyTo(File(out, target), overwrite = true)
        }
    }
}

abstract class OcrModels : DefaultTask() {
    @get:InputDirectory @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val modelsDir: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val out = File(outputDir.get().asFile, "models")
        out.deleteRecursively()
        val src = modelsDir.get().asFile
        val files = src.listFiles { f -> f.isFile }.orEmpty()
        if (files.none { it.extension == "rten" }) return
        out.mkdirs()
        for (f in files) f.copyTo(File(out, f.name), overwrite = true)
    }
}

android {
    namespace = "com.cloudshelf.reader"
    compileSdk = 35
    if (!skipRust) {
        ndkVersion = rustNdkVersion
    }

    defaultConfig {
        applicationId = "com.cloudshelf.reader"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "2.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (!skipRust) {
            ndk {
                abiFilters.addAll(rustAbis)
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        getByName("androidTest").assets.srcDirs("$projectDir/schemas")
        if (skipRust) {
            getByName("main").java.srcDir("src/rustStub/java")
        }
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

androidComponents {
    onVariants { variant ->
        val name = variant.name.replaceFirstChar { it.uppercase() }
        val assetsDir = File(cargoWorkspaceDir, "assets")
        if (assetsDir.isDirectory) {
            val licences = tasks.register<EngineAssets>("engineAssets$name") {
                val map = mapOf(
                    File(assetsDir, "icons/LICENSE-lucide.txt") to "licences/LICENSE-lucide.txt",
                    File(assetsDir, "fonts/OFL-DancingScript.txt") to "licences/OFL-DancingScript.txt",
                    File(assetsDir, "fonts/OFL-SourceSans3.txt") to "licences/OFL-SourceSans3.txt",
                    File(assetsDir, "fonts/OFL-SourceSerif4.txt") to "licences/OFL-SourceSerif4.txt",
                    File(assetsDir, "fonts/OFL-Inter.txt") to "licences/OFL-Inter.txt",
                    File(assetsDir, "fonts/OFL-JetBrainsMono.txt") to "licences/OFL-JetBrainsMono.txt",
                    File(assetsDir, "fonts/DancingScript.ttf") to "fonts/DancingScript.ttf",
                    File(cargoWorkspaceDir, "vendor/hayro-interpret/assets/LICENSE_FOXIT") to "licences/LICENSE-foxit.txt"
                )
                files.from(map.keys.filter { it.isFile })
                targets.set(map.mapKeys { (k, _) -> k.name })
            }
            variant.sources.assets?.addGeneratedSourceDirectory(licences, EngineAssets::outputDir)
        }

        if (!skipRust) {
            val cargoBuild = tasks.register<CargoNdkBuild>("cargoBuild$name") {
                group = "rust"
                description = "Builds libartefact.so for $rustAbis"
                cargo.set(cargoExecutable)
                workspaceDir.set(cargoWorkspaceDir.absolutePath)
                ndkDir.set(providers.provider { resolveNdkDir(gradleRootDir, rustNdkVersion) })
                abis.set(rustAbis)
                apiLevel.set(26)
                outputs.upToDateWhen { false }
            }
            val bindgen = tasks.register<UniffiBindgen>("uniffiBindgen$name") {
                group = "rust"
                description = "Generates Kotlin UniFFI bindings for libartefact.so"
                cargo.set(cargoExecutable)
                workspaceDir.set(cargoWorkspaceDir.absolutePath)
                library.set(cargoBuild.flatMap { it.outputDir.file("${rustAbis.first()}/libartefact.so") })
            }
            val modelsDir = File(assetsDir, "models")
            if (modelsDir.isDirectory) {
                val models = tasks.register<OcrModels>("ocrModels$name") {
                    this.modelsDir.set(modelsDir)
                    outputs.upToDateWhen { false }
                }
                variant.sources.assets?.addGeneratedSourceDirectory(models, OcrModels::outputDir)
            }
            variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoBuild, CargoNdkBuild::outputDir)
            variant.sources.java?.addGeneratedSourceDirectory(bindgen, UniffiBindgen::outputDir)
        }
    }
}

dependencies {
    implementation(project(":backdrop"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.exifinterface)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.jna) { artifact { type = "aar" } }
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
