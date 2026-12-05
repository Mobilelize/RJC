#!/usr/bin/env python3
"""Small strict RJC prototype. Not a Java parser or compatibility compiler."""

from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
import unicodedata
from dataclasses import dataclass
from pathlib import Path

JAVA_RESERVED = set("""abstract assert boolean break byte case catch char class const continue default
do double else enum extends final finally float for goto if implements import instanceof int interface
long native new package private protected public return short static strictfp super switch synchronized
this throw throws transient try void volatile while true false null _ var yield record sealed permits""".split())
RUNTIME_TYPE = "dev.rjc.runtime.RjcBuffer"

class CompileError(Exception):
    pass


@dataclass
class Owner:
    java_name: str
    line: int
    state: str = "live"
    borrows: dict[str, str] | None = None

    def __post_init__(self) -> None:
        self.borrows = {}


@dataclass
class View:
    owner: str
    kind: str
    java_name: str
    line: int
    live: bool = True


def fail(path: Path, line: int, message: str) -> CompileError:
    return CompileError(f"{path}:{line}: error: {message}")


def checked_integer(path: Path, line: int, text: str, bits: int, role: str) -> int:
    negative = text.startswith("-")
    digits = text[1:] if negative else text
    normalized = "".join(str(unicodedata.decimal(char)) for char in digits).lstrip("0") or "0"
    # Avoid Python's integer conversion limit on arbitrarily long source literals.
    if len(normalized) > 19:
        raise fail(path, line, f"{role} is outside signed {bits}-bit range")
    value = int(normalized) * (-1 if negative else 1)
    if value < -(1 << (bits - 1)) or value >= (1 << (bits - 1)):
        raise fail(path, line, f"{role} is outside signed {bits}-bit range")
    return value


def compile_source(source_path: Path, out_dir: Path, class_name: str) -> None:
    if not re.fullmatch(r"[A-Za-z_$][A-Za-z0-9_$]*", class_name):
        raise CompileError("class name must be a simple Java identifier")
    if class_name in JAVA_RESERVED:
        raise CompileError(f"class name '{class_name}' is reserved in Java")
    if class_name in {"java", "dev"}:
        raise CompileError(f"class name '{class_name}' conflicts with a generated package reference")
    try:
        source = source_path.read_text(encoding="utf-8")
    except UnicodeDecodeError as error:
        raise CompileError(f"{source_path}: error: source is not valid UTF-8") from error
    owners: dict[str, Owner] = {}
    views: dict[str, View] = {}
    java: list[str] = []
    declarations: list[str] = []

    for number, original in enumerate(source.splitlines(), 1):
        line = original.split("//", 1)[0].strip()
        if not line:
            continue
        match = re.fullmatch(r"owned Buffer (\w+) = allocate\((\d+)\);", line)
        if match:
            name, size = match.groups()
            size = checked_integer(source_path, number, size, 64, "buffer size")
            if name in owners or name in views:
                raise fail(source_path, number, f"'{name}' is already declared")
            if size < 4 or size % 4:
                raise fail(source_path, number, "buffer size must be a positive multiple of 4")
            java_name = f"$rjcOwner{len(owners)}"
            owners[name] = Owner(java_name, number)
            declarations.append(f"        {RUNTIME_TYPE} {java_name} = null;")
            java.append(f"        {java_name} = new {RUNTIME_TYPE}({size}L);")
            continue

        match = re.fullmatch(r"owned Buffer (\w+) = move\((\w+)\);", line)
        if match:
            target, source_name = match.groups()
            owner = live_owner(source_path, number, owners, source_name)
            if target in owners or target in views:
                raise fail(source_path, number, f"'{target}' is already declared")
            if owner.borrows:
                raise fail(source_path, number, "cannot move a buffer with live borrows")
            java_name = f"$rjcOwner{len(owners)}"
            owners[target] = Owner(java_name, number)
            owner.state = "moved"
            declarations.append(f"        {RUNTIME_TYPE} {java_name} = null;")
            java.append(f"        {java_name} = {owner.java_name};")
            continue

        match = re.fullmatch(r"borrowed (readonly|mutable) BufferView (\w+) = (\w+)\.borrow(_mut)?\(\);", line)
        if match:
            declared_kind, view_name, owner_name, mutable_suffix = match.groups()
            owner = live_owner(source_path, number, owners, owner_name)
            kind = "mutable" if mutable_suffix else "readonly"
            if kind != declared_kind:
                raise fail(source_path, number, "borrow declaration and borrow method disagree")
            if view_name in owners or view_name in views:
                raise fail(source_path, number, f"'{view_name}' is already declared")
            if kind == "mutable" and owner.borrows:
                raise fail(source_path, number, "mutable borrow conflicts with a live borrow")
            if kind == "readonly" and any(k == "mutable" for k in owner.borrows.values()):
                raise fail(source_path, number, "immutable borrow conflicts with a live mutable borrow")
            java_name = f"$rjcBorrow{len(views)}"
            views[view_name] = View(owner_name, kind, java_name, number)
            owner.borrows[view_name] = kind
            declarations.append(f"        {RUNTIME_TYPE}.View {java_name} = null;")
            java.append(f"        {java_name} = {owner.java_name}.borrow({str(kind == 'mutable').lower()});")
            continue

        match = re.fullmatch(r"print\((\w+)\.readInt\((-?\d+)\)\);", line)
        if match:
            name, offset = match.groups()
            offset = str(checked_integer(source_path, number, offset, 64, "byte offset"))
            java.append(f"        java.lang.System.out.println({read_expr(source_path, number, name, offset, owners, views)});")
            continue

        match = re.fullmatch(r"(\w+)\.writeInt\((-?\d+),\s*(-?\d+)\);", line)
        if match:
            name, offset, value = match.groups()
            offset = checked_integer(source_path, number, offset, 64, "byte offset")
            value = checked_integer(source_path, number, value, 32, "integer value")
            target = writable_expr(source_path, number, name, owners, views)
            java.append(f"        {target}.writeInt({offset}L, {value});")
            continue

        match = re.fullmatch(r"(\w+)\.close\(\);", line)
        if match:
            name = match.group(1)
            if name in views:
                view = views[name]
                if not view.live:
                    raise fail(source_path, number, f"borrow '{name}' is already released")
                view.live = False
                del owners[view.owner].borrows[name]
                java.append(f"        {view.java_name}.close();")
            elif name in owners:
                if owners[name].state == "released":
                    raise fail(source_path, number, f"buffer '{name}' is already released")
                owner = live_owner(source_path, number, owners, name)
                if owner.borrows:
                    raise fail(source_path, number, "cannot release a buffer with live borrows")
                owner.state = "released"
                java.append(f"        {owner.java_name}.close();")
            else:
                raise fail(source_path, number, f"unknown buffer or view '{name}'")
            continue

        raise fail(source_path, number, "unsupported statement in the Stage 1 subset")

    for name, view in views.items():
        if view.live:
            raise fail(source_path, view.line, f"borrowed view '{name}' is not released")
    for name, owner in owners.items():
        if owner.state == "live":
            raise fail(source_path, owner.line, f"owned buffer '{name}' is not explicitly released")

    out_dir.mkdir(parents=True, exist_ok=True)
    runtime = (Path(__file__).resolve().parents[1] / "runtime" / "src" / "main"
               / "java" / "dev" / "rjc" / "runtime" / "RjcBuffer.java")
    generated = out_dir / f"{class_name}.java"
    resources = "; ".join(
        [f"{RUNTIME_TYPE} $rjcResource{index} = {owner.java_name}"
         for index, owner in enumerate(owners.values())]
        + [f"{RUNTIME_TYPE}.View $rjcView{index} = {view.java_name}"
           for index, view in enumerate(views.values())]
    )
    cleanup = ("            try (" + resources + ") {\n            }\n"
               if resources else "")
    generated.write_text(
        "public final class " + class_name + " {\n"
        "    public static void main(java.lang.String[] args) {\n"
        + "\n".join(declarations) + "\n"
        "        java.lang.Throwable $rjcPrimary = null;\n"
        "        try {\n" + "\n".join(java) + "\n"
        "        } catch (java.lang.RuntimeException | java.lang.Error $rjcBodyFailure) {\n"
        "            $rjcPrimary = $rjcBodyFailure;\n"
        "            throw $rjcBodyFailure;\n"
        "        } finally {\n"
        + (cleanup + "            catch (java.lang.RuntimeException | java.lang.Error $rjcCleanupFailure) {\n"
           "                if ($rjcPrimary == null) throw $rjcCleanupFailure;\n"
           "                if ($rjcPrimary != $rjcCleanupFailure) $rjcPrimary.addSuppressed($rjcCleanupFailure);\n"
           "            }\n" if resources else "")
        + "\n        }\n    }\n}\n",
        encoding="utf-8",
    )
    javac = shutil.which("javac")
    if javac is None:
        raise CompileError("javac is required to emit JVM class files")
    result = subprocess.run(
        [javac, "-d", str(out_dir), str(runtime), str(generated)],
        text=True,
        capture_output=True,
        check=False,
    )
    if result.returncode:
        raise CompileError(result.stderr.strip() or "javac failed")


def live_owner(path: Path, line: int, owners: dict[str, Owner], name: str) -> Owner:
    if name not in owners:
        raise fail(path, line, f"unknown owned buffer '{name}'")
    owner = owners[name]
    if owner.state == "moved":
        raise fail(path, line, f"use of moved buffer '{name}'")
    if owner.state == "released":
        raise fail(path, line, f"use of released buffer '{name}'")
    return owner


def read_expr(path: Path, line: int, name: str, offset: str,
              owners: dict[str, Owner], views: dict[str, View]) -> str:
    if name in views:
        view = views[name]
        if not view.live:
            raise fail(path, line, f"use of released borrow '{name}'")
        return f"{view.java_name}.readInt({offset}L)"
    owner = live_owner(path, line, owners, name)
    if owner.borrows:
        raise fail(path, line, "cannot access owner while a borrow is live")
    return f"{owner.java_name}.readInt({offset}L)"


def writable_expr(path: Path, line: int, name: str,
                  owners: dict[str, Owner], views: dict[str, View]) -> str:
    if name in views:
        view = views[name]
        if not view.live:
            raise fail(path, line, f"use of released borrow '{name}'")
        if view.kind != "mutable":
            raise fail(path, line, f"cannot write through immutable borrow '{name}'")
        return view.java_name
    owner = live_owner(path, line, owners, name)
    if owner.borrows:
        raise fail(path, line, "cannot access owner while a borrow is live")
    return owner.java_name


def main() -> int:
    parser = argparse.ArgumentParser(description="Compile the Stage 1 strict RJC subset")
    parser.add_argument("source", type=Path)
    parser.add_argument("-d", "--out-dir", type=Path, default=Path("out"))
    parser.add_argument("--class-name", default="Main")
    args = parser.parse_args()
    try:
        compile_source(args.source, args.out_dir, args.class_name)
    except (CompileError, OSError) as error:
        print(error, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
