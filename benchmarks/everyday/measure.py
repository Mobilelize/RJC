"""Compares ordinary Java with the same source as native code: python benchmarks/everyday/measure.py [rounds]

Needs build/rjc-cli (gradlew :compiler:installRjc). Builds both, then runs them in turns, each in a new JVM, never at the same time.
"""
import glob
import os
import statistics
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
OUT = os.path.join(ROOT, "build", "everyday-speed")
LIB = os.pathsep.join(glob.glob(os.path.join(ROOT, "build", "rjc-cli", "lib", "*.jar")))


def do(*command):
    run = subprocess.run(command, capture_output=True, text=True, timeout=280)
    if run.returncode:
        sys.exit(run.stdout + run.stderr)
    return run.stdout


work, measure, jar = os.path.join(HERE, "src", "speed", "Work.java"), os.path.join(HERE, "Measure.java"), os.path.join(OUT, "work.jar")
plain, app = os.path.join(OUT, "plain"), os.path.join(OUT, "app")
os.makedirs(plain, exist_ok=True)
os.makedirs(app, exist_ok=True)
do("javac", "-d", plain, work, measure)
do("java", "-cp", LIB, "dev.rjc.compiler.Rjc", "build", "--out", jar, os.path.join(HERE, "src"))
do("javac", "-d", app, "-cp", jar, measure)
rows = {}
for turn in range(int(sys.argv[1]) if len(sys.argv) > 1 else 3):
    for kind, path in (("java", plain), ("native", jar + os.pathsep + app)):
        for line in do("java", "-Xmx1g", "--enable-native-access=ALL-UNNAMED", "-cp", path, "Measure").splitlines():
            name, result, median, _ = line.split()
            row = rows.setdefault(name, {"java": [], "native": [], "result": result})
            if row["result"] != result:
                sys.exit(f"{name}: another result, {result} and {row['result']}")
            row[kind].append(int(median) / 1000)
print("| Work | Java, us | Native, us | Java / native | Java, all runs | Native, all runs |\n| --- | ---: | ---: | ---: | --- | --- |")
for name, row in rows.items():
    java, native = statistics.median(row["java"]), statistics.median(row["native"])
    print(f"| {name} | {java:.0f} | {native:.0f} | {java / native:.2f} | {', '.join(f'{v:.0f}' for v in row['java'])} | {', '.join(f'{v:.0f}' for v in row['native'])} |")
