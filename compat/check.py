"""Load the mod with the real Minecraft, Fabric Loader and mods, without a window.

Nothing is drawn. The check finds missing dependencies, mixins that do not apply, and
classes, methods and fields that no longer exist. It cannot find wrong images.
"""

import json
import os
import shutil
import subprocess
import sys
from dataclasses import dataclass, field
from pathlib import Path

from run import MANIFEST, newest_stable, project_versions, read_json, read_url, short_version

FABRIC = "https://meta.fabricmc.net/v2/versions/loader"
HARNESS = Path(__file__).resolve().parent / "harness"
CACHE = Path(os.environ.get("COMPAT_CACHE", Path.home() / ".cache/compatibility-check"))


@dataclass
class Result:
    """available is False if another project has nothing for this Minecraft version yet."""

    passed: bool
    reason: str = ""
    available: bool = True
    versions: dict = field(default_factory=dict)


def fetch(url, name=None):
    """Download a file once and return its path."""
    path = CACHE / (name or url.split("://", 1)[1].replace("/", "_"))
    if not path.exists():
        path.parent.mkdir(parents=True, exist_ok=True)
        temporary = path.with_name(path.name + ".part")
        temporary.write_bytes(read_url(url))
        temporary.replace(path)
    return path


def fetch_mod(version):
    files = version["files"]
    file = next((f for f in files if f["primary"]), files[0])
    return fetch(file["url"], f"{version['id']}-{file['filename']}")


def collect_mods(version, minecraft, found):
    """Add a mod and everything that it requires on Modrinth."""
    if version["project_id"] in found:
        return
    found[version["project_id"]] = version
    for need in version["dependencies"]:
        if need["dependency_type"] != "required" or need["project_id"] in found:
            continue
        other = newest_stable(project_versions(need["project_id"], minecraft, "fabric"))
        if other:
            collect_mods(other, minecraft, found)


def allowed_on_linux(library):
    """Follow the rules of the launcher for Linux on x86-64."""
    allowed = "rules" not in library
    for rule in library.get("rules", []):
        if rule.get("os", {}).get("name", "linux") == "linux":
            allowed = rule["action"] == "allow"
    return allowed


def minecraft_files(minecraft):
    """Return the game, its libraries and the Java version that it needs."""
    versions = read_json(MANIFEST)["versions"]
    meta = read_json(next(v["url"] for v in versions if v["id"] == minecraft))
    client = fetch(meta["downloads"]["client"]["url"], f"minecraft-{minecraft}.jar")
    libraries = {
        library["name"]: fetch(library["downloads"]["artifact"]["url"])
        for library in meta["libraries"]
        if allowed_on_linux(library) and "artifact" in library.get("downloads", {})
    }
    return client, libraries, meta["javaVersion"]["majorVersion"]


def fabric_files(minecraft):
    """Return the version of Fabric Loader and its libraries, or None."""
    loaders = [entry["loader"] for entry in read_json(f"{FABRIC}/{minecraft}")]
    if not loaders:
        return None
    loader = next((x for x in loaders if x["stable"]), loaders[0])["version"]
    profile = read_json(f"{FABRIC}/{minecraft}/{loader}/profile/json")
    libraries = {}
    for library in profile["libraries"]:
        group, name, version = library["name"].split(":")
        path = f"{group.replace('.', '/')}/{name}/{version}/{name}-{version}.jar"
        libraries[library["name"]] = fetch(library["url"] + path)
    return loader, libraries


def build_harness(classpath, folder):
    """Compile the small mod that runs the check."""
    classes = folder / "harness"
    sources = [str(path) for path in (HARNESS / "src").rglob("*.java")]
    subprocess.run(
        ["javac", "-nowarn", "-proc:none", "--release", "21", "-d", str(classes)]
        + ["-cp", os.pathsep.join(map(str, classpath))]
        + sources,
        check=True,
    )
    shutil.copy(HARNESS / "fabric.mod.json", classes)
    jar = folder / "compat-check.jar"
    subprocess.run(["jar", "--create", "--file", jar, "-C", classes, "."], check=True)
    return jar


def check(state, minecraft, dependency, artifact, folder):
    """Start Fabric Loader up to the point where the game would begin."""
    fabric = fabric_files(minecraft)
    if fabric is None:
        return Result(False, "Fabric Loader does not support it", available=False)
    loader, loader_libraries = fabric
    found = {}
    collect_mods(dependency, minecraft, found)
    versions = {}
    for companion in state["companions"]:
        version = newest_stable(project_versions(companion["slug"], minecraft, "fabric"))
        if version is None:
            return Result(False, f"no {companion['name']} for it", available=False)
        # A mod may need an exact version of another one, so that one stays.
        collect_mods(version, minecraft, found)
        versions[companion["name"]] = short_version(found[version["project_id"]])
    versions["Fabric Loader"] = loader

    client, libraries, java = minecraft_files(minecraft)
    # Fabric Loader brings its own version of a few libraries.
    ours = {name.rsplit(":", 1)[0] for name in loader_libraries}
    classpath = list(loader_libraries.values())
    classpath += [
        path for name, path in libraries.items() if ":".join(name.split(":")[:2]) not in ours
    ]
    mods = folder / "mods"
    mods.mkdir()
    for version in found.values():
        shutil.copy(fetch_mod(version), mods)
    shutil.copy(artifact, mods / "tested-mod.jar")
    shutil.copy(build_harness(loader_libraries.values(), folder), mods)

    report = folder / "report.json"
    command = ["java", f"-Dfabric.gameJarPath={client}", f"-Dcompat.report={report}"]
    command += [f"-Dcompat.mod={state['mod_id']}", "-Djava.awt.headless=true"]
    command += ["-cp", os.pathsep.join(map(str, classpath))]
    command += ["net.fabricmc.loader.impl.launch.knot.KnotClient"]
    command += ["--gameDir", str(folder), "--version", minecraft, "--accessToken", "0"]
    try:
        process = subprocess.run(
            command, cwd=folder, capture_output=True, text=True, timeout=600
        )
    except subprocess.TimeoutExpired:
        return Result(False, "the check did not finish within 10 minutes")
    output = process.stdout + process.stderr
    if not report.exists():
        if "UnsupportedClassVersionError" in output:
            sys.exit(f"Minecraft {minecraft} needs Java {java}. Use it to run this check.")
        return Result(False, output)
    problems = json.loads(report.read_text(encoding="utf-8"))
    return Result(not problems, "\n".join(problems), versions=versions)
