"""Compare an old iron-only save with disposable control and upgraded copies."""
# Share immutable runtime dependencies; retain independent worlds/configuration.
from pathlib import Path as _shared_runtime_Path
import sys as _shared_runtime_sys
_shared_runtime_root = next((p for p in _shared_runtime_Path(__file__).resolve().parents
    if (p / '.agents/python/shared_runtime.py').is_file()), None)
if _shared_runtime_root is None:
    from shutil import copy2 as _shared_runtime_copy2, copyfile as _shared_runtime_copyfile, copytree as _shared_runtime_copytree
else:
    _shared_runtime_sys.path.insert(0, str(_shared_runtime_root / '.agents/python'))
    from shared_runtime import copy2 as _shared_runtime_copy2, copyfile as _shared_runtime_copyfile, copytree as _shared_runtime_copytree


import argparse
import json
import shutil
import subprocess
from pathlib import Path

from qualify_110 import FORGE_JAR, checked_orespawn_sha256, digest, world_fingerprint, write_json
from ci_runtime import FORGE_HASH


OLD_MINE_BUILD = "58BAA8A5A69B904ED18387C48D8E4CE63B1C411A6DF06C3056B720C6228604A5"


def captured_settings(value):
    """Ignore only OreSpawn's refreshed display version for this mod's source rows."""
    if isinstance(value, list):
        return [captured_settings(item) for item in value]
    if not isinstance(value, dict):
        return value
    own_source = value.get("owner") == "realisticdeposits" and str(value.get("source_id", "")).startswith("realisticdeposits:")
    return {key: captured_settings(item) for key, item in value.items()
            if not (own_source and key == "owner_version")}


def run(java, root, phase):
    command = [str(java), "-Xms256m", "-Xmx2G", "-XX:ActiveProcessorCount=2",
               "-Drd.coal.upgrade=true", f"-Drd.coal.phase={phase}", "-jar", FORGE_JAR, "nogui"]
    with (root / f"{phase}.log").open("w", encoding="utf-8") as output:
        process = subprocess.Popen(command, cwd=root, stdout=output, stderr=subprocess.STDOUT,
                                   creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        try:
            code = process.wait(timeout=240)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()
            raise AssertionError("Upgrade fixture timed out; retain its evidence")
    text = (root / f"{phase}.log").read_text(encoding="utf-8", errors="replace")
    assert code == 0 and f"RD_COAL_UPGRADE_PASS {phase}" in text, f"{root.name}/{phase} failed"
    assert not [line for line in text.splitlines() if ("/ERROR]" in line or "/FATAL]" in line)
                and "FML appears to be missing any signature data" not in line], text[-4000:]
    assert not list((root / "crash-reports").glob("*"))
    _shared_runtime_copy2(root / "logs/fml-server-latest.log", root / f"{phase}.fml.log")
    print(f"PASS {root.name}/{phase}", flush=True)
    return json.loads((root / f"coal-upgrade-{phase}.json").read_text(encoding="utf-8"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("java", "runtime", "mod", "old-mod", "orespawn", "probe", "output"):
        parser.add_argument("--" + name, required=True, type=Path)
    parser.add_argument("--local-orespawn-sha256", help="Explicit checksum for an optional unpublished test candidate")
    parser.add_argument("--old-mod-sha256", help="Exact checksum of a different, explicitly selected old release")
    parser.add_argument("--new-rules", choices=("coal", "diamond", "gold"), default="coal")
    parser.add_argument("--mineralogy", type=Path)
    parser.add_argument("--legacy-profile", type=Path,
                        help="Read-only geology reference for a separate legacy-coal-layer comparison")
    args = parser.parse_args()
    assert not args.output.exists(), "Keep old evidence and choose a new output"
    assert digest(args.old_mod) == (args.old_mod_sha256 or OLD_MINE_BUILD).upper()
    assert digest(args.runtime / FORGE_JAR) == FORGE_HASH
    checked_orespawn_sha256(args.orespawn, args.local_orespawn_sha256)
    args.output.mkdir(parents=True)
    root = args.output / "source"
    root.mkdir()
    _shared_runtime_copytree(args.runtime / "libraries", root / "libraries")
    for name in (FORGE_JAR, "minecraft_server.1.10.2.jar", "eula.txt"):
        _shared_runtime_copy2(args.runtime / name, root / name)
    (root / "mods").mkdir()
    for source in (args.old_mod, args.orespawn, args.probe):
        _shared_runtime_copy2(source, root / "mods" / source.name)
    if args.mineralogy:
        _shared_runtime_copy2(args.mineralogy, root / "mods" / args.mineralogy.name)
    if args.legacy_profile:
        profile = json.loads(args.legacy_profile.read_text(encoding="utf-8"))
        profile["ores"] = {key: value for key, value in profile["ores"].items()
                           if not key.startswith("realisticdeposits:")}
        profile.pop("ore_sources", None)
        profile["geology_mode"] = "legacy"
        profile["cyano"].update(realistic_coal_layers=True,
                                 sedimentary_rocks=["mineralogy:shale", "minecraft:coal_ore",
                                                    "mineralogy:siltstone", "minecraft:sandstone"])
        write_json(root / "config/orespawn-worldgen.json", profile)
    (root / "server.properties").write_text(
        "level-name=coal-upgrade-world\nlevel-seed=3346071746553592696\nlevel-type=FLAT\n"
        "generator-settings=3;minecraft:bedrock,127*minecraft:stone,minecraft:grass;1;decoration\n"
        "server-ip=127.0.0.1\nserver-port=48773\nonline-mode=false\ngenerate-structures=false\n"
        "view-distance=3\nmax-tick-time=-1\nallow-nether=false\nspawn-animals=false\nspawn-monsters=false\n",
        encoding="utf-8", newline="\n")
    for name in ("ops.json", "whitelist.json", "banned-ips.json", "banned-players.json"):
        write_json(root / name, [])
    first = run(args.java, root, "first")
    source_hash = world_fingerprint(root / "coal-upgrade-world")
    profile_relative = "coal-upgrade-world/serverconfig/orespawn-worldgen.json"
    original_profile = json.loads((root / profile_relative).read_text(encoding="utf-8"))
    original_config = digest(root / "config/realisticdeposits/deposits/vanilla.json")
    completed = {}
    for name in ("control", "upgraded"):
        target = args.output / name
        _shared_runtime_copytree(root, target)
        if name == "upgraded":
            # Replace the jar only in the disposable upgraded copy.
            _shared_runtime_copy2(args.mod, target / "mods" / args.old_mod.name)
        report = run(args.java, target, "complete")
        reload = run(args.java, target, "reload")
        assert first["old_terrain"] == report["old_terrain"] == reload["old_terrain"]
        assert first["chest"] == report["chest"] == reload["chest"]
        assert report["raw_marker"] and reload["raw_marker"]
        assert report["later_terrain"] == reload["later_terrain"]
        profile = json.loads((target / profile_relative).read_text(encoding="utf-8"))
        assert captured_settings(profile) == captured_settings(original_profile), "World settings were changed"
        assert digest(target / "config/realisticdeposits/deposits/vanilla.json") == original_config
        new_rule = {"diamond": "overworld_diamond_", "gold": "overworld_gold_",
                    "coal": "overworld_coal_measures"}[args.new_rules]
        assert not any(new_rule in key for key in profile["ores"]), "New rules were injected into an old world"
        completed[name] = report
    assert completed["control"] == completed["upgraded"], "The update changed later-generated terrain or coal supply"
    assert world_fingerprint(root / "coal-upgrade-world") == source_hash
    write_json(args.output / "results.json", {"passed": True, "boots": 5, "source_unchanged": True,
                                              "control_matches_upgrade": True})


if __name__ == "__main__":
    main()
