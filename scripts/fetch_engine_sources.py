"""Fetch pinned source files used by the Android launcher for inspection."""
import argparse
from pathlib import Path
import subprocess

UPSTREAM = "https://github.com/FCL-Team/FoldCraftLauncher.git"
REVISION = "6ffc6487d12ffdd9aa06b504ad436bbb2cb5d7d2"
SOURCE_PATTERNS = (
    "/LICENSE", "/README_EN.md", "**/LICENSE*", "**/COPYING*", "**/NOTICE*",
    "/FCL/src/main/java/**/*.java", "/FCL/src/main/java/**/*.kt",
    "/FCL/src/main/jni/**/*.c", "/FCL/src/main/jni/**/*.cpp",
    "/FCL/src/main/jni/**/*.h", "/FCL/src/main/jni/**/*.hpp",
    "**/CMakeLists.txt", "**/build.gradle.kts", "/settings.gradle.kts",
    "/gradle/libs.versions.toml", "/Terracotta/src/**/*.kt", "/Terracotta/src/**/*.java",
    "/ZipFileSystem/src/**/*.java", "/ZipFileSystem/src/**/*.kt",
)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    components = {
        "fcl": (UPSTREAM, REVISION, SOURCE_PATTERNS),
        "cacio17": ("https://github.com/FCL-Team/caciocavallo17.git",
                    "7c8475adb56baf2b9311078588686df87e275af2",
                    ("**/*.java", "**/pom.xml", "**/LICENSE*", "**/COPYING*", "**/NOTICE*", "/README*")),
    }
    for version, upstream_rev, recipe_rev in (
        (8, "cea3cd4c1d7aa70e998d45ca2e419793a550321e", "646c2c04e5f87574e31bd104f3be46dc2b52df91"),
        (17, "10ebaa9a96d18973cfd08ec6828965886945f14f", "8d3afb06c9ba5122cd3524627bbeab6d07077384"),
        (21, "7a7090bd432d6e8b4e6106593957513a84e7add4", "58540ff1dc2bf048b6a2885eb83237b7afd1cf67"),
        (25, "d748fac9683a445a8d76c40f132a83604df82efb", "cc7dec66fa4c6af7e3981fd3a464e6aeec891f6d"),
    ):
        components[f"openjdk{version}"] = (
            f"https://github.com/openjdk/jdk{version}u.git", upstream_rev,
            ("**/src/**/*.java", "**/src/**/*.c", "**/src/**/*.cpp", "**/src/**/*.h", "**/src/**/*.hpp",
             "**/make/**/*.gmk", "**/LICENSE*", "**/ASSEMBLY_EXCEPTION", "**/ADDITIONAL_LICENSE_INFO", "/README*"),
        )
        components[f"android-jdk{version}-recipe"] = (
            "https://github.com/ZalithLauncher/Android-OpenJDK-Build.git", recipe_rev,
            ("**/*.sh", "**/*.patch", "**/*.diff", "**/*.py", "**/*.yml", "**/*.yaml",
             "**/Dockerfile*", "**/Makefile*", "**/LICENSE*", "**/COPYING*", "/README*"),
        )
    parser.add_argument("directory", type=Path, help="new directory outside this repository")
    parser.add_argument("--component", choices=components, default="fcl")
    args = parser.parse_args()
    target = args.directory.resolve()
    if target.is_relative_to(Path(__file__).resolve().parents[1]) or target.exists():
        parser.error("choose a new directory outside this repository")
    target.mkdir(parents=True)
    upstream, revision, patterns = components[args.component]
    git = ["git", "-C", str(target)]
    subprocess.run([*git, "init", "--quiet"], check=True)
    subprocess.run([*git, "remote", "add", "origin", upstream], check=True)
    subprocess.run([*git, "config", "remote.origin.promisor", "true"], check=True)
    subprocess.run([*git, "config", "remote.origin.partialclonefilter", "blob:none"], check=True)
    subprocess.run([*git, "fetch", "--depth=1", "--filter=blob:none", "--no-tags", "origin", revision], check=True)
    actual = subprocess.check_output([*git, "rev-parse", "FETCH_HEAD"], text=True).strip()
    if actual != revision:
        raise SystemExit("The fetched revision differs from the release pin.")
    subprocess.run([*git, "sparse-checkout", "set", "--no-cone", "--stdin"],
                   input="\n".join(patterns) + "\n", text=True, check=True)
    subprocess.run([*git, "checkout", "--quiet", "--detach", revision], check=True)
    print(f"{args.component}: {target} ({actual})")


if __name__ == "__main__":
    main()
