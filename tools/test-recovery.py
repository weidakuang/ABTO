#!/usr/bin/env python3
"""Run a V5 recovery fixture in an independent Forge GameTest checkout."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

parser = argparse.ArgumentParser()
parser.add_argument("--offline", action="store_true")
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
env = dict(os.environ)
for name in ("OPENAI_API_KEY", "ABTO_KEYSTORE_PASSWORD", "ABTO_AUTHORITY_DIR"):
    env.pop(name, None)
with tempfile.TemporaryDirectory(prefix="abto-recovery-") as tmp:
    test = Path(tmp) / "source"
    shutil.copytree(root, test, ignore=shutil.ignore_patterns(
        ".git", ".gradle", "build", "run", ".private", "config", "__pycache__", "*.pk8", "*.p12", "*.pass"))
    resources = test / "server/src/gametest/resources"
    instances = resources / "data/abto/test_instance"
    for file in instances.glob("*.json"):
        file.unlink()
    (instances / "recovery.json").write_text(json.dumps({
        "type": "minecraft:function", "function": "abto:strict_transfer",
        "environment": "minecraft:default", "structure": "forge:empty3x3x3", "max_ticks": 1000000}))
    (resources / "abto.audit.mixins.json").write_text(json.dumps({
        "required": True, "minVersion": "0.8", "package": "com.abto.gametest.mixin",
        "compatibilityLevel": "JAVA_21", "mixins": ["OrderedTestWorldMixin"], "injectors": {"defaultRequire": 1}}))
    with (test / "server/build.gradle").open("a") as script:
        script.write("""
minecraft.runs.named('gameTestServer') {
    args '--mixin.config', 'abto.audit.mixins.json'
    systemProperty 'abto.auditOrdered', 'true'
    systemProperty 'abto.auditColumnOrder', 'true'
    systemProperty 'abto.auditRebuildBaseline', 'true'
}
""")
    wrapper = test / ("gradlew.bat" if os.name == "nt" else "gradlew")
    command = [str(wrapper), "-p", str(test), ":server:runGameTestServer", "--console=plain"]
    if args.offline:
        command.append("--offline")
    result = subprocess.run(command, cwd=test, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            text=True, errors="replace", timeout=600)
    markers = ("ABTO_BASELINE_RECONSTRUCTION_PASS", "ABTO_CACHE_PASS", "ABTO_VERIFIED_RECOVERY_PASS",
               "ABTO_STRICT_TRANSFER_PASS", "ABTO_DEMAND_ADMISSION_PASS", "ABTO_READY_SELECTION_PASS")
    if result.returncode or not all(marker in result.stdout for marker in markers):
        print(result.stdout[-8000:])
        raise SystemExit("V5 recovery fixture failed")
    for line in result.stdout.splitlines():
        if any(marker in line for marker in markers):
            print(line[line.index("ABTO_"):])
