#!/usr/bin/env python3
"""Run a V5 or V6 recovery fixture in an independent Forge GameTest checkout."""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile

parser = argparse.ArgumentParser()
parser.add_argument("--offline", action="store_true")
parser.add_argument("--relief", action="store_true", help="Use the V6 new-world preset.")
parser.add_argument("--matrix", action="store_true", help="Check authoritative catch-up in three dimensions.")
parser.add_argument("--pristine", action="store_true", help="Digest 768 pre-simulation snapshots.")
parser.add_argument("--reference", action="store_true", help="Use reference terrain, ore, lighting and ordering paths in the digest test.")
args = parser.parse_args()
if args.matrix and args.pristine or args.reference and not args.pristine:
    parser.error("Select one fixture. --reference requires --pristine.")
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
        "type": "minecraft:function", "function": "abto:pristine_digest" if args.pristine else "abto:authority_determinism" if args.matrix else "abto:strict_transfer",
        "environment": "minecraft:default", "structure": "forge:empty3x3x3", "max_ticks": 1000000}))
    (resources / "abto.audit.mixins.json").write_text(json.dumps({
        "required": True, "minVersion": "0.8", "package": "com.abto.gametest.mixin",
        "compatibilityLevel": "JAVA_21", "mixins": ["OrderedTestWorldMixin"], "injectors": {"defaultRequire": 1}}))
    audit = "abto.auditRelief" if args.relief else "abto.auditColumnOrder"
    with (test / "server/build.gradle").open("a") as script:
        script.write("""
minecraft.runs.named('gameTestServer') {
    args '--mixin.config', 'abto.audit.mixins.json'
    systemProperty 'abto.auditOrdered', 'true'
    systemProperty '%s', 'true'
    systemProperty 'abto.auditCatchup', '%s'
    def reference = '%s'
    for (String option in ['nativeOre', 'scalarVeinWrites', 'scalarRelief', 'nativeCandidateLight', 'denseCandidateGraph']) {
        systemProperty 'abto.' + option, reference
    }
    systemProperty 'abto.diagnosticNativeRockWrites', '%s'
    systemProperty 'abto.auditRebuildBaseline', 'true'
}
""" % (audit, str(args.matrix).lower(), str(args.reference).lower(), str(args.reference).lower()))
    wrapper = test / ("gradlew.bat" if os.name == "nt" else "gradlew")
    command = [str(wrapper), "-p", str(test), ":server:runGameTestServer", "--console=plain"]
    if args.offline:
        command.append("--offline")
    result = subprocess.run(command, cwd=test, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            text=True, errors="replace", timeout=600)
    markers = ("ABTO_BASELINE_RECONSTRUCTION_PASS", "ABTO_CACHE_PASS", "ABTO_VERIFIED_RECOVERY_PASS",
               "ABTO_STRICT_TRANSFER_PASS", "ABTO_DEMAND_ADMISSION_PASS", "ABTO_READY_SELECTION_PASS")
    if args.matrix:
        markers = ("ABTO_AUTHORITY_DETERMINISM_PASS comparisons=18",)
    if args.pristine:
        markers = ("ABTO_PRISTINE_DIGEST_PASS samples=768",)
    if result.returncode or not all(marker in result.stdout for marker in markers):
        print(result.stdout[-8000:])
        raise SystemExit("World generation fixture failed")
    for line in result.stdout.splitlines():
        if any(marker in line for marker in markers):
            print(line[line.index("ABTO_"):])
