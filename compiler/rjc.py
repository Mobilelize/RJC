#!/usr/bin/env python3
"""Small strict RJC prototype. Not a Java parser or compatibility compiler."""

from __future__ import annotations

import argparse
import re
import shutil
import subprocess
import sys
import unicodedata
from dataclasses import dataclass, field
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
    parent: str | None = None
    children: dict[str, str] = field(default_factory=dict)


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


def compile_source(source_path: Path, out_dir: Path, class_name: str, ownership_ir: Path | None = None,
                   infer_view_lifetimes: bool = False) -> None:
    if not re.fullmatch(r"[A-Za-z_$][A-Za-z0-9_$]*", class_name):
        raise CompileError("class name must be a simple Java identifier")
    if class_name in JAVA_RESERVED:
        raise CompileError(f"class name '{class_name}' is reserved in Java")
    if class_name in {"java", "dev"}:
        raise CompileError(f"class name '{class_name}' conflicts with a generated package reference")
    if ownership_ir is not None:
        protected = [source_path, out_dir / f"{class_name}.java", out_dir / f"{class_name}.class",
                     out_dir / "dev" / "rjc" / "runtime" / "RjcBuffer.class",
                     out_dir / "dev" / "rjc" / "runtime" / "RjcBuffer$View.class"]
        if ownership_ir.resolve() in {path.resolve() for path in protected}:
            raise CompileError("ownership IR output conflicts with a source or generated file")
    try:
        source = source_path.read_text(encoding="utf-8")
    except UnicodeDecodeError as error:
        raise CompileError(f"{source_path}: error: source is not valid UTF-8") from error
    owners: dict[str, Owner] = {}
    views: dict[str, View] = {}
    java: list[str] = []
    declarations: list[str] = []
    owner_slots: list[str] = []
    ir: list[str] = ["rjc-stage1-ir\t1"]

    # The prototype language is straight-line and has no calls that can retain a view.
    # Only views without an explicit close are eligible for this opt-in approximation.
    last_view_use: dict[str, int] = {}
    explicit_view_close: set[str] = set()
    view_parents: dict[str, str] = {}
    if infer_view_lifetimes:
        source_lines = [item.split("//", 1)[0].strip() for item in source.splitlines()]
        for index, item in enumerate(source_lines, 1):
            declaration = re.fullmatch(r"borrowed (?:readonly|mutable) BufferView (\w+) = (\w+)\.borrow(?:_mut)?\(\);", item)
            if declaration:
                last_view_use.setdefault(declaration.group(1), index)
                view_parents[declaration.group(1)] = declaration.group(2)
        for index, item in enumerate(source_lines, 1):
            use = (re.fullmatch(r"print\((\w+)\.readInt\(-?\d+\)\);", item)
                   or re.fullmatch(r"(\w+)\.writeInt\(-?\d+,\s*-?\d+\);", item))
            if use and use.group(1) in last_view_use:
                last_view_use[use.group(1)] = index
            close = re.fullmatch(r"(\w+)\.close\(\);", item)
            if close and close.group(1) in last_view_use:
                explicit_view_close.add(close.group(1))
                last_view_use[close.group(1)] = index
        for child, parent in reversed(list(view_parents.items())):
            if parent in last_view_use:
                last_view_use[parent] = max(last_view_use[parent], last_view_use[child])

    def finish_inferred_views(before_line: int) -> None:
        for name, view in reversed(list(views.items())):
            last_use = last_view_use.get(name)
            if view.live and name not in explicit_view_close and last_use is not None and last_use < before_line:
                view.live = False
                if view.children:
                    raise fail(source_path, last_use, "cannot end a view while a reborrow is live")
                if view.parent is None:
                    del owners[view.owner].borrows[name]
                else:
                    del views[view.parent].children[name]
                java.append(f"        {view.java_name}.close();")
                ir.append(f"end-inferred\t{last_use}\t{name}")

    for number, original in enumerate(source.splitlines(), 1):
        finish_inferred_views(number)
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
            java_name = f"$rjcOwner{len(owner_slots)}"
            owners[name] = Owner(java_name, number)
            owner_slots.append(java_name)
            declarations.append(f"        {RUNTIME_TYPE} {java_name} = null;")
            java.append(f"        {java_name} = new {RUNTIME_TYPE}({size}L);")
            ir.append(f"own\t{number}\t{name}")
            continue

        match = re.fullmatch(r"owned Buffer (\w+) = move\((\w+)\);", line)
        if match:
            target, source_name = match.groups()
            owner = live_owner(source_path, number, owners, source_name)
            if target in owners or target in views:
                raise fail(source_path, number, f"'{target}' is already declared")
            if owner.borrows:
                raise fail(source_path, number, "cannot move a buffer with live borrows")
            java_name = f"$rjcOwner{len(owner_slots)}"
            owners[target] = Owner(java_name, number)
            owner_slots.append(java_name)
            owner.state = "moved"
            declarations.append(f"        {RUNTIME_TYPE} {java_name} = null;")
            java.append(f"        {java_name} = {owner.java_name};")
            java.append(f"        {owner.java_name} = null;")
            ir.append(f"transfer\t{number}\t{source_name}\t{target}")
            continue

        match = re.fullmatch(r"(\w+) = move\((\w+)\);", line)
        if match:
            target, source_name = match.groups()
            source_owner = live_owner(source_path, number, owners, source_name)
            if target not in owners:
                raise fail(source_path, number, f"unknown owned buffer '{target}'")
            target_owner = owners[target]
            if target_owner.state == "live":
                raise fail(source_path, number, f"cannot overwrite live owned buffer '{target}'")
            if source_owner.borrows:
                raise fail(source_path, number, "cannot move a buffer with live borrows")
            java_name = f"$rjcOwner{len(owner_slots)}"
            owner_slots.append(java_name)
            declarations.append(f"        {RUNTIME_TYPE} {java_name} = null;")
            java.append(f"        {java_name} = {source_owner.java_name};")
            java.append(f"        {source_owner.java_name} = null;")
            source_owner.state = "moved"
            target_owner.java_name = java_name
            target_owner.state = "live"
            target_owner.line = number
            ir.append(f"transfer-into\t{number}\t{source_name}\t{target}")
            continue

        match = re.fullmatch(r"(\w+) = allocate\((\d+)\);", line)
        if match:
            name, size_text = match.groups()
            size = checked_integer(source_path, number, size_text, 64, "buffer size")
            if name not in owners:
                raise fail(source_path, number, f"unknown owned buffer '{name}'")
            owner = owners[name]
            if owner.state == "live":
                raise fail(source_path, number, f"cannot overwrite live owned buffer '{name}'")
            if size < 4 or size % 4:
                raise fail(source_path, number, "buffer size must be a positive multiple of 4")
            java_name = f"$rjcOwner{len(owner_slots)}"
            owner_slots.append(java_name)
            declarations.append(f"        {RUNTIME_TYPE} {java_name} = null;")
            java.append(f"        {java_name} = new {RUNTIME_TYPE}({size}L);")
            owner.java_name = java_name
            owner.state = "live"
            owner.line = number
            ir.append(f"initialize\t{number}\t{name}")
            continue

        match = re.fullmatch(r"borrowed (readonly|mutable) BufferView (\w+) = (\w+)\.borrow(_mut)?\(\);", line)
        if match:
            declared_kind, view_name, source_name, mutable_suffix = match.groups()
            kind = "mutable" if mutable_suffix else "readonly"
            if kind != declared_kind:
                raise fail(source_path, number, "borrow declaration and borrow method disagree")
            if view_name in owners or view_name in views:
                raise fail(source_path, number, f"'{view_name}' is already declared")
            parent = views.get(source_name)
            if parent is not None:
                if not parent.live:
                    raise fail(source_path, number, f"use of released borrow '{source_name}'")
                if kind == "mutable" and parent.kind != "mutable":
                    raise fail(source_path, number, "cannot mutably reborrow an immutable view")
                if kind == "mutable" and parent.children:
                    raise fail(source_path, number, "mutable reborrow conflicts with a live reborrow")
                if kind == "readonly" and any(k == "mutable" for k in parent.children.values()):
                    raise fail(source_path, number, "immutable reborrow conflicts with a live mutable reborrow")
                owner_name = parent.owner
                receiver = parent.java_name
            else:
                owner = live_owner(source_path, number, owners, source_name)
                if kind == "mutable" and owner.borrows:
                    raise fail(source_path, number, "mutable borrow conflicts with a live borrow")
                if kind == "readonly" and any(k == "mutable" for k in owner.borrows.values()):
                    raise fail(source_path, number, "immutable borrow conflicts with a live mutable borrow")
                owner_name = source_name
                receiver = owner.java_name
            java_name = f"$rjcBorrow{len(views)}"
            views[view_name] = View(owner_name, kind, java_name, number, parent=source_name if parent else None)
            if parent is None:
                owners[owner_name].borrows[view_name] = kind
            else:
                parent.children[view_name] = kind
            declarations.append(f"        {RUNTIME_TYPE}.View {java_name} = null;")
            java.append(f"        {java_name} = {receiver}.borrow({str(kind == 'mutable').lower()});")
            ir.append(f"{'reborrow' if parent else 'borrow'}\t{number}\t{view_name}\t{source_name}\t{kind}")
            continue

        match = re.fullmatch(r"print\((\w+)\.readInt\((-?\d+)\)\);", line)
        if match:
            name, offset = match.groups()
            offset = str(checked_integer(source_path, number, offset, 64, "byte offset"))
            java.append(f"        java.lang.System.out.println({read_expr(source_path, number, name, offset, owners, views)});")
            ir.append(f"{'loan-read' if name in views else 'read'}\t{number}\t{name}")
            continue

        match = re.fullmatch(r"(\w+)\.writeInt\((-?\d+),\s*(-?\d+)\);", line)
        if match:
            name, offset, value = match.groups()
            offset = checked_integer(source_path, number, offset, 64, "byte offset")
            value = checked_integer(source_path, number, value, 32, "integer value")
            target = writable_expr(source_path, number, name, owners, views)
            java.append(f"        {target}.writeInt({offset}L, {value});")
            ir.append(f"{'loan-write' if name in views else 'write'}\t{number}\t{name}")
            continue

        match = re.fullmatch(r"(\w+)\.close\(\);", line)
        if match:
            name = match.group(1)
            if name in views:
                view = views[name]
                if not view.live:
                    raise fail(source_path, number, f"borrow '{name}' is already released")
                if view.children:
                    raise fail(source_path, number, "cannot release a view with live reborrows")
                view.live = False
                if view.parent is None:
                    del owners[view.owner].borrows[name]
                else:
                    del views[view.parent].children[name]
                java.append(f"        {view.java_name}.close();")
                ir.append(f"end\t{number}\t{name}")
            elif name in owners:
                if owners[name].state == "released":
                    raise fail(source_path, number, f"buffer '{name}' is already released")
                owner = live_owner(source_path, number, owners, name)
                if owner.borrows:
                    raise fail(source_path, number, "cannot release a buffer with live borrows")
                owner.state = "released"
                java.append(f"        {owner.java_name}.close();")
                ir.append(f"release\t{number}\t{name}")
            else:
                raise fail(source_path, number, f"unknown buffer or view '{name}'")
            continue

        raise fail(source_path, number, "unsupported statement in the Stage 1 subset")

    finish_inferred_views(len(source.splitlines()) + 1)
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
        [f"{RUNTIME_TYPE} $rjcResource{index} = {slot}"
         for index, slot in enumerate(owner_slots)]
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
    if ownership_ir is not None:
        ir.append(f"exit\t{max(1, len(source.splitlines()))}")
        ownership_ir.write_text("\n".join(ir) + "\n", encoding="utf-8")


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
        if view.children:
            raise fail(path, line, "cannot access view while a reborrow is live")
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
        if view.children:
            raise fail(path, line, "cannot access view while a reborrow is live")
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
    parser.add_argument("--ownership-ir", type=Path, help="write experimental ownership operations to this file")
    parser.add_argument("--infer-view-lifetimes", action="store_true", help="infer last uses of unclosed views in the straight-line subset")
    args = parser.parse_args()
    try:
        compile_source(args.source, args.out_dir, args.class_name, args.ownership_ir, args.infer_view_lifetimes)
    except (CompileError, OSError) as error:
        print(error, file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
