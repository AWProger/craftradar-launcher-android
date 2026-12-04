# Third-party sources in the ARM64 launcher

This inventory covers the FCL inputs at `6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2`. Paths below start at the engine snapshot in the source ZIP unless they start with `overlay/`. The production staging tree and ARM64 test build supplied the initial file evidence. The JRE and Cacio17 mappings were also checked against the signed ARM64 beta from CraftRadar `348fdf0162a6ca8a013fc3e194bb29508888e2dc`. Its APK SHA-256 matches the corresponding `SOURCE-MANIFEST.json`. Recheck these mappings when build inputs change.

## Components supplied as source

| Component | Build inputs and notices |
| --- | --- |
| Fold Craft Launcher | Java and Kotlin code, Gradle configuration and GPLv3 license text at `LICENSE`. The upstream dependency table names contributors, projects and licenses. [Pinned table](https://github.com/FCL-Team/FoldCraftLauncher/blob/6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2/README_EN.md#dependencies) |
| Native launcher bridges | `FCL/src/main/jni/CMakeLists.txt` names the sources for the FCL loader, JVM launch, AWT bridges, Android linker namespace helper, Vulkan and GL shims, Java Sound backend and Flite bridges. The files and build definitions accompany the engine. The namespace helper includes `androidnsbypass/LICENSE` and `LICENSE-BSD-2-Clause`. The CMake file also links dependencies supplied separately. |
| ZipFileSystem | The OpenJDK-derived implementation and its license are in `ZipFileSystem/src/main/`. |
| LWJGL Java patches | `LWJGL/3.3.3` and `LWJGL/3.4.1` contain Android-side Java changes and Gradle recipes that merge the corresponding jars. See the native AARs below for the native code. |
| Workshop pets | The overlay contains the two editable Bedrock geometries, animation JSON, textures, Microsoft MIT license text and a source-to-file mapping in `android/app/src/main/assets/workshop-pets/SOURCES.txt`. The APK carries the attribution and license. [Microsoft sample revision](https://github.com/microsoft/minecraft-samples/tree/5e04b6f719c316b0611f569af0cab7d6e9a2fb26/mclive2022_addon/mclive2022resourcepack) |

## OpenJDK runtime inputs

Each bundled runtime contains `bin-arm64.tar.xz`, `universal.tar.xz` and an FCL update counter at `FCL/src/main/jreAssets/app_runtime/java/<runtime>/`. The architecture archive's `release` metadata identifies the following source baselines. The common archives include OpenJDK notices. None of these eight runtime archives contains `src.zip`.

| Runtime | JAVA_VERSION | SOURCE recorded in release | Upstream source |
| --- | --- | --- | --- |
| jre8 | 1.8.0_482 | cea3cd4c1d7a+ | [OpenJDK 8u](https://github.com/openjdk/jdk8u/tree/cea3cd4c1d7aa70e998d45ca2e419793a550321e) |
| jre17 | 17.0.21.1 | 10ebaa9a96d1+ | [OpenJDK 17u](https://github.com/openjdk/jdk17u/tree/10ebaa9a96d18973cfd08ec6828965886945f14f) |
| jre21 | 21.0.13.1 | 7a7090bd432d+ | [OpenJDK 21u](https://github.com/openjdk/jdk21u/tree/7a7090bd432d6e8b4e6106593957513a84e7add4) |
| jre25 | 25.0.5.1 | d748fac9683a+ | [OpenJDK 25u](https://github.com/openjdk/jdk25u/tree/d748fac9683a445a8d76c40f132a83604df82efb) |

FCL imported these versions together. The matching CI artifacts came from the ZalithLauncher fork. The file names, sizes and ZIP CRC32 values match all 19 runtime tarballs in the FCL staging tree, including all eight ARM64 and universal tarballs. FCL supplies its own small numeric update counters. The comparison used the official CI job metadata and the central directory of each ZIP. It establishes a source and recipe mapping, without independently reproducing the runtime builds. [FCL import](https://github.com/FCL-Team/FoldCraftLauncher/commit/9f6a8142ae5292fdc5e3c8714800c152a583459f)

| Runtime | Android build and patch sources | Producing run | Multiarch artifact ID | ARM64 / universal CRC32 |
| --- | --- | --- | --- | --- |
| jre8 | [646c2c04](https://github.com/ZalithLauncher/Android-OpenJDK-Build/tree/646c2c04e5f87574e31bd104f3be46dc2b52df91) | [44421195461](https://github.com/ZalithLauncher/Android-OpenJDK-Build/actions/runs/44421195461) | 14481559724 | bf5ecab9 / 816bc722 |
| jre17 | [8d3afb06](https://github.com/ZalithLauncher/Android-OpenJDK-Build/tree/8d3afb06c9ba5122cd3524627bbeab6d07077384) | [44407524680](https://github.com/ZalithLauncher/Android-OpenJDK-Build/actions/runs/44407524680) | 14477555759 | 872a473a / bc98dea4 |
| jre21 | [58540ff1](https://github.com/ZalithLauncher/Android-OpenJDK-Build/tree/58540ff1dc2bf048b6a2885eb83237b7afd1cf67) | [44358584607](https://github.com/ZalithLauncher/Android-OpenJDK-Build/actions/runs/44358584607) | 14454173884 | 6477a88d / 086d5c2f |
| jre25 | [cc7dec66](https://github.com/ZalithLauncher/Android-OpenJDK-Build/tree/cc7dec66fa4c6af7e3981fd3a464e6aeec891f6d) | [44378912571](https://github.com/ZalithLauncher/Android-OpenJDK-Build/actions/runs/44378912571) | 14464797425 | b5f57a50 / 9b4d407c |

## AWT and multiplayer interfaces

For the JDK 17+ Cacio fork, all three jar names, sizes and CRC32 values match the central directory of CI artifact 10755392695. The job built commit `7c8475adb56baf2b9311078588686df87e275af2`. The values are `a4e03392` (agent, 5,480 bytes), `7436ffc9` (shared, 106,230 bytes) and `0844981d` (tta, 52,825 bytes). FCL imported the jars minutes after this build. The older Cacio 1.10 jars and ResConfHack still need their own source match. [Cacio source and build files](https://github.com/FCL-Team/caciocavallo17/tree/7c8475adb56baf2b9311078588686df87e275af2) · [Build 35872012158](https://github.com/FCL-Team/caciocavallo17/actions/runs/35872012158)

The official Terracotta v0.4.2 Java declarations for `setScanning0` and `setGuesting0` each take two strings. FCL passes a third string containing user-selected EasyTier nodes in both calls. Substituting the official binary would require an API and behavior change. The customized Rust implementation or a tested, source-built implementation of the same contract remains necessary to preserve current multiplayer behavior. [Official JNI API](https://github.com/burningtnt/Terracotta/blob/v0.4.2/ffi/TerracottaAndroidAPI.java) · [FCL customization](https://github.com/FCL-Team/FoldCraftLauncher/commit/7d2cb055989d7392cfdd929a5645210638b16b11)

## Prebuilt libraries

| Input | Evidence and remaining source identification |
| --- | --- |
| Terracotta and embedded EasyTier | `Terracotta/src/main/java` supplies the Java API. `Terracotta/src/main/jniLibs/arm64-v8a/libterracotta.so` has SHA-256 `0f5de7f7732208bac23e1befa2a7c58e23f626dcefe2a6ea41d3fc0072a6a910` before Android packaging. Cargo paths in that binary identify EasyTier `66c82d0`. FCL's node-list customization changed the Java clients and four native binaries. That commit has no Rust patch or Cargo lockfile. The staged ARM64 digest has no match among the public upstream release digests checked on 2026-12-04. The FCL table identifies Terracotta as AGPL-3.0 and EasyTier as LGPL-3.0. Recover the matching customized Rust revision and build inputs. [FCL customization](https://github.com/FCL-Team/FoldCraftLauncher/commit/7d2cb055989d7392cfdd929a5645210638b16b11) · [EasyTier revision](https://github.com/EasyTier/EasyTier/tree/66c82d0a99ae6733463e37eaa3b8c91f584c4689) · [Terracotta releases](https://github.com/burningtnt/Terracotta/releases) |
| Caciocavallo | The two directories under `FCL/src/main/assets/app_runtime` contain 1.10-SNAPSHOT and 1.19.1-SNAPSHOT jars plus helpers. FCL attributes GPL-2.0 with the Classpath exception. The JDK 17+ mapping is documented above. [FCL import](https://github.com/FCL-Team/FoldCraftLauncher/commit/3e16a4d1b0154da9f0b3bc47693c7596878da326) · [Older Android port](https://github.com/FCL-Team/caciocavallo-FCL) |
| MobileGlues and SimpleFPEWrapper | FCL identifies MobileGlues 2.0.1 in the import commit. Its AAR carries an LGPL-2.1 notice. The SimpleFPEWrapper AAR has no license-named member and upstream FCL identifies its license as LGPL-3.0. The engine ships both as AARs. Matching native source checksums or revision-to-build records remain outstanding. [MobileGlues import](https://github.com/FCL-Team/FoldCraftLauncher/commit/ef060b6401bfbc41f79827c059db73a3ebdf6150) · [SimpleFPEWrapper](https://github.com/MobileGL-Dev/SimpleFPEWrapper) |
| OpenAL Soft and Oboe | `FCL/libs/openal-soft-release.aar` carries `OPENAL-SOFT_GPL2`, `OBOE_APACHE2` and `PFFFT_LICENSE`. FCL's table attributes LGPL-2.1 to OpenAL Soft. The import replaces a compiled AAR. The precise OpenAL fork, revision and Oboe version used for this build still need matching. [Import](https://github.com/FCL-Team/FoldCraftLauncher/commit/43f164a6dc3376c93af3a6150146e430e930cc15) · [FCL OpenAL project](https://github.com/FCL-Team/OpenAL) |
| LWJGL natives, SDL, Mesa and other graphics prebuilts | Two versioned LWJGL AARs include LWJGL and subordinate notices. The SDL AAR includes SDL3 and sdl2-compat Zlib notices. Kopper-Zink includes Mesa notices. NG-GL4ES and SPIRV-Cross have AARs without license-named members. `FCL/src/main/jniLibs/arm64-v8a/` separately supplies eight raw libraries including ANGLE, Freedreno, an older gl4es and the Vulkan timeline layer. The FCL dependency table gives project links for several of these components. A comparable per-binary build record and notice check is still needed. |
| JNA natives | `scripts/fetch-jna.sh` identifies the original Maven artifacts `net.java.dev.jna:jna:<version>@aar`, ABI path and extraction command for 5.13.0, 5.14.0, 5.15.0, 5.16.0, 5.17.0, 5.18.0 and 5.19.1. FCL identifies the upstream Apache-2.0 / LGPL-2.1 alternatives. These coordinates allow verification against the distributed native files. [Pinned extraction recipe](https://github.com/FCL-Team/FoldCraftLauncher/blob/6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2/scripts/fetch-jna.sh) · [Upstream](https://github.com/java-native-access/jna) |
| Game startup jars | `FCL/src/main/assets/game/` includes HMCLTransformerDiscoveryService-1.0.jar, MioLaunchWrapper.jar and MioLibPatcher.jar. Their JAR manifests inspected here contain no source revision. FCL's Gradle task writes SHA-1 files for the two Mio jars to support asset updates. Those checksums identify payloads; the build still needs a source and license mapping for them and embedded dependencies. |

## Minecraft textures

The CraftRadar overlay ships the attributed Steve texture in `android/app/src/main/res/drawable-nodpi/lobby_skin.png` and its notice in `android/app/src/main/assets/credits/steve.txt`. The named Mojang sample revision reserves rights and refers to the Minecraft EULA. The evidence reviewed here establishes provenance. Permission to redistribute this texture in a standalone launcher and its source ZIP remains unconfirmed. FCL separately contains `FCL/src/main/assets/img/{alex,steve}.png`; the overlay credit identifies only the overlay's texture. [Pinned Mojang license](https://github.com/Mojang/bedrock-samples/blob/15701fa9c13923f12662984c32c124327e40e3d3/LICENSE.md)
